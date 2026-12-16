package br.com.starspixelmon.launcher.report;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;
import android.os.StatFs;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;
import androidx.preference.PreferenceManager;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import git.artdeell.mojo.Tools;

/**
 * Builds the text of a Stars report: the phone (model, CPU, GPU, memory, storage, screen), the
 * launcher and game settings, the mod list, the latest crash report, how Android says the game
 * ended, the Java VM's fatal error file, and the game, launcher and Android logs. Login tokens are removed before it leaves the phone (see {@link #redact}).
 * StarsCrash uploads it to mclo.gs.
 */
public final class StarsReport {
    /** mclo.gs keeps at most 25,000 lines and 10 MiB; stay under both. */
    private static final int MAX_LINES = 24_000;
    private static final int MAX_SECTION_CHARS = 2_500_000;
    private static final String REMOVED = "[removido]";

    /** A line for mclo.gs' summary box above the log. */
    static final class Info {
        final String key, label, value;
        Info(String key, String label, String value) {
            this.key = key;
            this.label = label;
            this.value = value;
        }
    }

    final String text;
    final List<Info> summary;

    private StarsReport(String text, List<Info> summary) {
        this.text = text;
        this.summary = summary;
    }

    /**
     * @param reason why the report is sent (crash, closed, sent from Ferramentas)
     * @param sessionStart when the last game started (0 if unknown)
     */
    static StarsReport build(Context context, String reason, long sessionStart) {
        StringBuilder out = new StringBuilder();
        List<Info> summary = new ArrayList<>();
        File game = new File(Tools.DIR_GAME_HOME, "instances/StarsPixelmon");

        String version = launcherVersion(context);
        String phone = Build.MANUFACTURER + " " + Build.MODEL;
        String android = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        ActivityManager.MemoryInfo mem = memory(context);
        String ram = mem == null ? "?" : mb(mem.availMem) + " livres de " + mb(mem.totalMem);
        summary.add(new Info("reason", "Motivo", reason));
        summary.add(new Info("launcher", "Launcher", version));
        summary.add(new Info("phone", "Celular", phone));
        summary.add(new Info("android", "Android", android));
        summary.add(new Info("ram", "RAM", ram));
        boolean lite = br.com.starspixelmon.launcher.play.StarsLite.isOn(context);
        summary.add(new Info("lite", "Modo batata", lite ? "ligado" : "desligado"));

        out.append("Stars Pixelmon - relatório do launcher Android\n");
        line(out, "Reason", reason);
        line(out, "Created", time(System.currentTimeMillis()));
        if (sessionStart > 0) line(out, "Last game started", time(sessionStart));

        section(out, "Launcher");
        line(out, "Package", context.getPackageName());
        line(out, "Version", version);
        line(out, "From", git.artdeell.mojo.BuildConfig.STARS_PLAY ? "Google Play" : "GitHub");
        line(out, "Lite mode", lite ? "on" : "off");
        java.util.Set<String> liteOff = br.com.starspixelmon.launcher.play.StarsLite.offGroups(context);
        if (!liteOff.isEmpty()) line(out, "Lite groups off", TextUtils.join(", ", new java.util.TreeSet<>(liteOff)));

        section(out, "Phone");
        line(out, "Model", phone + " (" + Build.DEVICE + ", " + Build.PRODUCT + ")");
        line(out, "Android", android + ", build " + Build.DISPLAY);
        String miui = property("ro.miui.ui.version.name");
        String hyperos = property("ro.mi.os.version.name");
        if (!hyperos.isEmpty()) line(out, "HyperOS", hyperos + " " + property("ro.mi.os.version.incremental"));
        else if (!miui.isEmpty()) line(out, "MIUI", miui + " " + property("ro.build.version.incremental"));

        section(out, "CPU");
        line(out, "Chip", chip());
        line(out, "Cores", Runtime.getRuntime().availableProcessors() + " (" + cpuClusters() + ")");
        line(out, "ABIs", TextUtils.join(", ", Build.SUPPORTED_ABIS));

        section(out, "GPU");
        String[] gl = gpu();
        if (gl == null) {
            line(out, "GPU", "unknown");
        } else {
            line(out, "Renderer", gl[0]);
            line(out, "Vendor", gl[1]);
            line(out, "OpenGL ES", gl[2]);
            summary.add(new Info("gpu", "GPU", gl[0]));
        }
        line(out, "Vulkan driver", property("ro.hardware.vulkan"));
        line(out, "EGL driver", property("ro.hardware.egl"));

        section(out, "Memory");
        if (mem != null) {
            line(out, "Total", mb(mem.totalMem));
            line(out, "Free now", mb(mem.availMem) + (mem.lowMemory ? " (low memory)" : ""));
            line(out, "Low-memory limit", mb(mem.threshold));
        }
        Map<String, String> meminfo = meminfo();
        line(out, "Swap", kb(meminfo.get("SwapFree")) + " free of " + kb(meminfo.get("SwapTotal")));
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        line(out, "Given to the game", prefs.getInt("allocation", 0) + " MB");

        section(out, "Storage");
        try {
            StatFs fs = new StatFs(Tools.DIR_GAME_HOME);
            line(out, "Free", mb(fs.getAvailableBytes()) + " of " + mb(fs.getTotalBytes()));
        } catch (Exception e) {
            line(out, "Free", "unknown");
        }

        section(out, "Screen");
        line(out, "Screen", screen(context));

        section(out, "Launcher settings");
        for (Map.Entry<String, ?> e : new TreeMap<>(prefs.getAll()).entrySet()) {
            if (SECRET_KEY.matcher(e.getKey()).find()) continue;
            line(out, e.getKey(), String.valueOf(e.getValue()));
        }

        section(out, "Instance (mojo_instance.json)");
        out.append(limit(read(new File(game, "mojo_instance.json")), 200)).append('\n');

        section(out, "Mods");
        File[] mods = new File(game, "mods").listFiles();
        if (mods == null || mods.length == 0) {
            out.append("(none)\n");
        } else {
            Arrays.sort(mods);
            for (File m : mods) out.append(m.getName()).append("  ").append(m.length() / 1024).append(" KB\n");
        }

        section(out, "Minecraft settings (options.txt)");
        out.append(limit(read(new File(game, "options.txt")), 1_500)).append('\n');

        section(out, "Latest crash report");
        File crash = newest(new File(game, "crash-reports"));
        if (crash == null) {
            out.append("(none)\n");
        } else {
            line(out, "File", crash.getName() + " (" + time(crash.lastModified()) + ")");
            if (sessionStart > 0 && crash.lastModified() < sessionStart) {
                out.append("(older than the last game)\n");
            }
            out.append(limit(read(crash), 3_000)).append('\n');
        }

        section(out, "How the game's process ended (Android)");
        androidExits(context, out, summary, sessionStart);

        section(out, "Java fatal error (hs_err)");
        File hsErr = newestHsErr(game);
        if (hsErr == null) {
            out.append("(none)\n");
        } else {
            line(out, "File", hsErr.getName() + " (" + time(hsErr.lastModified()) + ")");
            if (sessionStart > 0 && hsErr.lastModified() < sessionStart) {
                out.append("(older than the last game)\n");
            }
            out.append(limit(read(hsErr), 700)).append('\n');
        }

        section(out, "Minecraft log (logs/latest.log)");
        out.append(limit(read(new File(game, "logs/latest.log")), 7_000)).append('\n');

        section(out, "Launcher log (latestlog.txt)");
        out.append(limit(read(new File(Tools.DIR_GAME_HOME, "latestlog.txt")), 4_500)).append('\n');

        section(out, "Android log (logcat, this app only)");
        out.append(limit(logcat(), 3_500)).append('\n');

        String text = redact(out.toString());
        String[] lines = text.split("\n", -1);
        if (lines.length > MAX_LINES) {
            text = TextUtils.join("\n", Arrays.copyOf(lines, MAX_LINES)) + "\n(cortado)";
        }
        return new StarsReport(text, summary);
    }

    // --- Android's side ---

    /** Android's records of how the launcher's processes ended, newest first. */
    private static void androidExits(Context context, StringBuilder out, List<Info> summary, long sessionStart) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            out.append("(needs Android 11 or newer)\n");
            return;
        }
        List<android.app.ApplicationExitInfo> exits = StarsGameExit.all(context, 12);
        if (exits.isEmpty()) {
            out.append("(none)\n");
            return;
        }
        boolean summarized = false;
        for (android.app.ApplicationExitInfo info : exits) {
            String process = info.getProcessName() == null ? "?" : info.getProcessName();
            boolean game = process.endsWith(":game");
            out.append(time(info.getTimestamp())).append("  ")
                    .append(process.substring(process.lastIndexOf(':') + 1)).append("  ")
                    .append(StarsGameExit.describe(info))
                    .append(sessionStart > 0 && info.getTimestamp() >= sessionStart ? "  <- last game" : "")
                    .append('\n');
            if (game && !summarized && info.getTimestamp() >= sessionStart) {
                summary.add(new Info("exit", "Fim do jogo (Android)", StarsGameExit.describe(info)));
                summarized = true;
            }
            String trace = StarsGameExit.trace(info);
            if (trace != null) out.append(limit(trace, 400)).append('\n');
        }
    }

    /** The newest "hs_err_pid*.log" the Java VM writes when it dies in native code. */
    private static File newestHsErr(File game) {
        File best = null;
        for (File dir : new File[]{game, new File(Tools.DIR_GAME_HOME)}) {
            File[] files = dir.listFiles((d, name) -> name.startsWith("hs_err_pid") && name.endsWith(".log"));
            if (files == null) continue;
            for (File f : files) {
                if (best == null || f.lastModified() > best.lastModified()) best = f;
            }
        }
        return best;
    }

    /**
     * Android's log. An app only sees its own lines (both the launcher and the game), and they
     * are kept for a while after the game closes, so this shows what Android said about it.
     */
    private static String logcat() {
        Process p = null;
        try {
            p = new ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "6000")
                    .redirectErrorStream(true).start();
            try (InputStream in = p.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0 && buf.size() < 4_000_000) buf.write(b, 0, n);
                return buf.toString(StandardCharsets.UTF_8.name());
            }
        } catch (Exception e) {
            return "(logcat: " + e + ")";
        } finally {
            if (p != null) p.destroy();
        }
    }

    // --- Removing login secrets ---

    private static final Pattern SECRET_KEY = Pattern.compile("(?i)token|password|secret|session|account|email");
    private static final Pattern[] SECRETS = {
            // Launch arguments: "--accessToken xyz" or "--accessToken, xyz,"
            Pattern.compile("(--(?:accessToken|clientId|xuid|session)[,=]?\\s*)([^\\s,\\]]+)"),
            // JSON: "accessToken": "xyz"
            Pattern.compile("(?i)(\"[a-z_]*(?:token|secret|password|session)[a-z_]*\"\\s*:\\s*\")([^\"]*)"),
            // key=value / key: value
            Pattern.compile("(?i)((?:access|refresh|session|auth|client)[_-]?(?:token|secret|id)\\s*[=:]\\s*)(\\S+)"),
            // Authorization headers
            Pattern.compile("(?i)(bearer\\s+)(\\S+)"),
    };
    /** JWTs and Microsoft refresh tokens, wherever they are. */
    private static final Pattern[] WHOLE = {
            Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}"),
            Pattern.compile("M\\.C[0-9]+_[A-Za-z0-9!*$._-]{20,}"),
    };

    static String redact(String text) {
        for (Pattern p : SECRETS) {
            Matcher m = p.matcher(text);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String value = m.group(2);
                // Keep placeholders the game already masks, and the all-zero offline UUID.
                boolean keep = value.contains("❄") || value.startsWith("${") || value.matches("0+");
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + (keep ? value : REMOVED)));
            }
            m.appendTail(sb);
            text = sb.toString();
        }
        for (Pattern p : WHOLE) text = p.matcher(text).replaceAll(REMOVED);
        return text;
    }

    // --- Phone details ---

    private static String launcherVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? info.getLongVersionCode() : info.versionCode;
            return info.versionName + " (" + code + ")";
        } catch (Exception e) {
            return "?";
        }
    }

    private static String chip() {
        StringBuilder s = new StringBuilder();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            s.append(Build.SOC_MANUFACTURER).append(' ').append(Build.SOC_MODEL).append(", ");
        }
        s.append("platform ").append(property("ro.board.platform")).append(", hardware ").append(Build.HARDWARE);
        return s.toString();
    }

    /** "2x 4.32 GHz + 6x 3.53 GHz", from each core's top speed. */
    private static String cpuClusters() {
        Map<Long, Integer> counts = new TreeMap<>((a, b) -> Long.compare(b, a));
        int cores = Runtime.getRuntime().availableProcessors();
        for (int i = 0; i < cores; i++) {
            String khz = read(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq")).trim();
            try {
                long f = Long.parseLong(khz);
                Integer c = counts.get(f);
                counts.put(f, c == null ? 1 : c + 1);
            } catch (NumberFormatException ignored) {}
        }
        if (counts.isEmpty()) return "speed unknown";
        List<String> parts = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : counts.entrySet()) {
            parts.add(e.getValue() + "x " + String.format(Locale.ROOT, "%.2f GHz", e.getKey() / 1_000_000.0));
        }
        return TextUtils.join(" + ", parts);
    }

    /** Renderer, vendor and version, from a tiny OpenGL ES context; null if that fails. */
    private static String[] gpu() {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, v, 0, v, 1)) return null;
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        int[] attrs = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE};
        if (!EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) || count[0] == 0) return null;
        EGLContext ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        if (ctx == EGL14.EGL_NO_CONTEXT) return null;
        EGLSurface surface = EGL14.eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        try {
            if (surface == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, surface, surface, ctx)) return null;
            return new String[]{GLES20.glGetString(GLES20.GL_RENDERER),
                    GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_VERSION)};
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
            EGL14.eglDestroyContext(display, ctx);
        }
    }

    private static ActivityManager.MemoryInfo memory(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return null;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return info;
    }

    private static Map<String, String> meminfo() {
        Map<String, String> values = new TreeMap<>();
        for (String l : read(new File("/proc/meminfo")).split("\n")) {
            int colon = l.indexOf(':');
            if (colon > 0) values.put(l.substring(0, colon).trim(), l.substring(colon + 1).replace("kB", "").trim());
        }
        return values;
    }

    @SuppressWarnings("deprecation")
    private static String screen(Context context) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return "unknown";
        Display d = wm.getDefaultDisplay();
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        return m.widthPixels + "x" + m.heightPixels + ", " + m.densityDpi + " dpi, "
                + Math.round(d.getRefreshRate()) + " Hz";
    }

    /** Android system property, or "" (android.os.SystemProperties is hidden, so via reflection). */
    private static String property(String name) {
        try {
            Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, name);
            return v == null ? "" : v.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // --- Text helpers ---

    private static void section(StringBuilder out, String title) {
        out.append("\n========== ").append(title).append(" ==========\n");
    }

    private static void line(StringBuilder out, String key, String value) {
        out.append(key).append(": ").append(value == null || value.isEmpty() ? "-" : value).append('\n');
    }

    private static String time(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date(ms));
    }

    private static String mb(long bytes) {
        return (bytes / (1024 * 1024)) + " MB";
    }

    private static String kb(String value) {
        try {
            return (Long.parseLong(value) / 1024) + " MB";
        } catch (Exception e) {
            return "?";
        }
    }

    private static File newest(File dir) {
        File[] files = dir.listFiles();
        File best = null;
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && (best == null || f.lastModified() > best.lastModified())) best = f;
            }
        }
        return best;
    }

    /** Keeps the first quarter and the last three quarters of a long text (the end has the error). */
    private static String limit(String text, int maxLines) {
        if (text.length() > MAX_SECTION_CHARS) {
            text = "(começo cortado)\n" + text.substring(text.length() - MAX_SECTION_CHARS);
        }
        String[] lines = text.split("\n", -1);
        if (lines.length <= maxLines) return text;
        int head = maxLines / 4, tail = maxLines - head;
        return TextUtils.join("\n", Arrays.copyOfRange(lines, 0, head))
                + "\n(... " + (lines.length - maxLines) + " linhas cortadas ...)\n"
                + TextUtils.join("\n", Arrays.copyOfRange(lines, lines.length - tail, lines.length));
    }

    /** Whole file as text, or "(missing)". */
    static String read(File file) {
        if (!file.isFile()) return "(" + file.getName() + " não encontrado)";
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            return "(" + file.getName() + ": " + e + ")";
        }
    }
}
