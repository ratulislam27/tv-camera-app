package com.ratul.cameras.rtsp;

import java.io.ByteArrayOutputStream;

/**
 * Turns RTP payloads (RFC 6184 for H.264, RFC 7798 for H.265) into whole access units
 * in Annex B form (each NAL unit prefixed with 00 00 00 01), which is what MediaCodec wants.
 */
public final class Depacketizer {

    public interface Sink {
        /** A complete picture. {@code keyFrame} is true for IDR/IRAP pictures. */
        void onAccessUnit(byte[] annexB, long rtpTimestamp, boolean keyFrame);

        /** A parameter set (SPS/PPS/VPS) seen in the stream, without start code. */
        void onParameterSet(byte[] nal);
    }

    private static final byte[] START_CODE = {0, 0, 0, 1};

    private final boolean hevc;
    private final Sink sink;

    private final ByteArrayOutputStream au = new ByteArrayOutputStream(256 * 1024);
    private boolean auKey;
    private boolean auBroken;
    private long auTimestamp = -1;

    private final ByteArrayOutputStream fragment = new ByteArrayOutputStream(256 * 1024);
    private boolean inFragment;

    private int lastSeq = -1;
    private boolean waitForKeyFrame = true;

    public Depacketizer(boolean hevc, Sink sink) {
        this.hevc = hevc;
        this.sink = sink;
    }

    /** Call for every RTP packet of the video track, in arrival order. */
    public void onRtp(byte[] buf, int off, int len, int seq, long timestamp, boolean marker) {
        boolean gap = lastSeq >= 0 && seq != ((lastSeq + 1) & 0xFFFF);
        lastSeq = seq;
        if (gap) {
            // Lost packets: whatever we were building is damaged, and so may be the next picture.
            inFragment = false;
            fragment.reset();
            auBroken = true;
        }

        if (auTimestamp != -1 && timestamp != auTimestamp) {
            flush(); // the camera skipped the marker bit; the timestamp change ends the picture
            if (gap) auBroken = true;
        }
        auTimestamp = timestamp;

        if (len > 0) {
            if (hevc) handleH265(buf, off, len); else handleH264(buf, off, len);
        }
        if (marker) flush();
    }

    // ---------------------------------------------------------------- H.264

    private void handleH264(byte[] b, int off, int len) {
        int type = b[off] & 0x1F;
        if (type >= 1 && type <= 23) {
            nal(b, off, len);
        } else if (type == 24) { // STAP-A
            int p = off + 1;
            int end = off + len;
            while (p + 2 <= end) {
                int size = ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
                p += 2;
                if (size == 0 || p + size > end) break;
                nal(b, p, size);
                p += size;
            }
        } else if (type == 28) { // FU-A
            if (len < 2) return;
            int fuHeader = b[off + 1] & 0xFF;
            boolean start = (fuHeader & 0x80) != 0;
            boolean end = (fuHeader & 0x40) != 0;
            if (start) {
                fragment.reset();
                fragment.write((b[off] & 0xE0) | (fuHeader & 0x1F));
                inFragment = true;
            }
            if (!inFragment) return;
            fragment.write(b, off + 2, len - 2);
            if (end) {
                byte[] n = fragment.toByteArray();
                fragment.reset();
                inFragment = false;
                nal(n, 0, n.length);
            }
        }
        // STAP-B, MTAP and FU-B are not used by IP cameras and are ignored.
    }

    // ---------------------------------------------------------------- H.265

    private void handleH265(byte[] b, int off, int len) {
        if (len < 3) return;
        int type = (b[off] >> 1) & 0x3F;
        if (type == 48) { // aggregation packet
            int p = off + 2;
            int end = off + len;
            while (p + 2 <= end) {
                int size = ((b[p] & 0xFF) << 8) | (b[p + 1] & 0xFF);
                p += 2;
                if (size == 0 || p + size > end) break;
                nal(b, p, size);
                p += size;
            }
        } else if (type == 49) { // fragmentation unit
            int fuHeader = b[off + 2] & 0xFF;
            boolean start = (fuHeader & 0x80) != 0;
            boolean end = (fuHeader & 0x40) != 0;
            int nalType = fuHeader & 0x3F;
            if (start) {
                fragment.reset();
                fragment.write((b[off] & 0x81) | (nalType << 1));
                fragment.write(b[off + 1]);
                inFragment = true;
            }
            if (!inFragment) return;
            fragment.write(b, off + 3, len - 3);
            if (end) {
                byte[] n = fragment.toByteArray();
                fragment.reset();
                inFragment = false;
                nal(n, 0, n.length);
            }
        } else if (type < 48) {
            nal(b, off, len);
        }
    }

    // ---------------------------------------------------------------- common

    private void nal(byte[] b, int off, int len) {
        if (len <= 0) return;
        int type = hevc ? (b[off] >> 1) & 0x3F : b[off] & 0x1F;
        boolean paramSet = hevc ? (type >= 32 && type <= 34) : (type == 7 || type == 8);
        boolean key = hevc ? (type >= 16 && type <= 21) : type == 5;
        if (paramSet) {
            byte[] copy = new byte[len];
            System.arraycopy(b, off, copy, 0, len);
            sink.onParameterSet(copy);
        }
        if (key) auKey = true;
        au.write(START_CODE, 0, START_CODE.length);
        au.write(b, off, len);
    }

    private void flush() {
        if (au.size() > 0) {
            if (auBroken) {
                waitForKeyFrame = true; // skip damaged pictures until the next key frame
            }
            if (auKey && !auBroken) waitForKeyFrame = false;
            if (!waitForKeyFrame && !auBroken) {
                sink.onAccessUnit(au.toByteArray(), auTimestamp, auKey);
            }
        }
        au.reset();
        auKey = false;
        auBroken = false;
    }
}
