package com.ratul.cameras.player;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import com.ratul.cameras.data.Camera;
import com.ratul.cameras.rtsp.RtspClient;
import com.ratul.cameras.rtsp.Sdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Plays one camera onto a Surface and keeps it playing: if the camera drops, Wi-Fi blips
 * or the picture freezes, it reconnects by itself, waiting a little longer each time.
 */
public final class StreamPlayer {

    public static final int STATE_CONNECTING = 0;
    public static final int STATE_PLAYING = 1;
    public static final int STATE_RECONNECTING = 2;
    public static final int STATE_WRONG_PASSWORD = 3;
    public static final int STATE_OFFLINE = 4;

    public interface Callback {
        void onStateChanged(int state);

        void onVideoSize(int width, int height);
    }

    private static final int NETWORK_TIMEOUT_MS = 8000;
    private static final long FROZEN_PICTURE_MS = 10000;

    private final Camera camera;
    private final String path;
    private final Surface surface;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile boolean stopped;
    private volatile RtspClient client;
    private Thread worker;
    private int lastPostedState = -1;

    public StreamPlayer(Camera camera, String path, Surface surface, Callback callback) {
        this.camera = camera;
        this.path = path;
        this.surface = surface;
        this.callback = callback;
    }

    public void start() {
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "camera-" + camera.displayName());
        worker.start();
    }

    /** Stops playback. Waits briefly so the decoder lets go of the surface before it is destroyed. */
    public void release() {
        requestStop();
        awaitStop();
    }

    /** Asks the player to stop without waiting. Use with {@link #awaitStop()} to stop many at once. */
    public void requestStop() {
        stopped = true;
        RtspClient c = client;
        if (c != null) c.stop();
        Thread w = worker;
        if (w != null) w.interrupt();
    }

    public void awaitStop() {
        Thread w = worker;
        if (w != null) {
            try {
                w.join(800);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void loop() {
        int failures = 0;
        while (!stopped) {
            postState(failures == 0 ? STATE_CONNECTING : STATE_RECONNECTING);
            Decoder decoder = new Decoder();
            boolean wrongPassword = false;
            try {
                RtspClient c = new RtspClient(camera.host, camera.port, path, camera.username, camera.password);
                client = c;
                if (stopped) break;
                c.play(NETWORK_TIMEOUT_MS, decoder);
            } catch (RtspClient.AuthException e) {
                wrongPassword = true;
            } catch (IOException e) {
                // falls through to the retry below
            } catch (RuntimeException e) {
                // decoder trouble; start over with a fresh one
            } finally {
                decoder.release();
                client = null;
            }
            if (stopped) break;

            if (decoder.framesShown > 0) failures = 0; // it had been working; retry quickly
            failures++;
            long waitMs;
            if (wrongPassword) {
                postState(STATE_WRONG_PASSWORD);
                waitMs = 30000;
            } else {
                if (failures >= 3) postState(STATE_OFFLINE);
                waitMs = Math.min(15000L, 1000L << Math.min(failures - 1, 4));
            }
            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private void postState(final int state) {
        if (state == lastPostedState) return;
        lastPostedState = state;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!stopped) callback.onStateChanged(state);
            }
        });
    }

    private void postSize(final int w, final int h) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!stopped) callback.onVideoSize(w, h);
            }
        });
    }

    /** Feeds pictures straight into the hardware decoder and shows each one as soon as it is ready. */
    private final class Decoder implements RtspClient.Listener {
        private String mime;
        private int hintWidth;
        private int hintHeight;
        private byte[] vps;
        private byte[] sps;
        private byte[] pps;
        private boolean paramsChanged;
        private MediaCodec codec;
        private boolean waitingForKeyFrame = true;
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long framesShown;
        private long lastShownAt;
        private long startedAt;

        @Override
        public void onStreamReady(Sdp.VideoTrack track) {
            mime = "H265".equals(track.codec) ? "video/hevc" : "video/avc";
            hintWidth = track.width;
            hintHeight = track.height;
            startedAt = SystemClock.elapsedRealtime();
        }

        @Override
        public void onParameterSet(byte[] nal) {
            boolean hevc = "video/hevc".equals(mime);
            int type = hevc ? (nal[0] >> 1) & 0x3F : nal[0] & 0x1F;
            if (hevc) {
                if (type == 32) vps = swap(vps, nal);
                else if (type == 33) sps = swap(sps, nal);
                else if (type == 34) pps = swap(pps, nal);
            } else {
                if (type == 7) sps = swap(sps, nal);
                else if (type == 8) pps = swap(pps, nal);
            }
        }

        private byte[] swap(byte[] old, byte[] fresh) {
            if (old != null && !Arrays.equals(old, fresh) && codec != null) paramsChanged = true;
            return fresh;
        }

        @Override
        public void onAccessUnit(byte[] au, long timestampUs, boolean keyFrame) {
            if (stopped) throw new IllegalStateException("stopped");
            checkFrozen();
            if (paramsChanged && keyFrame) {
                // The camera changed resolution or quality; start a fresh decoder.
                releaseCodec();
                paramsChanged = false;
            }
            if (codec == null) {
                if (!keyFrame || sps == null) return;
                if ("video/hevc".equals(mime) && (vps == null || pps == null)) return;
                if ("video/avc".equals(mime) && pps == null) return;
                configure();
                waitingForKeyFrame = true;
            }
            if (waitingForKeyFrame && !keyFrame) return;

            int index = codec.dequeueInputBuffer(100_000);
            if (index < 0) {
                waitingForKeyFrame = true; // decoder is behind; skip to the next key frame
                drain();
                return;
            }
            ByteBuffer buffer = inputBuffer(index);
            if (buffer.capacity() < au.length) {
                codec.queueInputBuffer(index, 0, 0, timestampUs, 0);
                waitingForKeyFrame = true;
                return;
            }
            buffer.clear();
            buffer.put(au);
            codec.queueInputBuffer(index, 0, au.length, timestampUs, 0);
            waitingForKeyFrame = false;
            drain();
        }

        private void checkFrozen() {
            long now = SystemClock.elapsedRealtime();
            long since = framesShown > 0 ? lastShownAt : startedAt;
            if (since > 0 && now - since > FROZEN_PICTURE_MS) {
                throw new IllegalStateException("picture froze");
            }
        }

        @SuppressWarnings("deprecation")
        private ByteBuffer inputBuffer(int index) {
            if (Build.VERSION.SDK_INT >= 21) return codec.getInputBuffer(index);
            return codec.getInputBuffers()[index];
        }

        private void drain() {
            while (true) {
                int out = codec.dequeueOutputBuffer(info, 0);
                if (out >= 0) {
                    boolean render = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0;
                    codec.releaseOutputBuffer(out, render);
                    if (render) {
                        framesShown++;
                        lastShownAt = SystemClock.elapsedRealtime();
                        if (framesShown == 1) postState(STATE_PLAYING);
                    }
                } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = codec.getOutputFormat();
                    int w = f.getInteger(MediaFormat.KEY_WIDTH);
                    int h = f.getInteger(MediaFormat.KEY_HEIGHT);
                    if (f.containsKey("crop-left") && f.containsKey("crop-right")) {
                        w = f.getInteger("crop-right") - f.getInteger("crop-left") + 1;
                    }
                    if (f.containsKey("crop-top") && f.containsKey("crop-bottom")) {
                        h = f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1;
                    }
                    postSize(w, h);
                } else if (out == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    return;
                }
                // INFO_OUTPUT_BUFFERS_CHANGED needs nothing on API 21+
            }
        }

        private void configure() {
            int w = hintWidth > 0 ? hintWidth : 1920;
            int h = hintHeight > 0 ? hintHeight : 1080;
            try {
                codec = MediaCodec.createDecoderByType(mime);
            } catch (IOException e) {
                throw new IllegalStateException("No decoder for " + mime);
            }
            MediaFormat format = baseFormat(w, h);
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    MediaFormat lowLatency = baseFormat(w, h);
                    lowLatency.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
                    codec.configure(lowLatency, surface, null, 0);
                    codec.start();
                    return;
                } catch (RuntimeException e) {
                    codec.reset();
                }
            }
            codec.configure(format, surface, null, 0);
            codec.start();
        }

        private MediaFormat baseFormat(int w, int h) {
            MediaFormat f = MediaFormat.createVideoFormat(mime, w, h);
            if ("video/hevc".equals(mime)) {
                f.setByteBuffer("csd-0", ByteBuffer.wrap(join(vps, sps, pps)));
            } else {
                f.setByteBuffer("csd-0", ByteBuffer.wrap(join(sps)));
                f.setByteBuffer("csd-1", ByteBuffer.wrap(join(pps)));
            }
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024);
            if (Build.VERSION.SDK_INT >= 23) f.setInteger(MediaFormat.KEY_PRIORITY, 0);
            return f;
        }

        private byte[] join(byte[]... nals) {
            int total = 0;
            for (byte[] n : nals) total += 4 + n.length;
            byte[] out = new byte[total];
            int p = 0;
            for (byte[] n : nals) {
                out[p + 3] = 1;
                p += 4;
                System.arraycopy(n, 0, out, p, n.length);
                p += n.length;
            }
            return out;
        }

        private void releaseCodec() {
            if (codec == null) return;
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                codec.release();
            } catch (RuntimeException ignored) {
            }
            codec = null;
        }

        void release() {
            releaseCodec();
        }
    }
}
