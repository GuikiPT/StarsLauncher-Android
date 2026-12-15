package br.com.starspixelmon.launcher.core;

import android.content.Context;
import android.net.ConnectivityManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Downloads and the folder that keeps the Stars screen files (launcher.yml, music, video). */
public final class StarsFiles {
    private static final Set<String> sRunning = Collections.synchronizedSet(new HashSet<>());

    private StarsFiles() {}

    public static File dir(Context context) {
        File dir = new File(context.getFilesDir(), "stars");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    /** A file name for a URL, keeping its extension: the same URL always gives the same file. */
    public static String nameFor(String prefix, String url) {
        String ext = "";
        int dot = url.lastIndexOf('.');
        if (dot > url.lastIndexOf('/')) ext = url.substring(dot).replaceAll("[^.A-Za-z0-9]", "");
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(prefix).append('-');
            for (int i = 0; i < 8; i++) hex.append(String.format("%02x", hash[i]));
            return hex.append(ext).toString();
        } catch (Exception e) {
            return prefix + "-" + Integer.toHexString(url.hashCode()) + ext;
        }
    }

    /** Deletes the files starting with prefix + "-", except keep. */
    public static void deleteOthers(File dir, String prefix, String keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (name.startsWith(prefix + "-") && !name.equals(keep) && !name.equals(keep + ".part")) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    public static boolean isUnmetered(Context context) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        return cm != null && cm.getActiveNetwork() != null && !cm.isActiveNetworkMetered();
    }

    public static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "StarsLauncher-Android");
        return c;
    }

    public static String downloadText(String url) throws IOException {
        return downloadText(url, 0);
    }

    /** Like downloadText(url), giving up after timeoutMs to connect and to read (0: the usual). */
    public static String downloadText(String url, int timeoutMs) throws IOException {
        HttpURLConnection c = open(url);
        if (timeoutMs > 0) {
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
        }
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    public static String readText(File file) throws IOException {
        return new String(org.apache.commons.io.FileUtils.readFileToByteArray(file), StandardCharsets.UTF_8);
    }

    public static void writeText(File file, String text) throws IOException {
        File tmp = new File(file.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(file)) throw new IOException("rename failed");
    }

    /**
     * Downloads url into dest (through dest.part, resumed when possible).
     * With unmeteredOnly it stops as soon as the phone leaves Wi-Fi; the next call resumes.
     * Returns true when dest is complete. Runs on the calling thread; one download per file.
     */
    public static boolean download(Context context, String url, File dest, boolean unmeteredOnly) {
        if (dest.isFile()) return true;
        if (unmeteredOnly && !isUnmetered(context)) return false;
        if (!sRunning.add(dest.getPath())) return false;
        File part = new File(dest.getPath() + ".part");
        HttpURLConnection c = null;
        try {
            long have = part.isFile() ? part.length() : 0;
            c = open(url);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            if (code == 416) {
                // The saved part doesn't fit the file on the server any more: start over next time.
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                return false;
            }
            boolean append = code == 206;
            if (code != 200 && code != 206) return false;
            try (InputStream in = c.getInputStream();
                 OutputStream out = new FileOutputStream(part, append)) {
                byte[] buf = new byte[64 * 1024];
                long sinceCheck = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    sinceCheck += n;
                    if (unmeteredOnly && sinceCheck > 8 * 1024 * 1024) {
                        sinceCheck = 0;
                        if (!isUnmetered(context)) return false;
                    }
                }
            }
            return part.renameTo(dest);
        } catch (IOException e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
            sRunning.remove(dest.getPath());
        }
    }
}
