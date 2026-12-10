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
 */
public class StarsStartup extends ContentProvider {
    @Override
    public boolean onCreate() {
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
