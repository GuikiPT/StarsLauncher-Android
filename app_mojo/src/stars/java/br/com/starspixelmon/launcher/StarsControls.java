package br.com.starspixelmon.launcher;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.instances.Instance;

/**
 * The Stars touch controls (assets/Stars.json): Pixelmon, battle and map buttons, one set while
 * playing and another while a menu (battle, map, inventory) is open.
 */
final class StarsControls {
    static final String FILE = "Stars.json";

    private StarsControls() {}

    /**
     * Copies the layout to Mojo's controls folder when it is missing or this launcher ships a
     * new one. A player's own edits to the file stay until the launcher brings a different layout.
     */
    static void install(Context context) throws IOException {
        byte[] layout;
        try (InputStream in = context.getAssets().open(FILE)) {
            layout = org.apache.commons.io.IOUtils.toByteArray(in);
        }
        File target = new File(Tools.CTRLMAP_PATH, FILE);
        File marker = new File(Tools.CTRLMAP_PATH, ".stars-controls");
        String hash = md5(layout);
        if (target.isFile() && marker.isFile() && hash.equals(read(marker))) return;
        org.apache.commons.io.FileUtils.writeByteArrayToFile(target, layout);
        StarsFiles.writeText(marker, hash);
    }

    /** Uses the Stars layout for the instance, unless the player picked another one. */
    static boolean select(Instance instance) {
        if (Tools.isValidString(instance.controlLayout)) return false;
        instance.controlLayout = FILE;
        return true;
    }

    private static String read(File f) throws IOException {
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
    }

    private static String md5(byte[] data) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("MD5").digest(data)) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
