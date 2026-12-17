package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URLConnection;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okhttp3.dnsoverhttps.DnsOverHttps;

/**
 * WebView cannot change its DNS. When the carrier blocks a site by DNS (the page fails with
 * ERR_CONNECTION_REFUSED or ERR_NAME_NOT_RESOLVED while Firefox with AdGuard DNS opens it),
 * the WebView browser loads that site's requests itself, resolving names at AdGuard DNS over HTTPS.
 * Only GET and HEAD can be loaded this way: WebView does not hand over the body of a POST.
 */
final class WebDoh {
    private WebDoh() {}

    static final String ADGUARD = "https://dns.adguard-dns.com/dns-query";
    private static final String CLOUDFLARE = "https://cloudflare-dns.com/dns-query";
    private static final String PREFS = "webdoh", KEY = "sites";

    /** Base domains whose pages go through AdGuard DNS: saved ones (pages) and, for this run, blocked parts of pages. */
    private static volatile Set<String> saved;
    private static final Set<String> session = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static volatile OkHttpClient client;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static Set<String> saved(Context c) {
        Set<String> s = saved;
        if (s == null) {
            s = Collections.newSetFromMap(new ConcurrentHashMap<>());
            s.addAll(sp(c).getStringSet(KEY, Collections.emptySet()));
            saved = s;
        }
        return s;
    }

    static String site(String host) { return AdBlock.baseDomain(host); }

    /** True when requests to this host go through AdGuard DNS. */
    static boolean on(Context c, String host) {
        if (host == null || host.isEmpty() || !Prefs.webDohOn(c)) return false;
        String s = site(host);
        return saved(c).contains(s) || session.contains(s);
    }

    static boolean savedSite(Context c, String host) { return host != null && saved(c).contains(site(host)); }

    /** Adds or removes a page's site for good. */
    static void setSite(Context c, String host, boolean v) {
        if (host == null || host.isEmpty()) return;
        String s = site(host);
        Set<String> set = saved(c);
        if (v) set.add(s); else { set.remove(s); session.remove(s); }
        sp(c).edit().putStringSet(KEY, new HashSet<>(set)).apply();
    }

    /** A part of a page (a picture or script server) failed to connect: send it through AdGuard DNS until the app closes. */
    static void addForNow(String host) {
        if (host != null && !host.isEmpty()) session.add(site(host));
    }

    static int count(Context c) { return saved(c).size(); }

    static void clear(Context c) {
        saved(c).clear();
        session.clear();
        sp(c).edit().remove(KEY).apply();
    }

    private static OkHttpClient client() {
        OkHttpClient cl = client;
        if (cl != null) return cl;
        synchronized (WebDoh.class) {
            if (client != null) return client;
            OkHttpClient boot = new OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build();
            Dns adguard, cloudflare;
            try {
                adguard = new DnsOverHttps.Builder().client(boot).url(HttpUrl.get(ADGUARD))
                        .bootstrapDnsHosts(InetAddress.getByName("94.140.14.14"), InetAddress.getByName("94.140.15.15"))
                        .includeIPv6(false).build();
                cloudflare = new DnsOverHttps.Builder().client(boot).url(HttpUrl.get(CLOUDFLARE))
                        .bootstrapDnsHosts(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("1.0.0.1"))
                        .includeIPv6(false).build();
            } catch (UnknownHostException e) {   // literal addresses: never happens
                throw new IllegalStateException(e);
            }
            Dns first = adguard, second = cloudflare;
            Dns dns = host -> {
                try {
                    List<InetAddress> a = first.lookup(host);
                    // AdGuard answers 0.0.0.0 for ad domains: that is a real block, not a failure
                    if (!a.isEmpty()) return a;
                } catch (UnknownHostException e) {
                    // AdGuard unreachable or no answer: ask Cloudflare
                }
                return second.lookup(host);
            };
            client = new OkHttpClient.Builder().dns(dns)
                    .followRedirects(true).followSslRedirects(true)
                    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                    .build();
            return client;
        }
    }

    /**
     * Loads one request of the page through AdGuard DNS. Returns null when it cannot (a POST, or the load failed),
     * and WebView then loads it the usual way.
     */
    static WebResourceResponse fetch(WebResourceRequest req, String userAgent) {
        String method = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase(Locale.ROOT);
        if (!method.equals("GET") && !method.equals("HEAD")) return null;
        String url = req.getUrl().toString();
        if (!url.startsWith("http")) return null;
        boolean main = req.isForMainFrame();
        Request.Builder b = new Request.Builder().url(url).method(method, null);
        boolean hasUa = false;
        Map<String, String> h = req.getRequestHeaders();
        if (h != null) for (Map.Entry<String, String> e : h.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            if (k == null || v == null) continue;
            String lk = k.toLowerCase(Locale.ROOT);
            // OkHttp asks for gzip itself and unpacks it; brotli it could not read
            if (lk.equals("accept-encoding") || lk.equals("cookie") || lk.equals("host") || lk.equals("connection")) continue;
            if (lk.equals("user-agent")) hasUa = true;
            b.header(k, v);
        }
        if (!hasUa && userAgent != null) b.header("User-Agent", userAgent);
        CookieManager cm = CookieManager.getInstance();
        String cookie = cm.getCookie(url);
        if (cookie != null && !cookie.isEmpty()) b.header("Cookie", cookie);
        OkHttpClient cl = client();
        if (main) cl = cl.newBuilder().followRedirects(false).followSslRedirects(false).build();
        Response r;
        try {
            r = cl.newCall(b.build()).execute();
        } catch (IOException | RuntimeException e) {
            return null;
        }
        for (String sc : r.headers("Set-Cookie")) cm.setCookie(url, sc);
        int code = r.code();
        if (main && code >= 300 && code < 400) {
            // WebView takes no redirect from here: send the page on with a tiny page of our own
            String to = r.header("Location");
            HttpUrl next = to == null ? null : r.request().url().resolve(to);
            r.close();
            if (next == null) return null;
            String js = next.toString().replace("\\", "\\\\").replace("'", "\\'").replace("<", "\\x3c");
            String html = "<!doctype html><meta name=viewport content=\"width=device-width\">"
                    + "<script>location.replace('" + js + "')</script>";
            return new WebResourceResponse("text/html", "utf-8", 200, "OK", new LinkedHashMap<>(),
                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        }
        if (code >= 300 && code < 400) code = 200;   // a redirect that could not be followed: WebView refuses 3xx
        if (code < 100 || code > 599) code = 200;
        ResponseBody body = r.body();
        String mime = null, charset = null;
        okhttp3.MediaType mt = body == null ? null : body.contentType();
        if (mt != null) {
            mime = mt.type() + "/" + mt.subtype();
            java.nio.charset.Charset cs = mt.charset();
            if (cs != null) charset = cs.name();
        }
        if (mime == null) {
            String path = req.getUrl().getPath();
            mime = path == null ? null : URLConnection.guessContentTypeFromName(path);
            if (mime == null) mime = main ? "text/html" : "application/octet-stream";
        }
        Map<String, String> headers = new LinkedHashMap<>();
        for (String name : r.headers().names()) {
            String ln = name.toLowerCase(Locale.ROOT);
            if (ln.equals("set-cookie") || ln.equals("content-encoding") || ln.equals("content-length")
                    || ln.equals("transfer-encoding") || ln.equals("connection") || ln.equals("keep-alive")) continue;
            headers.put(name, String.join(", ", r.headers(name)));
        }
        String reason = r.message();
        if (reason == null || reason.trim().isEmpty()) reason = code < 400 ? "OK" : "Error";
        InputStream in = body == null || method.equals("HEAD") ? new ByteArrayInputStream(new byte[0]) : body.byteStream();
        if (body != null && method.equals("HEAD")) r.close();
        return new WebResourceResponse(mime, charset, code, reason, headers, in);
    }
}
