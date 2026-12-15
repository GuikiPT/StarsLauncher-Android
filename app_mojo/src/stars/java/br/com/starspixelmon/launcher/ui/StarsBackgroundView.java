package br.com.starspixelmon.launcher.ui;

import br.com.starspixelmon.launcher.core.StarsConfig;
import br.com.starspixelmon.launcher.core.StarsFiles;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;

import git.artdeell.mojo.R;

/**
 * The background: the site's image (or the built-in one) right away, then the site's video.
 * The video is big, so it is downloaded only on Wi-Fi, kept on the phone and played from there,
 * muted and looping, cropped to fill the screen like the desktop launcher.
 */
public class StarsBackgroundView extends FrameLayout implements StarsConfig.Listener,
        TextureView.SurfaceTextureListener {
    private static final String TAG = "StarsBackground";

    private final ImageView mImage;
    private final TextureView mVideoView;
    private String mImageUrl, mVideoUrl;
    private File mImageFile, mVideoFile;
    private MediaPlayer mPlayer;
    private Surface mSurface;
    private boolean mVisible;
    private int mVideoWidth, mVideoHeight;

    public StarsBackgroundView(Context context) {
        this(context, null);
    }

    public StarsBackgroundView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mVideoView = new TextureView(context);
        mVideoView.setSurfaceTextureListener(this);
        mVideoView.setOpaque(false);
        addView(mVideoView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        mImage = new ImageView(context);
        mImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mImage.setImageResource(R.drawable.stars_background);
        addView(mImage, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        View shade = new View(context);
        shade.setBackgroundResource(R.drawable.stars_shade);
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        StarsConfig.get(getContext()).addListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        StarsConfig.get(getContext()).removeListener(this);
        setVisibleOnScreen(false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        setVisibleOnScreen(visibility == VISIBLE);
    }

    private void setVisibleOnScreen(boolean visible) {
        if (visible == mVisible) return;
        mVisible = visible;
        if (visible) {
            fetchFiles();
            startVideo();
        } else {
            stopVideo();
        }
    }

    @Override
    public void onStarsConfig(StarsConfig.Data data) {
        mImageUrl = data.imageUrl;
        mVideoUrl = data.videoUrl;
        fetchFiles();
    }

    /** Uses what is saved and downloads what is missing (the video only on Wi-Fi). */
    private void fetchFiles() {
        final Context context = getContext();
        final File dir = StarsFiles.dir(context);
        final String imageUrl = mImageUrl, videoUrl = mVideoUrl;

        File image = imageUrl == null ? null : new File(dir, StarsFiles.nameFor("image", imageUrl));
        if (image != null && image.isFile()) showImage(image);
        else if (image == null) showImage(null);

        File video = videoUrl == null ? null : new File(dir, StarsFiles.nameFor("video", videoUrl));
        if (video == null || !video.equals(mVideoFile)) {
            mVideoFile = video != null && video.isFile() ? video : null;
            stopVideo();
            if (mVisible) startVideo();
        }

        StarsConfig.EXECUTOR.execute(() -> {
            StarsFiles.deleteOthers(dir, "image", image == null ? "" : image.getName());
            StarsFiles.deleteOthers(dir, "video", video == null ? "" : video.getName());
            if (image != null && StarsFiles.download(context, imageUrl, image, false)) {
                StarsConfig.MAIN.post(() -> {
                    if (imageUrl.equals(mImageUrl)) showImage(image);
                });
            }
            if (video != null && StarsFiles.download(context, videoUrl, video, true)) {
                StarsConfig.MAIN.post(() -> {
                    if (!videoUrl.equals(mVideoUrl) || video.equals(mVideoFile)) return;
                    mVideoFile = video;
                    if (mVisible) startVideo();
                });
            }
        });
    }

    private void showImage(File file) {
        if (file != null && file.equals(mImageFile)) return;
        mImageFile = file;
        if (file == null) {
            mImage.setImageResource(R.drawable.stars_background);
            return;
        }
        StarsConfig.EXECUTOR.execute(() -> {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 1;
            android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(file.getPath(), o);
            StarsConfig.MAIN.post(() -> {
                if (bitmap != null && file.equals(mImageFile)) mImage.setImageBitmap(bitmap);
            });
        });
    }

    private void startVideo() {
        if (mPlayer != null || mVideoFile == null || mSurface == null) return;
        try {
            MediaPlayer player = new MediaPlayer();
            player.setDataSource(mVideoFile.getPath());
            player.setSurface(mSurface);
            player.setLooping(true);
            player.setVolume(0, 0);
            player.setOnVideoSizeChangedListener((mp, w, h) -> {
                mVideoWidth = w;
                mVideoHeight = h;
                cropVideo();
            });
            player.setOnInfoListener((mp, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    mImage.animate().alpha(0f).setDuration(600).start();
                }
                return false;
            });
            player.setOnPreparedListener(mp -> {
                if (mp == mPlayer) mp.start();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                Log.w(TAG, "Video error " + what + "/" + extra);
                stopVideo();
                return true;
            });
            mPlayer = player;
            player.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "Video not played", e);
            stopVideo();
        }
    }

    private void stopVideo() {
        mImage.animate().cancel();
        mImage.setAlpha(1f);
        if (mPlayer == null) return;
        try {
            mPlayer.release();
        } catch (Exception ignored) {}
        mPlayer = null;
    }

    /** Scales the video to fill the view, cutting the sides (like CSS object-fit: cover). */
    private void cropVideo() {
        int vw = getWidth(), vh = getHeight();
        if (mVideoWidth == 0 || mVideoHeight == 0 || vw == 0 || vh == 0) return;
        float scale = Math.max(vw / (float) mVideoWidth, vh / (float) mVideoHeight);
        Matrix m = new Matrix();
        m.setScale(mVideoWidth * scale / vw, mVideoHeight * scale / vh, vw / 2f, vh / 2f);
        mVideoView.setTransform(m);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        cropVideo();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        mSurface = new Surface(texture);
        if (mVisible) startVideo();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        stopVideo();
        if (mSurface != null) mSurface.release();
        mSurface = null;
        return true;
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
        cropVideo();
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
}
