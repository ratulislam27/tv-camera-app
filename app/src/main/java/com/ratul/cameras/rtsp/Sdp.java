package com.ratul.cameras.rtsp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads the video track out of an RTSP DESCRIBE answer. */
public final class Sdp {

    public static final class VideoTrack {
        public String codec;          // "H264" or "H265"
        public int payloadType = -1;
        public int clockRate = 90000;
        public String control;        // track control attribute, may be relative
        public final List<byte[]> parameterSets = new ArrayList<byte[]>(); // raw NAL units, no start codes
        public int width;             // 0 when the SDP doesn't say
        public int height;
    }

    private Sdp() {}

    /** Returns the first H.264/H.265 video track, or null when there is none. */
    public static VideoTrack parseVideo(String sdp) {
        VideoTrack track = null;
        boolean inVideo = false;
        String[] lines = sdp.split("\r?\n");
        List<VideoTrack> found = new ArrayList<VideoTrack>();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.startsWith("m=")) {
                inVideo = line.startsWith("m=video");
                if (inVideo) {
                    track = new VideoTrack();
                    String[] parts = line.split(" ");
                    if (parts.length >= 4) {
                        try {
                            track.payloadType = Integer.parseInt(parts[3]);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    found.add(track);
                } else {
                    track = null;
                }
                continue;
            }
            if (!inVideo || track == null) continue;

            if (line.startsWith("a=rtpmap:")) {
                // a=rtpmap:96 H264/90000
                String rest = line.substring(9);
                int sp = rest.indexOf(' ');
                if (sp < 0) continue;
                String enc = rest.substring(sp + 1);
                String[] encParts = enc.split("/");
                String name = encParts[0].toUpperCase(Locale.US);
                if (name.equals("HEVC")) name = "H265";
                track.codec = name;
                if (encParts.length > 1) {
                    try {
                        track.clockRate = Integer.parseInt(encParts[1].trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            } else if (line.startsWith("a=fmtp:")) {
                String rest = line.substring(7);
                int sp = rest.indexOf(' ');
                if (sp < 0) continue;
                String[] params = rest.substring(sp + 1).split(";");
                List<byte[]> vps = new ArrayList<byte[]>();
                List<byte[]> sps = new ArrayList<byte[]>();
                List<byte[]> pps = new ArrayList<byte[]>();
                for (String p : params) {
                    int eq = p.indexOf('=');
                    if (eq < 0) continue;
                    String key = p.substring(0, eq).trim().toLowerCase(Locale.US);
                    String value = p.substring(eq + 1).trim();
                    if (key.equals("sprop-parameter-sets")) {
                        for (String set : value.split(",")) {
                            byte[] nal = Base64Lite.decode(set);
                            if (nal.length > 0) {
                                int type = nal[0] & 0x1F;
                                if (type == 7) sps.add(nal); else pps.add(nal);
                            }
                        }
                    } else if (key.equals("sprop-vps")) {
                        addAll(vps, value);
                    } else if (key.equals("sprop-sps")) {
                        addAll(sps, value);
                    } else if (key.equals("sprop-pps")) {
                        addAll(pps, value);
                    }
                }
                track.parameterSets.addAll(vps);
                track.parameterSets.addAll(sps);
                track.parameterSets.addAll(pps);
            } else if (line.startsWith("a=control:")) {
                track.control = line.substring(10).trim();
            } else if (line.startsWith("a=framesize:")) {
                // a=framesize:96 1920-1080
                String[] parts = line.split(" ");
                if (parts.length > 1) setSize(track, parts[1], '-');
            } else if (line.startsWith("a=x-dimensions:")) {
                setSize(track, line.substring(15).trim(), ',');
            }
        }
        for (VideoTrack t : found) {
            if ("H264".equals(t.codec) || "H265".equals(t.codec)) return t;
        }
        return null;
    }

    private static void addAll(List<byte[]> list, String value) {
        for (String s : value.split(",")) {
            byte[] nal = Base64Lite.decode(s);
            if (nal.length > 0) list.add(nal);
        }
    }

    private static void setSize(VideoTrack t, String s, char sep) {
        int i = s.indexOf(sep);
        if (i < 0) return;
        try {
            t.width = Integer.parseInt(s.substring(0, i).trim());
            t.height = Integer.parseInt(s.substring(i + 1).trim());
        } catch (NumberFormatException ignored) {
        }
    }
}
