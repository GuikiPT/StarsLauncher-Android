package br.com.starspixelmon.launcher.play;

import br.com.starspixelmon.launcher.update.StarsUpdater;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.core.content.res.ResourcesCompat;

import com.kdt.mcgui.MineButton;

import git.artdeell.mojo.R;

/**
 * Mojo's play button with the desktop's JOGAR art and its slow glow.
 * The art (539x226) is bigger than the 457x150 button because of the glow, so it is drawn
 * outside the button like the desktop CSS does. The parent must not clip its children.
 */
public class StarsPlayButton extends MineButton {
    private ObjectAnimator mGlow;
    private final Drawable mArt;

    public StarsPlayButton(Context context) {
        this(context, null);
    }

    public StarsPlayButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        // MineButton.init() sets Mojo's look; the Stars art replaces it.
        mArt = ResourcesCompat.getDrawable(getResources(), R.drawable.stars_jogar, null);
        setBackground(null);
        setText("");
        setStateListAnimator(null);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mGlow = ObjectAnimator.ofFloat(this, "alpha", 1f, 0.86f);
        mGlow.setDuration(1400);
        mGlow.setRepeatMode(ValueAnimator.REVERSE);
        mGlow.setRepeatCount(ValueAnimator.INFINITE);
        mGlow.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mGlow != null) mGlow.cancel();
        mGlow = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float sx = getWidth() / 457f, sy = getHeight() / 150f;
        mArt.setBounds(Math.round(-41 * sx), Math.round(-34 * sy),
                Math.round((539 - 41) * sx), Math.round((226 - 34) * sy));
        mArt.draw(canvas);
        super.onDraw(canvas);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                break;
        }
        return super.onTouchEvent(event);
    }

    /**
     * JOGAR: with an account, first a newer launcher is offered if there is one (StarsUpdater),
     * then the low-memory check, then the Stars modpack is installed or updated, and only then
     * Mojo starts the game. Without an account Mojo opens the login.
     */
    @Override
    public boolean performClick() {
        // A download is still running (the bar at the bottom): JOGAR waits for it.
        if (git.artdeell.mojo.progresskeeper.ProgressKeeper.hasOngoingTasks()) {
            android.widget.Toast.makeText(getContext(), R.string.stars_wait_download, android.widget.Toast.LENGTH_SHORT).show();
            return true;
        }
        if (!StarsMemory.hasAccount()) return super.performClick();
        android.app.Activity activity = findActivity();
        if (activity == null) memoryThenPlay();
        else StarsUpdater.beforePlay(activity, this::memoryThenPlay);
        return true;
    }

    private void memoryThenPlay() {
        if (StarsMemory.blockIfUnsupported(getContext())) return;
        StarsMemory.fixAllocation(getContext());
        android.app.Activity activity = findActivity();
        Runnable next = () -> {
            if (!StarsMemory.warnIfLow(getContext(), this::installThenPlay)) installThenPlay();
        };
        // Without an account JOGAR opens the login screen: nothing to offer yet.
        if (activity == null || !StarsMemory.hasAccount()) next.run();
        else StarsLite.offerOnce(activity, () -> StarsLite.offerAfterLowMemory(activity, next));
    }

    private void installThenPlay() {
        android.app.Activity activity = findActivity();
        if (activity == null) {
            super.performClick();
            return;
        }
        StarsModpack.prepare(activity, super::performClick);
    }

    private android.app.Activity findActivity() {
        Context c = getContext();
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
