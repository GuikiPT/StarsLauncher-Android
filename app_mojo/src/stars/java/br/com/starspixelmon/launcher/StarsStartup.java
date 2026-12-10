package br.com.starspixelmon.launcher;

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
 * Also gives every screen the Stars dialog style.
 */
public class StarsStartup extends ContentProvider {
    @Override
    public boolean onCreate() {
        if (getContext() != null) {
            ((android.app.Application) getContext().getApplicationContext())
                    .registerActivityLifecycleCallbacks(new DialogStyle());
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
        @Override public void onActivityStarted(android.app.Activity activity) {}
        @Override public void onActivityResumed(android.app.Activity activity) {}
        @Override public void onActivityPaused(android.app.Activity activity) {}
        @Override public void onActivityStopped(android.app.Activity activity) {}
        @Override public void onActivitySaveInstanceState(android.app.Activity activity, android.os.Bundle state) {}
        @Override public void onActivityDestroyed(android.app.Activity activity) {}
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
