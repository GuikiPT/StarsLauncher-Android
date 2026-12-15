package br.com.starspixelmon.launcher.game;

import br.com.starspixelmon.launcher.report.StarsCrash;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;

import git.artdeell.mojo.R;

/**
 * The screen shown while the game starts (Mojo's "waiting for the game window"), with the Stars
 * background, logo and fonts instead of a see-through black box. It stays until Minecraft opens
 * its window and shows its own loading bar.
 */
public final class StarsGameLoading implements Application.ActivityLifecycleCallbacks {
    private static final String GAME_ACTIVITY = "git.artdeell.mojo.game.GameActivity";

    // onActivityCreated runs inside the activity's super.onCreate(), before its layout exists;
    // onActivityPostCreated (Android 10+) runs after. Older phones are styled on start.
    @Override
    public void onActivityPostCreated(@NonNull Activity activity, Bundle state) {
        styleOnce(activity);
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        styleOnce(activity);
    }

    private static void styleOnce(Activity activity) {
        if (!GAME_ACTIVITY.equals(activity.getClass().getName())) return;
        View screen = activity.findViewById(R.id.main_loading_screen);
        if (!(screen instanceof FrameLayout) || screen.getTag(R.id.main_loading_screen) != null) return;
        screen.setTag(R.id.main_loading_screen, Boolean.TRUE);
        style((FrameLayout) screen);
    }

    // Mojo's dialogs in the game (leave the editor, pick a layout, ...) get the Stars style, like
    // the launcher's (StarsStartup does it there, but only in the launcher's process).
    @Override
    public void onActivityPreCreated(@NonNull Activity activity, Bundle state) {
        activity.getTheme().applyStyle(R.style.Stars_DialogOverlay, true);
    }
    @Override
    public void onActivityCreated(@NonNull Activity activity, Bundle state) {
        // Android 9 and older have no onActivityPreCreated.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            onActivityPreCreated(activity, state);
        }
    }

    private static void style(FrameLayout screen) {
        android.content.Context c = screen.getContext();
        // Opaque, so the touch controls don't show through while nothing can be played yet.
        screen.setBackgroundColor(ResourcesCompat.getColor(c.getResources(), R.color.stars_night, null));
        ImageView background = new ImageView(c);
        background.setImageResource(R.drawable.stars_background);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        background.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        screen.addView(background, 0, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View shade = new View(c);
        shade.setBackgroundColor(0xB0120624);
        screen.addView(shade, 1, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ProgressBar progress = screen.findViewById(R.id.main_loading_screen_progress);
        if (!(progress != null && progress.getParent() instanceof LinearLayout)) return;
        LinearLayout column = (LinearLayout) progress.getParent();

        ImageView logo = new ImageView(c);
        logo.setImageResource(R.drawable.stars_logo);
        logo.setAdjustViewBounds(true);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int logoHeight = Math.round(c.getResources().getDisplayMetrics().heightPixels * 0.34f);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, logoHeight);
        logoParams.gravity = Gravity.CENTER_HORIZONTAL;
        logoParams.bottomMargin = dp(c, 16);
        column.addView(logo, 0, logoParams);

        int size = dp(c, 36);
        ViewGroup.LayoutParams p = progress.getLayoutParams();
        p.width = size;
        p.height = size;
        progress.setLayoutParams(p);
        progress.setIndeterminateTintList(ColorStateList.valueOf(
                ResourcesCompat.getColor(c.getResources(), R.color.stars_yellow, null)));

        TextView title = screen.findViewById(R.id.main_loading_screen_text);
        if (title != null) {
            title.setTypeface(ResourcesCompat.getFont(c, R.font.avenir_heavy));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            title.setPadding(0, dp(c, 12), 0, dp(c, 4));
        }
        TextView hint = screen.findViewById(R.id.main_loading_screen_warning);
        if (hint != null) {
            hint.setTypeface(ResourcesCompat.getFont(c, R.font.avenir_medium));
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            hint.setTextColor(ResourcesCompat.getColor(c.getResources(), R.color.stars_text_soft, null));
            hint.setGravity(Gravity.CENTER);
        }
    }

    private static int dp(android.content.Context c, int dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        // The side menu's Stars look, and it opens again when the controls editor starts.
        if (activity instanceof git.artdeell.mojo.game.GameActivity) {
            StarsGameMenu.attach(activity);
            StarsCrash.onGameShown(activity, true);
        }
    }
    @Override public void onActivityPaused(@NonNull Activity activity) {}
    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        // Left the game (home, recent apps, another app): if it is closed now, it wasn't a crash.
        if (activity instanceof git.artdeell.mojo.game.GameActivity) StarsCrash.onGameShown(activity, false);
    }
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
    @Override public void onActivityDestroyed(@NonNull Activity activity) {}
}
