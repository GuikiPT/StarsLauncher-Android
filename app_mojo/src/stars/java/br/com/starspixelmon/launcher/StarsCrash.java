package br.com.starspixelmon.launcher;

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
 * - the game log ends with "Stopping!": the player quit normally, nothing to show;
 * - otherwise the game was closed from outside, usually by Android to free memory.
 * Mojo's exit screen is replaced by this one, so the player sees a single Stars dialog.
 * A report can also be sent any time from Ferramentas.
 */
final class StarsCrash {
    private static final String TAG = "StarsCrash";
    private static final String SESSION = "stars-session.json";
    private static final String UPLOAD_URL = "https://api.mclo.gs/1/log";
    private static final String SOURCE = "Stars Launcher Android";

    private static boolean sShowing;

    private StarsCrash() {}

    /** In the game's process, when it starts: remember that a game is running. */
    static void onGameProcessStarted(Context context) {
        try {
            JSONObject s = new JSONObject();
            s.put("start", System.currentTimeMillis());
            StarsFiles.writeText(new File(context.getFilesDir(), SESSION), s.toString());
        } catch (Exception e) {
            Log.w(TAG, "Could not write the game session", e);
        }
    }

    /** Mojo's "game exited with code X" screen: keep the code, show the Stars dialog instead. */
    static void onExitScreen(Activity exit) {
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

    /** The launcher screen came to the front: if the last game ended badly, say so once. */
    static void onLauncherResumed(Activity activity) {
        if (sShowing) return;
        File file = new File(activity.getFilesDir(), SESSION);
        if (!file.isFile()) return;
        long start = 0;
        String exit = null;
        try {
            JSONObject s = new JSONObject(StarsReport.read(file));
            start = s.optLong("start");
            exit = s.optString("exit", null);
        } catch (Exception ignored) {}
        // After Mojo's exit screen the game's process is already on its way out.
        if (exit == null && gameRunning(activity)) return;
        sShowing = true;
        long sessionStart = start;
        String exitInfo = exit;
        StarsConfig.EXECUTOR.execute(() -> {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            String ending = exitInfo != null ? "crash" : endingFromLog(sessionStart);
            onUi(activity, () -> {
                sShowing = false;
                if (ending == null || activity.isFinishing()) return;
                boolean crashed = ending.equals("crash");
                String reason = crashed
                        ? "O jogo fechou com um erro" + (exitInfo != null ? " (" + exitInfo + ")" : "")
                        : "O jogo foi fechado sem o jogador sair (provavelmente o Android, por falta de memória)";
                sShowing = true;
                new AlertDialog.Builder(activity)
                        .setTitle(crashed ? R.string.stars_crash_title : R.string.stars_closed_title)
                        .setMessage(crashed ? R.string.stars_crash_msg : R.string.stars_closed_msg)
                        .setPositiveButton(R.string.stars_report_send, (d, w) -> send(activity, reason, sessionStart))
                        .setNegativeButton(R.string.stars_report_close, null)
                        .setOnDismissListener(d -> sShowing = false)
                        .show();
            });
        });
    }

    /** Ferramentas > Enviar relatório. */
    static void askReport(Activity activity) {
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
