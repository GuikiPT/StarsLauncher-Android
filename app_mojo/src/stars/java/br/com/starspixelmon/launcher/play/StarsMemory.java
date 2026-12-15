package br.com.starspixelmon.launcher.play;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.ContextWrapper;

import java.io.IOException;
import java.util.Locale;

import git.artdeell.mojo.R;
import git.artdeell.mojo.authenticator.accounts.Accounts;
import git.artdeell.mojo.prefs.LauncherPreferences;

/**
 * Stars' low-memory check on JOGAR. Mojo has one too, but it shows bare MB numbers; this one
 * uses GB and explains, for kids, what free memory is and why the game may not run, so it is
 * clear the problem is the phone and not the server.
 */
public final class StarsMemory {
    /** The least RAM Stars gives the game (and its default). The game can use more while playing. */
    public static final int MIN_MB = 2048;

    private StarsMemory() {}

    /**
     * When the phone has less free memory than the game needs, shows why and returns true;
     * "Jogar mesmo assim" then runs play. Otherwise returns false and does nothing.
     */
    static boolean warnIfLow(Context context, Runnable play) {
        // Without an account JOGAR opens the login screen: no game yet, nothing to warn about.
        if (!hasAccount()) return false;
        Activity activity = findActivity(context);
        if (activity == null) return false;
        ActivityManager am = context.getSystemService(ActivityManager.class);
        if (am == null) return false;
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        long freeMb = info.availMem / 1048576L;
        int needMb = Math.max(MIN_MB, LauncherPreferences.PREF_RAM_ALLOCATION);
        if (freeMb >= needMb) return false;

        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.stars_memory_title)
                .setMessage(activity.getString(R.string.stars_memory_msg, gb(needMb), gb(freeMb)))
                .setPositiveButton(R.string.stars_memory_play, (d, w) -> play.run())
                .setNegativeButton(R.string.stars_memory_cancel, null)
                .show();
        // "Jogar mesmo assim" unlocks after a few seconds, so the warning gets read first.
        countDown(dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE),
                activity.getString(R.string.stars_memory_play), WAIT_SECONDS);
        return true;
    }

    /**
     * Phones that only run 32-bit apps can't give the game the 2 GB Stars needs (the Java VM
     * stops with "Could not reserve enough space"). Says so and returns true; nothing to play.
     */
    static boolean blockIfUnsupported(Context context) {
        if (android.os.Build.SUPPORTED_64_BIT_ABIS.length > 0 || !hasAccount()) return false;
        Activity activity = findActivity(context);
        if (activity == null) return false;
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.stars_32bit_title)
                .setMessage(R.string.stars_32bit_msg)
                .setPositiveButton(R.string.stars_report_ok, null)
                .show();
        return true;
    }

    /**
     * The game never starts with less than {@link #MIN_MB} (it runs out of memory while loading),
     * so a lower setting is raised back to it before playing.
     */
    static void fixAllocation(Context context) {
        if (LauncherPreferences.PREF_RAM_ALLOCATION >= MIN_MB) return;
        android.util.Log.i("StarsMemory", "RAM for the game raised from "
                + LauncherPreferences.PREF_RAM_ALLOCATION + " to " + MIN_MB + " MB");
        LauncherPreferences.PREF_RAM_ALLOCATION = MIN_MB;
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putInt("allocation", MIN_MB).apply();
    }

    /** Seconds before "Jogar mesmo assim" can be tapped. */
    private static final int WAIT_SECONDS = 5;

    /** Shows "Jogar mesmo assim (5)", (4)... with the button off, then the plain label, on. */
    private static void countDown(android.widget.Button button, String label, int seconds) {
        if (button == null) return;
        if (seconds <= 0) {
            button.setText(label);
            button.setEnabled(true);
            return;
        }
        button.setEnabled(false);
        button.setText(label + " (" + seconds + ")");
        button.postDelayed(() -> countDown(button, label, seconds - 1), 1000);
    }

    /** "2", "1,5": whole numbers without decimals, others with one (comma in Portuguese). */
    private static String gb(long mb) {
        double gb = Math.floor(mb / 1024.0 * 10) / 10;
        if (gb == Math.floor(gb)) return String.valueOf((long) gb);
        return String.format(new Locale("pt", "BR"), "%.1f", gb);
    }

    static boolean hasAccount() {
        try {
            return !Accounts.load().accounts.isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    private static Activity findActivity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
