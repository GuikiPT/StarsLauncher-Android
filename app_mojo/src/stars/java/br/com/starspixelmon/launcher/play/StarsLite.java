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
import java.util.LinkedHashMap;
import java.util.Map;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.prefs.LauncherPreferences;
import com.kdt.mcgui.ProgressLayout;

/**
 * "Modo batata" (lite mode), for phones with little memory (about 4 GB), which Android often
 * closes at the end of the game's loading. Turned on and off with the potato button above
 * JOGAR (StarsLiteButton).
 * - The mods the server marks optional in distribution.json ("required": false) are left out,
 *   except the ones in {@link #KEEP} (Sodium makes the game faster). StarsModpack does it on JOGAR.
 * - Pixelmon's heaviest graphics are turned down (config/pixelmon/graphics.yml) and
 *   Minecraft's video settings lowered (options.txt).
 * The settings are two profiles kept in .stars/lite-profiles.json: switching saves the
 * current mode's values (including what the player changed in the game) and puts the other
 * mode's back. So the normal settings come back exactly as they were, and lite mode keeps its
 * own changes too. Nothing is reset while the mode stays the same, and updates (of the
 * launcher or the pack) don't touch these files.
 */
public final class StarsLite {
    private static final String TAG = "StarsLite";
    private static final String PREFS = "stars";
    private static final String KEY_ON = "lite_mode";
    private static final String KEY_OFFERED = "lite_offered";
    /** Phones with less RAM than this are offered lite mode on their first JOGAR. */
    private static final long OFFER_BELOW_MB = 5 * 1024;

    /** Optional mods kept in lite mode (start of the module id). */
    private static final String[] KEEP = {"sodium:"};

    /** Pixelmon's graphics.yml: the settings with the biggest cost. */
    private static final Map<String, String> PIXELMON = new LinkedHashMap<>();
    /** Minecraft's options.txt: lighter video settings. */
    private static final Map<String, String> MINECRAFT = new LinkedHashMap<>();
    static {
        // Pokémon are drawn up to 64 blocks away instead of 128.
        PIXELMON.put("render-distance-weight", "1.0");
        // Pixelmon's own note: "a significant performance penalty".
        PIXELMON.put("emissive-textures", "false");
        PIXELMON.put("stylised-lighting", "false");
        // Pokémon stand still instead of walking, flying and swaying.
        PIXELMON.put("global-animation-toggle", "false");
        // Pokémon and Poké Balls as flat sprites instead of 3D models. Pixelmon still puts the
        // name at the 3D model's height, and very big Pokémon (Guzzlord) are drawn off to the side.
        PIXELMON.put("global-render-type", "sprite");
        PIXELMON.put("override-poke-balls3-d-in-hand-mode", "sprite");
        // Battle effects only for the players in the battle.
        PIXELMON.put("only-show-attack-effects-to-battlers", "true");
        PIXELMON.put("range-to-display-attack-animations", "16");
        PIXELMON.put("dropped-item-beams-enabled", "false");
        PIXELMON.put("pokestop-effects", "NONE");
        // Tera dens: far fewer stars and dust in the beam (nested under tera-den-beam:).
        PIXELMON.put("tera-den-beam.particles-per-burst", "8");
        PIXELMON.put("tera-den-beam.rising-star-count", "200");
        PIXELMON.put("tera-den-beam.base-star-count", "80");
        PIXELMON.put("tera-den-beam.flash-star-count", "15");

        MINECRAFT.put("renderDistance", "4");
        MINECRAFT.put("simulationDistance", "5");
        MINECRAFT.put("graphicsMode", "0");          // Fast
        MINECRAFT.put("particles", "2");             // Minimal
        MINECRAFT.put("entityShadows", "false");
        MINECRAFT.put("mipmapLevels", "0");
        MINECRAFT.put("biomeBlendRadius", "0");
        MINECRAFT.put("renderClouds", "\"false\"");
        MINECRAFT.put("entityDistanceScaling", "0.5");
        MINECRAFT.put("maxFps", "30");               // less heat, so the phone slows down less
        MINECRAFT.put("ao", "false");                // no smooth lighting
        MINECRAFT.put("menuBackgroundBlurriness", "0");
    }

    private StarsLite() {}

    public static boolean isOn(Context context) {
        return prefs(context).getBoolean(KEY_ON, false);
    }

    public static void set(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_ON, on).putBoolean(KEY_OFFERED, true).apply();
    }

    /** Whether StarsModpack leaves this module out. */
    static boolean skips(Context context, JSONObject module) {
        JSONObject required = module.optJSONObject("required");
        if (required == null || required.optBoolean("value", true) || !isOn(context)) return false;
        String id = module.optString("id", "");
        for (String keep : KEEP) if (id.startsWith(keep)) return false;
        return true;
    }

    private static final String KEY_EXPLAINED = "lite_explained";
    private static final String PROGRESS = "stars_lite_switch";
    private static boolean sSwitching;

    /** The potato button: switches the mode (the first time, after explaining it). */
    public static void toggle(Activity activity, Runnable done) {
        if (sSwitching) return;
        if (git.artdeell.mojo.progresskeeper.ProgressKeeper.hasOngoingTasks()) {
            Toast.makeText(activity, R.string.stars_wait_download, Toast.LENGTH_SHORT).show();
            return;
        }
        if (gameRunning(activity)) {
            Toast.makeText(activity, R.string.stars_lite_game_open, Toast.LENGTH_LONG).show();
            return;
        }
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
        sSwitching = true;
        set(activity, on);
        prefs(activity).edit().putBoolean(KEY_EXPLAINED, true).apply();
        lock(activity, true);
        ProgressLayout.setProgress(PROGRESS, 0, activity.getString(R.string.stars_lite_switching));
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
                Toast.makeText(app, on ? R.string.stars_lite_on_toast : R.string.stars_lite_off_toast,
                        Toast.LENGTH_LONG).show();
                if (done != null) done.run();
            });
        });
    }

    public static boolean isSwitching() {
        return sSwitching;
    }

    private static void lock(Activity activity, boolean locked) {
        for (int id : new int[]{R.id.play_button, R.id.stars_lite_button}) {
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

    // ---- Settings files ----------------------------------------------------------------------

    private static final String NORMAL = "normal", LITE = "lite";

    /**
     * Makes the settings files match the chosen mode. When the mode changed since the last
     * time, the current values are saved as the old mode's profile and the new mode's are put
     * in place. Runs with the game closed (JOGAR, or the potato button).
     */
    static synchronized void apply(Context context, File gameDir) throws IOException {
        File profilesFile = new File(gameDir, ".stars/lite-profiles.json");
        File options = new File(gameDir, "options.txt");
        File graphics = new File(gameDir, "config/pixelmon/graphics.yml");
        String want = isOn(context) ? LITE : NORMAL;
        try {
            JSONObject profiles = profilesFile.isFile()
                    ? new JSONObject(StarsFiles.readText(profilesFile)) : new JSONObject();
            String applied = profiles.optString("applied", NORMAL);
            if (applied.equals(want)) {
                // Still lite: only lite defaults changed in this version are put in.
                if (want.equals(LITE) && newDefaults(context, profiles, options, graphics)) save(profilesFile, profiles);
                return;
            }

            // Save what is there now as the mode we are leaving.
            JSONObject leaving = new JSONObject()
                    .put("minecraft", read(options, MINECRAFT.keySet()))
                    .put("pixelmon", read(graphics, PIXELMON.keySet()))
                    .put("mojo", readMojo());
            profiles.put(applied, leaving);

            // Put in the mode we are going to: its saved profile, or the lite defaults.
            JSONObject going = profiles.optJSONObject(want);
            if (going == null && want.equals(LITE)) {
                going = new JSONObject().put("minecraft", new JSONObject(MINECRAFT)).put("pixelmon", new JSONObject(PIXELMON))
                        .put("mojo", new JSONObject().put(RESOLUTION, Math.min(LITE_RESOLUTION, resolution())));
            }
            if (going != null) {
                write(options, false, going.optJSONObject("minecraft"));
                write(graphics, true, going.optJSONObject("pixelmon"));
                writeMojo(going.optJSONObject("mojo"));
                // Mojo keeps its settings in memory too (and picks one when none is set).
                LauncherPreferences.loadPreferences(context);
            }
            // Lite settings added or changed in a later version than the saved lite profile.
            if (want.equals(LITE)) newDefaults(context, profiles, options, graphics);
            profiles.put("applied", want);
            save(profilesFile, profiles);
            Log.i(TAG, "Settings switched from " + applied + " to " + want);
        } catch (org.json.JSONException e) {
            throw new IOException("Bad lite profiles", e);
        }
    }

    private static void save(File profilesFile, JSONObject profiles) throws IOException {
        File dir = profilesFile.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdirs " + dir);
        StarsFiles.writeText(profilesFile, profiles.toString());
    }

    /**
     * Puts in the lite defaults that are new or changed since the lite settings were last put in
     * ("liteDefaults" keeps the values each key last got), leaving the player's other lite
     * changes alone. Returns true when the profiles changed.
     */
    private static boolean newDefaults(Context context, JSONObject profiles, File options, File graphics)
            throws IOException, org.json.JSONException {
        JSONObject done = profiles.optJSONObject("liteDefaults");
        if (done == null) done = legacyDefaults(profiles);
        JSONObject mc = changed(done, "minecraft", MINECRAFT), px = changed(done, "pixelmon", PIXELMON);
        boolean resolution = !done.has("mojo." + RESOLUTION);
        if (mc.length() == 0 && px.length() == 0 && !resolution && profiles.has("liteDefaults")) return false;
        write(options, false, mc);
        write(graphics, true, px);
        if (resolution) {
            writeMojo(new JSONObject().put(RESOLUTION, Math.min(LITE_RESOLUTION, resolution())));
            LauncherPreferences.loadPreferences(context);
        }
        JSONObject now = new JSONObject();
        for (Map.Entry<String, String> e : MINECRAFT.entrySet()) now.put("minecraft." + e.getKey(), e.getValue());
        for (Map.Entry<String, String> e : PIXELMON.entrySet()) now.put("pixelmon." + e.getKey(), e.getValue());
        now.put("mojo." + RESOLUTION, LITE_RESOLUTION);
        profiles.put("liteDefaults", now);
        profiles.remove("liteKeys");
        if (mc.length() + px.length() > 0) Log.i(TAG, "New lite defaults: " + mc + " " + px);
        return true;
    }

    private static JSONObject changed(JSONObject done, String part, Map<String, String> defaults)
            throws org.json.JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, String> e : defaults.entrySet()) {
            if (!e.getValue().equals(done.optString(part + "." + e.getKey(), null))) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    /**
     * Profiles from v1.0.3 and v1.0.4 list the keys put in ("liteKeys"), not their values: those
     * versions gave them today's values, except Pokémon drawn as sprites.
     */
    private static JSONObject legacyDefaults(JSONObject profiles) throws org.json.JSONException {
        JSONObject done = new JSONObject();
        org.json.JSONArray keys = profiles.optJSONArray("liteKeys");
        for (int i = 0; keys != null && i < keys.length(); i++) {
            String k = keys.getString(i);
            String value = k.startsWith("minecraft.") ? MINECRAFT.get(k.substring(10))
                    : k.startsWith("pixelmon.") ? PIXELMON.get(k.substring(9)) : String.valueOf(LITE_RESOLUTION);
            if (k.equals("pixelmon.global-render-type")) value = "sprite";
            if (value != null) done.put(k, value);
        }
        return done;
    }

    /** Mojo's "Resolution" setting, in percent of the screen: lower draws fewer pixels. */
    private static final String RESOLUTION = "resolutionRatio";
    private static final int LITE_RESOLUTION = 70;

    /** The resolution the game uses now, in percent. */
    private static int resolution() {
        return Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100);
    }

    /** The launcher's own settings (NULL when the player never set it: Mojo picks one). */
    private static JSONObject readMojo() throws org.json.JSONException {
        SharedPreferences p = LauncherPreferences.DEFAULT_PREF;
        return new JSONObject().put(RESOLUTION, p != null && p.contains(RESOLUTION) ? p.getInt(RESOLUTION, 100) : JSONObject.NULL);
    }

    private static void writeMojo(JSONObject values) {
        SharedPreferences p = LauncherPreferences.DEFAULT_PREF;
        if (values == null || p == null || !values.has(RESOLUTION)) return;
        Object v = values.opt(RESOLUTION);
        SharedPreferences.Editor e = p.edit();
        if (v instanceof Number) e.putInt(RESOLUTION, ((Number) v).intValue());
        else e.remove(RESOLUTION);
        e.commit(); // on disk before the game's process starts and reads it
    }

    /** The current values of keys (JSONObject.NULL when a key's line isn't there). */
    private static JSONObject read(File file, java.util.Set<String> keys) throws IOException, org.json.JSONException {
        JSONObject values = new JSONObject();
        for (String k : keys) values.put(k, JSONObject.NULL);
        if (!file.isFile()) return values;
        String[] section = {null};
        for (String line : StarsFiles.readText(file).split("\n", -1)) {
            String key = key(line, section);
            if (key != null && keys.contains(key)) values.put(key, value(line));
        }
        return values;
    }

    /**
     * Sets top-level "key:value" (options.txt) or "key: value" (graphics.yml, yaml) lines,
     * adding missing ones and removing those whose value is JSONObject.NULL. A file left with
     * nothing is deleted, so the game makes a fresh one.
     */
    private static void write(File file, boolean yaml, JSONObject values) throws IOException {
        if (values == null) return;
        Map<String, Object> left = new LinkedHashMap<>();
        for (java.util.Iterator<String> it = values.keys(); it.hasNext(); ) {
            String k = it.next();
            left.put(k, values.opt(k));
        }
        String sep = yaml ? ": " : ":";
        StringBuilder out = new StringBuilder();
        if (file.isFile()) {
            String[] section = {null};
            for (String line : StarsFiles.readText(file).split("\n", -1)) {
                String key = key(line, section);
                if (key != null && left.containsKey(key)) {
                    Object v = left.remove(key);
                    // Keeps the indent and the name as written (nested keys are "section.name").
                    if (v != JSONObject.NULL) out.append(line, 0, line.indexOf(':')).append(sep).append(v).append('\n');
                } else {
                    out.append(line).append('\n');
                }
            }
            if (out.length() > 0) out.setLength(out.length() - 1);
        }
        for (Map.Entry<String, Object> e : left.entrySet()) {
            // Missing nested keys are left alone: the game writes its section itself.
            if (e.getValue() == JSONObject.NULL || e.getKey().contains(".")) continue;
            if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            out.append(e.getKey()).append(sep).append(e.getValue()).append('\n');
        }
        if (out.toString().trim().isEmpty()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            return;
        }
        File dir = file.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdirs " + dir);
        StarsFiles.writeText(file, out.toString());
    }

    /**
     * The key of a line: "name" at the top level, "section.name" one level into a section
     * (graphics.yml's tera-den-beam:), or null (comments, blank and deeper lines).
     * section carries the current top-level section from line to line.
     */
    private static String key(String line, String[] section) {
        String t = line.trim();
        if (t.isEmpty() || t.startsWith("#")) return null;
        int i = line.indexOf(':');
        if (i <= 0) return null;
        String name = line.substring(0, i).trim();
        if (!Character.isWhitespace(line.charAt(0))) {
            section[0] = value(line).isEmpty() ? name : null;
            return name;
        }
        int indent = line.length() - line.replaceFirst("^\\s+", "").length();
        return section[0] != null && indent == 4 ? section[0] + "." + name : null;
    }

    private static String value(String line) {
        return line.substring(line.indexOf(':') + 1).trim();
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
