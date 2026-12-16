package br.com.starspixelmon.launcher.play;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import br.com.starspixelmon.launcher.core.StarsConfig;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import com.kdt.mcgui.ProgressLayout;

/**
 * "Modo batata" (lite mode), for phones with little memory (about 4 GB), which Android often
 * closes at the end of the game's loading. Turned on and off with the potato button above
 * JOGAR (StarsLiteButton); the ⚙️ button next to it (StarsLiteGear, also a long press on the
 * switch or Ferramentas) chooses what it optimizes.
 * - The mods the server marks optional in distribution.json ("required": false) are left out,
 *   except the ones in {@link #KEEP} (Sodium makes the game faster). StarsModpack does it on JOGAR.
 * - Pixelmon's heaviest graphics are turned down (config/pixelmon/graphics.yml), Minecraft's
 *   video settings lowered (options.txt) and the resolution lowered: StarsLiteSettings.
 * Every optimization is in a group ({@link StarsLiteSettings#GROUPS}) the player can turn off,
 * for example to keep the Pokémon in 3D.
 */
public final class StarsLite {
    private static final String TAG = "StarsLite";
    private static final String PREFS = "stars";
    private static final String KEY_ON = "lite_mode";
    private static final String KEY_OFFERED = "lite_offered";
    /** The groups the player turned off (a string set). */
    private static final String KEY_OFF = "lite_off";
    /** Phones with less RAM than this are offered lite mode on their first JOGAR. */
    private static final long OFFER_BELOW_MB = 5 * 1024;

    /** Optional mods kept in lite mode (start of the module id). */
    private static final String[] KEEP = {"sodium:"};

    private StarsLite() {}

    public static boolean isOn(Context context) {
        return prefs(context).getBoolean(KEY_ON, false);
    }

    public static void set(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_ON, on).putBoolean(KEY_OFFERED, true).apply();
    }

    /** The optimization groups the player turned off (StarsLiteSettings.GROUPS). */
    public static Set<String> offGroups(Context context) {
        return new HashSet<>(prefs(context).getStringSet(KEY_OFF, Collections.<String>emptySet()));
    }

    /** Whether StarsModpack leaves this module out. */
    static boolean skips(Context context, JSONObject module) {
        JSONObject required = module.optJSONObject("required");
        if (required == null || required.optBoolean("value", true) || !isOn(context)) return false;
        if (offGroups(context).contains("mods")) return false;
        String id = module.optString("id", "");
        for (String keep : KEEP) if (id.startsWith(keep)) return false;
        return true;
    }

    private static final String KEY_EXPLAINED = "lite_explained";
    private static final String PROGRESS = "stars_lite_switch";
    private static boolean sSwitching;

    /** The potato button: switches the mode (the first time, after explaining it). */
    public static void toggle(Activity activity, Runnable done) {
        if (!canChange(activity)) return;
        boolean on = !isOn(activity);
        if (on && !prefs(activity).getBoolean(KEY_EXPLAINED, false)) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.stars_lite_title)
                    .setMessage(R.string.stars_lite_msg_off)
                    .setPositiveButton(R.string.stars_lite_turn_on, (d, w) -> switchTo(activity, true, done))
                    .setNegativeButton(R.string.stars_memory_cancel, null)
                    .show();
            return;
        }
        switchTo(activity, on, done);
    }

    /**
     * Saves the choice and swaps the settings files right away. JOGAR and the potato button
     * are locked meanwhile (the bar at the bottom shows it, and JOGAR waits for it).
     */
    private static void switchTo(Activity activity, boolean on, Runnable done) {
        set(activity, on);
        prefs(activity).edit().putBoolean(KEY_EXPLAINED, true).apply();
        applyNow(activity, on ? R.string.stars_lite_on_toast : R.string.stars_lite_off_toast, done);
    }

    /** Puts the settings files in line with the choices now, with JOGAR and the button locked. */
    private static void applyNow(Activity activity, int toast, Runnable done) {
        sSwitching = true;
        lock(activity, true);
        br.com.starspixelmon.launcher.ui.StarsProgressLayout.start(PROGRESS, 0, activity.getString(R.string.stars_lite_switching));
        Context app = activity.getApplicationContext();
        File gameDir = new File(Tools.DIR_GAME_HOME, "instances/StarsPixelmon");
        StarsConfig.EXECUTOR.execute(() -> {
            try {
                apply(app, gameDir);
            } catch (Exception e) {
                Log.w(TAG, "Could not switch the settings", e);
            }
            StarsConfig.MAIN.post(() -> {
                ProgressLayout.clearProgress(PROGRESS);
                sSwitching = false;
                lock(activity, false);
                Toast.makeText(app, toast, Toast.LENGTH_LONG).show();
                if (done != null) done.run();
            });
        });
    }

    /** Whether the settings files can be changed now (no download, game closed); says why not. */
    private static boolean canChange(Activity activity) {
        if (sSwitching) return false;
        if (git.artdeell.mojo.progresskeeper.ProgressKeeper.hasOngoingTasks()) {
            Toast.makeText(activity, R.string.stars_wait_download, Toast.LENGTH_SHORT).show();
            return false;
        }
        if (gameRunning(activity)) {
            Toast.makeText(activity, R.string.stars_lite_game_open, Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    /**
     * The ⚙️ button next to the potato switch (or a long press on it, or Ferramentas): which
     * optimizations Modo batata uses.
     * With it on, the settings change right away; with it off, the choice waits for it.
     */
    public static void choose(Activity activity) {
        String[] groups = StarsLiteSettings.GROUPS;
        Set<String> off = offGroups(activity);
        CharSequence[] labels = new CharSequence[groups.length];
        boolean[] checked = new boolean[groups.length];
        for (int i = 0; i < groups.length; i++) {
            labels[i] = activity.getString(GROUP_LABELS[i]);
            checked[i] = !off.contains(groups[i]);
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_lite_choose_title)
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(R.string.stars_lite_choose_save, (d, w) -> {
                    Set<String> newOff = new HashSet<>();
                    for (int i = 0; i < groups.length; i++) if (!checked[i]) newOff.add(groups[i]);
                    if (newOff.equals(off)) return;
                    boolean on = isOn(activity);
                    if (on && !canChange(activity)) return;
                    prefs(activity).edit().putStringSet(KEY_OFF, newOff).apply();
                    boolean modsChanged = newOff.contains("mods") != off.contains("mods");
                    if (on) {
                        applyNow(activity, modsChanged ? R.string.stars_lite_choose_saved_mods
                                : R.string.stars_lite_choose_saved, null);
                    } else {
                        Toast.makeText(activity, R.string.stars_lite_choose_saved_off, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.stars_memory_cancel, null)
                .show();
    }

    /** The choices list's labels, in StarsLiteSettings.GROUPS order. */
    private static final int[] GROUP_LABELS = {R.string.stars_lite_group_sprites,
            R.string.stars_lite_group_animations, R.string.stars_lite_group_effects,
            R.string.stars_lite_group_battle, R.string.stars_lite_group_distance,
            R.string.stars_lite_group_graphics, R.string.stars_lite_group_fps,
            R.string.stars_lite_group_resolution, R.string.stars_lite_group_mods};

    public static boolean isSwitching() {
        return sSwitching;
    }

    private static void lock(Activity activity, boolean locked) {
        for (int id : new int[]{R.id.play_button, R.id.stars_lite_button, R.id.stars_lite_gear}) {
            android.view.View v = activity.findViewById(id);
            if (v == null) continue;
            v.setEnabled(!locked);
            v.animate().alpha(locked ? 0.5f : 1f).setDuration(150).start();
        }
    }

    private static boolean gameRunning(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        java.util.List<ActivityManager.RunningAppProcessInfo> processes = am == null ? null : am.getRunningAppProcesses();
        if (processes == null) return false;
        String game = context.getPackageName() + ":game";
        for (ActivityManager.RunningAppProcessInfo p : processes) {
            if (game.equals(p.processName)) return true;
        }
        return false;
    }

    /**
     * On JOGAR, once: a phone with little memory is offered lite mode before its first game.
     * Then (or right away) runs next.
     */
    static void offerOnce(Activity activity, Runnable next) {
        SharedPreferences prefs = prefs(activity);
        ActivityManager am = activity.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(info);
        if (prefs.getBoolean(KEY_OFFERED, false) || am == null || info.totalMem / 1048576L >= OFFER_BELOW_MB) {
            next.run();
            return;
        }
        prefs.edit().putBoolean(KEY_OFFERED, true).apply();
        new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_lite_title)
                .setMessage(R.string.stars_lite_offer)
                .setPositiveButton(R.string.stars_lite_turn_on, (d, w) -> {
                    // The settings are swapped by StarsModpack, right after, on this JOGAR.
                    set(activity, true);
                    prefs(activity).edit().putBoolean(KEY_EXPLAINED, true).apply();
                    next.run();
                })
                .setNegativeButton(R.string.stars_lite_not_now, (d, w) -> next.run())
                .setCancelable(false)
                .show();
    }

    private static final String KEY_LOW_MEMORY_SEEN = "low_memory_seen";

    /**
     * On JOGAR, after Android closed the last game for lack of memory (it can't be stopped from
     * doing that, only made less likely): says so and, with potato mode off, offers to turn it
     * on. Each such close is mentioned once. Android 11+ (older ones don't say why a game ended).
     */
    public static void offerAfterLowMemory(Activity activity, Runnable next) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) {
            next.run();
            return;
        }
        SharedPreferences prefs = prefs(activity);
        android.app.ApplicationExitInfo exit = br.com.starspixelmon.launcher.report.StarsGameExit
                .find(activity, prefs.getLong(KEY_LOW_MEMORY_SEEN, 0) + 1);
        if (exit == null || exit.getReason() != android.app.ApplicationExitInfo.REASON_LOW_MEMORY) {
            next.run();
            return;
        }
        prefs.edit().putLong(KEY_LOW_MEMORY_SEEN, exit.getTimestamp()).apply();
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.stars_lowmem_title)
                .setCancelable(false);
        if (isOn(activity)) {
            dialog.setMessage(R.string.stars_lowmem_msg_on)
                    .setPositiveButton(R.string.stars_memory_play, (d, w) -> next.run())
                    .setNegativeButton(R.string.stars_memory_cancel, null);
        } else {
            dialog.setMessage(R.string.stars_lowmem_msg_off)
                    .setPositiveButton(R.string.stars_lite_turn_on, (d, w) -> {
                        // The settings are swapped by StarsModpack, right after, on this JOGAR.
                        set(activity, true);
                        prefs.edit().putBoolean(KEY_EXPLAINED, true).apply();
                        next.run();
                    })
                    .setNegativeButton(R.string.stars_lowmem_play_as_is, (d, w) -> next.run());
        }
        dialog.show();
    }

    /** Makes the settings files match the mode and the groups turned off (StarsLiteSettings). */
    static void apply(Context context, File gameDir) throws IOException {
        StarsLiteSettings.apply(context, gameDir, isOn(context), offGroups(context));
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
