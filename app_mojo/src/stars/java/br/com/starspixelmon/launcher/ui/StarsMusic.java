package br.com.starspixelmon.launcher.ui;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Background music from launcher.yml ("musica", tried in order), saved on the phone after the
 * first download. Plays only while the launcher is on screen, so it stops when the game starts;
 * the mute button's choice is remembered.
 */
public final class StarsMusic implements StarsConfig.Listener {
    private static final String TAG = "StarsMusic";
    private static final float VOLUME = 0.3f; // The desktop launcher's default volume.
    private static StarsMusic sInstance;

    private final Context mContext;
    private final SharedPreferences mPrefs;
    private final List<Runnable> mMuteListeners = new ArrayList<>();
    private List<String> mUrls = new ArrayList<>();
    private File mFile;
    private MediaPlayer mPlayer;
    private boolean mStarted;
    private int mLoadId;

    public static synchronized StarsMusic get(Context context) {
        if (sInstance == null) sInstance = new StarsMusic(context.getApplicationContext());
        return sInstance;
    }

    private StarsMusic(Context context) {
        mContext = context;
        mPrefs = context.getSharedPreferences("stars", Context.MODE_PRIVATE);
        StarsConfig.get(context).addListener(this);
    }

    public boolean isMuted() {
        return mPrefs.getBoolean("music_muted", false);
    }

    public void setMuted(boolean muted) {
        mPrefs.edit().putBoolean("music_muted", muted).apply();
        update();
        for (Runnable r : mMuteListeners) r.run();
    }

    public void addMuteListener(Runnable r) {
        mMuteListeners.add(r);
    }

    public void removeMuteListener(Runnable r) {
        mMuteListeners.remove(r);
    }

    /** True while the launcher is on screen. */
    public void setStarted(boolean started) {
        mStarted = started;
        update();
    }

    @Override
    public void onStarsConfig(StarsConfig.Data data) {
        if (data.musicUrls.equals(mUrls)) return;
        mUrls = new ArrayList<>(data.musicUrls);
        mFile = null;
        releasePlayer();
        load();
    }

    /** Finds the first music in the list that is saved or can be downloaded. */
    private void load() {
        final List<String> urls = mUrls;
        final int id = ++mLoadId;
        final File dir = StarsFiles.dir(mContext);
        StarsConfig.EXECUTOR.execute(() -> {
            File found = null;
            for (String url : urls) {
                File file = new File(dir, StarsFiles.nameFor("music", url));
                if (StarsFiles.download(mContext, url, file, false)) {
                    found = file;
                    break;
                }
            }
            final File result = found;
            StarsConfig.MAIN.post(() -> {
                if (id != mLoadId) return;
                StarsFiles.deleteOthers(dir, "music", result == null ? "" : result.getName());
                mFile = result;
                update();
            });
        });
    }

    private void update() {
        boolean shouldPlay = mStarted && !isMuted() && mFile != null;
        if (!shouldPlay) {
            // Released, not paused: the game needs the memory more than a paused player.
            releasePlayer();
            return;
        }
        if (mPlayer != null) return;
        try {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(mFile.getPath());
            player.setLooping(true);
            player.setVolume(VOLUME, VOLUME);
            player.setOnPreparedListener(mp -> {
                if (mp == mPlayer) mp.start();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                Log.w(TAG, "Music error " + what + "/" + extra);
                releasePlayer();
                return true;
            });
            mPlayer = player;
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "Music not played", e);
            releasePlayer();
        }
    }

    private void releasePlayer() {
        if (mPlayer == null) return;
        try {
            mPlayer.release();
        } catch (Exception ignored) {}
        mPlayer = null;
    }
}
