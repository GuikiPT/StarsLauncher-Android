package br.com.starspixelmon.launcher.report;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.util.Linkify;
import android.util.Log;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/**
 * Notices when the game stopped badly and offers to send a report (StarsReport) to mclo.gs,
 * which gives a link the player can send on the Stars Discord.
 *
 * The game's process (":game") writes a session file when it starts. When the launcher screen
 * opens again and the game is no longer running, the session file says how it ended:
 * - Mojo's "game exited with code X" screen was shown (crash): its exit code was recorded;
 * - on Android 11+, Android's own record of why the game's process ended (StarsGameExit): a crash,
 *   Android closing it to free memory, or the player swiping it away (nothing to show);
 * - otherwise the game log: ending with "Stopping!" means the player quit normally, nothing to
 *   show; anything else means it was closed from outside, usually by Android to free memory.
 * Mojo's exit screen is replaced by this one, so the player sees a single Stars dialog.
 * A report can also be sent any time from Ferramentas.
 */
public final class StarsCrash {
    private static final String TAG = "StarsCrash";
    private static final String SESSION = "stars-session.json";
    private static final String UPLOAD_URL = "https://api.mclo.gs/1/log";
    private static final String SOURCE = "Stars Launcher Android";

    private StarsCrash() {}

    /** In the game's process, when it starts: remember that a game is running. */
    public static void onGameProcessStarted(Context context) {
        try {
            JSONObject s = new JSONObject();
            s.put("start", System.currentTimeMillis());
            StarsFiles.writeText(new File(context.getFilesDir(), SESSION), s.toString());
        } catch (Exception e) {
            Log.w(TAG, "Could not write the game session", e);
        }
    }

    /**
     * In the game's process: the game went on or off screen. Remembered in the session file, so
     * a game closed while in the background (swiped away in the recent apps) shows no dialog.
     * Mojo keeps a foreground service in the game's process, so Android's own record can't tell.
     */
    public static void onGameShown(Context context, boolean shown) {
        File file = new File(context.getFilesDir(), SESSION);
        StarsConfig.EXECUTOR.execute(() -> {
            try {
                if (!file.isFile()) return;
                JSONObject s = new JSONObject(StarsReport.read(file));
                if (shown) s.remove("hidden");
                else s.put("hidden", System.currentTimeMillis());
                StarsFiles.writeText(file, s.toString());
            } catch (Exception e) {
                Log.w(TAG, "Could not record the game's visibility", e);
            }
        });
    }

    /** Mojo's "game exited with code X" screen: keep the code, show the Stars dialog instead. */
    public static void onExitScreen(Activity exit) {
        if (exit.isFinishing()) return;
        Bundle extras = exit.getIntent().getExtras();
        int code = extras == null ? -1 : extras.getInt("code", -1);
        boolean signal = extras != null && extras.getBoolean("isSignal", false);
        File file = new File(exit.getFilesDir(), SESSION);
        try {
            JSONObject s = file.isFile() ? new JSONObject(StarsReport.read(file)) : new JSONObject();
            s.put("exit", signal ? "signal" : "code " + code);
            StarsFiles.writeText(file, s.toString());
        } catch (Exception e) {
            Log.w(TAG, "Could not record the exit code", e);
        }
        exit.finish();
        exit.startActivity(new Intent(exit, git.artdeell.mojo.LauncherActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    /** A report offer that the player has not answered yet (kept across launcher screens). */
    private static final class Pending {
        final boolean crashed;
        final String reason;
        final long sessionStart;
        Pending(boolean crashed, String reason, long sessionStart) {
            this.crashed = crashed;
            this.reason = reason;
            this.sessionStart = sessionStart;
        }
    }

    private static Pending sPending;
    private static boolean sChecking;
    private static AlertDialog sDialog;
    private static Activity sDialogOwner;

    /**
     * The launcher screen came to the front: if the last game ended badly, say so.
     * The offer stays until the player answers it: Android can rebuild the launcher screen right
     * after it opens (turning it sideways, for example), which used to take the dialog away for good.
     */
    public static void onLauncherResumed(Activity activity) {
        if (sPending != null) {
            show(activity);
            return;
        }
        if (sChecking) return;
        File file = new File(activity.getFilesDir(), SESSION);
        if (!file.isFile()) return;
        long start = 0;
        String exit = null;
        boolean hidden = false;
        try {
            JSONObject s = new JSONObject(StarsReport.read(file));
            start = s.optLong("start");
            exit = s.optString("exit", null);
            hidden = s.has("hidden");
        } catch (Exception ignored) {}
        // After Mojo's exit screen the game's process is already on its way out.
        if (exit == null && gameRunning(activity)) return;
        sChecking = true;
        long sessionStart = start;
        String exitInfo = exit;
        boolean wasHidden = hidden;
        Context app = activity.getApplicationContext();
        StarsConfig.EXECUTOR.execute(() -> {
            Pending pending = decide(app, sessionStart, exitInfo, wasHidden);
            onUi(activity, () -> {
                sChecking = false;
                if (pending == null) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                    return;
                }
                sPending = pending;
                show(activity);
            });
        });
    }

    /** The launcher screen is going away: close its dialog without counting it as answered. */
    public static void onLauncherDestroyed(Activity activity) {
        if (sDialogOwner != activity) return;
        if (sDialog != null) {
            try {
                sDialog.dismiss();
            } catch (Exception ignored) {}
        }
        sDialog = null;
        sDialogOwner = null;
    }

    /** What to tell the player about the last game, or null when there is nothing to say. */
    private static Pending decide(Context app, long sessionStart, String exitInfo, boolean hidden) {
        if (exitInfo != null) {
            return new Pending(true, "O jogo fechou com um erro (" + exitInfo + ")", sessionStart);
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.app.ApplicationExitInfo info = StarsGameExit.find(app, sessionStart);
            if (info != null) {
                String android = StarsGameExit.describe(info) + (hidden ? ", game in the background" : ", game on screen");
                switch (StarsGameExit.kind(info, !hidden)) {
                    case CRASH:
                        return new Pending(true, "O jogo fechou com um erro (Android: " + android + ")", sessionStart);
                    case CLOSED:
                        return new Pending(false, "O Android fechou o jogo (" + android + ")", sessionStart);
                    case NONE:
                        Log.i(TAG, "Game closed by the player or in the background: " + android);
                        return null;
                    case UNKNOWN:
                    default:
                        break;
                }
            }
        }
        String ending = endingFromLog(sessionStart);
        // Closed while the player was in another app or the recent apps: not worth a dialog.
        if (ending == null || (hidden && ending.equals("closed"))) return null;
        return ending.equals("crash")
                ? new Pending(true, "O jogo fechou com um erro", sessionStart)
                : new Pending(false, "O jogo foi fechado sem o jogador sair (provavelmente o Android, por falta de memória)", sessionStart);
    }

    private static void show(Activity activity) {
        Pending p = sPending;
        if (p == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (sDialog != null && sDialogOwner == activity && sDialog.isShowing()) return;
        sDialogOwner = activity;
        sDialog = new AlertDialog.Builder(activity)
                .setTitle(p.crashed ? R.string.stars_crash_title : R.string.stars_closed_title)
                .setMessage(p.crashed ? R.string.stars_crash_msg : R.string.stars_closed_msg)
                .setPositiveButton(R.string.stars_report_send, (d, w) -> {
                    answered(activity);
                    send(activity, p.reason, p.sessionStart);
                })
                .setNegativeButton(R.string.stars_report_close, (d, w) -> answered(activity))
                .setOnCancelListener(d -> answered(activity))
                .show();
    }

    private static void answered(Context context) {
        sPending = null;
        sDialog = null;
        sDialogOwner = null;
        //noinspection ResultOfMethodCallIgnored
        new File(context.getFilesDir(), SESSION).delete();
    }

    /** Ferramentas > Enviar relatório. */
    public static void askReport(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_report_title)
                .setMessage(R.string.stars_report_msg)
                .setPositiveButton(R.string.stars_report_send,
                        (d, w) -> send(activity, "Enviado pelo jogador (Ferramentas)", 0))
                .setNegativeButton(R.string.stars_memory_cancel, null)
                .show();
    }

    /** "crash" if the game log has a crash, null if the player quit, "closed" if it just stopped. */
    private static String endingFromLog(long start) {
        File log = new File(Tools.DIR_GAME_HOME, "instances/StarsPixelmon/logs/latest.log");
        if (!log.isFile() || log.lastModified() < start) {
            // The game never got far enough to write its log: look at the launcher's log.
            String launcherLog = StarsReport.read(new File(Tools.DIR_GAME_HOME, "latestlog.txt"));
            return launcherLog.contains("Game crashed!") ? "crash" : "closed";
        }
        String text = StarsReport.read(log);
        String tail = text.substring(Math.max(0, text.length() - 20_000));
        if (tail.contains("Game crashed!") || tail.contains("Preparing crash report")) return "crash";
        if (tail.contains("]: Stopping!")) return null;
        return "closed";
    }

    private static boolean gameRunning(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> processes = am == null ? null : am.getRunningAppProcesses();
        if (processes == null) return false;
        String game = context.getPackageName() + ":game";
        for (ActivityManager.RunningAppProcessInfo p : processes) {
            if (game.equals(p.processName)) return true;
        }
        return false;
    }

    // --- Sending ---

    private static void send(Activity activity, String reason, long sessionStart) {
        AlertDialog waiting = new AlertDialog.Builder(activity)
                .setMessage(R.string.stars_report_sending)
                .setCancelable(false)
                .show();
        Context app = activity.getApplicationContext();
        StarsConfig.EXECUTOR.execute(() -> {
            String url = null;
            try {
                url = upload(app, StarsReport.build(app, reason, sessionStart));
            } catch (Exception e) {
                Log.w(TAG, "Could not send the report", e);
            }
            String link = url;
            onUi(activity, () -> {
                if (activity.isFinishing()) return;
                waiting.dismiss();
                if (link == null) {
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.stars_report_error_title)
                            .setMessage(R.string.stars_report_error_msg)
                            .setPositiveButton(R.string.stars_report_retry, (d, w) -> send(activity, reason, sessionStart))
                            .setNegativeButton(R.string.stars_report_close, null)
                            .show();
                } else {
                    showLink(activity, link);
                }
            });
        });
    }

    private static void showLink(Activity activity, String link) {
        ClipboardManager clip = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clip != null) clip.setPrimaryClip(ClipData.newPlainText("Stars", link));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_report_done_title)
                .setMessage(activity.getString(R.string.stars_report_done_msg, link))
                .setPositiveButton(R.string.stars_report_share, (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, link);
                    try {
                        activity.startActivity(Intent.createChooser(send, null));
                    } catch (Exception ignored) {}
                })
                .setNegativeButton(R.string.stars_report_ok, null)
                .show();
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) {
            message.setTextIsSelectable(true);
            Linkify.addLinks(message, Linkify.WEB_URLS);
        }
    }

    /** Sends the report to mclo.gs (gzip JSON) and returns the link. */
    private static String upload(Context context, StarsReport report) throws Exception {
        JSONObject body = new JSONObject();
        body.put("content", report.text);
        body.put("source", SOURCE);
        JSONArray metadata = new JSONArray();
        for (StarsReport.Info i : report.summary) {
            metadata.put(new JSONObject().put("key", i.key).put("label", i.label)
                    .put("value", i.value).put("visible", true));
        }
        body.put("metadata", metadata);

        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(gz)) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        HttpURLConnection c = (HttpURLConnection) new URL(UPLOAD_URL).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Content-Encoding", "gzip");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "StarsLauncher-Android");
        c.setFixedLengthStreamingMode(gz.size());
        try (OutputStream out = c.getOutputStream()) {
            gz.writeTo(out);
        }
        int status = c.getResponseCode();
        String response;
        try (InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream()) {
            response = in == null ? "" : readAll(in);
        } finally {
            c.disconnect();
        }
        JSONObject json = new JSONObject(response);
        if (!json.optBoolean("success")) throw new IOException("mclo.gs " + status + ": " + json.optString("error"));
        return json.getString("url");
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) buf.write(b, 0, n);
        return buf.toString(StandardCharsets.UTF_8.name());
    }

    private static void onUi(Activity activity, Runnable r) {
        new Handler(Looper.getMainLooper()).post(r);
    }
}
