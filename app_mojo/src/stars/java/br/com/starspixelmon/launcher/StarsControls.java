package br.com.starspixelmon.launcher;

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

/**
 * The Stars touch controls (assets/Stars.json): Pixelmon, battle and map buttons, one set while
 * playing and another while a menu (battle, map, inventory) is open.
 *
 * Buttons with a "starsIcon" show a Material icon instead of their name. The images are drawn
 * here, at this phone's density, and saved with the layout as a Mojo layout zip (layout.json plus
 * one picture per button look).
 */
final class StarsControls {
    static final String FILE = "Stars.json";
    /** Bump when the drawing below changes, so installed layouts are redrawn. */
    private static final int DRAW_VERSION = 1;

    private static final Map<String, Integer> ICONS = new HashMap<>();
    static {
        ICONS.put("add_location", R.drawable.stars_ic_add_location);
        ICONS.put("arrow_back", R.drawable.stars_ic_arrow_back);
        ICONS.put("auto_awesome", R.drawable.stars_ic_auto_awesome);
        ICONS.put("backpack", R.drawable.stars_ic_backpack);
        ICONS.put("badge", R.drawable.stars_ic_badge);
        ICONS.put("bolt", R.drawable.stars_ic_bolt);
        ICONS.put("catching_pokemon", R.drawable.stars_ic_catching_pokemon);
        ICONS.put("chat", R.drawable.stars_ic_chat);
        ICONS.put("check", R.drawable.stars_ic_check);
        ICONS.put("chevron_left", R.drawable.stars_ic_chevron_left);
        ICONS.put("chevron_right", R.drawable.stars_ic_chevron_right);
        ICONS.put("directions_run", R.drawable.stars_ic_directions_run);
        ICONS.put("groups", R.drawable.stars_ic_groups);
        ICONS.put("help", R.drawable.stars_ic_help);
        ICONS.put("info", R.drawable.stars_ic_info);
        ICONS.put("keyboard", R.drawable.stars_ic_keyboard);
        ICONS.put("keyboard_double_arrow_down", R.drawable.stars_ic_keyboard_double_arrow_down);
        ICONS.put("keyboard_double_arrow_up", R.drawable.stars_ic_keyboard_double_arrow_up);
        ICONS.put("left_click", R.drawable.stars_ic_left_click);
        ICONS.put("map", R.drawable.stars_ic_map);
        ICONS.put("menu", R.drawable.stars_ic_menu);
        ICONS.put("menu_book", R.drawable.stars_ic_menu_book);
        ICONS.put("more_horiz", R.drawable.stars_ic_more_horiz);
        ICONS.put("mouse", R.drawable.stars_ic_mouse);
        ICONS.put("pan_tool", R.drawable.stars_ic_pan_tool);
        ICONS.put("right_click", R.drawable.stars_ic_right_click);
        ICONS.put("swords", R.drawable.stars_ic_swords);
        ICONS.put("visibility_off", R.drawable.stars_ic_visibility_off);
        ICONS.put("zoom_in", R.drawable.stars_ic_zoom_in);
    }

    private StarsControls() {}

    /**
     * Writes the layout to Mojo's controls folder when it is missing or this launcher ships a
     * new one. A player's own edits to the file stay until the launcher brings a different layout.
     */
    static void install(Context context) throws IOException, JSONException {
        byte[] asset;
        try (InputStream in = context.getAssets().open(FILE)) {
            asset = org.apache.commons.io.IOUtils.toByteArray(in);
        }
        float density = context.getResources().getDisplayMetrics().density;
        File target = new File(Tools.CTRLMAP_PATH, FILE);
        File marker = new File(Tools.CTRLMAP_PATH, ".stars-controls");
        String stamp = md5(asset) + " " + density + " " + DRAW_VERSION;
        if (target.isFile() && marker.isFile() && stamp.equals(read(marker))) return;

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
        StarsFiles.writeText(marker, stamp);
    }

    /** Uses the Stars layout for the instance, unless the player picked another one. */
    static boolean select(Instance instance) {
        if (Tools.isValidString(instance.controlLayout)) return false;
        instance.controlLayout = FILE;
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
