package br.com.starspixelmon.launcher.account;

import br.com.starspixelmon.launcher.ui.StarsDesignLayout;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;

import androidx.annotation.NonNull;

import com.kdt.mcgui.AccountSpinner;

import java.lang.reflect.Field;

import git.artdeell.mojo.R;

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

    /** Accounts in the list (plus the "Adicionar conta" row), to notice when one is removed. */
    private int mCount = -1;

    public StarsAccountSpinner(@NonNull Context context) {
        super(context);
        watchRemovals();
        stopListeningWhenClosed();
    }

    public StarsAccountSpinner(@NonNull Context context, AttributeSet attrs) {
        super(context, attrs);
        watchRemovals();
        stopListeningWhenClosed();
    }

    /**
     * Mojo's picker listens for finished sign-ins from the moment it is made and never stops.
     * After the launcher was closed with Back and opened again, the old screen's picker was
     * still listening, so one Microsoft sign-in ran twice or more: the first one used up
     * Microsoft's one-time code, the others failed with "Bad Request" and showed the error.
     * When the screen is closed for good, its picker stops listening.
     * (Not on onDetachedFromWindow: Mojo calls that itself to close the list, even right
     * before "Adicionar conta".)
     */
    private void stopListeningWhenClosed() {
        android.content.Context c = getContext();
        while (c instanceof android.content.ContextWrapper && !(c instanceof androidx.lifecycle.LifecycleOwner)) {
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        if (!(c instanceof androidx.lifecycle.LifecycleOwner)) return;
        ((androidx.lifecycle.LifecycleOwner) c).getLifecycle().addObserver(
                (androidx.lifecycle.LifecycleEventObserver) (owner, event) -> {
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_DESTROY) stopListening();
                });
    }

    private void stopListening() {
        String[][] listeners = {
                {"mMicrosoftLoginListener", git.artdeell.mojo.extra.ExtraConstants.MICROSOFT_LOGIN_TODO},
                {"mElyByLoginListener", git.artdeell.mojo.extra.ExtraConstants.ELYBY_LOGIN_TODO},
                {"mMojangLoginListener", git.artdeell.mojo.extra.ExtraConstants.MOJANG_LOGIN_TODO},
                {"mRefreshAccountsListener", git.artdeell.mojo.extra.ExtraConstants.REFRESH_ACCOUNT_SPINNER},
        };
        for (String[] l : listeners) {
            try {
                Field f = AccountSpinner.class.getDeclaredField(l[0]);
                f.setAccessible(true);
                git.artdeell.mojo.extra.ExtraCore.removeExtraListenerFromValue(
                        l[1], (git.artdeell.mojo.extra.ExtraListener) f.get(this));
            } catch (Exception ignored) {
                // Mojo renamed it: nothing to remove.
            }
        }
    }

    /**
     * After an account is removed Mojo leaves the list open, and with only "Adicionar conta"
     * left it sat on top of the pill. Close it instead, the way Mojo closes it after a pick.
     */
    private void watchRemovals() {
        getAdapter().registerDataSetObserver(new android.database.DataSetObserver() {
            @Override
            public void onChanged() {
                int count = getCount();
                // Mojo empties and refills the list on reload: wait for the refilled size.
                if (count <= 1 && mCount > 1) post(() -> {
                    if (getCount() < mCount) closeList();
                    mCount = getCount();
                });
                else if (count > 1) mCount = count;
                else if (mCount < 0) mCount = count;
            }
        });
    }

    private void closeList() {
        onDetachedFromWindow();
        onAttachedToWindow();
    }

    /**
     * The list is as wide as the pill. Mojo's default subtracts the padding, which here is the
     * space for the pill's arrow, so the list came out narrower than the pill.
     */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        setDropDownWidth(w);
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

    /**
     * Mojo shows sign-in errors as technical dialogs ("Bad Request", Xbox error numbers, a stack
     * trace). Kids play on Stars, so this shows what happened and what to do in plain words.
     * The red line under the pill stays, as in Mojo.
     */
    @Override
    public void onLoginError(Throwable error) {
        android.util.Log.w("StarsLogin", "Sign-in failed", error);
        try {
            if (sPaint != null) ((android.graphics.Paint) sPaint.get(this)).setColor(android.graphics.Color.RED);
        } catch (Exception ignored) {}
        invalidate();

        android.app.Activity activity = findActivity();
        if (activity == null || activity.isFinishing()) return;
        if (activity instanceof androidx.lifecycle.LifecycleOwner
                && ((androidx.lifecycle.LifecycleOwner) activity).getLifecycle().getCurrentState()
                != androidx.lifecycle.Lifecycle.State.RESUMED) return;
        int[] text = messageFor(error);
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(text[0])
                .setMessage(text[1])
                .setPositiveButton(R.string.stars_login_ok, null)
                .show();
    }

    /** Title and message for a sign-in error. */
    private static int[] messageFor(Throwable error) {
        int mojo = mojoMessage(error);
        if (mojo == R.string.xerr_no_account)
            return new int[]{R.string.stars_login_no_minecraft_title, R.string.stars_login_no_minecraft};
        if (mojo == R.string.mc_not_owned)
            return new int[]{R.string.stars_login_no_profile_title, R.string.stars_login_no_profile};
        if (mojo == R.string.xerr_child)
            return new int[]{R.string.stars_login_child_title, R.string.stars_login_child};
        if (mojo == R.string.xerr_adult_verification)
            return new int[]{R.string.stars_login_adult_title, R.string.stars_login_adult};
        if (mojo == R.string.xerr_not_available)
            return new int[]{R.string.stars_login_country_title, R.string.stars_login_country};
        if (mojo == R.string.microsoft_login_retry_later)
            return new int[]{R.string.stars_login_wait_title, R.string.stars_login_wait};
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException || t instanceof java.net.SocketTimeoutException
                    || t instanceof java.net.ConnectException || t instanceof javax.net.ssl.SSLException)
                return new int[]{R.string.stars_login_no_internet_title, R.string.stars_login_no_internet};
        }
        return new int[]{R.string.stars_login_failed_title, R.string.stars_login_failed};
    }

    /** The message Mojo picked for the error, or 0. */
    private static int mojoMessage(Throwable error) {
        if (!(error instanceof git.artdeell.mojo.utils.PresentableException)) return 0;
        try {
            Field f = git.artdeell.mojo.utils.PresentableException.class.getDeclaredField("mCauseSubtitle");
            f.setAccessible(true);
            return f.getInt(error);
        } catch (Exception e) {
            return 0;
        }
    }

    private android.app.Activity findActivity() {
        Context c = getContext();
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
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
