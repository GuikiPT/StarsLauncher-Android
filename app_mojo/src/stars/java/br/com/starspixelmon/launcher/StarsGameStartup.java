package br.com.starspixelmon.launcher;

import br.com.starspixelmon.launcher.report.StarsCrash;
import br.com.starspixelmon.launcher.game.StarsGameLoading;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

/**
 * Runs when the game's own process (":game", where Mojo runs Minecraft) starts. StarsStartup
 * only runs in the launcher's process. Gives the game's waiting screen the Stars look.
 */
public class StarsGameStartup extends ContentProvider {
    @Override
    public boolean onCreate() {
        if (getContext() != null) {
            ((android.app.Application) getContext().getApplicationContext())
                    .registerActivityLifecycleCallbacks(new StarsGameLoading());
            // A game is starting: lets the launcher notice later if it ended badly (StarsCrash).
            StarsCrash.onGameProcessStarted(getContext());
        }
        return true;
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
