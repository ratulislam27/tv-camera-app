package com.ratul.cameras.rtsp;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A small RTSP client that asks the camera to send video over the same TCP connection
 * (RTP/AVP/TCP interleaved). TCP survives Wi-Fi hiccups and NAT far better than UDP.
 * Pure Java on purpose, so it can be tested on a desktop.
 */
public final class RtspClient {

    public interface Listener {
        /** Called once the camera has accepted PLAY. */
        void onStreamReady(Sdp.VideoTrack track);

        void onParameterSet(byte[] nal);

        void onAccessUnit(byte[] annexB, long timestampUs, boolean keyFrame);
    }

    /** Thrown when the camera refuses the username or password. */
    public static final class AuthException extends IOException {
        public AuthException(String msg) {
            super(msg);
        }
    }

    /** Thrown when the camera answers but has no video we can play. */
    public static final class StreamException extends IOException {
        public StreamException(String msg) {
            super(msg);
        }
    }

    private static final Charset ASCII = Charset.forName("US-ASCII");
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String USER_AGENT = "Cameras/1.0";

    private final String host;
    private final int port;
    private final String path;
    private final String user;
    private final String password;

    private volatile Socket socket;
    private volatile boolean stopped;
    private InputStream in;
    private OutputStream out;
    private int cseq = 1;
    private String session;
    private int sessionTimeoutSec = 60;
    private String authScheme;      // "Digest" or "Basic", null until the camera asks
    private String realm;
    private String nonce;
    private String opaque;
    private String qop;
    private int nonceCount;
    private boolean supportsGetParameter;

    public RtspClient(String host, int port, String path, String user, String password) {
        this.host = host;
        this.port = port;
        this.path = path.startsWith("/") ? path : "/" + path;
        this.user = user == null ? "" : user;
        this.password = password == null ? "" : password;
    }

    public String url() {
        return "rtsp://" + host + ":" + port + path;
    }

    /** Connects and checks that the camera offers playable video. Does not start the stream. */
    public Sdp.VideoTrack probe(int timeoutMs) throws IOException {
        try {
            connect(timeoutMs);
            return describe();
        } finally {
            close();
        }
    }

    /** Plays until {@link #stop()} is called or the connection fails. Blocks the calling thread. */
    public void play(int timeoutMs, Listener listener) throws IOException {
        try {
            connect(timeoutMs);
            Sdp.VideoTrack track = describe();
            String base = contentBase != null ? contentBase : url();
            String trackUrl = resolve(base, track.control);

            Response setup = request("SETUP", trackUrl,
                    header("Transport", "RTP/AVP/TCP;unicast;interleaved=0-1"));
            if (setup.status != 200) throw new IOException("SETUP failed: " + setup.status);
            String sess = setup.header("Session");
            if (sess == null) throw new IOException("Camera sent no session");
            parseSession(sess);
            int videoChannel = 0;
            String transport = setup.header("Transport");
            if (transport != null) {
                int i = transport.indexOf("interleaved=");
                if (i >= 0) {
                    String v = transport.substring(i + 12);
                    int dash = v.indexOf('-');
                    int semi = v.indexOf(';');
                    int endIdx = dash >= 0 ? dash : (semi >= 0 ? semi : v.length());
                    try {
                        videoChannel = Integer.parseInt(v.substring(0, endIdx).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }

            Response play = request("PLAY", base, header("Range", "npt=0.000-"));
            if (play.status != 200) throw new IOException("PLAY failed: " + play.status);

            listener.onStreamReady(track);
            for (byte[] ps : track.parameterSets) listener.onParameterSet(ps);
            readLoop(track, videoChannel, listener, base);
        } finally {
            close();
        }
    }

    /** Safe to call from any thread. Makes {@link #play} return. */
    public void stop() {
        stopped = true;
        // Network writes are not allowed on Android's main thread, so say goodbye on a helper thread.
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                close();
            }
        }, "rtsp-stop");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ protocol

    private String contentBase;

    private void connect(int timeoutMs) throws IOException {
        if (stopped) throw new IOException("stopped");
        Socket s = new Socket();
        socket = s;
        s.setTcpNoDelay(true);
        s.setKeepAlive(true);
        s.setReceiveBufferSize(512 * 1024);
        s.connect(new InetSocketAddress(host, port), timeoutMs);
        s.setSoTimeout(timeoutMs);
        in = new BufferedInputStream(s.getInputStream(), 64 * 1024);
        out = s.getOutputStream();
        if (stopped) throw new IOException("stopped");
    }

    private Sdp.VideoTrack describe() throws IOException {
        Response opt = request("OPTIONS", url());
        String pub = opt.header("Public");
        supportsGetParameter = pub != null && pub.toUpperCase(Locale.US).contains("GET_PARAMETER");

        Response r = request("DESCRIBE", url(), header("Accept", "application/sdp"));
        if (r.status == 401) throw new AuthException("Wrong username or password");
        if (r.status == 404) throw new StreamException("The camera has no stream at " + path);
        if (r.status != 200) throw new IOException("DESCRIBE failed: " + r.status);
        String cb = r.header("Content-Base");
        if (cb == null) cb = r.header("Content-Location");
        contentBase = cb;
        Sdp.VideoTrack track = Sdp.parseVideo(new String(r.body, UTF8));
        if (track == null) throw new StreamException("The camera offers no H.264 or H.265 video");
        return track;
    }

    private void parseSession(String value) {
        String[] parts = value.split(";");
        session = parts[0].trim();
        for (int i = 1; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.toLowerCase(Locale.US).startsWith("timeout=")) {
                try {
                    sessionTimeoutSec = Integer.parseInt(p.substring(8).trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        if (sessionTimeoutSec < 10) sessionTimeoutSec = 60;
    }

    private void readLoop(Sdp.VideoTrack track, int videoChannel, final Listener listener, String base)
            throws IOException {
        final double usPerTick = 1_000_000.0 / track.clockRate;
        Depacketizer depacketizer = new Depacketizer("H265".equals(track.codec), new Depacketizer.Sink() {
            long firstTs = -1;
            long lastRaw = -1;
            long unwrapped;

            @Override
            public void onAccessUnit(byte[] annexB, long rtpTimestamp, boolean keyFrame) {
                // Unwrap the 32-bit RTP clock so time keeps moving forward on long runs.
                if (lastRaw < 0) {
                    unwrapped = rtpTimestamp;
                } else {
                    long diff = (rtpTimestamp - lastRaw) & 0xFFFFFFFFL;
                    if (diff > 0x7FFFFFFFL) diff -= 0x100000000L;
                    unwrapped += diff;
                }
                lastRaw = rtpTimestamp;
                if (firstTs < 0) firstTs = unwrapped;
                long us = (long) ((unwrapped - firstTs) * usPerTick);
                listener.onAccessUnit(annexB, Math.max(0, us), keyFrame);
            }

            @Override
            public void onParameterSet(byte[] nal) {
                listener.onParameterSet(nal);
            }
        });

        byte[] buf = new byte[65536 + 16];
        long keepAliveEveryMs = Math.max(5_000L, sessionTimeoutSec * 1000L / 2);
        long lastKeepAlive = System.currentTimeMillis();

        while (!stopped) {
            long now = System.currentTimeMillis();
            if (now - lastKeepAlive > keepAliveEveryMs) {
                sendRequest(supportsGetParameter ? "GET_PARAMETER" : "OPTIONS",
                        supportsGetParameter ? base : url(), null);
                lastKeepAlive = now;
            }

            int first = in.read();
            if (first < 0) throw new EOFException("Camera closed the connection");
            if (first == '$') {
                int channel = readByte();
                int len = (readByte() << 8) | readByte();
                if (len > buf.length) throw new IOException("Oversized packet");
                readFully(buf, len);
                if (channel != videoChannel || len < 12) continue;
                handleRtp(buf, len, track, depacketizer);
            } else if (first == 'R') {
                // An answer to a keep-alive. Read it and move on.
                readResponseAfterFirstByte('R');
            } else {
                // Unknown byte: resynchronise by skipping until the next '$' or 'R'.
            }
        }
    }

    private static void handleRtp(byte[] b, int len, Sdp.VideoTrack track, Depacketizer d) {
        int version = (b[0] >> 6) & 0x03;
        if (version != 2) return;
        boolean padding = (b[0] & 0x20) != 0;
        boolean extension = (b[0] & 0x10) != 0;
        int csrcCount = b[0] & 0x0F;
        boolean marker = (b[1] & 0x80) != 0;
        int payloadType = b[1] & 0x7F;
        if (track.payloadType >= 0 && payloadType != track.payloadType) return;
        int seq = ((b[2] & 0xFF) << 8) | (b[3] & 0xFF);
        long ts = ((long) (b[4] & 0xFF) << 24) | ((b[5] & 0xFF) << 16) | ((b[6] & 0xFF) << 8) | (b[7] & 0xFF);
        int off = 12 + csrcCount * 4;
        if (extension) {
            if (off + 4 > len) return;
            int extLen = ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
            off += 4 + extLen * 4;
        }
        int end = len;
        if (padding && len > 0) end -= b[len - 1] & 0xFF;
        if (off >= end) return;
        d.onRtp(b, off, end - off, seq, ts, marker);
    }

    // ------------------------------------------------------------------ request/response

    private static final class Response {
        int status;
        final Map<String, List<String>> headers = new LinkedHashMap<String, List<String>>();
        byte[] body = new byte[0];

        String header(String name) {
            List<String> v = headers.get(name.toLowerCase(Locale.US));
            return v == null || v.isEmpty() ? null : v.get(0);
        }

        List<String> all(String name) {
            List<String> v = headers.get(name.toLowerCase(Locale.US));
            return v == null ? new ArrayList<String>() : v;
        }
    }

    private static Map<String, String> header(String k, String v) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put(k, v);
        return m;
    }

    private Response request(String method, String uri) throws IOException {
        return request(method, uri, null);
    }

    private Response request(String method, String uri, Map<String, String> extra) throws IOException {
        sendRequest(method, uri, extra);
        Response r = readResponse();
        if (r.status == 401 && user.length() > 0) {
            boolean firstTry = authScheme == null;
            boolean stale = false;
            for (String h : r.all("WWW-Authenticate")) {
                if (h.toLowerCase(Locale.US).contains("stale=true")) stale = true;
            }
            if (firstTry || stale) {
                chooseAuth(r);
                sendRequest(method, uri, extra);
                r = readResponse();
            }
        }
        return r;
    }

    private void chooseAuth(Response r) {
        String digest = null;
        String basic = null;
        for (String h : r.all("WWW-Authenticate")) {
            String t = h.trim();
            if (t.regionMatches(true, 0, "Digest", 0, 6)) digest = t;
            else if (t.regionMatches(true, 0, "Basic", 0, 5)) basic = t;
        }
        if (digest != null) {
            authScheme = "Digest";
            Map<String, String> p = parseAuthParams(digest.substring(6));
            realm = p.get("realm");
            nonce = p.get("nonce");
            opaque = p.get("opaque");
            String q = p.get("qop");
            qop = q != null && q.toLowerCase(Locale.US).contains("auth") ? "auth" : null;
            nonceCount = 0;
        } else if (basic != null) {
            authScheme = "Basic";
        }
    }

    static Map<String, String> parseAuthParams(String s) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            while (i < n && (s.charAt(i) == ' ' || s.charAt(i) == ',')) i++;
            int eq = s.indexOf('=', i);
            if (eq < 0) break;
            String key = s.substring(i, eq).trim().toLowerCase(Locale.US);
            i = eq + 1;
            String value;
            if (i < n && s.charAt(i) == '"') {
                int close = s.indexOf('"', i + 1);
                if (close < 0) close = n;
                value = s.substring(i + 1, close);
                i = close + 1;
            } else {
                int comma = s.indexOf(',', i);
                if (comma < 0) comma = n;
                value = s.substring(i, comma).trim();
                i = comma;
            }
            out.put(key, value);
        }
        return out;
    }

    private String authorization(String method, String uri) {
        if (authScheme == null) return null;
        if (authScheme.equals("Basic")) {
            return "Basic " + Base64Lite.encode((user + ":" + password).getBytes(UTF8));
        }
        String ha1 = md5(user + ":" + realm + ":" + password);
        String ha2 = md5(method + ":" + uri);
        StringBuilder sb = new StringBuilder("Digest ");
        sb.append("username=\"").append(user).append("\", ");
        sb.append("realm=\"").append(realm).append("\", ");
        sb.append("nonce=\"").append(nonce).append("\", ");
        sb.append("uri=\"").append(uri).append("\", ");
        if (qop != null) {
            nonceCount++;
            String nc = String.format(Locale.US, "%08x", nonceCount);
            String cnonce = randomHex(8);
            String response = md5(ha1 + ":" + nonce + ":" + nc + ":" + cnonce + ":" + qop + ":" + ha2);
            sb.append("qop=").append(qop).append(", nc=").append(nc)
                    .append(", cnonce=\"").append(cnonce).append("\", ");
            sb.append("response=\"").append(response).append("\"");
        } else {
            sb.append("response=\"").append(md5(ha1 + ":" + nonce + ":" + ha2)).append("\"");
        }
        if (opaque != null) sb.append(", opaque=\"").append(opaque).append("\"");
        return sb.toString();
    }

    private void sendRequest(String method, String uri, Map<String, String> extra) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(method).append(' ').append(uri).append(" RTSP/1.0\r\n");
        sb.append("CSeq: ").append(cseq++).append("\r\n");
        sb.append("User-Agent: ").append(USER_AGENT).append("\r\n");
        String auth = authorization(method, uri);
        if (auth != null) sb.append("Authorization: ").append(auth).append("\r\n");
        if (session != null) sb.append("Session: ").append(session).append("\r\n");
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
        }
        sb.append("\r\n");
        OutputStream o = out;
        if (o == null) throw new IOException("Not connected");
        synchronized (this) {
            o.write(sb.toString().getBytes(UTF8));
            o.flush();
        }
    }

    private Response readResponse() throws IOException {
        // Skip any interleaved data that arrives before the answer.
        while (true) {
            int first = in.read();
            if (first < 0) throw new EOFException("Camera closed the connection");
            if (first == '$') {
                readByte();
                int len = (readByte() << 8) | readByte();
                skip(len);
                continue;
            }
            if (first == 'R') return readResponseAfterFirstByte('R');
        }
    }

    private Response readResponseAfterFirstByte(int first) throws IOException {
        String statusLine = (char) first + readLine();
        Response r = new Response();
        String[] parts = statusLine.split(" ");
        if (parts.length < 2 || !parts[0].startsWith("RTSP/")) {
            throw new IOException("Not an RTSP answer: " + statusLine);
        }
        try {
            r.status = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            throw new IOException("Bad status line: " + statusLine);
        }
        String line;
        while ((line = readLine()).length() > 0) {
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String k = line.substring(0, colon).trim().toLowerCase(Locale.US);
            String v = line.substring(colon + 1).trim();
            List<String> list = r.headers.get(k);
            if (list == null) {
                list = new ArrayList<String>();
                r.headers.put(k, list);
            }
            list.add(v);
        }
        String cl = r.header("Content-Length");
        if (cl != null) {
            int len = Integer.parseInt(cl.trim());
            if (len < 0 || len > 1_000_000) throw new IOException("Bad Content-Length");
            r.body = new byte[len];
            readFully(r.body, len);
        }
        return r;
    }

    private String readLine() throws IOException {
        StringBuilder sb = new StringBuilder();
        while (true) {
            int c = in.read();
            if (c < 0) throw new EOFException("Camera closed the connection");
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 8192) throw new IOException("Line too long");
        }
        return sb.toString();
    }

    private int readByte() throws IOException {
        int c = in.read();
        if (c < 0) throw new EOFException("Camera closed the connection");
        return c;
    }

    private void readFully(byte[] b, int len) throws IOException {
        int got = 0;
        while (got < len) {
            int n = in.read(b, got, len - got);
            if (n < 0) throw new EOFException("Camera closed the connection");
            got += n;
        }
    }

    private void skip(int len) throws IOException {
        byte[] tmp = new byte[Math.min(len, 8192)];
        int left = len;
        while (left > 0) {
            int n = in.read(tmp, 0, Math.min(left, tmp.length));
            if (n < 0) throw new EOFException("Camera closed the connection");
            left -= n;
        }
    }

    private void close() {
        Socket s = socket;
        socket = null;
        if (s != null) {
            if (session != null && !s.isClosed()) {
                try {
                    s.setSoTimeout(300);
                    sendRequest("TEARDOWN", contentBase != null ? contentBase : url(), null);
                } catch (Exception ignored) {
                }
            }
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        session = null;
    }

    static String resolve(String base, String control) {
        if (control == null || control.length() == 0 || control.equals("*")) return base;
        if (control.regionMatches(true, 0, "rtsp://", 0, 7)) return control;
        if (base.endsWith("/")) return base + control;
        return base + "/" + control;
    }

    private static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(UTF8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x & 0xFF));
        return sb.toString();
    }

    /** True for timeouts, which callers usually treat as "camera stopped sending". */
    public static boolean isTimeout(Throwable t) {
        return t instanceof SocketTimeoutException;
    }
}
