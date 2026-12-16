package br.com.starspixelmon.launcher.ui;

import br.com.starspixelmon.launcher.core.StarsConfig;

import android.content.Context;
import android.content.ContextWrapper;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import git.artdeell.mojo.R;
import git.artdeell.mojo.fragments.LocalLoginFragment;
import git.artdeell.mojo.fragments.MainMenuFragment;
import git.artdeell.mojo.fragments.WebViewCompletionFragment;
import git.artdeell.mojo.fragments.ProfileTypeSelectFragment;
import git.artdeell.mojo.fragments.SelectAuthFragment;

/**
 * Root of the Stars main activity. Keeps the music and launcher.yml checks running only while
 * the launcher is on screen, and gives Mojo's other screens (settings, login, instance editor)
 * a dark backdrop below the account bar so they stay readable over the background.
 * Also makes the launcher fullscreen (Mojo shows the system bars on its launcher screen): the
 * background fills the whole screen, the buttons stay clear of the camera cutout.
 */
public class StarsRootLayout extends FrameLayout {
    private boolean mOnScreen;
    private boolean mMainMenu = true;
    /** The current screen is a card in the middle (Mojo's "center" layouts). */
    private boolean mCenteredCard;
    /** Microsoft's sign-in page: it needs the whole screen, so the account bar steps aside. */
    private boolean mWebLogin;
    private FragmentManager mFragmentManager;
    private android.app.Activity mActivity;
    /** Camera cutout space to keep the buttons and screens clear of. */
    private final android.graphics.Rect mCutout = new android.graphics.Rect();
    /** Keyboard height, when it is open. */
    private int mKeyboard;

    /** Mojo sets its window mode in onPostResume; this runs right after it. */
    private final android.app.Application.ActivityLifecycleCallbacks mActivityCallbacks =
            new android.app.Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityResumed(@NonNull android.app.Activity activity) {
                    if (activity == mActivity) post(StarsRootLayout.this::applyFullscreen);
                }
                @Override public void onActivityCreated(@NonNull android.app.Activity a, android.os.Bundle b) {}
                @Override public void onActivityStarted(@NonNull android.app.Activity a) {}
                @Override public void onActivityPaused(@NonNull android.app.Activity a) {}
                @Override public void onActivityStopped(@NonNull android.app.Activity a) {}
                @Override public void onActivitySaveInstanceState(@NonNull android.app.Activity a, @NonNull android.os.Bundle b) {}
                @Override public void onActivityDestroyed(@NonNull android.app.Activity a) {}
            };

    private final FragmentManager.FragmentLifecycleCallbacks mFragmentCallbacks =
            new FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentViewCreated(@NonNull FragmentManager fm, @NonNull Fragment f,
                                                  @NonNull android.view.View v, android.os.Bundle saved) {
                    // The Play app only downloads mods from the Stars server: no CurseForge or
                    // Modrinth modpack search when creating an instance.
                    if (git.artdeell.mojo.BuildConfig.STARS_PLAY && f instanceof ProfileTypeSelectFragment) {
                        android.view.View modpack = v.findViewById(R.id.modded_profile_modpack);
                        if (modpack != null) modpack.setVisibility(GONE);
                    }
                }

                @Override
                public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                    if (f.getId() != R.id.container_fragment) return;
                    mMainMenu = f instanceof MainMenuFragment;
                    mCenteredCard = f instanceof SelectAuthFragment || f instanceof ProfileTypeSelectFragment
                            || f instanceof LocalLoginFragment;
                    mWebLogin = f instanceof WebViewCompletionFragment;
                    applyScreenStyle();
                }
            };

    public StarsRootLayout(Context context) {
        super(context);
    }

    public StarsRootLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private static FragmentActivity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof FragmentActivity) return (FragmentActivity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        FragmentActivity activity = findActivity(getContext());
        if (activity != null) {
            mActivity = activity;
            mFragmentManager = activity.getSupportFragmentManager();
            mFragmentManager.registerFragmentLifecycleCallbacks(mFragmentCallbacks, false);
            activity.getApplication().registerActivityLifecycleCallbacks(mActivityCallbacks);
            post(this::applyFullscreen);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mFragmentManager != null) {
            mFragmentManager.unregisterFragmentLifecycleCallbacks(mFragmentCallbacks);
            mFragmentManager = null;
        }
        if (mActivity != null) {
            mActivity.getApplication().unregisterActivityLifecycleCallbacks(mActivityCallbacks);
            mActivity = null;
        }
        setOnScreen(false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        setOnScreen(visibility == VISIBLE);
    }

    private void setOnScreen(boolean onScreen) {
        if (onScreen == mOnScreen) return;
        mOnScreen = onScreen;
        StarsConfig.get(getContext()).setStarted(onScreen);
        StarsMusic.get(getContext()).setStarted(onScreen);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        post(this::applyScreenStyle);
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) {
            // Back from a dialog, popup or another app: the bars may have stayed.
            post(this::applyFullscreen);
        } else {
            // A dialog or popup took focus. It is a window of its own, and Android shows the
            // bars for it unless that window also asks to hide them.
            post(this::hideBarsInOtherWindows);
        }
    }

    /** Hides the bars for this app's other windows (dialogs, the account list...). */
    private void hideBarsInOtherWindows() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return;
        if (mActivity == null || mActivity.isInMultiWindowMode()) return;
        View mine = getRootView();
        for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
            if (root == mine || !root.isAttachedToWindow()) continue;
            android.view.WindowInsetsController controller = root.getWindowInsetsController();
            if (controller == null) continue;
            controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(android.view.WindowInsets.Type.systemBars());
        }
    }

    /** Hides the status and navigation bars (a swipe from the edge shows them for a moment). */
    private void applyFullscreen() {
        if (mActivity == null) return;
        // Mojo's own helper; it keeps the bars in split-screen. "true" lets the window use the
        // cutout area too, so the background reaches the screen edge.
        git.artdeell.mojo.Tools.setInsetsMode(mActivity, true, true);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
                && !mActivity.isInMultiWindowMode()) {
            // In fullscreen the window doesn't shrink for the keyboard ("adjustResize" only works
            // with system bars), so the keyboard and cutout sizes are read here instead of
            // Mojo's listener, which only handles the bars.
            View content = mActivity.findViewById(android.R.id.content);
            content.setOnApplyWindowInsetsListener((v, insets) -> {
                v.setPadding(0, 0, 0, 0);
                v.setBackground(null);
                android.graphics.Insets cutout = insets.getInsets(android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(android.view.WindowInsets.Type.ime());
                setInsets(cutout.left, cutout.top, cutout.right, cutout.bottom, ime.bottom);
                // Opening the keyboard brings the bars back (and some pages keep them): once it
                // closes, hide them again.
                if (ime.bottom == 0 && insets.isVisible(android.view.WindowInsets.Type.systemBars())) {
                    android.view.WindowInsetsController controller = mActivity.getWindow().getInsetsController();
                    if (controller != null) controller.hide(android.view.WindowInsets.Type.systemBars());
                }
                return android.view.WindowInsets.CONSUMED;
            });
            content.requestApplyInsets();
        } else {
            post(this::applyCutout);
        }
    }

    /** Keeps the buttons and Mojo's screens away from the camera cutout. */
    private void applyCutout() {
        int left = 0, top = 0, right = 0, bottom = 0;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            android.view.WindowInsets insets = getRootWindowInsets();
            android.view.DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
            if (cutout != null) {
                left = cutout.getSafeInsetLeft();
                top = cutout.getSafeInsetTop();
                right = cutout.getSafeInsetRight();
                bottom = cutout.getSafeInsetBottom();
            }
        }
        setInsets(left, top, right, bottom, 0);
    }

    private void setInsets(int left, int top, int right, int bottom, int keyboard) {
        if (mCutout.left == left && mCutout.top == top && mCutout.right == right
                && mCutout.bottom == bottom && mKeyboard == keyboard) return;
        mCutout.set(left, top, right, bottom);
        mKeyboard = keyboard;
        // The top bar has no background: it just moves away from the cutout.
        View topBar = findViewById(R.id.stars_top_bar);
        if (topBar != null) {
            MarginLayoutParams lp = (MarginLayoutParams) topBar.getLayoutParams();
            if (lp.leftMargin != left || lp.topMargin != top || lp.rightMargin != right || lp.bottomMargin != bottom) {
                lp.setMargins(left, top, right, bottom);
                topBar.setLayoutParams(lp);
            }
        }
        // The screens get it as padding, so their dim background still covers the cutout area.
        applyScreenStyle();
        if (mWebLogin && keyboard > 0) postDelayed(this::showWebField, 300);
    }

    /** The sign-in page doesn't scroll its field above the keyboard by itself: do it for it. */
    private void showWebField() {
        View container = findViewById(R.id.container_fragment);
        android.webkit.WebView web = findWebView(container);
        if (web != null) web.evaluateJavascript(
                "document.activeElement && document.activeElement.scrollIntoView({block:'center'})", null);
    }

    private static android.webkit.WebView findWebView(View v) {
        if (v instanceof android.webkit.WebView) return (android.webkit.WebView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.webkit.WebView w = findWebView(g.getChildAt(i));
                if (w != null) return w;
            }
        }
        return null;
    }

    private void applyScreenStyle() {
        View container = findViewById(R.id.container_fragment);
        if (container == null) return;
        View topBar = findViewById(R.id.stars_top_bar);
        if (topBar != null) topBar.setVisibility(mWebLogin ? GONE : VISIBLE);
        if (mWebLogin) {
            // Back (or the page's own X) leaves it, as in Mojo.
            container.setBackgroundColor(ContextCompat.getColor(getContext(), R.color.stars_dim));
            container.setPadding(mCutout.left, mCutout.top, mCutout.right, Math.max(mCutout.bottom, mKeyboard));
        } else if (mMainMenu) {
            container.setBackground(null);
            container.setPadding(mCutout.left, mCutout.top, mCutout.right, mCutout.bottom);
        } else {
            // Below the account pill and settings button (they end at 170 in the design).
            // Mojo's screens are see-through on Stars (background_app is transparent): this one
            // dim layer behind them covers the whole screen evenly.
            float u = StarsDesignLayout.scaleFor(getWidth(), getHeight());
            int top = Math.round(186 * u);
            // A card in the middle gets the same space at the bottom, so it is centered on the
            // whole screen instead of on the space below the account bar.
            int bottom = mCenteredCard ? top : 0;
            // With the keyboard open, the screen ends where the keyboard starts.
            bottom = Math.max(mCutout.bottom + bottom, mKeyboard);
            container.setBackgroundColor(ContextCompat.getColor(getContext(), R.color.stars_dim));
            container.setPadding(mCutout.left, mCutout.top + top, mCutout.right, bottom);
        }
    }
}
