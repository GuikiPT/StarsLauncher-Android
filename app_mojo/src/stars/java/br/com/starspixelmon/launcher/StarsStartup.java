package br.com.starspixelmon.launcher;

import br.com.starspixelmon.launcher.game.StarsControls;
import br.com.starspixelmon.launcher.report.StarsCrash;
import br.com.starspixelmon.launcher.play.StarsMemory;
import br.com.starspixelmon.launcher.update.StarsUpdater;

import android.app.LocaleManager;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.LocaleList;

/**
 * Runs when the app process starts (a provider starts before any screen).
 * Sets the app language to Brazilian Portuguese the first time, using Android's per-app
 * language (Android 13+), so it can still be changed in the phone's settings for this app.
 * Also gives every screen the Stars dialog style, sets the game's default RAM (2 GB), and checks
 * for launcher updates when the launcher screen opens (StarsUpdater), offers a crash report
 * when the last game ended badly (StarsCrash), and installs the Stars controls (StarsControls).
 */
public class StarsStartup extends ContentProvider {
    @Override
    public boolean onCreate() {
        if (getContext() != null) {
            ((android.app.Application) getContext().getApplicationContext())
                    .registerActivityLifecycleCallbacks(new DialogStyle());
            setDefaultRam(getContext());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && getContext() != null) {
            android.content.SharedPreferences prefs =
                    getContext().getSharedPreferences("stars", android.content.Context.MODE_PRIVATE);
            LocaleManager locales = getContext().getSystemService(LocaleManager.class);
            if (locales != null && !prefs.getBoolean("language_set", false)) {
                if (locales.getApplicationLocales().isEmpty()) {
                    locales.setApplicationLocales(LocaleList.forLanguageTags("pt-BR"));
                }
                prefs.edit().putBoolean("language_set", true).apply();
            }
        }
        return true;
    }

    /**
     * The game gets 2 GB by default on every phone (the minimum Stars needs; it can use more while
     * playing). A player can still change it in settings. Mojo's low-memory warning is replaced
     * by Stars' own, clearer one on JOGAR (StarsPlayButton).
     */
    private static void setDefaultRam(android.content.Context context) {
        android.content.SharedPreferences prefs =
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        android.content.SharedPreferences.Editor edit = prefs.edit();
        if (!prefs.contains("allocation")) edit.putInt("allocation", StarsMemory.MIN_MB);
        if (!prefs.contains("showMemoryWarning")) edit.putBoolean("showMemoryWarning", false);
        edit.apply();
    }

    /** Adds the Stars dialog style to each screen's theme as it is created. */
    private static final class DialogStyle implements android.app.Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityPreCreated(android.app.Activity activity, android.os.Bundle state) {
            activity.getTheme().applyStyle(git.artdeell.mojo.R.style.Stars_DialogOverlay, true);
        }
        @Override
        public void onActivityCreated(android.app.Activity activity, android.os.Bundle state) {
            // Android 9 and older have no onActivityPreCreated.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) onActivityPreCreated(activity, state);
        }
        @Override
        public void onActivityPostCreated(android.app.Activity activity, android.os.Bundle state) {
            // Mojo's "game exited with code X" screen is replaced by the Stars crash dialog.
            if (activity instanceof git.artdeell.mojo.ExitActivity) StarsCrash.onExitScreen(activity);
        }
        @Override public void onActivityStarted(android.app.Activity activity) {}
        @Override
        public void onActivityResumed(android.app.Activity activity) {
            // Android 9 and older have no onActivityPostCreated.
            if (activity instanceof git.artdeell.mojo.ExitActivity && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                StarsCrash.onExitScreen(activity);
            }
            if (activity instanceof git.artdeell.mojo.LauncherActivity) {
                // The Stars controls, as the default layout, before the player can open the
                // controls editor (StarsControls).
                StarsControls.installOnce(activity);
                // Offer a report if the last game crashed or was closed (StarsCrash).
                StarsCrash.onLauncherResumed(activity);
                // Launcher updates from GitHub Releases (release builds only).
                StarsUpdater.onLauncherResumed(activity);
            }
        }
        @Override public void onActivityPaused(android.app.Activity activity) {}
        @Override public void onActivityStopped(android.app.Activity activity) {}
        @Override public void onActivitySaveInstanceState(android.app.Activity activity, android.os.Bundle state) {}
        @Override
        public void onActivityDestroyed(android.app.Activity activity) {
            if (activity instanceof git.artdeell.mojo.LauncherActivity) {
                StarsCrash.onLauncherDestroyed(activity);
                StarsUpdater.onLauncherDestroyed(activity);
            }
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
