package br.com.starspixelmon.launcher.play;

import br.com.starspixelmon.launcher.ui.StarsDesignLayout;

import androidx.fragment.app.FragmentActivity;
import android.content.Context;
import android.content.ContextWrapper;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.kdt.mcgui.mcVersionSpinner;

/**
 * Mojo's instance picker in the desktop's server pill. Tap picks an instance, as in Mojo;
 * a long press opens the instance editor (Mojo's edit button is hidden on the Stars screen).
 */
public class StarsVersionSpinner extends mcVersionSpinner implements StarsDesignLayout.ScaleListener {
    public StarsVersionSpinner(@NonNull Context context) {
        this(context, null);
    }

    public StarsVersionSpinner(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setGravity(android.view.Gravity.CENTER);
        setOnLongClickListener(v -> {
            FragmentActivity activity = findActivity(getContext());
            if (activity != null) openProfileEditor(activity);
            return true;
        });
    }

    private static FragmentActivity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof FragmentActivity) return (FragmentActivity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    /** The desktop's server pill: rgba(30, 8, 56, 0.8), 1px rgba(214, 95, 228, 0.65) border. */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(0xCC1E0838);
        pill.setStroke(Math.max(2, Math.round(h / 36f)), 0xA6D65FE4);
        pill.setCornerRadius(h / 2f);
        setBackground(pill);
    }

    /** Mojo's instance list paints the selected row (this view) transparent: keep the pill. */
    @Override
    public void setBackgroundColor(int color) {
        if (getBackground() instanceof android.graphics.drawable.GradientDrawable) return;
        super.setBackgroundColor(color);
    }

    @Override
    public void onDesignScale(float u) {
        int side = Math.round(24 * u);
        setPaddingRelative(side, 0, side, 0);
        setCompoundDrawablePadding(Math.round(14 * u));
    }
}
