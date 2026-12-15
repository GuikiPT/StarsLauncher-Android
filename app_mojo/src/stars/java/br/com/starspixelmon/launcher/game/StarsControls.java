package br.com.starspixelmon.launcher.game;

import br.com.starspixelmon.launcher.core.StarsFiles;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import androidx.core.content.ContextCompat;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.prefs.LauncherPreferences;

/**
 * The Stars touch controls (assets/Stars.json): Pixelmon, battle and map buttons, one set while
 * playing and another while a menu (battle, map, inventory) is open.
 *
 * Buttons with a "starsIcon" show a Material icon instead of their name. The images are drawn
 * here, at this phone's density, and saved with the layout as a Mojo layout zip (layout.json plus
 * one picture per button look).
 */
public final class StarsControls {
    static final String FILE = "Stars.json";
    /** Bump when the drawing below changes, so installed layouts are redrawn. */
    private static final int DRAW_VERSION = 1;

    private static final Map<String, Integer> ICONS = new HashMap<>();
    static {
        ICONS.put("autorenew", R.drawable.stars_ic_autorenew);
        ICONS.put("auto_awesome", R.drawable.stars_ic_auto_awesome);
        ICONS.put("backpack", R.drawable.stars_ic_backpack);
        ICONS.put("badge", R.drawable.stars_ic_badge);
        ICONS.put("catching_pokemon", R.drawable.stars_ic_catching_pokemon);
        ICONS.put("chat", R.drawable.stars_ic_chat);
        ICONS.put("check", R.drawable.stars_ic_check);
        ICONS.put("chevron_left", R.drawable.stars_ic_chevron_left);
        ICONS.put("chevron_right", R.drawable.stars_ic_chevron_right);
        ICONS.put("directions_run", R.drawable.stars_ic_directions_run);
        ICONS.put("groups", R.drawable.stars_ic_groups);
        ICONS.put("keyboard", R.drawable.stars_ic_keyboard);
        ICONS.put("keyboard_double_arrow_down", R.drawable.stars_ic_keyboard_double_arrow_down);
        ICONS.put("keyboard_double_arrow_up", R.drawable.stars_ic_keyboard_double_arrow_up);
        ICONS.put("left_click", R.drawable.stars_ic_left_click);
        ICONS.put("map", R.drawable.stars_ic_map);
        ICONS.put("menu", R.drawable.stars_ic_menu);
        ICONS.put("settings", R.drawable.stars_ic_settings);
        ICONS.put("more_horiz", R.drawable.stars_ic_more_horiz);
        ICONS.put("mouse", R.drawable.stars_ic_mouse);
        ICONS.put("nightlight", R.drawable.stars_ic_nightlight);
        ICONS.put("pan_tool", R.drawable.stars_ic_pan_tool);
        ICONS.put("right_click", R.drawable.stars_ic_right_click);
        ICONS.put("swords", R.drawable.stars_ic_swords);
        ICONS.put("undo", R.drawable.stars_ic_undo);
        ICONS.put("visibility_off", R.drawable.stars_ic_visibility_off);
        ICONS.put("zoom_in", R.drawable.stars_ic_zoom_in);
    }

    /** Set once Stars made its layout the default, so a later pick by the player stays. */
    private static final String DEFAULT_SET = "starsDefaultCtrlSet";

    private StarsControls() {}

    /**
     * Writes the layout to Mojo's controls folder when it is missing or this launcher ships a
     * new one, and makes it Mojo's default layout unless the player picked their own.
     *
     * The layout is Mojo's default, not pinned to the instance: an instance's layout wins over
     * the default, so a pinned one hid every layout a player edited, imported or picked as default
     * in the controls editor (which opens the default). A player's edits to Stars.json itself
     * also stay: a new Stars layout only replaces the file if it is still the one written here.
     */
    public static synchronized void install(Context context) throws IOException, JSONException {
        byte[] asset;
        try (InputStream in = context.getAssets().open(FILE)) {
            asset = org.apache.commons.io.IOUtils.toByteArray(in);
        }
        float density = context.getResources().getDisplayMetrics().density;
        File target = new File(Tools.CTRLMAP_PATH, FILE);
        File marker = new File(Tools.CTRLMAP_PATH, ".stars-controls");
        String stamp = md5(asset) + " " + density + " " + DRAW_VERSION;
        String[] last = marker.isFile() ? read(marker).split(" ") : new String[0];
        boolean edited = target.isFile() && last.length >= 4
                && !last[3].equals(md5(org.apache.commons.io.FileUtils.readFileToByteArray(target)));
        boolean current = target.isFile() && last.length >= 3
                && stamp.equals(last[0] + " " + last[1] + " " + last[2]);
        if (edited || current) {
            // Markers from older versions lack the file's md5: add it, the file is still ours.
            if (current && last.length == 3) {
                StarsFiles.writeText(marker, stamp + " " + md5(org.apache.commons.io.FileUtils.readFileToByteArray(target)));
            }
            makeDefault(context, target);
            return;
        }

        JSONObject layout = new JSONObject(new String(asset, StandardCharsets.UTF_8));
        Map<String, Bitmap> pictures = new LinkedHashMap<>();
        JSONArray buttons = layout.optJSONArray("mControlDataList");
        if (buttons != null) for (int i = 0; i < buttons.length(); i++) {
            addIcon(context, buttons.getJSONObject(i), density, pictures);
        }
        JSONArray drawers = layout.optJSONArray("mDrawerDataList");
        if (drawers != null) for (int i = 0; i < drawers.length(); i++) {
            JSONObject drawer = drawers.getJSONObject(i);
            addIcon(context, drawer.getJSONObject("properties"), density, pictures);
            JSONArray subs = drawer.optJSONArray("buttonProperties");
            if (subs != null) for (int j = 0; j < subs.length(); j++) {
                addIcon(context, subs.getJSONObject(j), density, pictures);
            }
        }

        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("mkdirs " + parent);
        File tmp = new File(Tools.CTRLMAP_PATH, FILE + ".tmp");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(tmp))) {
            zip.putNextEntry(new ZipEntry("layout.json"));
            zip.write(layout.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Map.Entry<String, Bitmap> e : pictures.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                e.getValue().compress(Bitmap.CompressFormat.PNG, 100, png);
                zip.write(png.toByteArray());
                zip.closeEntry();
                e.getValue().recycle();
            }
        }
        if (!tmp.renameTo(target)) throw new IOException("rename " + tmp);
        StarsFiles.writeText(marker, stamp + " " + md5(org.apache.commons.io.FileUtils.readFileToByteArray(target)));
        makeDefault(context, target);
    }

    private static boolean sInstalled;

    /**
     * install(), once per app start, when the launcher opens: so the Stars layout is already the
     * default if the player opens the controls editor before pressing JOGAR (which installs again).
     */
    public static void installOnce(Context context) {
        if (sInstalled || Tools.CTRLMAP_PATH == null) return;
        sInstalled = true;
        try {
            install(context);
        } catch (IOException | JSONException | RuntimeException e) {
            android.util.Log.w("StarsControls", "install failed", e);
        }
    }

    /**
     * Makes the Stars layout Mojo's default, once: only if the player has none of their own yet
     * (no default, or Mojo's default.json as Mojo ships it). A default.json the player edited is
     * theirs: older Stars versions pinned Stars.json to the instance while the editor edited
     * default.json, so those edits never showed in the game; now they do. Whatever the player
     * picks later in the editor stays, Mojo's default.json included.
     */
    private static void makeDefault(Context context, File layout) {
        android.content.SharedPreferences prefs = LauncherPreferences.DEFAULT_PREF != null
                ? LauncherPreferences.DEFAULT_PREF
                : androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.getBoolean(DEFAULT_SET, false)) return;
        android.content.SharedPreferences.Editor edit = prefs.edit().putBoolean(DEFAULT_SET, true);
        String current = prefs.getString("defaultCtrl", null);
        if (current == null || (current.equals(Tools.CTRLDEF_FILE) && isStockDefault(context))) {
            edit.putString("defaultCtrl", layout.getAbsolutePath());
            LauncherPreferences.PREF_DEFAULTCTRL_PATH = layout.getAbsolutePath();
        }
        edit.apply();
    }

    /** True if Mojo's default.json is missing or still the one Mojo ships (assets/default.json). */
    private static boolean isStockDefault(Context context) {
        File file = new File(Tools.CTRLDEF_FILE);
        if (!file.isFile()) return true;
        try (InputStream in = context.getAssets().open("default.json")) {
            return java.util.Arrays.equals(org.apache.commons.io.IOUtils.toByteArray(in), org.apache.commons.io.FileUtils.readFileToByteArray(file));
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Undoes the instance pin older Stars versions set, so the default layout (Stars, or the
     * player's pick) is the one the game loads.
     */
    public static boolean unpin(Instance instance) {
        if (!FILE.equals(instance.controlLayout)) return false;
        instance.controlLayout = null;
        return true;
    }

    /** Gives a button with a "starsIcon" its picture: the icon only, no name on top. */
    private static void addIcon(Context context, JSONObject button, float density, Map<String, Bitmap> pictures)
            throws JSONException {
        String icon = button.optString("starsIcon", "");
        Integer res = ICONS.get(icon);
        if (res == null) return;
        float w = (float) button.getDouble("width"), h = (float) button.getDouble("height");
        float radius = (float) button.optDouble("cornerRadius", 0);
        int bg = button.optInt("bgColor", 0x4D000000), stroke = button.optInt("strokeColor", 0xFFFFFFFF);
        float strokeWidth = (float) button.optDouble("strokeWidth", 0);
        String tag = icon + "_" + Math.round(w) + "x" + Math.round(h) + "_" + Math.round(radius)
                + "_" + Integer.toHexString(bg) + "_" + Integer.toHexString(stroke) + "_" + strokeWidth;
        button.put("bitmapTag", tag);
        button.put("name", "");
        if (pictures.containsKey(tag)) return;

        int pw = Math.max(1, Math.round(w * density)), ph = Math.max(1, Math.round(h * density));
        Bitmap bitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float sw = strokeWidth * density;
        RectF rect = new RectF(sw / 2, sw / 2, pw - sw / 2, ph - sw / 2);
        float r = Math.min(pw, ph) / 2f * (radius / 100f);
        paint.setColor(bg);
        canvas.drawRoundRect(rect, r, r, paint);
        if (sw > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(sw);
            paint.setColor(stroke);
            canvas.drawRoundRect(rect, r, r, paint);
        }
        Drawable d = ContextCompat.getDrawable(context, res);
        if (d != null) {
            int size = Math.round(Math.min(pw, ph) * 0.6f);
            int left = (pw - size) / 2, top = (ph - size) / 2;
            d.setBounds(left, top, left + size, top + size);
            d.draw(canvas);
        }
        pictures.put(tag, bitmap);
    }

    private static String read(File f) throws IOException {
        return new String(org.apache.commons.io.FileUtils.readFileToByteArray(f), StandardCharsets.UTF_8).trim();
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
