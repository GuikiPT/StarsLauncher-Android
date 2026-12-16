package br.com.starspixelmon.launcher.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The site's launcher.yml (background, music, social links, news), the same file the desktop
 * launcher reads. The last copy is kept so the screen is filled right away, even offline.
 * It is checked again when the launcher opens and every 3 minutes while it is open.
 */
public final class StarsConfig {
    public static final String SITE_URL = "https://launcher.starspixelmon.com.br/";
    public static final String SERVER_HOST = "jogar.starspixelmon.com.br";
    public static final int SERVER_PORT = 25565;
    private static final String TAG = "StarsConfig";
    private static final long REFRESH_MS = 3 * 60 * 1000;

    public static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Listener {
        void onStarsConfig(Data data);
    }

    public static final class News {
        public final String title, message, link;
        public News(String title, String message, String link) {
            this.title = title;
            this.message = message;
            this.link = link;
        }
    }

    public static final class Data {
        public String videoUrl, imageUrl;
        public final List<String> musicUrls = new ArrayList<>();
        /** site, discord, youtube, instagram, tiktok, privacy: only the ones with a link. */
        public final Map<String, String> links = new LinkedHashMap<>();
        public final List<News> news = new ArrayList<>();
    }

    private static StarsConfig sInstance;

    private final File mCacheFile;
    private final List<Listener> mListeners = new CopyOnWriteArrayList<>();
    private Data mData;
    private String mDataText;
    private boolean mStarted;
    private final Runnable mRefreshLoop = new Runnable() {
        @Override
        public void run() {
            refresh();
            MAIN.postDelayed(this, REFRESH_MS);
        }
    };

    public static synchronized StarsConfig get(Context context) {
        if (sInstance == null) sInstance = new StarsConfig(context.getApplicationContext());
        return sInstance;
    }

    private StarsConfig(Context context) {
        mCacheFile = new File(StarsFiles.dir(context), "launcher.yml");
        if (mCacheFile.isFile()) {
            try {
                String text = new String(Files.readAllBytes(mCacheFile.toPath()), StandardCharsets.UTF_8);
                mData = parse(text);
                mDataText = text;
            } catch (Exception e) {
                Log.w(TAG, "Saved launcher.yml is unreadable", e);
            }
        }
    }

    /** Adds the listener and calls it now if a config is already known. Main thread only. */
    public void addListener(Listener listener) {
        mListeners.add(listener);
        if (mData != null) listener.onStarsConfig(mData);
    }

    public void removeListener(Listener listener) {
        mListeners.remove(listener);
    }

    /** Called while the launcher is on screen: refreshes now and every 3 minutes. */
    public void setStarted(boolean started) {
        if (started == mStarted) return;
        mStarted = started;
        MAIN.removeCallbacks(mRefreshLoop);
        if (started) mRefreshLoop.run();
    }

    public void refresh() {
        EXECUTOR.execute(() -> {
            try {
                String text = StarsFiles.downloadText(SITE_URL + "launcher.yml");
                Data data = parse(text);
                MAIN.post(() -> {
                    if (text.equals(mDataText)) return;
                    mDataText = text;
                    mData = data;
                    for (Listener l : mListeners) l.onStarsConfig(data);
                });
                StarsFiles.writeText(mCacheFile, text);
            } catch (Exception e) {
                Log.w(TAG, "launcher.yml not loaded: " + e);
            }
        });
    }

    static String resolve(Object path) {
        if (!(path instanceof String)) return null;
        String p = ((String) path).trim();
        if (p.isEmpty()) return null;
        if (p.startsWith("https://") || p.startsWith("http://")) return p;
        while (p.startsWith("/")) p = p.substring(1);
        return SITE_URL + p;
    }

    @SuppressWarnings("unchecked")
    static Data parse(String text) {
        Object rootObject = new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
        Data data = new Data();
        if (!(rootObject instanceof Map)) return data;
        Map<String, Object> root = (Map<String, Object>) rootObject;

        Object fundo = root.get("fundo");
        if (fundo instanceof Map) {
            data.videoUrl = resolve(((Map<String, Object>) fundo).get("video"));
            data.imageUrl = resolve(((Map<String, Object>) fundo).get("imagem"));
        }

        Object music = root.get("musica");
        if (music instanceof List) {
            for (Object item : (List<Object>) music) {
                String url = resolve(item);
                if (url != null) data.musicUrls.add(url);
            }
        } else {
            String url = resolve(music);
            if (url != null) data.musicUrls.add(url);
        }

        Object links = root.get("links");
        if (links instanceof Map) {
            for (String name : new String[]{"site", "discord", "youtube", "instagram", "tiktok", "privacy"}) {
                String url = resolve(((Map<String, Object>) links).get(name));
                if (url != null) data.links.put(name, url);
            }
        }

        Object news = root.get("novidades");
        if (news instanceof List) {
            List<Object[]> weighted = new ArrayList<>();
            for (Object item : (List<Object>) news) {
                if (!(item instanceof Map)) continue;
                Map<String, Object> n = (Map<String, Object>) item;
                if (Boolean.FALSE.equals(n.get("ativo"))) continue;
                String title = n.get("titulo") == null ? "" : String.valueOf(n.get("titulo"));
                String message = n.get("mensagem") == null ? "" : String.valueOf(n.get("mensagem"));
                if (title.isEmpty() && message.isEmpty()) continue;
                double weight = n.get("peso") instanceof Number ? ((Number) n.get("peso")).doubleValue() : 0;
                weighted.add(new Object[]{weight, new News(title, message, resolve(n.get("link")))});
            }
            // Higher weight first; equal weights keep the file's order (the sort is stable).
            Collections.sort(weighted, (a, b) -> Double.compare((double) b[0], (double) a[0]));
            for (Object[] w : weighted) data.news.add((News) w[1]);
        }
        return data;
    }
}
