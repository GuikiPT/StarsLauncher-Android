package br.com.starspixelmon.launcher.play;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.core.content.res.ResourcesCompat;

import git.artdeell.mojo.R;

/**
 * The "Modo batata" switch above JOGAR (lite mode, StarsLite): a pill with the label on the
 * left and a switch on the right, like Flutter's Switch, whose knob is a potato. The knob
 * slides right and the track turns gold (like JOGAR) when it is on.
 */
public class StarsLiteButton extends View {
    private static final String POTATO = "🥔"; // 🥔

    private final Paint mPill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPillStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mThumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mState = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEmoji = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();

    private boolean mOn;
    /** 0 = off (knob on the left), 1 = on (knob on the right). */
    private float mPosition;
    private ValueAnimator mAnimator;

    public StarsLiteButton(Context context) {
        this(context, null);
    }

    public StarsLiteButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClickable(true);
        setFocusable(true);
        Typeface heavy = font(context, R.font.avenir_heavy);
        Typeface medium = font(context, R.font.avenir_medium);
        mLabel.setColor(Color.WHITE);
        mLabel.setTypeface(heavy);
        mLabel.setShadowLayer(6, 0, 2, 0xD9140428);
        mState.setTypeface(medium);
        mPill.setColor(0xCC2A0A4A);
        mPillStroke.setStyle(Paint.Style.STROKE);
        mThumb.setColor(Color.WHITE);
        mThumb.setShadowLayer(8, 0, 3, 0x66000000);
        mEmoji.setTextAlign(Paint.Align.CENTER);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // shadows on the knob and text
        setOnClickListener(v -> {
            Activity activity = findActivity();
            if (activity != null) StarsLite.toggle(activity, () -> update(true));
        });
        // Long press: choose what Modo batata optimizes (for example, Pokémon in 3D).
        setOnLongClickListener(v -> {
            Activity activity = findActivity();
            if (activity != null) StarsLite.choose(activity);
            return true;
        });
        mOn = StarsLite.isOn(context);
        mPosition = mOn ? 1 : 0;
        updateDescription();
    }

    private static Typeface font(Context context, int id) {
        try {
            return ResourcesCompat.getFont(context, id);
        } catch (Exception e) {
            return Typeface.DEFAULT_BOLD;
        }
    }

    /** Follows the choice wherever it is made (the offer on a first JOGAR, too). */
    private final SharedPreferences.OnSharedPreferenceChangeListener mListener =
            (prefs, key) -> {
                update(true);
                invalidate(); // the state line ("personalizado") follows the choices too
            };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        StarsLite.prefs(getContext()).registerOnSharedPreferenceChangeListener(mListener);
        update(false);
    }

    @Override
    protected void onDetachedFromWindow() {
        StarsLite.prefs(getContext()).unregisterOnSharedPreferenceChangeListener(mListener);
        if (mAnimator != null) mAnimator.cancel();
        super.onDetachedFromWindow();
    }

    private void update(boolean animate) {
        boolean on = StarsLite.isOn(getContext());
        if (on == mOn && (mPosition == (on ? 1 : 0))) return;
        mOn = on;
        updateDescription();
        if (mAnimator != null) mAnimator.cancel();
        if (!animate) {
            mPosition = on ? 1 : 0;
            invalidate();
            return;
        }
        mAnimator = ValueAnimator.ofFloat(mPosition, on ? 1 : 0);
        mAnimator.setDuration(220);
        mAnimator.setInterpolator(new DecelerateInterpolator());
        mAnimator.addUpdateListener(a -> {
            mPosition = (float) a.getAnimatedValue();
            invalidate();
        });
        mAnimator.start();
    }

    private void updateDescription() {
        setContentDescription(getContext().getString(
                mOn ? R.string.stars_lite_button_on : R.string.stars_lite_button_off));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float stroke = Math.max(2, h * 0.035f);

        // The pill: dark, with a magenta edge that turns gold when on.
        mRect.set(stroke / 2, stroke / 2, w - stroke / 2, h - stroke / 2);
        canvas.drawRoundRect(mRect, h / 2, h / 2, mPill);
        mPillStroke.setStrokeWidth(stroke);
        mPillStroke.setColor(blend(0x99D65FE4, 0xFFFFD24A, mPosition));
        canvas.drawRoundRect(mRect, h / 2, h / 2, mPillStroke);

        // The switch, on the right.
        float trackH = h * 0.74f;
        float trackW = trackH * 1.75f;
        float right = w - h * 0.14f;
        float top = (h - trackH) / 2;
        mRect.set(right - trackW, top, right, top + trackH);
        mTrack.setShader(null);
        if (mPosition > 0) {
            mTrack.setShader(new LinearGradient(0, mRect.top, 0, mRect.bottom,
                    blend(0xFF4B2C6B, 0xFFFFE36B, mPosition), blend(0xFF3A1F57, 0xFFFFB52E, mPosition),
                    Shader.TileMode.CLAMP));
        } else {
            mTrack.setColor(0xFF4B2C6B);
        }
        canvas.drawRoundRect(mRect, trackH / 2, trackH / 2, mTrack);

        // The knob, with the potato.
        float inset = trackH * 0.06f;
        float r = trackH / 2 - inset;
        float cx = mRect.left + inset + r + (trackW - 2 * inset - 2 * r) * mPosition;
        float cy = h / 2;
        mThumb.setColor(blend(0xFFE9DDFB, 0xFFFFFFFF, mPosition));
        canvas.drawCircle(cx, cy, r, mThumb);
        mEmoji.setTextSize(r * 1.55f);
        Paint.FontMetrics fm = mEmoji.getFontMetrics();
        canvas.drawText(POTATO, cx, cy - (fm.ascent + fm.descent) / 2, mEmoji);

        // The label, on the left: "Modo batata" and, under it, on/off.
        float left = h * 0.42f;
        float space = mRect.left - left - h * 0.4f;
        mLabel.setTextSize(h * 0.34f);
        mState.setTextSize(h * 0.24f);
        String label = getContext().getString(R.string.stars_lite_label);
        String state = getContext().getString(!mOn ? R.string.stars_lite_state_off
                : StarsLite.offGroups(getContext()).isEmpty() ? R.string.stars_lite_state_on
                : R.string.stars_lite_state_custom);
        fit(mLabel, label, space);
        fit(mState, state, space);
        mState.setColor(mOn ? 0xFFFFD24A : 0xFFCDB8EA);
        float labelY = h / 2 - h * 0.02f;
        canvas.drawText(label, left, labelY, mLabel);
        canvas.drawText(state, left, labelY + h * 0.30f, mState);
    }

    /** Shrinks the paint's text size until text fits in width. */
    private static void fit(Paint p, String text, float width) {
        while (p.getTextSize() > 8 && p.measureText(text) > width) p.setTextSize(p.getTextSize() * 0.95f);
    }

    private static int blend(int from, int to, float t) {
        int a = (int) (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t);
        int r = (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.argb(a, r, g, b);
    }

    private Activity findActivity() {
        Context c = getContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
