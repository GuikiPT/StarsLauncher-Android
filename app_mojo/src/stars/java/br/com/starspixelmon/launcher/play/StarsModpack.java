package br.com.starspixelmon.launcher.play;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.game.StarsControls;
import br.com.starspixelmon.launcher.core.StarsFiles;
import br.com.starspixelmon.launcher.game.StarsKeys;

import android.app.Activity;
import android.content.Context;
import android.os.StatFs;
import android.util.Log;

import com.kdt.mcgui.ProgressLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.instances.Instances;

/**
 * Installs and updates the Stars modpack from the same distribution.json the desktop launcher
 * uses (Nebula / Helios format), before JOGAR hands over to Mojo.
 *
 * - NeoForge: its version file goes in Mojo's versions folder (with the auto-join to the server
 *   added), its libraries in Mojo's libraries folder. Mojo then downloads Minecraft itself.
 * - Mods go in the instance's mods folder; jars that aren't in the pack are removed.
 * - Files under ".config-defaults/" are copied into the game folder only when missing.
 *   servers.dat is the exception: if the player removed the Stars server, it's put back
 *   (Pixelmon would otherwise fill an empty list with its partner servers).
 * - The "Stars Pixelmon" instance is created if needed and selected.
 *
 * Every file is checked by size and MD5; files already right are skipped, so after the first
 * install JOGAR only checks. Downloads resume after an interruption.
 */
public final class StarsModpack {
    static final String DISTRIBUTION_URL = StarsConfig.SITE_URL + "nebula/distribution.json";
    private static final String TAG = "StarsModpack";
    private static final String PROGRESS = ProgressLayout.INSTALL_MODPACK;
    private static final String INSTANCE_NAME = "Stars Pixelmon";
    /** Downloads this big or larger ask first when the phone is on mobile data. */
    private static final long ASK_ON_MOBILE_BYTES = 20L * 1024 * 1024;

    private static boolean sRunning;

    private StarsModpack() {}

    /** One file of the pack. */
    private static final class Item {
        final String name;   // shown in the progress bar
        final String url;
        final File dest;
        public final long size;
        final String md5;

        Item(String name, String url, File dest, long size, String md5) {
            this.name = name;
            this.url = url;
            this.dest = dest;
            this.size = size;
            this.md5 = md5 == null ? null : md5.toLowerCase(Locale.ROOT);
        }
    }

    /** What the pack needs on this phone. */
    private static final class Plan {
        final List<Item> files = new ArrayList<>();
        final List<Item> missing = new ArrayList<>();
        final List<Item> defaults = new ArrayList<>();
        final Set<String> modNames = new HashSet<>();
        String versionId;
        String versionJson;
        String serverAddress;
        boolean autoconnect;
        long missingBytes;
    }

    /**
     * Makes sure the pack is installed and up to date, then runs launch on the main thread.
     * Explains any problem to the player and doesn't call launch in that case.
     */
    static void prepare(Activity activity, Runnable launch) {
        if (sRunning) return;
        sRunning = true;
        br.com.starspixelmon.launcher.ui.StarsProgressLayout.start(PROGRESS, 0, activity.getString(R.string.stars_pack_checking));
        StarsConfig.EXECUTOR.execute(() -> {
            Plan plan;
            try {
                plan = makePlan(activity);
            } catch (Exception e) {
                Log.w(TAG, "Could not read the pack", e);
                finish(activity, () -> error(activity));
                return;
            }
            Plan p = plan;
            StarsConfig.MAIN.post(() -> askThenInstall(activity, p, launch));
        });
    }

    private static void askThenInstall(Activity activity, Plan plan, Runnable launch) {
        if (activity.isFinishing()) { done(); return; }
        long freeBytes = freeSpace();
        // Room for the files plus a margin for Minecraft's own downloads.
        long needBytes = plan.missingBytes + 1024L * 1024 * 1024;
        if (plan.missingBytes > 0 && freeBytes >= 0 && freeBytes < needBytes) {
            done();
            dialog(activity, R.string.stars_pack_space_title,
                    activity.getString(R.string.stars_pack_space_msg, size(needBytes), size(freeBytes)),
                    0, null);
            return;
        }
        if (plan.missingBytes >= ASK_ON_MOBILE_BYTES && !StarsFiles.isUnmetered(activity)) {
            dialog(activity, R.string.stars_pack_mobile_title,
                    activity.getString(R.string.stars_pack_mobile_msg, size(plan.missingBytes)),
                    R.string.stars_pack_mobile_yes, () -> install(activity, plan, launch));
            // Cancel: nothing to clean up, the next JOGAR checks again.
            return;
        }
        install(activity, plan, launch);
    }

    private static void install(Activity activity, Plan plan, Runnable launch) {
        StarsConfig.EXECUTOR.execute(() -> {
            try {
                download(activity, plan);
                apply(activity, plan);
            } catch (Exception e) {
                Log.w(TAG, "Install failed", e);
                finish(activity, () -> error(activity));
                return;
            }
            finish(activity, launch);
        });
    }

    /** Clears the progress bar, then runs next on the main thread. */
    private static void finish(Activity activity, Runnable next) {
        StarsConfig.MAIN.post(() -> {
            done();
            if (!activity.isFinishing()) next.run();
        });
    }

    private static void done() {
        ProgressLayout.clearProgress(PROGRESS);
        sRunning = false;
    }

    // ---- Reading distribution.json ------------------------------------------------------------

    private static Plan makePlan(Context context) throws IOException, JSONException {
        File cache = new File(StarsFiles.dir(context), "distribution.json");
        String text;
        try {
            text = StarsFiles.downloadText(DISTRIBUTION_URL);
            new JSONObject(text); // only keep it if it parses
            StarsFiles.writeText(cache, text);
        } catch (IOException | JSONException e) {
            // Offline: the last copy still lets an installed pack start.
            if (!cache.isFile()) throw e;
            text = new String(java.nio.file.Files.readAllBytes(cache.toPath()), StandardCharsets.UTF_8);
        }
        JSONObject server = mainServer(new JSONObject(text));
        Plan plan = new Plan();
        plan.serverAddress = server.optString("address", "");
        plan.autoconnect = server.optBoolean("autoconnect", false);

        File gameDir = new File(Tools.DIR_GAME_HOME, "instances/StarsPixelmon");
        File libraries = new File(Tools.DIR_HOME_LIBRARY);
        File versions = new File(Tools.DIR_HOME_VERSION);
        JSONArray modules = server.getJSONArray("modules");
        for (int i = 0; i < modules.length(); i++) {
            if (StarsLite.skips(context, modules.getJSONObject(i))) continue;
            addModule(plan, modules.getJSONObject(i), gameDir, libraries, versions);
        }
        if (plan.versionId == null) throw new IOException("No loader in the pack");
        addForcedMods(plan, gameDir);

        for (Item item : plan.files) {
            if (!isValid(context, item)) {
                plan.missing.add(item);
                plan.missingBytes += Math.max(0, item.size - partSize(item));
            }
        }
        return plan;
    }

    /**
     * Memory and loading mods the launcher always adds, in normal and lite mode: phones have
     * far less memory than PCs. Both work on the client alone (the server doesn't need them).
     * Skipped if the server's pack already has a jar of the same mod.
     * {name, jar, url, size, md5}
     */
    private static final String[][] FORCED_MODS = {
            {"FerriteCore", "ferritecore-7.0.3-neoforge.jar",
                    "https://cdn.modrinth.com/data/uXXizFIs/versions/x7kQWVju/ferritecore-7.0.3-neoforge.jar",
                    "121559", "e0374dac41d6c641903f9e241911e1d3"},
            {"ModernFix", "modernfix-neoforge-5.28.0+mc1.21.1.jar",
                    "https://cdn.modrinth.com/data/nmDcB62a/versions/bxqTIGhS/modernfix-neoforge-5.28.0%2Bmc1.21.1.jar",
                    "643128", "d1a7b653f6f8023f75c894ef952acb39"},
    };

    private static void addForcedMods(Plan plan, File gameDir) {
        // The Play app only downloads mods from the Stars server: there, the server's pack
        // has to include them.
        if (BuildConfig.STARS_PLAY) return;
        for (String[] mod : FORCED_MODS) {
            String prefix = mod[1].substring(0, mod[1].indexOf('-')).toLowerCase(java.util.Locale.ROOT);
            boolean inPack = false;
            for (String name : plan.modNames) {
                if (name.toLowerCase(java.util.Locale.ROOT).startsWith(prefix)) inPack = true;
            }
            if (inPack) continue;
            plan.modNames.add(mod[1]);
            plan.files.add(new Item(mod[0], mod[2], new File(gameDir, "mods/" + mod[1]), Long.parseLong(mod[3]), mod[4]));
        }
    }

    private static JSONObject mainServer(JSONObject distribution) throws JSONException {
        JSONArray servers = distribution.getJSONArray("servers");
        for (int i = 0; i < servers.length(); i++) {
            if (servers.getJSONObject(i).optBoolean("mainServer")) return servers.getJSONObject(i);
        }
        return servers.getJSONObject(0);
    }

    private static void addModule(Plan plan, JSONObject m, File gameDir, File libraries, File versions)
            throws JSONException {
        String type = m.getString("type");
        String id = m.getString("id");
        JSONObject a = m.optJSONObject("artifact");
        String url = a == null ? null : a.optString("url", null);
        long size = a == null ? -1 : a.optLong("size", -1);
        String md5 = a == null ? null : a.optString("MD5", null);
        // Shown in the progress bar: the mod's name, or "NeoForge" for the loader's files.
        String name = m.optString("name", id);
        if (type.equals("Library") || type.equals("ForgeHosted") || type.equals("Forge")
                || type.equals("VersionManifest")) name = "NeoForge";

        switch (type) {
            case "ForgeHosted":
            case "Forge":
            case "Library":
                if (url != null) plan.files.add(new Item(name, url, new File(libraries, mavenPath(id)), size, md5));
                break;
            case "VersionManifest": {
                String versionId = id;
                plan.versionId = versionId;
                File json = new File(versions, versionId + "/" + versionId + ".json");
                // Kept apart: Stars adds the auto-join to the copy Mojo reads.
                if (url != null) plan.files.add(new Item(name, url, original(json), size, md5));
                plan.versionJson = json.getPath();
                break;
            }
            case "ForgeMod":
            case "Fabric":
            case "FabricMod": {
                String file = mavenFileName(id);
                plan.modNames.add(file);
                if (url != null) plan.files.add(new Item(name, url, new File(gameDir, "mods/" + file), size, md5));
                break;
            }
            case "File": {
                String path = a == null ? null : a.optString("path", null);
                if (url == null || path == null) break;
                if (path.startsWith(".config-defaults/")) {
                    // Downloaded aside, copied into the game folder only if the player has none.
                    File stored = new File(gameDir, ".stars/" + path);
                    Item item = new Item(name, url, stored, size, md5);
                    plan.files.add(item);
                    plan.defaults.add(item);
                } else {
                    plan.files.add(new Item(name, url, new File(gameDir, path), size, md5));
                }
                break;
            }
            default:
                Log.i(TAG, "Skipping module type " + type + ": " + id);
        }
        JSONArray sub = m.optJSONArray("subModules");
        if (sub != null) {
            for (int i = 0; i < sub.length(); i++) addModule(plan, sub.getJSONObject(i), gameDir, libraries, versions);
        }
    }

    private static File original(File versionJson) {
        return new File(versionJson.getParentFile(), versionJson.getName() + ".stars-original");
    }

    /** group:artifact:version[:classifier][@ext] → group/path/artifact/version/file. */
    static String mavenPath(String id) {
        String[] at = id.split("@", 2);
        String[] p = at[0].split(":");
        return p[0].replace('.', '/') + "/" + p[1] + "/" + p[2] + "/" + mavenFileName(id);
    }

    static String mavenFileName(String id) {
        String[] at = id.split("@", 2);
        String ext = at.length > 1 ? at[1] : "jar";
        String[] p = at[0].split(":");
        String file = p[1] + "-" + p[2];
        if (p.length > 3) file += "-" + p[3];
        return file + "." + ext;
    }

    // ---- Checking files -------------------------------------------------------------------------

    /** A file is right when size and MD5 match. The MD5 of an unchanged file is remembered. */
    private static boolean isValid(Context context, Item item) throws IOException {
        if (!item.dest.isFile()) return false;
        if (item.size >= 0 && item.dest.length() != item.size) return false;
        if (item.md5 == null) return true;
        android.content.SharedPreferences seen = context.getSharedPreferences("stars_md5", Context.MODE_PRIVATE);
        String key = item.dest.getPath();
        String stamp = item.dest.length() + ":" + item.dest.lastModified() + ":" + item.md5;
        if (stamp.equals(seen.getString(key, null))) return true;
        boolean ok = item.md5.equals(md5(item.dest));
        if (ok) seen.edit().putString(key, stamp).apply();
        return ok;
    }

    private static long partSize(Item item) {
        File part = new File(item.dest.getPath() + ".part");
        return part.isFile() ? part.length() : 0;
    }

    private static String md5(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) digest.update(buf, 0, n);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static long freeSpace() {
        try {
            File dir = new File(Tools.DIR_GAME_HOME);
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            return new StatFs(dir.getPath()).getAvailableBytes();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    // ---- Downloading ----------------------------------------------------------------------------

    private static void download(Context context, Plan plan) throws IOException {
        long total = Math.max(1, plan.missingBytes);
        long[] done = {0};
        byte[] buf = new byte[64 * 1024];
        for (Item item : plan.missing) {
            fetch(context, item, buf, total, done);
        }
    }

    /** Downloads one file through dest.part (resumed when possible) and checks it. */
    private static void fetch(Context context, Item item, byte[] buf, long total, long[] done) throws IOException {
        File part = new File(item.dest.getPath() + ".part");
        File parent = item.dest.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("mkdirs " + parent);
        for (int attempt = 0; attempt < 2; attempt++) {
            long have = part.isFile() ? part.length() : 0;
            HttpURLConnection c = StarsFiles.open(item.url);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            if (code == 416) { // the saved part doesn't fit: start over
                c.disconnect();
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                continue;
            }
            if (code != 200 && code != 206) throw new IOException("HTTP " + code + " for " + item.url);
            boolean append = code == 206;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, append)) {
                long lastShown = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done[0] += n;
                    long now = System.currentTimeMillis();
                    if (now - lastShown > 250) {
                        lastShown = now;
                        int pct = (int) Math.min(100, done[0] * 100 / total);
                        ProgressLayout.setProgress(PROGRESS, pct, context.getString(
                                R.string.stars_pack_downloading, item.name, size(done[0]), size(total)));
                    }
                }
            } finally {
                c.disconnect();
            }
            if (item.md5 != null && !item.md5.equals(md5(part))) {
                // Broken download: throw it away and try once more from scratch.
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                continue;
            }
            if (item.dest.exists() && !item.dest.delete()) throw new IOException("delete " + item.dest);
            if (!part.renameTo(item.dest)) throw new IOException("rename " + part);
            return;
        }
        throw new IOException("Bad download: " + item.url);
    }

    // ---- Putting it in place --------------------------------------------------------------------

    private static void apply(Context context, Plan plan) throws IOException, JSONException {
        File gameDir = new File(Tools.DIR_GAME_HOME, "instances/StarsPixelmon");

        // NeoForge version file, with the auto-join to the server.
        File json = new File(plan.versionJson);
        String text = new String(java.nio.file.Files.readAllBytes(original(json).toPath()), StandardCharsets.UTF_8);
        JSONObject version = new JSONObject(text);
        if (plan.autoconnect && !plan.serverAddress.isEmpty()) {
            JSONObject args = version.optJSONObject("arguments");
            if (args == null) version.put("arguments", args = new JSONObject());
            JSONArray game = args.optJSONArray("game");
            if (game == null) args.put("game", game = new JSONArray());
            game.put("--quickPlayMultiplayer").put(plan.serverAddress);
        }
        StarsFiles.writeText(json, version.toString());

        // Mods: exactly the pack's.
        File mods = new File(gameDir, "mods");
        File[] present = mods.listFiles();
        if (present != null) {
            for (File f : present) {
                if (f.isFile() && f.getName().endsWith(".jar") && !plan.modNames.contains(f.getName())) {
                    Log.i(TAG, "Removing mod not in the pack: " + f.getName());
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }

        // Default files, only where the player has none yet.
        for (Item item : plan.defaults) {
            String rel = item.dest.getPath().substring(new File(gameDir, ".stars/.config-defaults/").getPath().length() + 1);
            File target = new File(gameDir, rel);
            if (rel.equals("servers.dat")) {
                // Missing: copied. Present without the Stars server: it's put back at the top.
                StarsServerList.ensureServer(target, item.dest);
            } else if (!target.exists()) {
                org.apache.commons.io.FileUtils.copyFile(item.dest, target);
            }
        }

        disableEarlyWindow(gameDir);
        StarsKeys.apply(gameDir);
        StarsLite.apply(context, gameDir);
        disableDiscordStatus(gameDir);
        StarsControls.install(context);
        selectInstance(gameDir, plan.versionId);
    }

    /**
     * Turns off NeoForge's early loading window (config/fml.toml). On phones, the red screen it
     * draws turns into a black box once Minecraft takes over, for the whole resource loading.
     * Without it, Stars' own waiting screen shows first, then Minecraft's loading bar.
     * NeoForge fills in the file's other settings itself when they are missing.
     */
    private static void disableEarlyWindow(File gameDir) throws IOException {
        File fml = new File(gameDir, "config/fml.toml");
        if (!fml.isFile()) {
            File config = fml.getParentFile();
            if (!config.isDirectory() && !config.mkdirs()) throw new IOException("mkdirs " + config);
            StarsFiles.writeText(fml, "earlyWindowControl = false\n");
            return;
        }
        String text = new String(java.nio.file.Files.readAllBytes(fml.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        String fixed = text.replaceAll("(?m)^(\\s*earlyWindowControl\\s*=\\s*)true\\b", "$1false");
        if (!fixed.contains("earlyWindowControl")) fixed = "earlyWindowControl = false\n" + fixed;
        if (!fixed.equals(text)) StarsFiles.writeText(fml, fixed);
    }

    /** Makes the game folder a Mojo instance named "Stars Pixelmon" if needed, and selects it. */
    /**
     * Pixelmon's Discord status: phones have no Discord app it can talk to, so it only wastes
     * a thread (FCL turns it off too). Pixelmon writes config.yml on its first start.
     */
    private static void disableDiscordStatus(File gameDir) throws IOException {
        File config = new File(gameDir, "config/pixelmon/config.yml");
        if (!config.isFile()) return;
        String text = StarsFiles.readText(config);
        String fixed = text.replaceAll("(?m)^(use-discord-rich-presence:\\s*)true\\b", "$1false");
        if (!fixed.equals(text)) StarsFiles.writeText(config, fixed);
    }

    private static void selectInstance(File gameDir, String versionId) throws IOException, JSONException {
        // Mojo's instance file. Written here so the instance lives in the Stars folder (Mojo
        // would pick a random folder name for a new one).
        File meta = new File(gameDir, "mojo_instance.json");
        if (!meta.isFile()) {
            JSONObject o = new JSONObject();
            o.put("name", INSTANCE_NAME);
            o.put("versionId", versionId);
            o.put("sharedData", false);
            StarsFiles.writeText(meta, o.toString());
        }
        for (Instance instance : Instances.loadAllInstances()) {
            if (!gameDir.equals(instance.getGameDirectory())) continue;
            boolean changed = StarsControls.unpin(instance);
            if (changed || !versionId.equals(instance.versionId) || !INSTANCE_NAME.equals(instance.name)) {
                instance.versionId = versionId;
                instance.name = INSTANCE_NAME;
                instance.write();
            }
            Instances.setSelectedInstance(instance);
            return;
        }
        throw new IOException("Stars instance not found in " + gameDir);
    }

    // ---- Dialogs and sizes ----------------------------------------------------------------------

    private static void error(Activity activity) {
        dialog(activity, R.string.stars_pack_error_title,
                activity.getString(R.string.stars_pack_error_msg), 0, null);
    }

    private static void dialog(Activity activity, int title, String message, int yes, Runnable onYes) {
        androidx.appcompat.app.AlertDialog.Builder b = new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message);
        if (onYes != null) {
            b.setPositiveButton(yes, (d, w) -> onYes.run());
            b.setNegativeButton(R.string.stars_memory_cancel, (d, w) -> done());
            b.setOnCancelListener(d -> done());
        } else {
            b.setPositiveButton(R.string.stars_login_ok, null);
        }
        b.show();
    }

    /** "420 MB", "1,2 GB". */
    public static String size(long bytes) {
        double mb = bytes / 1048576.0;
        if (mb < 1000) return Math.max(1, Math.round(mb)) + " MB";
        return String.format(Locale.getDefault(), "%.1f GB", mb / 1024);
    }
}
