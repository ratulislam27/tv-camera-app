package com.ratul.cameras.data;

/** One Tapo camera as the user set it up. */
public final class Camera {
    public String id;
    public String name;
    public String host;
    public int port = 554;
    public String username;
    public String password;

    /** Path for the main (HD) stream on Tapo cameras. */
    public static final String STREAM_HD = "/stream1";
    /** Path for the sub (SD) stream on Tapo cameras. */
    public static final String STREAM_SD = "/stream2";

    public String displayName() {
        if (name != null && name.trim().length() > 0) return name.trim();
        return host;
    }

    /** Accepts "192.168.1.20" or "192.168.1.20:8554". */
    public void setAddress(String input) {
        String s = input == null ? "" : input.trim();
        if (s.startsWith("rtsp://")) s = s.substring(7);
        int slash = s.indexOf('/');
        if (slash >= 0) s = s.substring(0, slash);
        int at = s.lastIndexOf('@');
        if (at >= 0) s = s.substring(at + 1);
        int colon = s.lastIndexOf(':');
        port = 554;
        if (colon > 0) {
            try {
                port = Integer.parseInt(s.substring(colon + 1));
            } catch (NumberFormatException ignored) {
                port = 554;
            }
            s = s.substring(0, colon);
        }
        host = s;
    }

    public String address() {
        if (host == null) return "";
        return port == 554 ? host : host + ":" + port;
    }
}
