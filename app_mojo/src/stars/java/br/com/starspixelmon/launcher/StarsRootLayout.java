package br.com.starspixelmon.launcher;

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
import git.artdeell.mojo.fragments.MainMenuFragment;
import git.artdeell.mojo.fragments.ProfileTypeSelectFragment;
import git.artdeell.mojo.fragments.SelectAuthFragment;

/**
 * Root of the Stars main activity. Keeps the music and launcher.yml checks running only while
 * the launcher is on screen, and gives Mojo's other screens (settings, login, instance editor)
 * a dark backdrop below the account bar so they stay readable over the background.
 */
public class StarsRootLayout extends FrameLayout {
    private boolean mOnScreen;
    private boolean mMainMenu = true;
    /** The current screen is a card in the middle (Mojo's "center" layouts). */
    private boolean mCenteredCard;
    private FragmentManager mFragmentManager;

    private final FragmentManager.FragmentLifecycleCallbacks mFragmentCallbacks =
            new FragmentManager.FragmentLifecycleCallbacks() {
                @Override
                public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                    if (f.getId() != R.id.container_fragment) return;
                    mMainMenu = f instanceof MainMenuFragment;
                    mCenteredCard = f instanceof SelectAuthFragment || f instanceof ProfileTypeSelectFragment;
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
            mFragmentManager = activity.getSupportFragmentManager();
            mFragmentManager.registerFragmentLifecycleCallbacks(mFragmentCallbacks, false);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mFragmentManager != null) {
            mFragmentManager.unregisterFragmentLifecycleCallbacks(mFragmentCallbacks);
            mFragmentManager = null;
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

    private void applyScreenStyle() {
        View container = findViewById(R.id.container_fragment);
        if (container == null) return;
        if (mMainMenu) {
            container.setBackground(null);
            container.setPadding(0, 0, 0, 0);
        } else {
            // Below the account pill and settings button (they end at 170 in the design).
            // Mojo's screens are see-through on Stars (background_app is transparent): this one
            // dim layer behind them covers the whole screen evenly.
            float u = StarsDesignLayout.scaleFor(getWidth(), getHeight());
            int top = Math.round(186 * u);
            // A card in the middle gets the same space at the bottom, so it is centered on the
            // whole screen instead of on the space below the account bar.
            int bottom = mCenteredCard ? top : 0;
            container.setBackgroundColor(ContextCompat.getColor(getContext(), R.color.stars_dim));
            container.setPadding(0, top, 0, bottom);
        }
    }
}
