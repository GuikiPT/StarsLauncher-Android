package br.com.starspixelmon.launcher.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import git.artdeell.mojo.R;

/**
 * Lays out children like the desktop launcher's CSS: every position and size is in pixels
 * of its 1920x1080 design, scaled by u = min(width / 1920, height / 900).
 * (The desktop uses height / 1080; phones are wider than 16:9 and small, so the design is drawn
 * up to 20% bigger when the width allows it. On 16:9 screens it is exactly the desktop layout.)
 * Children set layout_designLeft/Top/Right/Bottom/Width/Height; a missing width or height
 * comes from left + right (or top + bottom), else from the child's own size.
 */
public class StarsDesignLayout extends ViewGroup {
    public static final float DESIGN_WIDTH = 1920f;
    public static final float DESIGN_HEIGHT = 1080f;
    /** Height used for the scale: the layout has ~110 design px of free height to spare. */
    private static final float SCALE_HEIGHT = 900f;
    private static float sLastScale;

    /** Views that need the scale (for paddings, item sizes...). */
    public interface ScaleListener {
        void onDesignScale(float u);
    }

    private float mScale = 0;

    public StarsDesignLayout(Context context) {
        super(context);
    }

    public StarsDesignLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public static float scaleFor(int width, int height) {
        return Math.min(width / DESIGN_WIDTH, height / SCALE_HEIGHT);
    }

    /** Scale for views outside a StarsDesignLayout (drop-down rows): the last one used. */
    public static float screenScale(Context context) {
        if (sLastScale > 0) return sLastScale;
        android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int w = Math.max(metrics.widthPixels, metrics.heightPixels);
        int h = Math.min(metrics.widthPixels, metrics.heightPixels);
        return scaleFor(w, h);
    }

    public float getScale() {
        return mScale;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
        float u = scaleFor(width, height);
        if (u <= 0) return;
        boolean scaleChanged = u != mScale;
        mScale = u;
        sLastScale = u;

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            if (scaleChanged) {
                if (child instanceof ScaleListener) ((ScaleListener) child).onDesignScale(u);
                if (!Float.isNaN(lp.textSize) && child instanceof TextView) {
                    ((TextView) child).setTextSize(TypedValue.COMPLEX_UNIT_PX, lp.textSize * u);
                }
            }
            child.measure(childSpec(lp.designWidth, lp.left, lp.right, width, u),
                    childSpec(lp.designHeight, lp.top, lp.bottom, height, u));
        }
    }

    private static int childSpec(float size, float start, float end, int parentSize, float u) {
        if (!Float.isNaN(size)) {
            return MeasureSpec.makeMeasureSpec(Math.round(size * u), MeasureSpec.EXACTLY);
        }
        if (!Float.isNaN(start) && !Float.isNaN(end)) {
            int s = Math.max(0, parentSize - Math.round((start + end) * u));
            return MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY);
        }
        return MeasureSpec.makeMeasureSpec(parentSize, MeasureSpec.AT_MOST);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        float u = mScale;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int cw = child.getMeasuredWidth();
            int ch = child.getMeasuredHeight();
            int x = !Float.isNaN(lp.left) ? Math.round(lp.left * u)
                    : !Float.isNaN(lp.right) ? width - Math.round(lp.right * u) - cw : 0;
            int y = !Float.isNaN(lp.top) ? Math.round(lp.top * u)
                    : !Float.isNaN(lp.bottom) ? height - Math.round(lp.bottom * u) - ch : 0;
            child.layout(x, y, x + cw, y + ch);
        }
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new LayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) {
        return new LayoutParams(p.width, p.height);
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof LayoutParams;
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }

    public static class LayoutParams extends ViewGroup.LayoutParams {
        public float left = Float.NaN, top = Float.NaN, right = Float.NaN, bottom = Float.NaN;
        public float designWidth = Float.NaN, designHeight = Float.NaN;
        public float textSize = Float.NaN;

        public LayoutParams(Context context, AttributeSet attrs) {
            super(context, attrs);
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.StarsDesignLayout_Layout);
            left = a.getFloat(R.styleable.StarsDesignLayout_Layout_layout_designLeft, Float.NaN);
            top = a.getFloat(R.styleable.StarsDesignLayout_Layout_layout_designTop, Float.NaN);
            right = a.getFloat(R.styleable.StarsDesignLayout_Layout_layout_designRight, Float.NaN);
            bottom = a.getFloat(R.styleable.StarsDesignLayout_Layout_layout_designBottom, Float.NaN);
            designWidth = a.getFloat(R.styleable.StarsDesignLayout_Layout_layout_designWidth, Float.NaN);
            designHeight = a.getFloat(R.styleable.StarsDesignLayout_Layout_layout_designHeight, Float.NaN);
            a.recycle();
            a = context.obtainStyledAttributes(attrs, R.styleable.StarsDesignText);
            textSize = a.getFloat(R.styleable.StarsDesignText_designTextSize, Float.NaN);
            a.recycle();
        }

        public LayoutParams(int w, int h) {
            super(w, h);
        }

        /** layout_width/height are optional here: the design attributes set the size. */
        @Override
        protected void setBaseAttributes(TypedArray a, int widthAttr, int heightAttr) {
            super.width = a.getLayoutDimension(widthAttr, WRAP_CONTENT);
            super.height = a.getLayoutDimension(heightAttr, WRAP_CONTENT);
        }
    }
}
