package br.com.starspixelmon.launcher.play;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import br.com.starspixelmon.launcher.core.StarsFiles;
import git.artdeell.mojo.prefs.LauncherPreferences;

/**
 * The settings files of "Modo batata" (StarsLite): Pixelmon's graphics.yml, Minecraft's
 * options.txt and Mojo's resolution.
 *
 * The settings are two profiles kept in .stars/lite-profiles.json: switching saves the current
 * mode's values (including what the player changed in the game) and puts the other mode's back.
 * So the normal settings come back exactly as they were, and lite mode keeps its own changes
 * too. Nothing is reset while the mode stays the same, and updates (of the launcher or the pack)
 * don't touch these files.
 *
 * The lite settings are in groups ({@link #GROUPS}) the player can turn off (StarsLite.choose).
 * A group that is off keeps the normal values in lite mode; the lite profile keeps that group's
 * lite values for when it is turned on again.
 */
public final class StarsLiteSettings {
    private static final String TAG = "StarsLite";

    /** The groups, in the order the choices list shows them. "mods" has no settings here. */
    public static final String[] GROUPS = {"sprites", "animations", "effects", "battle",
            "distance", "graphics", "fps", "resolution", "mods"};

    /** Pixelmon's graphics.yml: the settings with the biggest cost. */
    static final Map<String, String> PIXELMON = new LinkedHashMap<>();
    /** Minecraft's options.txt: lighter video settings. */
    static final Map<String, String> MINECRAFT = new LinkedHashMap<>();
    /** Every lite setting as "part.key" (part: minecraft, pixelmon or mojo) and its lite value. */
    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();
    /** The group of each "part.key". */
    private static final Map<String, String> GROUP_OF = new LinkedHashMap<>();

    /** Mojo's "Resolution" setting, in percent of the screen: lower draws fewer pixels. */
    private static final String RESOLUTION = "resolutionRatio";
    private static final int LITE_RESOLUTION = 70;

    static {
        // Pokémon and Poké Balls as flat sprites instead of 3D models. Pixelmon still puts the
        // name at the 3D model's height, and very big Pokémon (Guzzlord) are drawn off to the side.
        pixelmon("sprites", "global-render-type", "sprite");
        pixelmon("sprites", "override-poke-balls3-d-in-hand-mode", "sprite");
        // Pokémon stand still instead of walking, flying and swaying.
        pixelmon("animations", "global-animation-toggle", "false");
        // Pixelmon's own note on emissive textures: "a significant performance penalty".
        pixelmon("effects", "emissive-textures", "false");
        pixelmon("effects", "stylised-lighting", "false");
        pixelmon("effects", "dropped-item-beams-enabled", "false");
        pixelmon("effects", "pokestop-effects", "NONE");
        // Tera dens: far fewer stars and dust in the beam (nested under tera-den-beam:).
        pixelmon("effects", "tera-den-beam.particles-per-burst", "8");
        pixelmon("effects", "tera-den-beam.rising-star-count", "200");
        pixelmon("effects", "tera-den-beam.base-star-count", "80");
        pixelmon("effects", "tera-den-beam.flash-star-count", "15");
        // Battle effects only for the players in the battle.
        pixelmon("battle", "only-show-attack-effects-to-battlers", "true");
        pixelmon("battle", "range-to-display-attack-animations", "16");
        // Pokémon are drawn up to 64 blocks away instead of 128.
        pixelmon("distance", "render-distance-weight", "1.0");

        minecraft("distance", "renderDistance", "4");
        minecraft("distance", "simulationDistance", "5");
        minecraft("distance", "entityDistanceScaling", "0.5");
        minecraft("graphics", "graphicsMode", "0");          // Fast
        minecraft("graphics", "particles", "2");             // Minimal
        minecraft("graphics", "entityShadows", "false");
        minecraft("graphics", "mipmapLevels", "0");
        minecraft("graphics", "biomeBlendRadius", "0");
        minecraft("graphics", "renderClouds", "\"false\"");
        minecraft("graphics", "ao", "false");                // no smooth lighting
        minecraft("graphics", "menuBackgroundBlurriness", "0");
        minecraft("fps", "maxFps", "30");                    // less heat, so the phone slows down less

        DEFAULTS.put("mojo." + RESOLUTION, String.valueOf(LITE_RESOLUTION));
        GROUP_OF.put("mojo." + RESOLUTION, "resolution");
    }

    private static void pixelmon(String group, String key, String value) {
        PIXELMON.put(key, value);
        DEFAULTS.put("pixelmon." + key, value);
        GROUP_OF.put("pixelmon." + key, group);
    }

    private static void minecraft(String group, String key, String value) {
        MINECRAFT.put(key, value);
        DEFAULTS.put("minecraft." + key, value);
        GROUP_OF.put("minecraft." + key, group);
    }

    private StarsLiteSettings() {}

    private static final String NORMAL = "normal", LITE = "lite";

    /**
     * Makes the settings files match the mode and the groups turned off. When the mode changed
     * since the last time, the current values are saved as the old mode's profile and the new
     * mode's are put in place. Runs with the game closed (JOGAR, the potato button, the choices).
     */
    static synchronized void apply(Context context, File gameDir, boolean lite, Set<String> off)
            throws IOException {
        File profilesFile = new File(gameDir, ".stars/lite-profiles.json");
        File options = new File(gameDir, "options.txt");
        File graphics = new File(gameDir, "config/pixelmon/graphics.yml");
        String want = lite ? LITE : NORMAL;
        try {
            JSONObject profiles = profilesFile.isFile()
                    ? new JSONObject(StarsFiles.readText(profilesFile)) : new JSONObject();
            String applied = profiles.optString("applied", NORMAL);
            if (applied.equals(want)) {
                if (want.equals(LITE)) {
                    // Still lite: groups turned on or off since, then lite defaults changed in
                    // this version.
                    boolean changed = syncGroups(context, profiles, off, options, graphics);
                    changed |= newDefaults(context, profiles, off, options, graphics);
                    if (changed) save(profilesFile, profiles);
                }
                return;
            }

            JSONObject now = readAll(options, graphics);
            if (applied.equals(LITE)) {
                // Leaving lite. The groups that were off hold the normal values: for them the
                // lite profile keeps the lite values it already has.
                JSONObject liteProfile = profile(profiles, LITE);
                Set<String> wasOff = appliedOff(profiles);
                for (String full : DEFAULTS.keySet()) {
                    if (!wasOff.contains(GROUP_OF.get(full))) put(liteProfile, full, get(now, full));
                }
                JSONObject normal = profiles.optJSONObject(NORMAL);
                if (normal != null) writeAll(context, options, graphics, normal);
                profiles.remove("liteOff");
            } else {
                // Leaving normal: save it, then put in the lite values of the groups that are on.
                profiles.put(NORMAL, now);
                JSONObject liteProfile = profiles.optJSONObject(LITE);
                JSONObject going = new JSONObject();
                for (String full : DEFAULTS.keySet()) {
                    if (off.contains(GROUP_OF.get(full))) continue; // keeps the normal value
                    Object saved = liteProfile == null ? null : get(liteProfile, full);
                    put(going, full, saved != null ? saved : liteValue(full));
                }
                writeAll(context, options, graphics, going);
                // Lite settings added or changed in a later version than the saved lite profile.
                newDefaults(context, profiles, off, options, graphics);
                profiles.put("liteOff", new JSONArray(sorted(off)));
            }
            profiles.put("applied", want);
            save(profilesFile, profiles);
            Log.i(TAG, "Settings switched from " + applied + " to " + want);
        } catch (JSONException e) {
            throw new IOException("Bad lite profiles", e);
        }
    }

    /**
     * Lite stays on, but groups were turned on or off: a group turned off gets the normal values
     * (its lite values are kept in the lite profile); a group turned on gets its lite values back
     * (or the defaults). Returns true when something changed.
     */
    private static boolean syncGroups(Context context, JSONObject profiles, Set<String> off,
                                      File options, File graphics) throws IOException, JSONException {
        Set<String> wasOff = appliedOff(profiles);
        if (wasOff.equals(off)) return false;
        JSONObject now = readAll(options, graphics);
        JSONObject liteProfile = profile(profiles, LITE);
        JSONObject normal = profiles.optJSONObject(NORMAL);
        JSONObject writes = new JSONObject();
        for (String full : DEFAULTS.keySet()) {
            String group = GROUP_OF.get(full);
            boolean isOff = off.contains(group), was = wasOff.contains(group);
            if (isOff && !was) {
                put(liteProfile, full, get(now, full));
                Object value = normal == null ? null : get(normal, full);
                // Not in the normal profile (it is older than this setting): the game's default.
                put(writes, full, value != null ? value : JSONObject.NULL);
            } else if (!isOff && was) {
                Object saved = get(liteProfile, full);
                put(writes, full, saved != null ? saved : liteValue(full));
            }
        }
        writeAll(context, options, graphics, writes);
        profiles.put("liteOff", new JSONArray(sorted(off)));
        Log.i(TAG, "Lite groups off: " + sorted(off));
        return true;
    }

    /**
     * Puts in the lite defaults that are new or changed since the lite settings were last put in
     * ("liteDefaults" keeps the values each key last got), leaving the player's other lite
     * changes alone. Groups that are off are skipped. Returns true when the profiles changed.
     */
    private static boolean newDefaults(Context context, JSONObject profiles, Set<String> off,
                                       File options, File graphics) throws IOException, JSONException {
        boolean first = !profiles.has("liteDefaults");
        JSONObject done = first ? legacyDefaults(profiles) : profiles.getJSONObject("liteDefaults");
        JSONObject now = new JSONObject(done.toString());
        JSONObject writes = new JSONObject();
        for (Map.Entry<String, String> e : DEFAULTS.entrySet()) {
            if (off.contains(GROUP_OF.get(e.getKey()))) continue;
            if (e.getValue().equals(done.optString(e.getKey(), null))) continue;
            put(writes, e.getKey(), liteValue(e.getKey()));
            now.put(e.getKey(), e.getValue());
        }
        if (writes.length() == 0 && !first) return false;
        writeAll(context, options, graphics, writes);
        profiles.put("liteDefaults", now);
        profiles.remove("liteKeys");
        if (writes.length() > 0) Log.i(TAG, "New lite defaults: " + writes);
        return true;
    }

    /**
     * Profiles from v1.0.3 and v1.0.4 list the keys put in ("liteKeys"), not their values: those
     * versions gave them today's values, except Pokémon drawn as sprites.
     */
    private static JSONObject legacyDefaults(JSONObject profiles) throws JSONException {
        JSONObject done = new JSONObject();
        JSONArray keys = profiles.optJSONArray("liteKeys");
        for (int i = 0; keys != null && i < keys.length(); i++) {
            String k = keys.getString(i);
            String value = DEFAULTS.get(k);
            if (k.equals("pixelmon.global-render-type")) value = "sprite";
            if (value != null) done.put(k, value);
        }
        return done;
    }

    /** The groups off in the files now (written when lite was put in or the groups changed). */
    private static Set<String> appliedOff(JSONObject profiles) throws JSONException {
        Set<String> out = new HashSet<>();
        JSONArray a = profiles.optJSONArray("liteOff");
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.getString(i));
        return out;
    }

    private static java.util.List<String> sorted(Set<String> set) {
        java.util.List<String> list = new java.util.ArrayList<>(set);
        Collections.sort(list);
        return list;
    }

    /** The lite value of a setting (the resolution never goes up). */
    private static Object liteValue(String full) {
        if (full.equals("mojo." + RESOLUTION)) return Math.min(LITE_RESOLUTION, resolution());
        return DEFAULTS.get(full);
    }

    // ---- Profiles: {"minecraft": {...}, "pixelmon": {...}, "mojo": {...}} --------------------

    private static JSONObject profile(JSONObject profiles, String name) throws JSONException {
        JSONObject p = profiles.optJSONObject(name);
        if (p == null) {
            p = new JSONObject();
            profiles.put(name, p);
        }
        return p;
    }

    /** A profile's value for "part.key": null when it has none, JSONObject.NULL for "no line". */
    private static Object get(JSONObject profile, String full) {
        int dot = full.indexOf('.');
        JSONObject part = profile.optJSONObject(full.substring(0, dot));
        String key = full.substring(dot + 1);
        return part == null || !part.has(key) ? null : part.opt(key);
    }

    private static void put(JSONObject profile, String full, Object value) throws JSONException {
        int dot = full.indexOf('.');
        String name = full.substring(0, dot);
        JSONObject part = profile.optJSONObject(name);
        if (part == null) {
            part = new JSONObject();
            profile.put(name, part);
        }
        part.put(full.substring(dot + 1), value);
    }

    private static JSONObject readAll(File options, File graphics) throws IOException, JSONException {
        return new JSONObject()
                .put("minecraft", read(options, MINECRAFT.keySet()))
                .put("pixelmon", read(graphics, PIXELMON.keySet()))
                .put("mojo", readMojo());
    }

    private static void writeAll(Context context, File options, File graphics, JSONObject profile)
            throws IOException {
        write(options, false, profile.optJSONObject("minecraft"));
        write(graphics, true, profile.optJSONObject("pixelmon"));
        JSONObject mojo = profile.optJSONObject("mojo");
        if (mojo != null && mojo.has(RESOLUTION)) {
            writeMojo(mojo);
            // Mojo keeps its settings in memory too (and picks one when none is set).
            LauncherPreferences.loadPreferences(context);
        }
    }

    private static void save(File profilesFile, JSONObject profiles) throws IOException {
        File dir = profilesFile.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdirs " + dir);
        StarsFiles.writeText(profilesFile, profiles.toString());
    }

    // ---- Mojo's resolution -------------------------------------------------------------------

    /** The resolution the game uses now, in percent. */
    private static int resolution() {
        return Math.round(LauncherPreferences.PREF_SCALE_FACTOR * 100);
    }

    /** The launcher's own setting (NULL when the player never set it: Mojo picks one). */
    private static JSONObject readMojo() throws JSONException {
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

    // ---- options.txt and graphics.yml --------------------------------------------------------

    /** The current values of keys (JSONObject.NULL when a key's line isn't there). */
    private static JSONObject read(File file, Set<String> keys) throws IOException, JSONException {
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
        if (values == null || values.length() == 0) return;
        Map<String, Object> left = new LinkedHashMap<>();
        for (Iterator<String> it = values.keys(); it.hasNext(); ) {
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
}
