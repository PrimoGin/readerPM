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
    static final String[] MODES = {"both", "tcp", "tls", "many", "slow", "slow2"};
    static final String[] MODE_NAMES = {
            "Tách bản ghi TLS và gói TCP giữa tên trang (nên thử trước)",
            "Chỉ tách gói TCP giữa tên trang",
            "Chỉ tách bản ghi TLS giữa tên trang",
            "Tách tên trang thành nhiều gói nhỏ (chậm hơn chút)",
            "Tách như cách đầu, nghỉ 0,3 giây giữa hai phần",
            "Tách gói TCP thành ba phần, nghỉ 0,5 giây giữa mỗi phần"};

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
            ProxyConfig.Builder pb = new ProxyConfig.Builder()
                    .addProxyRule("127.0.0.1:" + port, ProxyConfig.MATCH_HTTPS)
                    .addDirect(ProxyConfig.MATCH_ALL_SCHEMES);
            // servers whose every way of splitting was cut on this network go straight (15bl)
            appliedNet = netKind();
            for (String h : directHosts(appliedNet)) pb.addBypassRule(h);
            ProxyConfig cfg = pb.build();
            watchNetwork(a);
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
            // the browser's greeting, held so it can be sent again another way
            byte[] hello = readHello(cin);
            if (hello == null) { closeQuietly(client); closeQuietly(up); return; }
            java.util.concurrent.atomic.AtomicLong sent = new java.util.concurrent.atomic.AtomicLong(hello.length),
                    got = new java.util.concurrent.atomic.AtomicLong();
            long opened = System.currentTimeMillis();
            String[] used = new String[1];
            up = greet(host, port, up, hello, client, got, used);
            if (up == null) { closeQuietly(client); return; }
            client.setSoTimeout(TICK_MS);
            up.setSoTimeout(TICK_MS);
            client.setKeepAlive(true);
            up.setKeepAlive(true);
            Socket u = up;
            java.util.concurrent.atomic.AtomicLong last = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());
            // a server silent after the greeting is written to "Nhật ký mạng" by greet(), with each way tried; when
            // the tunnel ends, how much came each way (Sơn 26/12, Wi-Fi: the greeting got its answer, then the page
            // still timed out: little received = the server's later packets are lost on the way)
            String name = host;
            java.util.concurrent.CountDownLatch down = new java.util.concurrent.CountDownLatch(1);
            POOL.execute(() -> { pipe(u, client, last, got); down.countDown(); });
            pipe(client, up, last, sent);
            try { down.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            long ms = System.currentTimeMillis() - opened;
            // the browser sends its next records only once the server's whole answer came: if it sent nothing after
            // the greeting, the handshake was cut, and this way does not really pass on this network
            if (used[0] != null && sent.get() <= hello.length) cutBeforeHandshake(name, used[0], got.get());
            else if (used[0] != null) FAILED.remove(name + "|" + netKind());   // a whole handshake: this server passes here
            String line = "tách gói: đường tới " + name + " đóng sau " + ms / 1000 + " s, nhận " + kb(got.get()) + ", gửi " + kb(sent.get());
            if (got.get() < 16 * 1024 && ms > 20_000) NetLog.add(line + " (nhận rất ít: gói của máy chủ có thể bị mất dọc đường)");
            else NetLog.now("tgx:" + name, line);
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

    /** How long a server may stay silent after the greeting before another way of splitting is tried. */
    static int quietMs = 6_000;   // WebView gives up on a page after about 30 s: five ways fit in it

    /** Per server and kind of network: the way of splitting that last got an answer (Sơn 26/12). */
    private static final java.util.Map<String, String> WORKED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Per server and kind of network: ways that got an answer to the greeting but whose connection was then cut
     * before the handshake ended (Sơn 26/12, Wi-Fi: 1–3 KB of the server's answer, then cut or silent). Skipped by
     * the next connections; when every way is in it, it is emptied and all are tried again.
     */
    private static final java.util.Map<String, java.util.Set<String>> BAD = new java.util.concurrent.ConcurrentHashMap<>();

    /** The ways tried in turn: the remembered one, the chosen one, the others, then unsplit; never one known bad. */
    static java.util.List<String> order(String chosen, String remembered, java.util.Set<String> bad) {
        java.util.List<String> o = new java.util.ArrayList<>();
        if (remembered != null) o.add(remembered);
        if (!o.contains(chosen)) o.add(chosen);
        for (String m : MODES) if (!o.contains(m)) o.add(m);
        o.add("plain");
        if (bad != null && !bad.isEmpty()) {
            java.util.List<String> good = new java.util.ArrayList<>(o);
            good.removeAll(bad);
            if (!good.isEmpty()) return good;
            bad.clear();   // every way was cut once: try them all again
        }
        return o;
    }

    static java.util.List<String> order(String chosen, String remembered) { return order(chosen, remembered, null); }

    /** A connection ended before the browser said anything after its greeting: the handshake never finished. */
    static void cutBeforeHandshake(String host, String mode, long got) {
        if (mode == null || got <= 0) return;
        String key = host + "|" + netKind();
        BAD.computeIfAbsent(key, k -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(mode);
        WORKED.remove(key, mode);
        NetLog.add("tách gói: " + host + " bị cắt giữa lúc bắt tay khi tách kiểu " + mode + " (nhận " + kb(got)
                + "): lần sau trên mạng này thử kiểu khác");
        failed(host, key, mode);
    }

    // ------------------------------------------------------------------ going straight (15bl)

    /**
     * Per server and kind of network: ways of splitting that failed (cut after the greeting, silent, or cut
     * during the handshake), until one connection passes a whole handshake. When every way and "plain" are in it,
     * the server goes straight, past this proxy (Sơn 26/12 17:21, Wi-Fi: every way was cut, yet with splitting off
     * the page opened: WebView going straight hides the name itself or uses HTTP/3, which it cannot through a proxy).
     */
    private static final java.util.Map<String, java.util.Set<String>> FAILED = new java.util.concurrent.ConcurrentHashMap<>();

    /** "host|net" -> until when it goes straight; kept on the phone. */
    private static final java.util.Map<String, Long> DIRECT = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long DIRECT_MS = 7L * 24 * 3600_000;
    private static volatile boolean directLoaded;
    /**
     * Hosts just switched to straight: when their page fails, it is loaded again, up to twice in the first
     * {@link #SETTLE_MS} (WebView takes the new proxy rules a moment later, so the first reload may still go
     * through the proxy); value: {reloads left, when switched}.
     */
    private static final java.util.Map<String, long[]> RELOAD = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long SETTLE_MS = 15_000;
    private static volatile String appliedNet;
    private static volatile boolean watching;

    static void failed(String host, String key, String mode) {
        java.util.Set<String> f = FAILED.computeIfAbsent(key, k -> java.util.concurrent.ConcurrentHashMap.newKeySet());
        f.add(mode);
        for (String m : MODES) if (!f.contains(m)) return;
        if (!f.contains("plain")) return;
        FAILED.remove(key);
        BAD.remove(key);
        WORKED.remove(key);
        goDirect(host, key);
    }

    private static void goDirect(String host, String key) {
        loadDirect();
        DIRECT.put(key, System.currentTimeMillis() + DIRECT_MS);
        saveDirect();
        RELOAD.put(host, new long[]{2, System.currentTimeMillis()});
        NetLog.add("tách gói: " + host + " bị cắt với mọi kiểu tách trên mạng này: từ nay trang này đi thẳng trên mạng này");
        if (app != null) App.MAIN.post(() -> apply(app, null));
    }

    /** Whether this server goes straight on the network the phone is on now. */
    static boolean direct(String host) {
        if (host == null) return false;
        loadDirect();
        Long until = DIRECT.get(host + "|" + netKind());
        return until != null && until > System.currentTimeMillis();
    }

    /** The page of a host just switched to straight failed once more: load it again, once. */
    static boolean takeReload(String host) {
        long[] r = host == null ? null : RELOAD.get(host);
        if (r == null) return false;
        if (System.currentTimeMillis() - r[1] > SETTLE_MS) { RELOAD.remove(host); return false; }
        if (r[0] <= 0) return false;   // kept until SETTLE_MS: an error now says nothing about going straight
        r[0]--;
        return true;
    }

    /** Going straight failed too: the next load splits again. */
    static void directFailed(String host) {
        if (host == null) return;
        long[] r = RELOAD.get(host);
        if (r != null && System.currentTimeMillis() - r[1] <= SETTLE_MS) return;   // may still have gone through the proxy
        RELOAD.remove(host);
        loadDirect();
        if (DIRECT.remove(host + "|" + netKind()) == null) return;
        saveDirect();
        NetLog.add("tách gói: " + host + " đi thẳng cũng lỗi: lần sau quay lại tách gói");
        if (app != null) App.MAIN.post(() -> apply(app, null));
    }

    static int directCount() { loadDirect(); return DIRECT.size(); }

    /** Forgets every server that goes straight. */
    static void clearDirect() {
        loadDirect();
        DIRECT.clear();
        saveDirect();
        if (app != null) App.MAIN.post(() -> apply(app, null));
    }

    /** The servers that go straight on the network the phone is on now. */
    static java.util.List<String> directHostsNow() { return directHosts(netKind()); }

    private static java.util.List<String> directHosts(String net) {
        loadDirect();
        java.util.List<String> o = new java.util.ArrayList<>();
        long now = System.currentTimeMillis();
        for (java.util.Map.Entry<String, Long> e : DIRECT.entrySet()) {
            String k = e.getKey();
            int bar = k.lastIndexOf('|');
            if (bar > 0 && k.substring(bar + 1).equals(net) && e.getValue() > now) o.add(k.substring(0, bar));
        }
        return o;
    }

    private static android.content.SharedPreferences sp() {
        return app == null ? null : app.getSharedPreferences("webfrag", Context.MODE_PRIVATE);
    }

    private static synchronized void loadDirect() {
        if (directLoaded) return;
        android.content.SharedPreferences p = sp();
        if (p == null) return;
        directLoaded = true;
        long now = System.currentTimeMillis();
        for (String line : p.getStringSet("direct", java.util.Collections.emptySet())) {
            int t = line.lastIndexOf('=');
            if (t <= 0) continue;
            try {
                long until = Long.parseLong(line.substring(t + 1));
                if (until > now) DIRECT.put(line.substring(0, t), until);
            } catch (NumberFormatException ignored) { }
        }
    }

    private static void saveDirect() {
        android.content.SharedPreferences p = sp();
        if (p == null) return;
        java.util.Set<String> out = new java.util.HashSet<>();
        for (java.util.Map.Entry<String, Long> e : DIRECT.entrySet()) out.add(e.getKey() + "=" + e.getValue());
        p.edit().putStringSet("direct", out).apply();
    }

    /** Wi-Fi to mobile data and back: the servers that go straight differ, so WebView is pointed again. */
    private static void watchNetwork(Context a) {
        if (watching) return;
        try {
            android.net.ConnectivityManager cm = a.getSystemService(android.net.ConnectivityManager.class);
            if (cm == null) return;
            cm.registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback() {
                @Override public void onCapabilitiesChanged(android.net.Network n, android.net.NetworkCapabilities nc) {
                    String now = netKind();
                    if (now.equals(appliedNet) || !Prefs.webFrag(a)) return;
                    appliedNet = now;
                    if (!directHosts(now).isEmpty() || directCount() > 0) App.MAIN.post(() -> apply(a, null));
                }
            });
            watching = true;
        } catch (RuntimeException ignored) { }
    }

    /** "wifi" or "mobile" (or "other"): a way that works on one network may not on another. */
    private static String netKind() {
        try {
            android.net.ConnectivityManager cm = app == null ? null : app.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc == null) return "other";
            if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return "wifi";
            if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) return "mobile";
        } catch (RuntimeException ignored) { }
        return "other";
    }

    /**
     * Sends the greeting split the chosen way and waits for the server's first answer. When it stays silent
     * ({@link #quietMs}), a carrier may have learnt that way: the connection is made again and the same greeting
     * sent split another way, then unsplit. The first answer is passed to the browser; the way that worked is kept
     * for the server on this kind of network. Returns the connection that answered, or null.
     */
    private static Socket greet(String host, int port, Socket up, byte[] hello, Socket client,
                                java.util.concurrent.atomic.AtomicLong got, String[] used) throws IOException {
        boolean tls = hello.length > 5 && (hello[0] & 0xff) == 0x16;
        if (!tls) {   // not TLS: the rest of the request is still with the browser, so no answer can come yet
            up.getOutputStream().write(hello);
            up.getOutputStream().flush();
            return up;
        }
        String key = host + "|" + netKind();
        String chosen = app == null ? "both" : Prefs.webFragMode(app);
        java.util.List<String> ways = order(chosen, WORKED.get(key), BAD.get(key));
        byte[] buf = new byte[16384];
        for (int i = 0; i < ways.size(); i++) {
            String mode = ways.get(i);
            if (up == null) up = connect(host, port);
            if (up == null) return null;
            long t0 = System.currentTimeMillis();
            try {
                writeHello(up.getOutputStream(), hello, mode);
                up.setSoTimeout(i < ways.size() - 1 ? quietMs : TICK_MS);
                int n = up.getInputStream().read(buf);
                if (n > 0) {
                    got.addAndGet(n);
                    client.getOutputStream().write(buf, 0, n);
                    client.getOutputStream().flush();
                    used[0] = mode;
                    String was = WORKED.put(key, mode);
                    if (i > 0 || (was != null && !was.equals(mode)))
                        NetLog.add("tách gói: " + host + " được khi tách kiểu " + mode + " (sau " + i + " kiểu không trả lời), từ nay dùng kiểu này trên mạng này");
                    return up;
                }
                NetLog.add("tách gói: " + host + " đóng kết nối ngay sau lời chào (kiểu " + mode + ")");
            } catch (java.net.SocketTimeoutException e) {
                NetLog.add("tách gói: " + host + " không trả lời trong " + (System.currentTimeMillis() - t0) / 1000 + " s (kiểu " + mode + "), thử kiểu khác");
            } catch (IOException e) {
                NetLog.add("tách gói: " + host + " cắt kết nối sau lời chào (kiểu " + mode + "): " + e.getMessage());
            }
            closeQuietly(up);
            up = null;
            failed(host, key, mode);
            if (direct(host)) return null;   // every way failed: the browser loads the page again, straight
        }
        return null;
    }

    private static String kb(long b) {
        return b < 10_240 ? b + " B" : (b / 1024) + " KB";
    }

    /** The browser's first packet: one whole TLS record (the ClientHello), or the first bytes of anything else. */
    static byte[] readHello(InputStream in) throws IOException {
        byte[] hdr = readN(in, 5);
        if (hdr == null) return null;
        if ((hdr[0] & 0xff) != 0x16) return hdr;   // not TLS: passed on unchanged
        int len = ((hdr[3] & 0xff) << 8) | (hdr[4] & 0xff);
        byte[] body = readN(in, len);
        if (body == null) return hdr;
        byte[] rec = new byte[5 + len];
        System.arraycopy(hdr, 0, rec, 0, 5);
        System.arraycopy(body, 0, rec, 5, len);
        return rec;
    }

    /** Sends the TLS ClientHello split {@code mode} ("plain": as it is). */
    static void writeHello(OutputStream out, byte[] rec, String mode) throws IOException {
        if ("plain".equals(mode)) { out.write(rec); out.flush(); return; }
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
            case "slow": {   // as "both", with a pause: some filters stop waiting for the rest of the greeting
                byte[][] r = tlsSplit(rec, cut);
                writeTcp(out, r[0], 0, r[0].length);
                pause(300);
                writeTcp(out, r[1], 0, r[1].length);
                break;
            }
            case "slow2": {   // one record in three TCP pieces (record header, up to mid-name, rest), half a second apart
                writeTcp(out, rec, 0, 5);
                pause(500);
                writeTcp(out, rec, 5, cut);
                pause(500);
                writeTcp(out, rec, cut, rec.length);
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

    private static void pause(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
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
        app = c.getApplicationContext();
        int d = directCount();
        return (port() > 0 ? "Đang chạy · " + modeName(c).toLowerCase(Locale.ROOT) : "Bật khi mở trình duyệt")
                + (d > 0 ? " · " + d + " trang đi thẳng vì bị cắt với mọi kiểu" : "");
    }
}
