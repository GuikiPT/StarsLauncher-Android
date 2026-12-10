package br.com.starspixelmon.launcher;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.kdt.mcgui.ProgressLayout;

import git.artdeell.mojo.R;

/** Mojo's download progress, in the desktop's purple progress box. */
public class StarsProgressLayout extends ProgressLayout {
    public StarsProgressLayout(@NonNull Context context) {
        this(context, null);
    }

    public StarsProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setBackground(ResourcesCompat.getDrawable(getResources(), R.drawable.stars_progress, null));
        int pad = getResources().getDimensionPixelSize(R.dimen._8sdp);
        setPadding(pad, pad / 2, pad, pad / 2);
    }
}
