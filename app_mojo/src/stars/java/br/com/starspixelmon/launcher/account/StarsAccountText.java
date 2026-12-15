package br.com.starspixelmon.launcher.account;

import br.com.starspixelmon.launcher.ui.StarsDesignLayout;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import java.io.IOException;

import fr.spse.extended_view.ExtendedTextView;
import git.artdeell.mojo.R;
import git.artdeell.mojo.authenticator.AuthType;
import git.artdeell.mojo.authenticator.accounts.Account;
import git.artdeell.mojo.authenticator.accounts.Accounts;

/**
 * A row of Mojo's account list in the desktop's account pill style: skin head, the name in
 * Avenir Black and "● Conta Microsoft" (or Ely.by / offline) below it.
 * Mojo's adapter fills it with the name and icons; this view restyles what it gets.
 */
public class StarsAccountText extends ExtendedTextView {
    private boolean mStyling;

    public StarsAccountText(Context context) {
        this(context, null);
    }

    public StarsAccountText(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float u = StarsDesignLayout.screenScale(context);
        // Desktop pill: avatar at 18 (68 px), text from 102.
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * u);
        setPaddingRelative(Math.round(18 * u), Math.round(8 * u), Math.round(8 * u), Math.round(8 * u));
        setCompoundDrawablePadding(Math.round(16 * u));
        setSingleLine(false);
        int head = Math.round(68 * u);
        getExtendedViewData().setSizeCompounds(new int[]{head, head, head, head});
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        if (mStyling || text == null || text.length() == 0 || text instanceof Spanned) {
            super.setText(text, type);
            return;
        }
        String subtitle = subtitleFor(text.toString());
        float u = StarsDesignLayout.screenScale(getContext());
        if (subtitle == null) {
            // "Adicionar conta" and the like: a little smaller, so it fits on one line.
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * u);
            super.setText(text, type);
            return;
        }
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 28 * u);
        SpannableStringBuilder b = new SpannableStringBuilder(text).append('\n');
        int start = b.length();
        b.append("● ");
        b.setSpan(new ForegroundColorSpan(0xFF3DDC84), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append(subtitle);
        b.setSpan(new AbsoluteSizeSpan(Math.round(19 * u)), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new ForegroundColorSpan(0xFFEFE6FF), start + 2, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.graphics.Typeface medium = ResourcesCompat.getFont(getContext(), R.font.avenir_medium);
            if (medium != null) b.setSpan(new TypefaceSpan(medium), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        mStyling = true;
        super.setText(b, type);
        mStyling = false;
    }

    /** "Conta Microsoft" etc. for the account with this name, or null if it isn't an account. */
    private String subtitleFor(String username) {
        AuthType type = null;
        try {
            for (Account account : Accounts.load().accounts) {
                if (username.equals(account.username)) {
                    type = account.authType;
                    break;
                }
            }
        } catch (IOException ignored) {}
        if (type == null) return null;
        switch (type) {
            case MICROSOFT: return getContext().getString(R.string.stars_account_microsoft);
            case ELY_BY: return getContext().getString(R.string.stars_account_elyby);
            default: return getContext().getString(R.string.stars_account_local);
        }
    }

    /** The account type is written below the name, so Mojo's type icon at the end is dropped. */
    @Override
    public void setCompoundDrawablesRelative(Drawable start, Drawable top, Drawable end, Drawable bottom) {
        android.graphics.Bitmap skin = start instanceof BitmapDrawable ? ((BitmapDrawable) start).getBitmap() : null;
        // Offline accounts have no skin: Mojo gives an empty head, Stars shows Steve.
        if (start instanceof BitmapDrawable && skin == null) skin = StarsSteveHead.get(getContext());
        if (skin != null) {
            // Skin heads: round, to fit the pill's avatar hole, and with sharp pixels.
            androidx.core.graphics.drawable.RoundedBitmapDrawable head =
                    androidx.core.graphics.drawable.RoundedBitmapDrawableFactory.create(getResources(), skin);
            head.setCircular(true);
            head.setFilterBitmap(false);
            start = head;
        }
        super.setCompoundDrawablesRelative(start, top, null, bottom);
    }
}
