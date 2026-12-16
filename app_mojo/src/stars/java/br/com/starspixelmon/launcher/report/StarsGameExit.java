package br.com.starspixelmon.launcher.report;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import androidx.annotation.RequiresApi;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/**
 * Why Android says the game's process (":game") ended, from Android's own records
 * (ApplicationExitInfo, Android 11+). Tells a crash apart from the player closing the app
 * (swiping it away in the recent apps) and from Android closing it to free memory.
 */
public final class StarsGameExit {
    /** How the game ended, for the dialog StarsCrash shows. */
    enum Kind {
        /** The game crashed: show the crash dialog. */
        CRASH,
        /** Android closed the game while it was on screen (usually memory): show the "closed" dialog. */
        CLOSED,
        /** The player closed it, or it was in the background: no dialog. */
        NONE,
        /** Android's record doesn't say: decide from the game log. */
        UNKNOWN
    }

    private static final int SIGKILL = 9;

    private StarsGameExit() {}

    /** The newest record for the game's process since {@code since} (ms), or null. */
    public static ApplicationExitInfo find(Context context, long since) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        for (ApplicationExitInfo info : all(context, 20)) {
            if (info.getTimestamp() < since) break; // newest first
            if (info.getProcessName() != null && info.getProcessName().endsWith(":game")) return info;
        }
        return null;
    }

    /** The newest records for all of the launcher's processes (newest first). */
    static List<ApplicationExitInfo> all(Context context, int max) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Collections.emptyList();
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return Collections.emptyList();
            return am.getHistoricalProcessExitReasons(null, 0, max);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /** @param onScreen whether the game was on screen when it ended (Stars records it, see StarsCrash) */
    @RequiresApi(Build.VERSION_CODES.R)
    static Kind kind(ApplicationExitInfo info, boolean onScreen) {
        String description = info.getDescription() == null ? "" : info.getDescription().toLowerCase(java.util.Locale.ROOT);
        switch (info.getReason()) {
            case ApplicationExitInfo.REASON_CRASH:
            case ApplicationExitInfo.REASON_CRASH_NATIVE:
            case ApplicationExitInfo.REASON_ANR:
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE:
                return Kind.CRASH;
            case ApplicationExitInfo.REASON_EXIT_SELF:
                // 0 is a normal exit, but the game log can still show a crash.
                return info.getStatus() == 0 ? Kind.UNKNOWN : Kind.CRASH;
            case ApplicationExitInfo.REASON_SIGNALED:
                // SIGKILL comes from outside: swiped away (Xiaomi records it like this), a memory
                // cleaner, or Android itself. Other signals (SIGSEGV, SIGABRT...) are crashes.
                if (info.getStatus() != SIGKILL) return Kind.CRASH;
                return onScreen ? Kind.CLOSED : Kind.NONE;
            case ApplicationExitInfo.REASON_LOW_MEMORY:
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE:
                // Explicitly memory: worth telling the player even if they had left the game.
                return Kind.CLOSED;
            case ApplicationExitInfo.REASON_USER_REQUESTED:
            case ApplicationExitInfo.REASON_USER_STOPPED:
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE:
            case ApplicationExitInfo.REASON_DEPENDENCY_DIED:
                return Kind.NONE;
            case ApplicationExitInfo.REASON_OTHER:
                // "SwipeUpClean" (Xiaomi), "remove task" (Android): swiped away in the recent apps.
                if (description.contains("swipe") || description.contains("remove task")) return Kind.NONE;
                return onScreen ? Kind.CLOSED : Kind.NONE;
            default:
                return onScreen ? Kind.UNKNOWN : Kind.NONE;
        }
    }

    /** "SIGNALED, status 9, importance 125, pss 2700 MB, ..." for the report. */
    @RequiresApi(Build.VERSION_CODES.R)
    static String describe(ApplicationExitInfo info) {
        StringBuilder s = new StringBuilder()
                .append(reasonName(info.getReason()))
                .append(", status ").append(info.getStatus())
                .append(", importance ").append(info.getImportance())
                .append(", pss ").append(info.getPss() / 1024).append(" MB")
                .append(", rss ").append(info.getRss() / 1024).append(" MB");
        if (info.getDescription() != null && !info.getDescription().isEmpty()) s.append(", ").append(info.getDescription());
        return s.toString();
    }

    /** The ANR trace (text), if Android kept one; native crash traces are binary and skipped. */
    @RequiresApi(Build.VERSION_CODES.R)
    static String trace(ApplicationExitInfo info) {
        if (info.getReason() != ApplicationExitInfo.REASON_ANR) return null;
        try (InputStream in = info.getTraceInputStream()) {
            if (in == null) return null;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0 && buf.size() < 2_000_000) buf.write(b, 0, n);
            return buf.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return null;
        }
    }

    static String reasonName(int reason) {
        switch (reason) {
            case 1: return "EXIT_SELF";
            case 2: return "SIGNALED";
            case 3: return "LOW_MEMORY";
            case 4: return "CRASH";
            case 5: return "CRASH_NATIVE";
            case 6: return "ANR";
            case 7: return "INITIALIZATION_FAILURE";
            case 8: return "PERMISSION_CHANGE";
            case 9: return "EXCESSIVE_RESOURCE_USAGE";
            case 10: return "USER_REQUESTED";
            case 11: return "USER_STOPPED";
            case 12: return "DEPENDENCY_DIED";
            case 13: return "OTHER";
            case 14: return "FREEZER";
            case 15: return "PACKAGE_STATE_CHANGE";
            case 16: return "PACKAGE_UPDATED";
            default: return "UNKNOWN(" + reason + ")";
        }
    }
}
