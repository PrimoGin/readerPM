package com.sonhoang.pikpakreader;

import android.content.Context;

import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The carrier blocks some sites by reading the site name (SNI) in the first packet of an HTTPS
 * connection. Firefox hides that name (ECH); Chromium WebView cannot. This small proxy on the phone
 * (127.0.0.1) takes WebView's HTTPS connections and sends that first packet in pieces, cut inside
 * the site name, so a filter that reads one packet at a time does not see the whole name
 * (the ByeDPI / GoodbyeDPI idea). Only HTTPS goes through it; the server sees an ordinary connection.
 */
final class WebFrag {
    private WebFrag() {}

    /** How the first packet is cut. */
    static final String[] MODES = {"both", "tcp", "tls", "many"};
    static final String[] MODE_NAMES = {
            "Tách bản ghi TLS và gói TCP giữa tên trang (nên thử trước)",
            "Chỉ tách gói TCP giữa tên trang",
            "Chỉ tách bản ghi TLS giữa tên trang",
            "Tách tên trang thành nhiều gói nhỏ (chậm hơn chút)"};

    private static volatile ServerSocket server;
    private static volatile Context app;
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "webfrag");
        t.setDaemon(true);
        return t;
    });

    static boolean supported() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE);
    }

    static String modeName(Context c) {
        String m = Prefs.webFragMode(c);
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(m)) return MODE_NAMES[i];
        return MODE_NAMES[0];
    }

    /**
     * Whether WebView already goes through the proxy. Not the same as the proxy running: a download of a web film
     * can start the proxy before the browser is opened (15au), and the browser must still reload its first page
     * once WebView is pointed at it (Sơn 26/12: some pages caught no video link any more).
     */
    private static volatile boolean webViewOn;

    static boolean webViewOn() { return webViewOn; }

    /** Port of the running proxy, or 0 when it is off. */
    static int port() {
        ServerSocket s = server;
        return s == null || s.isClosed() ? 0 : s.getLocalPort();
    }

    /** Points WebView at the proxy (switch on) or back to direct connections (switch off). */
    static void apply(Context c, Runnable done) {
        Context a = c.getApplicationContext();
        Runnable fin = done == null ? () -> {} : done;
        if (!supported()) { fin.run(); return; }
        if (Prefs.webFrag(a)) {
            int port;
            try {
                port = start(a);
            } catch (IOException e) {
                fin.run();
                return;
            }
            ProxyConfig cfg = new ProxyConfig.Builder()
                    .addProxyRule("127.0.0.1:" + port, ProxyConfig.MATCH_HTTPS)
                    .addDirect(ProxyConfig.MATCH_ALL_SCHEMES)
                    .build();
            ProxyController.getInstance().setProxyOverride(cfg, App.MAIN::post, () -> { webViewOn = true; fin.run(); });
        } else {
            ProxyController.getInstance().clearProxyOverride(App.MAIN::post, () -> { webViewOn = false; fin.run(); });
        }
        WebDoh.reset();   // its own loads go through the proxy too while it is on
    }

    /**
     * Port of the proxy for the app's own downloads of web films, started when it is switched on but not running
     * yet (the browser may not have been opened); 0 when it is off.
     */
    static int forDownloads(Context c) {
        if (!Prefs.webFrag(c)) return 0;
        int p = port();
        if (p > 0) return p;
        try { return start(c.getApplicationContext()); } catch (IOException | RuntimeException e) { return 0; }
    }

    private static synchronized int start(Context a) throws IOException {
        app = a;
        ServerSocket s = server;
        if (s != null && !s.isClosed()) return s.getLocalPort();
        s = new ServerSocket();
        s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 64);
        server = s;
        ServerSocket ss = s;
        POOL.execute(() -> {
            while (!ss.isClosed()) {
                try {
                    Socket c = ss.accept();
                    POOL.execute(() -> serve(c));
                } catch (IOException e) {
                    if (ss.isClosed()) return;
                }
            }
        });
        return s.getLocalPort();
    }

    // ------------------------------------------------------------------ one connection

    private static void serve(Socket client) {
        Socket up = null;
        try {
            client.setTcpNoDelay(true);
            client.setSoTimeout(30_000);
            InputStream cin = client.getInputStream();
            OutputStream cout = client.getOutputStream();
            String head = readHead(cin);
            if (head == null) { client.close(); return; }
            String first = head.substring(0, head.indexOf("\r\n") < 0 ? head.length() : head.indexOf("\r\n"));
            String[] p = first.split(" ");
            if (p.length < 2 || !p[0].equalsIgnoreCase("CONNECT")) {
                cout.write("HTTP/1.1 405 Method Not Allowed\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                client.close();
                return;
            }
            String target = p[1];
            int colon = target.lastIndexOf(':');
            String host = colon > 0 ? target.substring(0, colon) : target;
            int port = colon > 0 ? Integer.parseInt(target.substring(colon + 1)) : 443;
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            long t0 = System.currentTimeMillis();
            up = connect(host, port);
            String how = WebDoh.on(app, host) ? "DNS riêng" : "DNS máy";
            if (up == null) NetLog.add("tách gói: " + host + " không nối được (" + how + ", " + (System.currentTimeMillis() - t0) + " ms)");
            else NetLog.now("tg:" + host, "tách gói: " + host + " nối được " + (System.currentTimeMillis() - t0) + " ms (" + how + ", "
                    + up.getInetAddress().getHostAddress() + ")");
            if (up == null) {
                cout.write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                client.close();
                return;
            }
            cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            cout.flush();
            // a connection left for dead (Wi-Fi to mobile data, the phone asleep) would hold two threads
            // forever: each side wakes every minute and the pair closes after IDLE_MS with nothing in either way
            client.setSoTimeout(TICK_MS);
            up.setSoTimeout(TICK_MS);
            client.setKeepAlive(true);
            up.setKeepAlive(true);
            OutputStream uout = up.getOutputStream();
            sendFirst(cin, uout, Prefs.webFragMode(app));
            Socket u = up;
            java.util.concurrent.atomic.AtomicLong last = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());
            // bytes each way, for "Nhật ký mạng": a tunnel that sent the greeting and got nothing back is a block after
            // the connection (Sơn 26/12: the page "timed out" on Wi-Fi though the server was reached in 0.5 s)
            java.util.concurrent.atomic.AtomicLong sent = new java.util.concurrent.atomic.AtomicLong(), got = new java.util.concurrent.atomic.AtomicLong();
            long opened = System.currentTimeMillis();
            String name = host;
            POOL.execute(() -> {
                pipe(u, client, last, got);
                long ms = System.currentTimeMillis() - opened;
                if (got.get() == 0) NetLog.add("tách gói: " + name + " nối được nhưng không nhận được gì trong " + ms / 1000 + " s (đã gửi "
                        + sent.get() + " B, kiểu " + Prefs.webFragMode(app) + "): bị chặn sau khi nối hoặc máy chủ không trả lời");
            });
            pipe(client, up, last, sent);
        } catch (IOException | RuntimeException e) {
            closeQuietly(client);
            closeQuietly(up);
        }
    }

    /** Reads the proxy request's header (up to the empty line). */
    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int state = 0;
        while (b.size() < 16384) {
            int c = in.read();
            if (c < 0) return null;
            b.write(c);
            state = (c == '\r' && (state == 0 || state == 2)) ? state + 1
                    : (c == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
            if (state == 4) return b.toString("ISO-8859-1");
        }
        return null;
    }

    /** Connects to the site; the name is looked up at the chosen DNS when the site goes that way. */
    private static Socket connect(String host, int port) {
        List<InetAddress> addrs;
        try {
            addrs = WebDoh.on(app, host) ? WebDoh.lookup(app, host)
                    : java.util.Arrays.asList(InetAddress.getAllByName(host));
        } catch (IOException | RuntimeException e) {
            return null;
        }
        // IPv4 first: some carriers' IPv6 paths are slower
        addrs = new java.util.ArrayList<>(addrs);
        Collections.sort(addrs, (x, y) -> Boolean.compare(x instanceof java.net.Inet6Address, y instanceof java.net.Inet6Address));
        for (InetAddress a : addrs) {
            if (a.isAnyLocalAddress()) continue;   // 0.0.0.0: the DNS blocks this name
            Socket s = new Socket();
            try {
                s.setTcpNoDelay(true);
                s.connect(new InetSocketAddress(a, port), 10_000);
                return s;
            } catch (IOException e) {
                closeQuietly(s);
            }
        }
        return null;
    }

    /** Sends the browser's first packet (the TLS ClientHello) in pieces, then everything else as is. */
    private static void sendFirst(InputStream in, OutputStream out, String mode) throws IOException {
        byte[] hdr = readN(in, 5);
        if (hdr == null) return;
        if ((hdr[0] & 0xff) != 0x16) {   // not TLS: pass it on unchanged
            out.write(hdr);
            out.flush();
            return;
        }
        int len = ((hdr[3] & 0xff) << 8) | (hdr[4] & 0xff);
        byte[] body = readN(in, len);
        if (body == null) { out.write(hdr); out.flush(); return; }
        byte[] rec = new byte[5 + len];
        System.arraycopy(hdr, 0, rec, 0, 5);
        System.arraycopy(body, 0, rec, 5, len);
        int[] sni = findSni(rec);
        // where to cut: in the middle of the name, or just after the record header when there is no name
        int cut = sni == null ? 6 : sni[0] + Math.max(1, sni[1] / 2);
        if (cut <= 5 || cut >= rec.length) cut = Math.min(6, rec.length - 1);
        switch (mode) {
            case "tcp":
                writeTcp(out, rec, 0, cut);
                writeTcp(out, rec, cut, rec.length);
                break;
            case "tls": {
                byte[][] r = tlsSplit(rec, cut);
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                b.write(r[0]);
                b.write(r[1]);
                writeTcp(out, b.toByteArray(), 0, b.size());
                break;
            }
            case "many": {
                int start = sni == null ? 5 : sni[0];
                int end = sni == null ? Math.min(rec.length, 40) : sni[0] + sni[1];
                writeTcp(out, rec, 0, start);
                for (int i = start; i < end; i += 2) writeTcp(out, rec, i, Math.min(end, i + 2));
                writeTcp(out, rec, end, rec.length);
                break;
            }
            default: {   // both: two TLS records, each in its own TCP packet
                byte[][] r = tlsSplit(rec, cut);
                writeTcp(out, r[0], 0, r[0].length);
                writeTcp(out, r[1], 0, r[1].length);
            }
        }
    }

    private static void writeTcp(OutputStream out, byte[] b, int from, int to) throws IOException {
        if (to <= from) return;
        out.write(b, from, to - from);
        out.flush();   // TCP_NODELAY is on: each flush leaves as its own packet
        try {
            Thread.sleep(2);   // keep the kernel from joining the pieces
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    /** Splits one TLS record into two records at byte {@code cut} of the original (cut > 5). */
    private static byte[][] tlsSplit(byte[] rec, int cut) {
        int aLen = cut - 5, bLen = rec.length - cut;
        byte[] a = new byte[5 + aLen], b = new byte[5 + bLen];
        a[0] = rec[0]; a[1] = rec[1]; a[2] = rec[2];
        a[3] = (byte) (aLen >> 8); a[4] = (byte) aLen;
        System.arraycopy(rec, 5, a, 5, aLen);
        b[0] = rec[0]; b[1] = rec[1]; b[2] = rec[2];
        b[3] = (byte) (bLen >> 8); b[4] = (byte) bLen;
        System.arraycopy(rec, cut, b, 5, bLen);
        return new byte[][]{a, b};
    }

    /** Offset and length of the server name inside the ClientHello record, or null. */
    static int[] findSni(byte[] r) {
        try {
            int p = 5;
            if ((r[p] & 0xff) != 1) return null;   // not a ClientHello
            p += 4;                                  // type + length
            p += 2 + 32;                             // version + random
            p += 1 + (r[p] & 0xff);                  // session id
            p += 2 + u16(r, p);                      // cipher suites
            p += 1 + (r[p] & 0xff);                  // compression methods
            int end = p + 2 + u16(r, p);
            p += 2;
            end = Math.min(end, r.length);
            while (p + 4 <= end) {
                int type = u16(r, p), len = u16(r, p + 2);
                p += 4;
                if (type == 0 && len >= 5) {         // server_name: list length, name type, name length, name
                    int nameLen = u16(r, p + 3);
                    int at = p + 5;
                    if (at + nameLen <= r.length && nameLen > 0) return new int[]{at, nameLen};
                    return null;
                }
                p += len;
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            return null;
        }
        return null;
    }

    private static int u16(byte[] b, int p) { return ((b[p] & 0xff) << 8) | (b[p + 1] & 0xff); }

    private static byte[] readN(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int got = 0;
        while (got < n) {
            int r = in.read(b, got, n - got);
            if (r < 0) return null;
            got += r;
        }
        return b;
    }

    private static final int TICK_MS = 60_000;
    private static final long IDLE_MS = 5 * 60_000L;

    /** Copies one way until either side closes, or until nothing has moved in either way for IDLE_MS. */
    private static void pipe(Socket from, Socket to, java.util.concurrent.atomic.AtomicLong last, java.util.concurrent.atomic.AtomicLong count) {
        byte[] buf = new byte[16384];
        try {
            InputStream in = from.getInputStream();
            OutputStream out = to.getOutputStream();
            while (true) {
                int n;
                try {
                    n = in.read(buf);
                } catch (java.net.SocketTimeoutException quiet) {
                    if (from.isClosed() || to.isClosed()) break;
                    if (System.currentTimeMillis() - last.get() > IDLE_MS) break;
                    continue;   // the other way may still be busy (a long download)
                }
                if (n < 0) break;
                last.set(System.currentTimeMillis());
                count.addAndGet(n);
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (IOException ignored) {
            // closed on either side
        } finally {
            closeQuietly(from);
            closeQuietly(to);
        }
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }

    static String status(Context c) {
        if (!supported()) return "WebView của máy chưa hỗ trợ đổi proxy";
        if (!Prefs.webFrag(c)) return "Đang tắt";
        return port() > 0 ? "Đang chạy · " + modeName(c).toLowerCase(Locale.ROOT) : "Bật khi mở trình duyệt";
    }
}
