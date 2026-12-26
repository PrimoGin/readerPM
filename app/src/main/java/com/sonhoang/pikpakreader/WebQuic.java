package com.sonhoang.pikpakreader;

import android.content.Context;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import org.chromium.net.CronetEngine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads the requests of a server that is cut with every way of splitting (15bl) over HTTP/3 (QUIC), with Chrome's
 * own network library (Cronet), and hands them to WebView (15bm). Sơn 26/12, home Wi-Fi: the carrier's filter reads
 * only TLS over TCP; Chrome opened the page, and with QUIC switched off in chrome://flags it no longer did. WebView
 * cannot go HTTP/3 there: it learns that a server speaks it only from a first TCP connection, which is cut. Here
 * the engine is told up front (a QUIC hint) to use HTTP/3 for that server.
 * Only GET and HEAD: WebView does not give the body of a POST, so a form or a sign-in on such a page may not work.
 */
final class WebQuic {
    private WebQuic() {}

    /**
     * Files of the page loaded over HTTP/3, counted per server and code and written to "Nhật ký mạng" about every
     * 10 s while they come (15bn): one line per server, not one per file.
     */
    private static final Map<String, Map<String, int[]>> COUNTS = new ConcurrentHashMap<>();
    private static final java.util.concurrent.ScheduledExecutorService TICK =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "webquic-log");
                t.setDaemon(true);
                return t;
            });
    private static final java.util.concurrent.atomic.AtomicBoolean PENDING = new java.util.concurrent.atomic.AtomicBoolean();

    private static void count(String host, String what) {
        COUNTS.computeIfAbsent(host, k -> new ConcurrentHashMap<>()).computeIfAbsent(what, k -> new int[1])[0]++;
        if (PENDING.compareAndSet(false, true)) TICK.schedule(WebQuic::flush, 10, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static void flush() {
        PENDING.set(false);
        for (String host : new java.util.ArrayList<>(COUNTS.keySet())) {
            Map<String, int[]> m = COUNTS.remove(host);
            if (m == null || m.isEmpty()) continue;
            StringBuilder b = new StringBuilder();
            int n = 0;
            for (Map.Entry<String, int[]> e : m.entrySet()) {
                if (b.length() > 0) b.append(", ");
                b.append(e.getKey()).append(" × ").append(e.getValue()[0]);
                n += e.getValue()[0];
            }
            NetLog.add("file con qua HTTP/3: " + host + " " + n + " file (" + b + ")");
        }
    }

    /** One engine per server: a QUIC hint can only be given when the engine is built. */
    private static final Map<String, CronetEngine> ENGINES = new ConcurrentHashMap<>();
    private static volatile boolean broken;

    private static CronetEngine engine(Context c, String host, String ua) {
        if (broken) return null;
        CronetEngine e = ENGINES.get(host);
        if (e != null) return e;
        synchronized (ENGINES) {
            e = ENGINES.get(host);
            if (e != null) return e;
            try {
                CronetEngine.Builder b = new CronetEngine.Builder(c.getApplicationContext())
                        .enableQuic(true)
                        .enableHttp2(true)
                        .enableBrotli(true)
                        .addQuicHint(host, 443, 443);
                if (ua != null) b.setUserAgent(ua);
                e = b.build();
            } catch (Throwable t) {   // the library did not load: WebView tries itself
                broken = true;
                NetLog.add("HTTP/3: không mở được bộ máy Cronet: " + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : " " + t.getMessage()));
                return null;
            }
            ENGINES.put(host, e);
            return e;
        }
    }

    /** Whether this request goes over HTTP/3: a server that goes straight on this network (15bl). */
    static boolean wants(WebResourceRequest req) {
        String host = req.getUrl().getHost();
        String scheme = req.getUrl().getScheme();
        if (host == null || !"https".equals(scheme)) return false;
        String m = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase(Locale.ROOT);
        if (!m.equals("GET") && !m.equals("HEAD")) return false;
        return WebFrag.direct(host);
    }

    /** Loads one request over HTTP/3; null when it cannot (WebView then loads it itself). */
    static WebResourceResponse fetch(Context c, WebResourceRequest req, String userAgent) {
        String url = req.getUrl().toString();
        String host = req.getUrl().getHost();
        String method = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase(Locale.ROOT);
        boolean main = req.isForMainFrame();
        CronetEngine e = engine(c, host, userAgent);
        if (e == null) return null;
        long t0 = System.currentTimeMillis();
        HttpURLConnection h;
        int code;
        try {
            URLConnection uc = e.openConnection(new URL(url));
            if (!(uc instanceof HttpURLConnection)) return null;
            h = (HttpURLConnection) uc;
            h.setRequestMethod(method);
            h.setInstanceFollowRedirects(false);   // WebView must see where the page goes
            h.setConnectTimeout(20_000);
            h.setReadTimeout(30_000);
            boolean hasUa = false;
            Map<String, String> rh = req.getRequestHeaders();
            if (rh != null) for (Map.Entry<String, String> x : rh.entrySet()) {
                String k = x.getKey(), v = x.getValue();
                if (k == null || v == null) continue;
                String lk = k.toLowerCase(Locale.ROOT);
                // Cronet asks for gzip and brotli itself and unpacks them
                if (lk.equals("accept-encoding") || lk.equals("cookie") || lk.equals("host") || lk.equals("connection")) continue;
                if (lk.equals("user-agent")) hasUa = true;
                h.setRequestProperty(k, v);
            }
            if (!hasUa && userAgent != null) h.setRequestProperty("User-Agent", userAgent);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null && !cookie.isEmpty()) h.setRequestProperty("Cookie", cookie);
            code = h.getResponseCode();
        } catch (IOException | RuntimeException ex) {
            if (main) NetLog.add("trang (qua HTTP/3): " + host + " không tải được sau " + (System.currentTimeMillis() - t0)
                    + " ms: " + ex.getClass().getSimpleName() + (ex.getMessage() == null ? "" : " " + ex.getMessage())
                    + ", để trình duyệt tự thử");
            else {
                count(host, "lỗi " + ex.getClass().getSimpleName());
                String path = req.getUrl().getPath() == null ? "" : req.getUrl().getPath();
                if (path.length() > 50) path = path.substring(0, 47) + "…";
                NetLog.now("quicx:" + host + "|" + ex.getClass().getSimpleName(), "file con qua HTTP/3: " + host + path
                        + " lỗi " + ex.getClass().getSimpleName() + (ex.getMessage() == null ? "" : " " + ex.getMessage()));
            }
            return null;
        }
        if (main) NetLog.add("trang (qua HTTP/3): " + host + " trả " + code + " sau " + (System.currentTimeMillis() - t0) + " ms");
        else count(host, "mã " + code);
        CookieManager cm = CookieManager.getInstance();
        Map<String, List<String>> fields = h.getHeaderFields();
        if (fields != null) for (Map.Entry<String, List<String>> x : fields.entrySet()) {
            if (x.getKey() != null && x.getKey().equalsIgnoreCase("set-cookie") && x.getValue() != null)
                for (String sc : x.getValue()) cm.setCookie(url, sc);
        }
        if (main && code >= 300 && code < 400) {
            // WebView takes no redirect from here: send the page on with a tiny page of our own (as WebDoh does)
            String to = h.getHeaderField("Location");
            h.disconnect();
            if (to == null) return null;
            String next;
            try {
                next = new URL(new URL(url), to).toString();
            } catch (IOException ex) {
                return null;
            }
            String js = next.replace("\\", "\\\\").replace("'", "\\'").replace("<", "\\x3c");
            String html = "<!doctype html><meta name=viewport content=\"width=device-width\">"
                    + "<script>location.replace('" + js + "')</script>";
            return new WebResourceResponse("text/html", "utf-8", 200, "OK", new LinkedHashMap<>(),
                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        }
        if (code >= 300 && code < 400) code = 200;   // WebView refuses 3xx here
        if (code < 100 || code > 599) code = 200;
        String mime = null, charset = null;
        String ct = h.getContentType();
        if (ct != null) {
            String[] p = ct.split(";");
            mime = p[0].trim();
            for (int i = 1; i < p.length; i++) {
                String q = p[i].trim();
                if (q.toLowerCase(Locale.ROOT).startsWith("charset=")) charset = q.substring(8).replace("\"", "").trim();
            }
        }
        if (mime == null || mime.isEmpty()) {
            String path = req.getUrl().getPath();
            mime = path == null ? null : URLConnection.guessContentTypeFromName(path);
            if (mime == null) mime = main ? "text/html" : "application/octet-stream";
        }
        Map<String, String> headers = new LinkedHashMap<>();
        if (fields != null) for (Map.Entry<String, List<String>> x : fields.entrySet()) {
            String name = x.getKey();
            if (name == null || x.getValue() == null) continue;
            String ln = name.toLowerCase(Locale.ROOT);
            if (ln.equals("set-cookie") || ln.equals("content-encoding") || ln.equals("content-length")
                    || ln.equals("transfer-encoding") || ln.equals("connection") || ln.equals("keep-alive")) continue;
            headers.put(name, String.join(", ", x.getValue()));
        }
        String reason;
        try { reason = h.getResponseMessage(); } catch (IOException ex) { reason = null; }
        if (reason == null || reason.trim().isEmpty()) reason = code < 400 ? "OK" : "Error";
        InputStream in;
        try {
            in = method.equals("HEAD") ? new ByteArrayInputStream(new byte[0])
                    : code >= 400 ? h.getErrorStream() : h.getInputStream();
        } catch (IOException ex) {
            in = null;
        }
        if (in == null) in = new ByteArrayInputStream(new byte[0]);
        return new WebResourceResponse(mime, charset, code, reason, headers, in);
    }
}
