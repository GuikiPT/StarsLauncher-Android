package br.com.starspixelmon.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatImageButton;

/**
 * The 89x89 settings button. Its art (170x171) is bigger than the button because of the glow,
 * so it is drawn 41 px outside the button on each side, like the desktop CSS does.
 * The parent must not clip its children.
 */
public class StarsSettingsButton extends AppCompatImageButton {
    public StarsSettingsButton(Context context) {
        this(context, null);
    }

    public StarsSettingsButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        setBackground(null);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Drawable art = getDrawable();
        if (art == null) return;
        float sx = getWidth() / 89f, sy = getHeight() / 89f;
        art.setBounds(Math.round(-41 * sx), Math.round(-41 * sy),
                Math.round((170 - 41) * sx), Math.round((171 - 41) * sy));
        art.draw(canvas);
    }
}
