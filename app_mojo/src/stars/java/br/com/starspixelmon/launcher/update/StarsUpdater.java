package br.com.starspixelmon.launcher.update;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;
import br.com.starspixelmon.launcher.play.StarsModpack;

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
import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.R;

/**
 * Launcher updates from GitHub Releases.
 *
 * When the launcher screen opens, and again on JOGAR, the latest release (tag "v1.2.3") is compared
 * with this app's version. On JOGAR a newer one is offered first ("update" or "play anyway"); the
 * check gives up quickly, so no internet never stops the game. A newer one is downloaded (right away on Wi-Fi, after asking on mobile data), checked
 * against GitHub's SHA-256, and installed with a PackageInstaller session (StarsInstaller). Android always asks the player to
 * confirm an install; the first time it also asks to allow the Stars app to install apps.
 *
 * Release builds only: the debug app (".debug") is a different app and is never replaced.
 */
public final class StarsUpdater {
    static final String LATEST_URL = "https://api.github.com/repos/GuikiPT/StarsLauncher-Android/releases/latest";
    private static final String TAG = "StarsUpdater";
    static final String PROGRESS = "stars_update";
    private static final String PLAY_PROGRESS = "stars_update_check";
    private static final String AUTHORITY_SUFFIX = ".stars-updates";

    private static final class Release {
        String tag, url, sha256;
        long code, size;
        File apk;
    }

    /** How long JOGAR waits for GitHub before playing anyway. */
    private static final int PLAY_CHECK_TIMEOUT_MS = 4000;

    // sChecking: the check when the launcher opens; sDownloading: an update being downloaded;
    // sPlayCheck: the check on JOGAR; sPlayTapped: JOGAR was used, so it offers updates from now on.
    private static boolean sChecked, sChecking, sDownloading, sWaitingForPermission, sPlayCheck, sPlayTapped;
    /** The first start after an update install was already checked (confirmUpdate). */
    private static boolean sUpdateConfirmed;
    /** An install session is being written (StarsInstaller), so a second tap doesn't start another. */
    private static boolean sInstalling;
    private static Release sReady;

    /**
     * An update dialog the player has not answered yet. It is kept until answered and shown
     * again on the new launcher screen when Android rebuilds it (the background video starting
     * right after the launcher opens did that, and the dialog went away for good).
     */
    private static Offer sOffer;

    /** Builds an update dialog for a launcher screen (java.util.function needs Android 7). */
    private interface Offer {
        AlertDialog.Builder build(Activity activity);
    }
    private static AlertDialog sDialog;
    private static Activity sDialogOwner;
    /** The launcher screen in front (the one a late answer from GitHub shows its dialog on). */
    private static Activity sCurrent;

    private StarsUpdater() {}

    /** Called each time the launcher screen comes to the front. */
    public static void onLauncherResumed(Activity activity) {
        // The debug app never updates; the Play app is updated by Google Play.
        if (activity.getPackageName().endsWith(".debug") || BuildConfig.STARS_PLAY) return;
        sCurrent = activity;
        if (confirmUpdate(activity)) return;
        if (sOffer != null) {
            showOffer(activity);
            return;
        }
        if (sWaitingForPermission && sReady != null) {
            // Back from Android's "install unknown apps" setting.
            sWaitingForPermission = false;
            if (canInstall(activity)) install(activity, sReady);
            return;
        }
        if (sChecked || sChecking) return;
        sChecked = true;
        sChecking = true;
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
                sChecking = false;
                // JOGAR was tapped meanwhile: its own check offers the update (no second dialog).
                if (r == null || sPlayTapped) return;
                Activity now = current(activity);
                if (r.apk.isFile()) {
                    sReady = r;
                    askInstall(now, r);
                } else {
                    update(now, r);
                }
            });
        });
    }

    /**
     * JOGAR: first a quick look for a newer launcher. If there is one, the player picks between
     * updating and playing anyway; with none, or no answer from GitHub in time, the game starts.
     */
    public static void beforePlay(Activity activity, Runnable play) {
        if (activity.getPackageName().endsWith(".debug") || BuildConfig.STARS_PLAY) {
            play.run(); // the debug app never updates; the Play app is updated by Google Play
            return;
        }
        // JOGAR tapped again while checking, or an update is downloading (it is offered when done):
        // the game does not start. Tapping fast cannot skip the check.
        if (sPlayCheck || sDownloading) return;
        sPlayCheck = true;
        sPlayTapped = true;
        Context app = activity.getApplicationContext();
        br.com.starspixelmon.launcher.ui.StarsProgressLayout.start(PLAY_PROGRESS, 0, app.getString(R.string.stars_update_checking));
        StarsConfig.EXECUTOR.execute(() -> {
            Release release = null;
            try {
                release = latest(app, PLAY_CHECK_TIMEOUT_MS);
            } catch (Exception e) {
                Log.w(TAG, "Could not check for updates", e);
            }
            Release r = release;
            StarsConfig.MAIN.post(() -> {
                ProgressLayout.clearProgress(PLAY_PROGRESS);
                sPlayCheck = false;
                if (activity.isFinishing()) return;
                if (r == null) {
                    play.run();
                    return;
                }
                new AlertDialog.Builder(activity)
                        .setTitle(R.string.stars_update_title)
                        .setMessage(activity.getString(R.string.stars_update_play_msg, version(r.tag)))
                        .setPositiveButton(R.string.stars_update_now, (d, w) -> update(activity, r))
                        .setNegativeButton(R.string.stars_update_play_anyway, (d, w) -> play.run())
                        .show();
            });
        });
    }

    /** Installs the release if it is downloaded, else downloads it (asking first on mobile data). */
    private static void update(Activity activity, Release r) {
        if (r.apk.isFile()) {
            sReady = r;
            install(activity, r);
        } else if (StarsFiles.isUnmetered(activity)) {
            download(activity, r);
        } else {
            offer(activity, a -> new AlertDialog.Builder(a)
                    .setTitle(R.string.stars_update_title)
                    .setMessage(a.getString(R.string.stars_update_mobile_msg,
                            version(r.tag), StarsModpack.size(r.size)))
                    .setPositiveButton(R.string.stars_update_download, (d, w) -> {
                        answered();
                        download(a, r);
                    })
                    .setNegativeButton(R.string.stars_update_later, (d, w) -> answered()));
        }
    }

    /** The latest release if it is newer than this app and has an APK, else null. */
    private static Release latest(Context context) throws Exception {
        return latest(context, 0);
    }

    private static Release latest(Context context, int timeoutMs) throws Exception {
        JSONObject json = new JSONObject(StarsFiles.downloadText(LATEST_URL, timeoutMs));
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
        if (sDownloading) return;
        sDownloading = true;
        Context app = activity.getApplicationContext();
        br.com.starspixelmon.launcher.ui.StarsProgressLayout.start(PROGRESS, 0, app.getString(R.string.stars_update_downloading,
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
                sDownloading = false;
                if (!done) return; // tried again the next time the launcher starts
                sReady = r;
                askInstall(current(activity), r);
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
        offer(activity, a -> new AlertDialog.Builder(a)
                .setTitle(R.string.stars_update_title)
                .setMessage(a.getString(R.string.stars_update_ready_msg, version(r.tag)))
                .setPositiveButton(R.string.stars_update_install, (d, w) -> {
                    answered();
                    install(a, r);
                })
                .setNegativeButton(R.string.stars_update_later, (d, w) -> answered()));
    }

    /** The launcher screen in front now, or the given one if none has come up since. */
    private static Activity current(Activity fallback) {
        Activity a = sCurrent;
        return a != null && !a.isFinishing() && !a.isDestroyed() ? a : fallback;
    }

    /** Shows a dialog that stays offered until the player answers it (see sOffer). */
    private static void offer(Activity activity, Offer dialog) {
        if (sDialog != null) {
            try {
                sDialog.dismiss();
            } catch (Exception ignored) {}
            sDialog = null;
        }
        sOffer = dialog;
        showOffer(activity);
    }

    private static void showOffer(Activity activity) {
        if (sOffer == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (sDialog != null && sDialogOwner == activity && sDialog.isShowing()) return;
        sDialogOwner = activity;
        sDialog = sOffer.build(activity).setOnCancelListener(d -> answered()).show();
    }

    private static void answered() {
        sOffer = null;
        sDialog = null;
        sDialogOwner = null;
    }

    /** The launcher screen is going away: close its dialog without counting it as answered. */
    public static void onLauncherDestroyed(Activity activity) {
        if (sCurrent == activity) sCurrent = null;
        if (sDialogOwner != activity) return;
        if (sDialog != null) {
            try {
                sDialog.dismiss();
            } catch (Exception ignored) {}
        }
        sDialog = null;
        sDialogOwner = null;
    }

    /**
     * The first start after an update install (StarsInstaller): says whether it went in. The
     * update closes Stars with no "installed" screen, so without this the player can't tell.
     * Returns true when it showed something.
     */
    private static boolean confirmUpdate(Activity activity) {
        // Once per start of the app: the launcher screen also comes back while Android is still
        // installing (after the confirmation, behind Play Protect), and must not judge it then.
        if (sUpdateConfirmed) return false;
        sUpdateConfirmed = true;
        android.content.SharedPreferences prefs = activity.getSharedPreferences("stars", Context.MODE_PRIVATE);
        long started = prefs.getLong(StarsInstaller.KEY_STARTED, 0);
        if (started == 0) return false;
        prefs.edit().remove(StarsInstaller.KEY_STARTED).apply();
        PackageInfo info;
        try {
            info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
        if (info.lastUpdateTime >= started) {
            Log.i(TAG, "Updated to " + info.versionName);
            offer(activity, a -> new AlertDialog.Builder(a)
                    .setTitle(R.string.stars_update_done_title)
                    .setMessage(a.getString(R.string.stars_update_done_msg, info.versionName))
                    .setPositiveButton(R.string.stars_update_done_ok, (d, w) -> answered()));
        } else {
            Log.w(TAG, "The update install did not go in");
            android.widget.Toast.makeText(activity, R.string.stars_update_not_done, android.widget.Toast.LENGTH_LONG).show();
        }
        return true;
    }

    private static void install(Activity activity, Release r) {
        if (!canInstall(activity)) {
            offer(activity, a -> new AlertDialog.Builder(a)
                    .setTitle(R.string.stars_update_title)
                    .setMessage(R.string.stars_update_permission_msg)
                    .setPositiveButton(R.string.stars_update_permission_go, (d, w) -> {
                        answered();
                        sWaitingForPermission = true;
                        a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + a.getPackageName())));
                    })
                    .setNegativeButton(R.string.stars_update_later, (d, w) -> answered()));
            return;
        }
        // A PackageInstaller session (StarsInstaller): the installer app's own screens showed
        // "App not installed" after a good update. The installer app stays as a fallback.
        if (sInstalling) return;
        sInstalling = true;
        // There is no "Installing…" screen: the bar says it, and that Stars closes by itself.
        br.com.starspixelmon.launcher.ui.StarsProgressLayout.start(PROGRESS, 100, activity.getString(R.string.stars_update_installing));
        StarsConfig.EXECUTOR.execute(() -> {
            try {
                StarsInstaller.install(activity, r.apk);
            } catch (Exception e) {
                Log.w(TAG, "Session install failed, using the installer app", e);
                StarsConfig.MAIN.post(() -> {
                    ProgressLayout.clearProgress(PROGRESS);
                    installWithApp(activity, r);
                });
            } finally {
                StarsConfig.MAIN.post(() -> sInstalling = false);
            }
        });
    }

    /** The old way: hands the APK to the installer app. */
    private static void installWithApp(Activity activity, Release r) {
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
