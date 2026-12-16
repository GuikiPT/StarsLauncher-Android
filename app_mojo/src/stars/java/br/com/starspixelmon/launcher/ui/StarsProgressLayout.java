package br.com.starspixelmon.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.kdt.mcgui.ProgressLayout;

import java.util.ArrayList;
import java.util.List;

import git.artdeell.mojo.R;
import git.artdeell.mojo.progresskeeper.ProgressKeeper;
import git.artdeell.mojo.progresskeeper.ProgressListener;

/**
 * Download progress as one bar along the bottom of the screen: the current task's text and how
 * far it is, filled in yellow. Replaces Mojo's "N tarefas em andamento" box, which only showed
 * the progress after a tap. With more than one task, the oldest is shown, with "+N".
 */
public class StarsProgressLayout extends ProgressLayout {
    private final List<Task> mTasks = new ArrayList<>();
    private final Bar mBar;

    public StarsProgressLayout(@NonNull Context context) {
        this(context, null);
    }

    public StarsProgressLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        // Mojo's box (spinner, task count, arrow, list) is replaced by the bar.
        removeAllViews();
        setBackground(null);
        setPadding(0, 0, 0, 0);
        setOnClickListener(null);
        setClickable(true); // touches on the bar don't reach the screen below
        mBar = new Bar(context);
        addView(mBar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    /** One of Mojo's progress keys (download game, unpack Java, modpack...). */
    private final class Task implements ProgressListener {
        final String key;
        int progress;
        String text = "";
        boolean active;

        Task(String key) {
            this.key = key;
        }

        @Override
        public void onProgressStarted() {
            post(() -> setActive(this, true));
        }

        @Override
        public void onProgressUpdated(int progress, int resid, Object... va) {
            String text = null;
            if (resid != -1) text = getContext().getString(resid, va);
            else if (va.length > 0 && va[0] != null) text = String.valueOf(va[0]);
            String finalText = text;
            post(() -> {
                this.progress = progress;
                if (finalText != null) this.text = finalText;
                setActive(this, true);
            });
        }

        @Override
        public void onProgressEnded() {
            post(() -> setActive(this, false));
        }
    }

    private final List<Task> mObserved = new ArrayList<>();

    /**
     * Starts a task with its text. Mojo's ProgressKeeper only says "started" on a task's first
     * submit and drops its text and progress, so a task set once showed an empty "0%" bar.
     */
    public static void start(String progressKey, int progress, String text) {
        com.kdt.mcgui.ProgressLayout.setProgress(progressKey, progress, text);
        com.kdt.mcgui.ProgressLayout.setProgress(progressKey, progress, text);
    }

    /**
     * The Stars tasks, shown with Mojo's: the launcher screen only asks for Mojo's own keys, so
     * looking for, downloading and installing an update and switching Modo batata never showed.
     */
    private static final String[] STARS_KEYS = {"stars_update_check", "stars_update", "stars_lite_switch"};

    @Override
    public void observe(String progressKey) {
        if (mObserved.isEmpty()) {
            for (String key : STARS_KEYS) add(key);
        }
        add(progressKey);
    }

    private void add(String progressKey) {
        Task task = new Task(progressKey);
        mObserved.add(task);
        ProgressKeeper.addListener(progressKey, task);
    }

    @Override
    public void cleanUpObservers() {
        for (Task task : mObserved) ProgressKeeper.removeListener(task.key, task);
        mObserved.clear();
    }

    @Override
    public boolean onUpdateTaskCount(int tc) {
        post(() -> setVisibility(tc > 0 ? VISIBLE : GONE));
        return false;
    }

    @Override
    public void onClick(View v) {
        // Mojo's box opened a list on tap; the bar already shows everything.
    }

    private void setActive(Task task, boolean active) {
        if (active && !task.active) mTasks.add(task);
        if (!active) mTasks.remove(task);
        task.active = active;
        mBar.invalidate();
    }

    /** The bar itself: purple track, yellow fill, text that stays readable on both. */
    private final class Bar extends View {
        private final Paint mTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mText = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final Path mClip = new Path();

        Bar(Context context) {
            super(context);
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setColor(0xFFC64FD5);
            mText.setTypeface(ResourcesCompat.getFont(context, R.font.avenir_heavy));
            mText.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            mTrack.setShader(new LinearGradient(0, 0, 0, h,
                    getColor(R.color.stars_panel_top), getColor(R.color.stars_panel_bottom), Shader.TileMode.CLAMP));
            mFill.setShader(new LinearGradient(0, 0, 0, h,
                    getColor(R.color.stars_yellow), getColor(R.color.stars_yellow_deep), Shader.TileMode.CLAMP));
            mStroke.setStrokeWidth(Math.max(2f, h * 0.06f));
            mText.setTextSize(h * 0.44f);
        }

        private int getColor(int id) {
            return ResourcesCompat.getColor(getResources(), id, null);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (mTasks.isEmpty()) return;
            Task task = mTasks.get(0);
            int pct = Math.max(0, Math.min(100, task.progress));

            float inset = mStroke.getStrokeWidth() / 2f;
            mRect.set(inset, inset, getWidth() - inset, getHeight() - inset);
            float r = mRect.height() / 2f;
            canvas.drawRoundRect(mRect, r, r, mTrack);

            // Yellow fill, clipped to the bar's rounded shape.
            mClip.reset();
            mClip.addRoundRect(mRect, r, r, Path.Direction.CW);
            float fillEnd = mRect.left + mRect.width() * pct / 100f;
            canvas.save();
            canvas.clipPath(mClip);
            canvas.drawRect(mRect.left, mRect.top, fillEnd, mRect.bottom, mFill);
            canvas.restore();
            canvas.drawRoundRect(mRect, r, r, mStroke);

            String label = task.text;
            if (task.progress >= 0) label = label.isEmpty() ? pct + "%" : label + "  ·  " + pct + "%";
            if (mTasks.size() > 1) label = label + "  (+" + (mTasks.size() - 1) + ")";
            float maxWidth = mRect.width() - 2 * r;
            if (mText.measureText(label) > maxWidth) {
                int n = mText.breakText(label, true, maxWidth - mText.measureText("…"), null);
                label = label.substring(0, Math.max(0, n)) + "…";
            }
            float x = getWidth() / 2f;
            float y = getHeight() / 2f - (mText.descent() + mText.ascent()) / 2f;

            // Dark text over the yellow part, white over the purple part.
            canvas.save();
            canvas.clipRect(0, 0, fillEnd, getHeight());
            mText.setColor(getColor(R.color.stars_ink));
            canvas.drawText(label, x, y, mText);
            canvas.restore();
            canvas.save();
            canvas.clipRect(fillEnd, 0, getWidth(), getHeight());
            mText.setColor(0xFFFFFFFF);
            canvas.drawText(label, x, y, mText);
            canvas.restore();
        }
    }
}
