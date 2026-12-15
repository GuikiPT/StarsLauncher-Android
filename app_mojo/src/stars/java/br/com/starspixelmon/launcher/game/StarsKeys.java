package br.com.starspixelmon.launcher.game;

import br.com.starspixelmon.launcher.core.StarsFiles;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minecraft key settings for phones (options.txt), so each Stars touch button does one thing.
 * Some mods share a key by default: the night vision toggle and Pixelmon's hover both use H,
 * and Pixelmon's next field move shares B with JourneyMap and JustZoom.
 *
 * Applied once per {@link #VERSION}, so a player's own changes made later in the game's
 * Controls screen stay.
 *
 * Also gives a new options.txt the "version" line the game writes itself. Without it Minecraft
 * takes the file for one from before 1.13 and converts the key settings as old number codes:
 * "key.keyboard.unknown" makes that throw, the whole file fails to load, and for that first run
 * the game ignores every touch on its menus (keys still work). From the second run on the
 * game's own file has the line, which is why only the first start after installing broke.
 */
public final class StarsKeys {
    /** Bump when {@link #KEYS} changes. */
    private static final int VERSION = 1;
    /** Minecraft 1.21.1's data version. Any modern one skips the pre-1.13 conversions. */
    private static final String GAME_DATA_VERSION = "3955";
    private static final Map<String, String> KEYS = new LinkedHashMap<>();
    static {
        // Night vision gets its own key (the MAIS button sends F7).
        KEYS.put("key_resource_gamma_util.key.toggle", "key.keyboard.f7");
        // Off B, which is Pixelmon's next field move.
        KEYS.put("key_key.journeymap.create_waypoint", "key.keyboard.unknown");
        KEYS.put("key_justzoom.keybinds.keybind.open_options", "key.keyboard.unknown");
        // Off G, which is Pixelmon's field move (HABIL.).
        KEYS.put("key_key.journeymap.toggle_entity_names", "key.keyboard.unknown");
    }

    private StarsKeys() {}

    public static void apply(File gameDir) throws IOException {
        File marker = new File(gameDir, ".stars/phone-keys");
        String version = Integer.toString(VERSION);
        boolean keysDone = marker.isFile() && version.equals(read(marker));

        File options = new File(gameDir, "options.txt");
        StringBuilder out = new StringBuilder();
        Map<String, String> left = new LinkedHashMap<>(keysDone ? new LinkedHashMap<String, String>() : KEYS);
        boolean hasVersion = false;
        boolean hasOnboarding = false;
        boolean changed = !keysDone;
        if (options.isFile()) {
            for (String line : read(options).split("\n", -1)) {
                int colon = line.indexOf(':');
                String name = colon > 0 ? line.substring(0, colon) : null;
                if ("version".equals(name)) hasVersion = true;
                if ("onboardAccessibility".equals(name)) hasOnboarding = true;
                if (name != null && left.containsKey(name)) {
                    out.append(name).append(':').append(left.remove(name)).append('\n');
                } else if (!line.isEmpty()) {
                    out.append(line).append('\n');
                }
            }
        }
        for (Map.Entry<String, String> e : left.entrySet()) {
            out.append(e.getKey()).append(':').append(e.getValue()).append('\n');
        }
        if (!hasVersion) {
            out.insert(0, "version:" + GAME_DATA_VERSION + "\n");
            // A new install: skip Minecraft's narrator welcome screen, the narrator never works on Android.
            if (!hasOnboarding) out.append("onboardAccessibility:false\n");
            changed = true;
        }
        if (changed) StarsFiles.writeText(options, out.toString());
        if (keysDone) return;
        File dir = marker.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdirs " + dir);
        StarsFiles.writeText(marker, version);
    }

    private static String read(File f) throws IOException {
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
    }
}
