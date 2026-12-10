package br.com.starspixelmon.launcher;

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

    /** Before starting the game, explain it if the phone is short on free memory. */
    @Override
    public boolean performClick() {
        if (StarsMemory.warnIfLow(getContext(), super::performClick)) return true;
        return super.performClick();
    }
}
