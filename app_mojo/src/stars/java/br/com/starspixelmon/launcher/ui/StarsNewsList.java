package br.com.starspixelmon.launcher.ui;

import br.com.starspixelmon.launcher.core.StarsConfig;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.mojo.R;

/**
 * "Novidades do Servidor": the news from launcher.yml, highest "peso" first. Each one has a
 * yellow title and up to 2 lines of text; one with a link opens it. 3 fit, more scroll.
 * Sizes are the desktop ones x1.2, to match the bigger panel.
 */
public class StarsNewsList extends ScrollView implements StarsConfig.Listener,
        StarsDesignLayout.ScaleListener {
    private static final float K = 1.2f;
    private final LinearLayout mList;
    private List<StarsConfig.News> mNews = new ArrayList<>();
    private float mScale = 1;
    private final Typeface mTitleFont, mTextFont;

    public StarsNewsList(Context context) {
        this(context, null);
    }

    public StarsNewsList(Context context, AttributeSet attrs) {
        super(context, attrs);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFadingEdgeLength(0);
        mList = new LinearLayout(context);
        mList.setOrientation(LinearLayout.VERTICAL);
        addView(mList, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        mTitleFont = ResourcesCompat.getFont(context, R.font.avenir_black);
        mTextFont = ResourcesCompat.getFont(context, R.font.avenir_medium);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        StarsConfig.get(getContext()).addListener(this);
        if (mNews.isEmpty()) rebuild();
    }

    @Override
    protected void onDetachedFromWindow() {
        StarsConfig.get(getContext()).removeListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    public void onStarsConfig(StarsConfig.Data data) {
        mNews = data.news;
        rebuild();
    }

    @Override
    public void onDesignScale(float u) {
        mScale = u;
        rebuild();
    }

    private int px(float design) {
        return Math.round(design * K * mScale);
    }

    private void rebuild() {
        mList.removeAllViews();
        List<StarsConfig.News> news = mNews;
        if (news.isEmpty()) {
            news = new ArrayList<>();
            news.add(new StarsConfig.News(getContext().getString(R.string.stars_news_empty_title),
                    getContext().getString(R.string.stars_news_empty_message), null));
        }
        for (StarsConfig.News n : news) mList.addView(makeItem(n));
    }

    private View makeItem(StarsConfig.News news) {
        Context context = getContext();
        FrameLayout item = new FrameLayout(context);
        item.setPadding(px(62), px(15), px(5), px(14));

        View dot = new View(context);
        dot.setBackgroundResource(R.drawable.stars_news_dot);
        FrameLayout.LayoutParams dotParams = new FrameLayout.LayoutParams(px(20), px(20));
        dotParams.leftMargin = px(14) - px(62);
        dotParams.topMargin = px(19) - px(15);
        item.setClipToPadding(false);
        item.addView(dot, dotParams);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(makeText(news.title, mTitleFont, 23, R.color.stars_yellow, 1));
        if (!news.message.isEmpty()) {
            texts.addView(makeText(news.message, mTextFont, 18.5f, R.color.stars_text_soft, 2));
        }
        item.addView(texts);

        if (news.link != null) {
            item.setBackgroundResource(R.drawable.stars_news_item);
            item.setOnClickListener(v -> {
                try {
                    getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(news.link)));
                } catch (Exception ignored) {}
            });
        }
        return item;
    }

    private TextView makeText(String text, Typeface font, float size, int color, int lines) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTypeface(font);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * K * mScale);
        t.setTextColor(ContextCompat.getColor(getContext(), color));
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1.1f);
        t.setShadowLayer(4, 0, 2, 0x66140428);
        return t;
    }
}
