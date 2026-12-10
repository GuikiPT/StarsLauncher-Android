package br.com.starspixelmon.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import com.kdt.mcgui.ProgressLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import java.util.Locale;
import git.artdeell.mojo.R;

/**
 * Launcher updates from GitHub Releases.
 *
 * When the launcher screen opens, the latest release (tag "v1.2.3") is compared with this app's
 * version. A newer one is downloaded (right away on Wi-Fi, after asking on mobile data), checked
 * against GitHub's SHA-256, and handed to Android's installer. Android always asks the player to
 * confirm an install; the first time it also asks to allow the Stars app to install apps.
 *
 * Release builds only: the debug app (".debug") is a different app and is never replaced.
 */
final class StarsUpdater {
    static final String LATEST_URL = "https://api.github.com/repos/GuikiPT/StarsLauncher-Android/releases/latest";
    private static final String TAG = "StarsUpdater";
    private static final String PROGRESS = "stars_update";
    private static final String AUTHORITY_SUFFIX = ".stars-updates";

    private static final class Release {
        String tag, url, sha256;
        long code, size;
        File apk;
    }

    private static boolean sChecked, sRunning, sWaitingForPermission;
    private static Release sReady;

    private StarsUpdater() {}

    /** Called each time the launcher screen comes to the front. */
    static void onLauncherResumed(Activity activity) {
        if (activity.getPackageName().endsWith(".debug")) return;
        if (sWaitingForPermission && sReady != null) {
            // Back from Android's "install unknown apps" setting.
            sWaitingForPermission = false;
            if (canInstall(activity)) install(activity, sReady);
            return;
        }
        if (sChecked || sRunning) return;
        sChecked = true;
        sRunning = true;
        Context app = activity.getApplicationContext();
        StarsConfig.EXECUTOR.execute(() -> {
            Release release = null;
            try {
                release = latest(app);
            } catch (Exception e) {
                Log.w(TAG, "Could not check for updates", e);
            }
            Release r = release;
            StarsConfig.MAIN.post(() -> {
                sRunning = false;
                if (r == null || activity.isFinishing()) return;
                if (r.apk.isFile()) {
                    sReady = r;
                    askInstall(activity, r);
                } else if (StarsFiles.isUnmetered(activity)) {
                    download(activity, r);
                } else {
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.stars_update_title)
                            .setMessage(activity.getString(R.string.stars_update_mobile_msg,
                                    version(r.tag), StarsModpack.size(r.size)))
                            .setPositiveButton(R.string.stars_update_download, (d, w) -> download(activity, r))
                            .setNegativeButton(R.string.stars_update_later, null)
                            .show();
                }
            });
        });
    }

    /** The latest release if it is newer than this app and has an APK, else null. */
    private static Release latest(Context context) throws Exception {
        JSONObject json = new JSONObject(StarsFiles.downloadText(LATEST_URL));
        Release r = new Release();
        r.tag = json.getString("tag_name");
        r.code = versionCode(r.tag);
        if (r.code <= 0 || r.code <= installedCode(context)) return null;
        JSONArray assets = json.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (!a.optString("name").toLowerCase(Locale.ROOT).endsWith(".apk")) continue;
            r.url = a.getString("browser_download_url");
            r.size = a.optLong("size", 0);
            String digest = a.optString("digest", "");
            if (digest.startsWith("sha256:")) r.sha256 = digest.substring(7).toLowerCase(Locale.ROOT);
            break;
        }
        if (r.url == null) return null;
        File dir = updatesDir(context);
        r.apk = new File(dir, "stars-" + r.code + ".apk");
        // Older downloads are not needed any more.
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) {
            if (!f.getName().startsWith("stars-" + r.code + ".apk")) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
        return r;
    }

    private static void download(Activity activity, Release r) {
        if (sRunning) return;
        sRunning = true;
        Context app = activity.getApplicationContext();
        ProgressLayout.setProgress(PROGRESS, 0, app.getString(R.string.stars_update_downloading,
                StarsModpack.size(0), StarsModpack.size(r.size)));
        StarsConfig.EXECUTOR.execute(() -> {
            boolean ok;
            try {
                fetch(app, r);
                ok = true;
            } catch (Exception e) {
                Log.w(TAG, "Update download failed", e);
                ok = false;
            }
            boolean done = ok;
            StarsConfig.MAIN.post(() -> {
                ProgressLayout.clearProgress(PROGRESS);
                sRunning = false;
                if (!done) return; // tried again the next time the launcher starts
                sReady = r;
                if (!activity.isFinishing()) askInstall(activity, r);
            });
        });
    }

    /** Downloads through a .part file (resumed when possible), then checks the SHA-256. */
    private static void fetch(Context context, Release r) throws IOException {
        File part = new File(r.apk.getPath() + ".part");
        for (int attempt = 0; attempt < 2; attempt++) {
            long have = part.isFile() ? part.length() : 0;
            HttpURLConnection c = StarsFiles.open(r.url);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            if (code == 416) {
                c.disconnect();
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                continue;
            }
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            boolean append = code == 206;
            long done = append ? have : 0;
            long total = Math.max(1, r.size);
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, append)) {
                byte[] buf = new byte[64 * 1024];
                long lastShown = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - lastShown > 250) {
                        lastShown = now;
                        ProgressLayout.setProgress(PROGRESS, (int) Math.min(100, done * 100 / total),
                                context.getString(R.string.stars_update_downloading,
                                        StarsModpack.size(done), StarsModpack.size(total)));
                    }
                }
            } finally {
                c.disconnect();
            }
            if (r.sha256 != null && !r.sha256.equals(sha256(part))) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                continue;
            }
            if (!part.renameTo(r.apk)) throw new IOException("rename " + part);
            return;
        }
        throw new IOException("Bad download");
    }

    private static void askInstall(Activity activity, Release r) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_update_title)
                .setMessage(activity.getString(R.string.stars_update_ready_msg, version(r.tag)))
                .setPositiveButton(R.string.stars_update_install, (d, w) -> install(activity, r))
                .setNegativeButton(R.string.stars_update_later, null)
                .show();
    }

    private static void install(Activity activity, Release r) {
        if (!canInstall(activity)) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.stars_update_title)
                    .setMessage(R.string.stars_update_permission_msg)
                    .setPositiveButton(R.string.stars_update_permission_go, (d, w) -> {
                        sWaitingForPermission = true;
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())));
                    })
                    .setNegativeButton(R.string.stars_update_later, null)
                    .show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + AUTHORITY_SUFFIX, r.apk);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "No installer", e);
        }
    }

    private static boolean canInstall(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || context.getPackageManager().canRequestPackageInstalls();
    }

    /** "v1.2.3" -> 1002003; anything else -> -1. Same rule as stars.gradle. */
    static long versionCode(String tag) {
        String v = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        String[] p = v.split("\\.");
        if (p.length != 3) return -1;
        try {
            long major = Long.parseLong(p[0]), minor = Long.parseLong(p[1]), patch = Long.parseLong(p[2]);
            if (minor > 999 || patch > 999) return -1;
            return major * 1_000_000 + minor * 1_000 + patch;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String version(String tag) {
        return tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
    }

    private static long installedCode(Context context) throws PackageManager.NameNotFoundException {
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? info.getLongVersionCode() : info.versionCode;
    }

    private static File updatesDir(Context context) throws IOException {
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdirs " + dir);
        return dir;
    }

    private static String sha256(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
