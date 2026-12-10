package br.com.starspixelmon.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;

import androidx.annotation.NonNull;

import com.kdt.mcgui.AccountSpinner;

import java.lang.reflect.Field;

/**
 * Mojo's account picker on the desktop's account pill art. Mojo always draws a line under it;
 * here it only shows while logging in (or on a login error), as a progress bar.
 * Without accounts, Mojo opens the login screen as soon as the launcher opens; on Stars it opens
 * only from "Add account" or JOGAR.
 */
public class StarsAccountSpinner extends AccountSpinner implements StarsDesignLayout.ScaleListener {
    private static Field sStep, sMaxSteps, sPaint;

    static {
        try {
            sStep = AccountSpinner.class.getDeclaredField("mLoginStep");
            sMaxSteps = AccountSpinner.class.getDeclaredField("mMaxSteps");
            sPaint = AccountSpinner.class.getDeclaredField("mLoginBarPaint");
            sStep.setAccessible(true);
            sMaxSteps.setAccessible(true);
            sPaint.setAccessible(true);
        } catch (Exception e) {
            // Mojo renamed them: keep Mojo's line as it is.
            sStep = sMaxSteps = sPaint = null;
        }
    }

    public StarsAccountSpinner(@NonNull Context context) {
        super(context);
    }

    public StarsAccountSpinner(@NonNull Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /**
     * The pill art has its own arrow at the end (the desktop text ends 62 px before it).
     * Also drops the padding left over from the spinner's original background.
     */
    @Override
    public void onDesignScale(float u) {
        setPadding(0, 0, Math.round(62 * u), 0);
    }

    /**
     * Row 0 is "Add account". Mojo gets it here when the spinner selects it by itself (no accounts
     * yet, or the last one was deleted) and then opens the login screen. A tap on "Add account"
     * goes through the row's own click listener instead, so ignoring it here only stops the
     * automatic opening.
     */
    @Override
    public void onItemSelected(android.widget.AdapterView<?> adapterView, android.view.View view, int i, long l) {
        if (i == 0) return;
        super.onItemSelected(adapterView, view, i, l);
    }

    /**
     * Without accounts the list only has "Adicionar conta", so a tap goes straight to the login
     * screen instead of opening a one-row list first. On the login screen itself Mojo ignores
     * the request, so tapping again does nothing.
     */
    @Override
    public boolean performClick() {
        if (getCount() <= 1) {
            git.artdeell.mojo.extra.ExtraCore.setValue(git.artdeell.mojo.extra.ExtraConstants.SELECT_AUTH_METHOD, true);
            return true;
        }
        return super.performClick();
    }

    private boolean isIdle() {
        if (sStep == null) return false;
        try {
            float step = sStep.getFloat(this);
            int max = sMaxSteps.getInt(this);
            int color = ((android.graphics.Paint) sPaint.get(this)).getColor();
            return step >= max && color != android.graphics.Color.RED;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (isIdle()) return;
        // Draw the progress line inside the pill, above its bottom border.
        int h = getHeight();
        canvas.save();
        canvas.clipRect(h * 0.35f, 0, getWidth() - h * 0.35f, h);
        canvas.translate(0, -h * 0.12f);
        super.onDraw(canvas);
        canvas.restore();
    }
}
