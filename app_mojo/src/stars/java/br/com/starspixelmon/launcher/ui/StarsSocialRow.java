package br.com.starspixelmon.launcher.ui;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.report.StarsCrash;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import git.artdeell.mojo.R;

/**
 * The row of round icons under the account pill: the site and social links from launcher.yml
 * (an icon without a link is hidden), the music on/off button and a tools menu that opens
 * Mojo's own main-menu actions (controls, instance editor, logs...).
 */
public class StarsSocialRow extends LinearLayout implements StarsConfig.Listener,
        StarsDesignLayout.ScaleListener {
    private static final String[] LINKS = {"site", "discord", "youtube", "instagram", "tiktok"};
    private static final int[] ICONS = {R.drawable.stars_site, R.drawable.stars_discord,
            R.drawable.stars_youtube, R.drawable.stars_instagram, R.drawable.stars_tiktok};
    /** Mojo's hidden main-menu buttons the tools menu clicks. */
    private static final int[] TOOLS = {R.id.edit_profile_button, R.id.custom_control_button,
            R.id.install_jar_button, R.id.open_files_button, R.id.share_logs_button};

    private final ImageButton[] mLinkButtons = new ImageButton[LINKS.length];
    private final String[] mLinkUrls = new String[LINKS.length];
    private final ImageButton mMusicButton, mToolsButton;
    private final Runnable mMuteListener = this::updateMusicIcon;

    public StarsSocialRow(Context context) {
        this(context, null);
    }

    public StarsSocialRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        for (int i = 0; i < LINKS.length; i++) {
            final int index = i;
            ImageButton b = makeButton(ICONS[i], LINKS[i]);
            b.setVisibility(GONE);
            b.setOnClickListener(v -> openLink(mLinkUrls[index]));
            mLinkButtons[i] = b;
        }
        mMusicButton = makeButton(R.drawable.stars_ic_music_on, context.getString(R.string.stars_music));
        mMusicButton.setOnClickListener(v -> {
            StarsMusic music = StarsMusic.get(getContext());
            music.setMuted(!music.isMuted());
        });
        mToolsButton = makeButton(R.drawable.stars_ic_tools, context.getString(R.string.stars_tools));
        mToolsButton.setOnClickListener(this::showTools);
        updateMusicIcon();
    }

    private ImageButton makeButton(int icon, String description) {
        ImageButton b = new ImageButton(getContext());
        b.setImageResource(icon);
        b.setScaleType(ImageButton.ScaleType.FIT_CENTER);
        b.setBackground(null);
        b.setContentDescription(description);
        addView(b);
        return b;
    }

    @Override
    public void onDesignScale(float u) {
        int size = Math.round(70 * u);
        int gap = Math.round(14 * u);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            LayoutParams lp = new LayoutParams(size, size);
            lp.setMarginStart(i == 0 ? 0 : gap);
            child.setLayoutParams(lp);
            child.setPadding(0, 0, 0, 0);
        }
        // The vector icons sit in the same 70 box with some room, like the art icons.
        int pad = Math.round(12 * u);
        mMusicButton.setPadding(pad, pad, pad, pad);
        mToolsButton.setPadding(pad, pad, pad, pad);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        StarsConfig.get(getContext()).addListener(this);
        StarsMusic.get(getContext()).addMuteListener(mMuteListener);
        updateMusicIcon();
    }

    @Override
    protected void onDetachedFromWindow() {
        StarsConfig.get(getContext()).removeListener(this);
        StarsMusic.get(getContext()).removeMuteListener(mMuteListener);
        super.onDetachedFromWindow();
    }

    @Override
    public void onStarsConfig(StarsConfig.Data data) {
        for (int i = 0; i < LINKS.length; i++) {
            mLinkUrls[i] = data.links.get(LINKS[i]);
            mLinkButtons[i].setVisibility(mLinkUrls[i] == null ? GONE : VISIBLE);
        }
    }

    private void updateMusicIcon() {
        mMusicButton.setImageResource(StarsMusic.get(getContext()).isMuted()
                ? R.drawable.stars_ic_music_off : R.drawable.stars_ic_music_on);
    }

    private void openLink(String url) {
        if (url == null) return;
        try {
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) {}
    }

    private void showTools(View anchor) {
        View menuRoot = (View) getParent();
        PopupMenu menu = new PopupMenu(getContext(), anchor);
        for (int i = 0; i < TOOLS.length; i++) {
            View target = menuRoot.findViewById(TOOLS[i]);
            if (target == null) continue;
            CharSequence label = target instanceof TextView ? ((TextView) target).getText()
                    : target.getContentDescription();
            menu.getMenu().add(0, TOOLS[i], i, label);
        }
        // Stars' own: send a report with the logs and phone details (StarsCrash).
        menu.getMenu().add(0, R.id.stars_report_item, TOOLS.length, R.string.stars_report_send);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.stars_report_item) {
                android.content.Context c = getContext();
                while (c instanceof android.content.ContextWrapper && !(c instanceof android.app.Activity)) {
                    c = ((android.content.ContextWrapper) c).getBaseContext();
                }
                if (c instanceof android.app.Activity) StarsCrash.askReport((android.app.Activity) c);
                return true;
            }
            View target = menuRoot.findViewById(item.getItemId());
            if (target != null) target.performClick();
            return true;
        });
        menu.show();
    }
}
