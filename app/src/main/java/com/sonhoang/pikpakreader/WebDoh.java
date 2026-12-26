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
 * the WebView browser loads that site's requests itself, resolving names over HTTPS at the DNS
 * chosen in Settings (AdGuard by default; Cloudflare, Google, Quad9, Mullvad, NextDNS).
 * Only GET and HEAD can be loaded this way: WebView does not hand over the body of a POST.
 */
final class WebDoh {
    private WebDoh() {}

    /** One DNS-over-HTTPS service: its address and the IPs that reach it without asking any DNS. */
    static final class Provider {
        final String id, name, note, url;
        final String[] ips;
        Provider(String id, String name, String note, String url, String... ips) {
            this.id = id; this.name = name; this.note = note; this.url = url; this.ips = ips;
        }
    }

    static final Provider[] DNS = {
            new Provider("adguard", "AdGuard", "Chặn quảng cáo và theo dõi",
                    "https://dns.adguard-dns.com/dns-query", "94.140.14.14", "94.140.15.15"),
            new Provider("adguard-plain", "AdGuard không lọc", "Không chặn gì",
                    "https://unfiltered.adguard-dns.com/dns-query", "94.140.14.140", "94.140.14.141"),
            new Provider("cloudflare", "Cloudflare 1.1.1.1", "Nhanh, không chặn gì",
                    "https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.0.0.1"),
            new Provider("cloudflare-security", "Cloudflare 1.1.1.2", "Chặn trang độc hại",
                    "https://security.cloudflare-dns.com/dns-query", "1.1.1.2", "1.0.0.2"),
            new Provider("google", "Google 8.8.8.8", "Ổn định, không chặn gì",
                    "https://dns.google/dns-query", "8.8.8.8", "8.8.4.4"),
            new Provider("quad9", "Quad9 9.9.9.9", "Chặn trang độc hại và lừa đảo",
                    "https://dns.quad9.net/dns-query", "9.9.9.9", "149.112.112.112"),
            new Provider("mullvad", "Mullvad", "Không chặn gì",
                    "https://dns.mullvad.net/dns-query", "194.242.2.2"),
            new Provider("mullvad-adblock", "Mullvad chặn quảng cáo", "Chặn quảng cáo và theo dõi",
                    "https://adblock.dns.mullvad.net/dns-query", "194.242.2.3"),
            new Provider("nextdns", "NextDNS", "Danh sách chặn tự chọn trên my.nextdns.io",
                    "https://dns.nextdns.io/", "45.90.28.0", "45.90.30.0"),
    };

    static Provider provider(Context c) {
        String id = Prefs.webDns(c);
        for (Provider p : DNS) if (p.id.equals(id)) return p;
        return DNS[0];
    }

    /** The service's address; NextDNS carries the user's configuration ID in it. */
    static String url(Context c, Provider p) {
        if (!p.id.equals("nextdns")) return p.url;
        String id = Prefs.nextDnsId(c).trim();
        return id.isEmpty() ? p.url + "dns-query" : p.url + id;
    }

    /** Short name for messages, e.g. "DNS Quad9 9.9.9.9". */
    static String name(Context c) { return "DNS " + provider(c).name; }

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

    /** True when requests to this host go through the chosen DNS (every host when that is switched on). */
    static boolean on(Context c, String host) {
        if (host == null || host.isEmpty()) return false;
        if (Prefs.webDnsAll(c)) return true;
        if (!Prefs.webDohOn(c)) return false;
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

    private static String clientKey;

    /** Forgets the client so the next request uses the DNS chosen now. */
    static synchronized void reset() { client = null; clientKey = null; synchronized (DNS_CACHE) { DNS_CACHE.clear(); } }

    private static Dns doh(OkHttpClient boot, String url, String[] ips) throws UnknownHostException {
        InetAddress[] a = new InetAddress[ips.length];
        for (int i = 0; i < ips.length; i++) a[i] = InetAddress.getByName(ips[i]);   // literal addresses: no lookup
        return new DnsOverHttps.Builder().client(boot).url(HttpUrl.get(url))
                .bootstrapDnsHosts(a).includeIPv6(false).build();
    }

    private static OkHttpClient client(Context c) {
        Provider p = provider(c);
        int fragPort = Prefs.webFrag(c) ? WebFrag.port() : 0;
        String url = url(c, p);
        String key = url + "|" + fragPort;
        OkHttpClient cl = client;
        if (cl != null && key.equals(clientKey)) return cl;
        synchronized (WebDoh.class) {
            if (client != null && key.equals(clientKey)) return client;
            OkHttpClient boot = new OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build();
            Dns chosen, spare;
            try {
                chosen = doh(boot, url, p.ips);
                // when the chosen service cannot be reached, ask another one so the page still opens
                spare = p.id.startsWith("cloudflare")
                        ? doh(boot, "https://dns.google/dns-query", new String[]{"8.8.8.8", "8.8.4.4"})
                        : doh(boot, "https://cloudflare-dns.com/dns-query", new String[]{"1.1.1.1", "1.0.0.1"});
            } catch (UnknownHostException | IllegalArgumentException e) {
                throw new IllegalStateException(e);
            }
            Dns first = chosen, second = spare;
            Dns dns = host -> {
                List<InetAddress> hit = cached(host);
                if (hit != null) return hit;
                List<InetAddress> a;
                try {
                    a = first.lookup(host);
                    // a filtering DNS answers 0.0.0.0 for ad domains: that is a real block, not a failure
                    if (a.isEmpty()) a = second.lookup(host);
                } catch (UnknownHostException e) {
                    // service unreachable or no answer: ask the spare one
                    a = second.lookup(host);
                }
                remember(host, a);
                return a;
            };
            OkHttpClient.Builder cb = new OkHttpClient.Builder().dns(dns)
                    .followRedirects(true).followSslRedirects(true)
                    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS);
            // with the packet-splitting proxy on, HTTPS goes through it (it looks names up here too)
            if (fragPort > 0) cb.proxySelector(new java.net.ProxySelector() {
                @Override public List<java.net.Proxy> select(java.net.URI uri) {
                    return "https".equalsIgnoreCase(uri.getScheme())
                            ? Collections.singletonList(new java.net.Proxy(java.net.Proxy.Type.HTTP,
                                    new java.net.InetSocketAddress("127.0.0.1", fragPort)))
                            : Collections.singletonList(java.net.Proxy.NO_PROXY);
                }
                @Override public void connectFailed(java.net.URI uri, java.net.SocketAddress sa, IOException e) {}
            });
            client = cb.build();
            clientKey = key;
            synchronized (DNS_CACHE) { DNS_CACHE.clear(); }   // another DNS service may answer differently
            return client;
        }
    }

    // ------------------------------------------------------------------ answers kept for a few minutes

    /** Each new connection would otherwise ask the DNS service again over HTTPS (a round trip of its own). */
    private static final long DNS_TTL_MS = 5 * 60_000L;
    private static final java.util.LinkedHashMap<String, Object[]> DNS_CACHE = new java.util.LinkedHashMap<String, Object[]>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Object[]> e) { return size() > 300; }
    };

    @SuppressWarnings("unchecked")
    private static List<InetAddress> cached(String host) {
        synchronized (DNS_CACHE) {
            Object[] e = DNS_CACHE.get(host);
            if (e == null) return null;
            if (System.currentTimeMillis() > (Long) e[0]) { DNS_CACHE.remove(host); return null; }
            return (List<InetAddress>) e[1];
        }
    }

    private static void remember(String host, List<InetAddress> a) {
        if (a == null || a.isEmpty()) return;
        synchronized (DNS_CACHE) { DNS_CACHE.put(host, new Object[]{System.currentTimeMillis() + DNS_TTL_MS, a}); }
    }

    /** Looks a name up at the chosen DNS (the packet-splitting proxy uses this for sites that go that way). */
    static List<InetAddress> lookup(Context c, String host) throws UnknownHostException {
        return client(c).dns().lookup(host);
    }

    /**
     * Loads one request of the page through AdGuard DNS. Returns null when it cannot (a POST, or the load failed),
     * and WebView then loads it the usual way.
     */
    static WebResourceResponse fetch(Context c, WebResourceRequest req, String userAgent) {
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
        OkHttpClient cl;
        try {
            cl = client(c);
        } catch (RuntimeException e) {
            return null;
        }
        if (main) cl = cl.newBuilder().followRedirects(false).followSslRedirects(false).build();
        Response r;
        long t0 = System.currentTimeMillis();
        try {
            r = cl.newCall(b.build()).execute();
        } catch (IOException | RuntimeException e) {
            // the app's own load of the page failed; WebView then tries it itself (each try shows in "Nhật ký mạng")
            if (main) NetLog.add("trang (app tự tải qua DNS riêng): " + req.getUrl().getHost() + " không tải được sau "
                    + (System.currentTimeMillis() - t0) / 1000 + " s: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " " + e.getMessage()) + ", để trình duyệt tự thử");
            return null;
        }
        if (main) NetLog.add("trang (app tự tải qua DNS riêng): " + req.getUrl().getHost() + " trả " + r.code() + " sau "
                + (System.currentTimeMillis() - t0) + " ms");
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
