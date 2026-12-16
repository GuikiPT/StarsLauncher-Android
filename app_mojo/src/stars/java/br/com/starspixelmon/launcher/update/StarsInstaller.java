package br.com.starspixelmon.launcher.update;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import git.artdeell.mojo.R;

/**
 * Installs a launcher update with Android's PackageInstaller sessions.
 *
 * Handing the APK to the installer app (ACTION_VIEW) showed "App not installed" after a good
 * update: the update closes Stars, the screen turns from landscape to portrait, the installer's
 * "Installing…" screen is rebuilt and installs the deleted temporary file again. With a session
 * Android only asks the player to confirm and installs on its own, with no screen to rebuild.
 *
 * The result comes back to a receiver registered here: "needs the player" opens Android's
 * confirmation, a failure is told in a toast (not a cancel). Success closes Stars, so it gets
 * nothing. The receiver is registered in code: a manifest receiver can't be created in this app
 * (Mojo's Application wraps its context for the language, and Android expects the plain one).
 */
public final class StarsInstaller extends BroadcastReceiver {
    private static final String TAG = "StarsUpdater";
    private static final String ACTION = "br.com.starspixelmon.launcher.STARS_UPDATE_INSTALLED";
    private static StarsInstaller sReceiver;

    private static synchronized void register(Context app) {
        if (sReceiver != null) return;
        sReceiver = new StarsInstaller();
        android.content.IntentFilter filter = new android.content.IntentFilter(ACTION);
        // Only this app's own PendingIntent reaches it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(sReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(sReceiver, filter);
        }
    }

    /** When an update install started (ms), so the next start can tell whether it went in. */
    static final String KEY_STARTED = "update_started";

    /** Copies the APK into a session and commits it. Runs off the main thread. */
    static void install(Context context, File apk) throws IOException {
        Context app = context.getApplicationContext();
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.getPackageName());
        params.setSize(apk.length());
        // The player already said "Instalar" in Stars: Android 12+ lets an app update itself
        // without asking again (UPDATE_PACKAGES_WITHOUT_USER_ACTION). Older ones still ask.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                session.fsync(out);
            }
            register(app);
            Intent result = new Intent(ACTION).setPackage(app.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            // Android fills in the result, so the intent must stay mutable (Android 12+).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending = PendingIntent.getBroadcast(app, id, result, flags);
            // Written before the commit: a good update closes Stars right after.
            app.getSharedPreferences("stars", Context.MODE_PRIVATE).edit()
                    .putLong(KEY_STARTED, System.currentTimeMillis()).commit();
            session.commit(pending.getIntentSender());
            Log.i(TAG, "Install session " + id + " committed");
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Log.i(TAG, "Install status " + status + (message != null ? ": " + message : ""));
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            try {
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (Exception e) {
                Log.w(TAG, "Could not open the install confirmation", e);
            }
        }
        // Not installed (cancelled or failed): the bar stops saying it is installing, and the next
        // start has nothing to confirm.
        if (status != PackageInstaller.STATUS_SUCCESS) {
            com.kdt.mcgui.ProgressLayout.clearProgress(StarsUpdater.PROGRESS);
            context.getSharedPreferences("stars", Context.MODE_PRIVATE).edit().remove(KEY_STARTED).apply();
        }
        if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            Toast.makeText(context, context.getString(R.string.stars_update_failed,
                    message != null ? message : String.valueOf(status)), Toast.LENGTH_LONG).show();
        }
    }
}
