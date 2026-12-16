package br.com.starspixelmon.launcher.play;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import git.artdeell.mojo.R;

/**
 * The round ⚙️ button next to the "Modo batata" switch: opens the list of what potato mode
 * optimizes (StarsLite.choose). Same look as the switch's pill, with a gold edge when potato
 * mode is on.
 */
public class StarsLiteGear extends View {
    private static final String GEAR = "⚙️"; // ⚙️

    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEmoji = new Paint(Paint.ANTI_ALIAS_FLAG);

    public StarsLiteGear(Context context) {
        this(context, null);
    }

    public StarsLiteGear(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClickable(true);
        setFocusable(true);
        setContentDescription(context.getString(R.string.stars_lite_choose));
        mFill.setColor(0xCC2A0A4A);
        mStroke.setStyle(Paint.Style.STROKE);
        mEmoji.setTextAlign(Paint.Align.CENTER);
        setOnClickListener(v -> {
            Activity activity = findActivity();
            if (activity != null) StarsLite.choose(activity);
        });
    }

    /** The edge turns gold with potato mode, like the switch. */
    private final SharedPreferences.OnSharedPreferenceChangeListener mListener = (prefs, key) -> invalidate();

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        StarsLite.prefs(getContext()).registerOnSharedPreferenceChangeListener(mListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        StarsLite.prefs(getContext()).unregisterOnSharedPreferenceChangeListener(mListener);
        super.onDetachedFromWindow();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate(); // pressed look
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float size = Math.min(w, h);
        float stroke = Math.max(2, size * 0.035f);
        float r = size / 2 - stroke / 2;
        boolean on = StarsLite.isOn(getContext());
        mFill.setColor(isPressed() ? 0xE6431670 : 0xCC2A0A4A);
        canvas.drawCircle(w / 2, h / 2, r, mFill);
        mStroke.setStrokeWidth(stroke);
        mStroke.setColor(on ? 0xFFFFD24A : 0x99D65FE4);
        canvas.drawCircle(w / 2, h / 2, r, mStroke);
        mEmoji.setTextSize(size * 0.46f);
        mEmoji.setColor(Color.WHITE);
        Paint.FontMetrics fm = mEmoji.getFontMetrics();
        canvas.drawText(GEAR, w / 2, h / 2 - (fm.ascent + fm.descent) / 2, mEmoji);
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
