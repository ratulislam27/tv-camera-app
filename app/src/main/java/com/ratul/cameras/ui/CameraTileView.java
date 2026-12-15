package com.ratul.cameras.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.ratul.cameras.R;
import com.ratul.cameras.data.Camera;
import com.ratul.cameras.player.StreamPlayer;

/**
 * One live camera. Used as a rounded tile in the grid and edge to edge in full screen.
 * Starts its stream when it is on screen and active, and stops it otherwise.
 */
public class CameraTileView extends FrameLayout implements TextureView.SurfaceTextureListener, StreamPlayer.Callback {

    private final boolean fullScreen;
    private final TextureView video;
    private final LinearLayout placeholder;
    private final ProgressBar spinner;
    private final ImageView placeholderIcon;
    private final TextView placeholderText;
    private final LinearLayout label;
    private final View liveDot;
    private final TextView nameText;
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringRect = new RectF();
    private final float radius;

    private Camera camera;
    private String streamPath = Camera.STREAM_SD;
    private boolean active;
    private Surface surface;
    private StreamPlayer player;
    private int videoW;
    private int videoH;
    private int state = -1;

    public CameraTileView(Context c, boolean fullScreen) {
        super(c);
        this.fullScreen = fullScreen;
        radius = fullScreen ? 0 : Ui.dp(c, 16);
        setBackgroundColor(fullScreen ? 0xFF000000 : Ui.SURFACE);
        setWillNotDraw(false);

        if (!fullScreen) {
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            setClipToOutline(true);
            setFocusable(true);
            setClickable(true);
        }

        video = new TextureView(c);
        video.setSurfaceTextureListener(this);
        video.setOpaque(false);
        addView(video, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Shown until the first picture arrives, and whenever the camera can't be reached.
        placeholder = new LinearLayout(c);
        placeholder.setOrientation(LinearLayout.VERTICAL);
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setBackgroundColor(fullScreen ? 0xFF000000 : Ui.SURFACE);
        int pad = Ui.dp(c, 16);
        placeholder.setPadding(pad, pad, pad, pad);
        spinner = new ProgressBar(c);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(Ui.tint(Ui.ON_SURFACE_VARIANT));
        int sp = Ui.dp(c, fullScreen ? 40 : 28);
        placeholder.addView(spinner, new LinearLayout.LayoutParams(sp, sp));
        placeholderIcon = new ImageView(c);
        placeholderIcon.setImageResource(R.drawable.ic_videocam_off);
        placeholderIcon.setImageTintList(Ui.tint(Ui.ON_SURFACE_VARIANT));
        int ic = Ui.dp(c, fullScreen ? 40 : 28);
        placeholder.addView(placeholderIcon, new LinearLayout.LayoutParams(ic, ic));
        placeholderText = Ui.text(c, fullScreen ? 18 : 14, Ui.ON_SURFACE_VARIANT, false);
        placeholderText.setGravity(Gravity.CENTER);
        placeholderText.setMaxLines(3);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(c, 12);
        placeholder.addView(placeholderText, tl);
        addView(placeholder, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Name in the lower left corner over a soft shadow so it reads on any picture.
        label = new LinearLayout(c);
        label.setOrientation(LinearLayout.HORIZONTAL);
        label.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        GradientDrawable scrim = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x99000000, 0x00000000});
        label.setBackground(scrim);
        int lp = Ui.dp(c, fullScreen ? 48 : 16);
        label.setPadding(lp, Ui.dp(c, fullScreen ? 48 : 28), lp, Ui.dp(c, fullScreen ? 36 : 14));
        liveDot = new View(c);
        liveDot.setBackground(Ui.rounded(Ui.LIVE, Ui.dp(c, 4)));
        int dot = Ui.dp(c, 8);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dot, dot);
        dl.rightMargin = Ui.dp(c, 10);
        label.addView(liveDot, dl);
        nameText = Ui.text(c, fullScreen ? 22 : 16, 0xFFFFFFFF, true);
        nameText.setSingleLine(true);
        nameText.setShadowLayer(Ui.dp(c, 4), 0, 0, 0x66000000);
        label.addView(nameText);
        addView(label, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(Ui.dp(c, 3));
        ringPaint.setColor(Ui.FOCUS);

        showState(StreamPlayer.STATE_CONNECTING);
    }

    public void bind(Camera camera, String streamPath) {
        boolean changed = this.camera == null || !camera.id.equals(this.camera.id)
                || !streamPath.equals(this.streamPath);
        this.camera = camera;
        this.streamPath = streamPath;
        nameText.setText(camera.displayName());
        setContentDescription(camera.displayName());
        if (changed && player != null) {
            stopPlayer();
            showState(StreamPlayer.STATE_CONNECTING);
            maybeStart();
        }
    }

    public Camera camera() {
        return camera;
    }

    public void setShowName(boolean show) {
        label.setVisibility(show ? VISIBLE : GONE);
    }

    /** Fades the name in or out (used by full screen). */
    public void setLabelVisible(boolean visible) {
        label.animate().alpha(visible ? 1f : 0f).setDuration(300).start();
    }

    public void setActive(boolean active) {
        if (this.active == active) return;
        this.active = active;
        if (active) maybeStart(); else stopPlayer();
    }

    /** Lets a screen stop many tiles at once without waiting for each in turn. */
    public StreamPlayer detachPlayer() {
        active = false;
        StreamPlayer p = player;
        player = null;
        if (p != null) p.requestStop();
        return p;
    }

    private void maybeStart() {
        if (!active || surface == null || camera == null || player != null) return;
        videoW = 0;
        videoH = 0;
        player = new StreamPlayer(camera, streamPath, surface, this);
        player.start();
    }

    private void stopPlayer() {
        StreamPlayer p = player;
        player = null;
        if (p != null) p.release();
    }

    // ------------------------------------------------------------- surface

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        surface = new Surface(st);
        maybeStart();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
        applyTransform();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        stopPlayer();
        if (surface != null) {
            surface.release();
            surface = null;
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
    }

    // ------------------------------------------------------------- player callbacks

    @Override
    public void onStateChanged(int newState) {
        showState(newState);
    }

    @Override
    public void onVideoSize(int width, int height) {
        videoW = width;
        videoH = height;
        applyTransform();
    }

    private void showState(int s) {
        state = s;
        boolean playing = s == StreamPlayer.STATE_PLAYING;
        if (playing) {
            placeholder.animate().alpha(0f).setDuration(250).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (state == StreamPlayer.STATE_PLAYING) placeholder.setVisibility(GONE);
                }
            }).start();
        } else {
            placeholder.animate().cancel();
            placeholder.setAlpha(1f);
            placeholder.setVisibility(VISIBLE);
        }
        boolean busy = s == StreamPlayer.STATE_CONNECTING || s == StreamPlayer.STATE_RECONNECTING;
        spinner.setVisibility(busy ? VISIBLE : GONE);
        placeholderIcon.setVisibility(busy || playing ? GONE : VISIBLE);
        switch (s) {
            case StreamPlayer.STATE_CONNECTING:
                placeholderText.setText("Connecting");
                break;
            case StreamPlayer.STATE_RECONNECTING:
                placeholderText.setText("Reconnecting");
                break;
            case StreamPlayer.STATE_WRONG_PASSWORD:
                placeholderText.setText("Check the camera account username and password");
                break;
            case StreamPlayer.STATE_OFFLINE:
                placeholderText.setText("Can't reach this camera. Still trying.");
                break;
            default:
                placeholderText.setText("");
        }
        int dotColor = playing ? Ui.LIVE : (busy ? Ui.WARNING : Ui.ERROR_STRONG);
        liveDot.setBackground(Ui.rounded(dotColor, Ui.dp(getContext(), 4)));
    }

    /** Shows the whole picture without stretching it. */
    private void applyTransform() {
        int vw = video.getWidth();
        int vh = video.getHeight();
        if (videoW <= 0 || videoH <= 0 || vw == 0 || vh == 0) return;
        float viewRatio = (float) vw / vh;
        float videoRatio = (float) videoW / videoH;
        float sx = 1f;
        float sy = 1f;
        if (Math.abs(viewRatio - videoRatio) > 0.01f) {
            if (videoRatio > viewRatio) sy = viewRatio / videoRatio; else sx = videoRatio / viewRatio;
        }
        Matrix m = new Matrix();
        m.setScale(sx, sy, vw / 2f, vh / 2f);
        video.setTransform(m);
        video.invalidate();
    }

    // ------------------------------------------------------------- focus ring

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        if (fullScreen) return;
        Ui.focusScale(this, focused, 1.04f);
        setTranslationZ(focused ? Ui.dp(getContext(), 12) : 0);
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!fullScreen && isFocused()) {
            float inset = ringPaint.getStrokeWidth() / 2f;
            ringRect.set(inset, inset, getWidth() - inset, getHeight() - inset);
            canvas.drawRoundRect(ringRect, radius - inset, radius - inset, ringPaint);
        }
    }
}
