package com.sonhoang.pikpakreader;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An HLS film made clean for VLC (Sơn 20/12), through the app's own server on 127.0.0.1: the playlists are
 * rewritten to point here, and each piece is fetched with the page's headers, decrypted when it is AES-128,
 * and cut to where the MPEG-TS really starts (some sites put a picture's header in front of every piece;
 * ExoPlayer looks past it, VLC and ffmpeg give up). Nothing in VLC or ffmpeg is changed: they get standard
 * HLS. For every HLS link, not one site. The last few pieces stay in memory, the next two are fetched ahead.
 */
final class HlsProxy {

    private HlsProxy() { }

    /**
     * Pieces fetched ahead, side by side. Some servers give each connection only a trickle (Sơn 26/12, 4G: about
     * 65 KB/s a piece, a film needs more), so several pieces come at once, as the downloads do; fewer than a
     * download's 8 connections, so the site is not asked too hard.
     */
    private static final int AHEAD_PIECES = 5;
    private static final ExecutorService AHEAD = Executors.newFixedThreadPool(AHEAD_PIECES);

    /** One film: its headers, AES keys, the local address of each piece, its pieces on disk. */
    private static final class Film {
        HlsGrab.Net net;
        final Map<String, byte[]> keys = new ConcurrentHashMap<>();
        final Map<String, String> local = new ConcurrentHashMap<>();
        /** Pieces on disk (cache/hls-proxy/<film>), the newest few kept; a piece is never held in memory. */
        java.io.File dir;
        final Map<String, java.io.File> kept = new LinkedHashMap<String, java.io.File>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, java.io.File> e) {
                if (size() <= 16) return false;   // the pieces fetched ahead must not push out the one being played
                //noinspection ResultOfMethodCallIgnored
                e.getValue().delete();
                return true;
            }
        };
        /** Pieces being fetched now, so two readers (VLC, the read-ahead) never fetch the same one twice. */
        final Map<String, Object> busy = new ConcurrentHashMap<>();
        int n;
        /** The piece the player asked for last, for the pieces fetched ahead. */
        volatile int at;
        /** The player was closed: nothing more is fetched. */
        volatile boolean closed;
        /** What {@link #wrap} gave the player. */
        volatile String address;
    }

    /** The film being served now (one at a time). */
    private static volatile Film current;

    /**
     * The player of {@code address} (from {@link #wrap}) closed: the film's pieces are no longer fetched (one still on
     * its way finishes alone). A film another player opened in the meantime goes on.
     */
    static void stop(String address) {
        Film f = current;
        if (f != null && address != null && address.equals(f.address)) f.closed = true;
    }

    /**
     * The local address that serves {@code url} cleaned for VLC, or null when it is not HLS.
     * Network work: call off the main thread.
     */
    static String wrap(android.content.Context ctx, String url, String referer, String ua, String cookie) throws IOException {
        Film f = new Film();
        java.io.File root = new java.io.File(ctx.getCacheDir(), "hls-proxy");
        SettingsDialog.wipe(root);            // one film at a time: what an earlier one left goes
        f.dir = new java.io.File(root, Long.toString(System.currentTimeMillis(), 36));
        //noinspection ResultOfMethodCallIgnored
        f.dir.mkdirs();
        f.net = net(ctx, referer, ua, cookie);
        Film was = current;
        if (was != null) was.closed = true;
        current = f;
        long t0 = System.currentTimeMillis();
        String[] got;
        try {
            got = HlsGrab.fetch(f.net, url);
        } catch (IOException e) {
            NetLog.add("trình phát: danh sách " + HlsGrab.safe(url) + " lỗi sau " + (System.currentTimeMillis() - t0) + " ms: " + e.getMessage());
            throw e;
        }
        NetLog.add("trình phát: mở danh sách " + HlsGrab.safe(url) + " " + (System.currentTimeMillis() - t0) + " ms"
                + (f.net.routes() > 1 ? " (tách gói đang bật)" : " (đi thẳng)"));
        if (!got[0].contains("#EXTM3U") && !got[0].contains("#EXTINF")) return null;
        f.address = LocalServer.url(new Playlist(f, url, got));
        return f.address;
    }

    /**
     * How the film is asked for: with the page's headers and, like the browser and the downloads, through the
     * packet-splitting proxy when it is switched on (a carrier that blocks the pieces' server by name lets it through
     * there; straight, the player saw "connection failed", Sơn 26/12), the other route kept as a second way.
     */
    static HlsGrab.Net net(android.content.Context ctx, String referer, String ua, String cookie) {
        android.content.Context app = ctx.getApplicationContext();
        return new HlsGrab.Net() {
            @Override public java.net.HttpURLConnection open(String u, long from, long len) throws IOException {
                return make(u, from, len, false, false);
            }
            @Override public java.net.HttpURLConnection bare(String u, long from, long len) throws IOException {
                return make(u, from, len, true, false);
            }
            @Override public java.net.HttpURLConnection open(String u, long from, long len, int way) throws IOException {
                return make(u, from, len, (way & HlsGrab.BARE) != 0, (way & HlsGrab.ROUTE) != 0);
            }
            @Override public int routes() { return Prefs.webFrag(app) ? 2 : 1; }
            // the player is waiting: one try a way, then the other route (both kept by HlsGrab.WAYS for the next piece)
            @Override public int tries() { return 1; }
            @Override public String routeName(int route) { return Prefs.webFrag(app) == (route == 0) ? "qua tách gói" : "đi thẳng"; }

            private java.net.HttpURLConnection make(String addr, long from, long len, boolean bare, boolean other) throws IOException {
                java.net.URL u = new java.net.URL(addr);
                boolean local = "127.0.0.1".equals(u.getHost()) || "file".equals(u.getProtocol());
                int frag = !other && !local && "https".equalsIgnoreCase(u.getProtocol()) ? WebFrag.forDownloads(app) : 0;
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) (frag > 0
                        ? u.openConnection(new java.net.Proxy(java.net.Proxy.Type.HTTP, new java.net.InetSocketAddress("127.0.0.1", frag)))
                        : u.openConnection());
                c.setConnectTimeout(8_000);
                c.setReadTimeout(20_000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", ua != null && !ua.isEmpty() ? ua : PikPakApi.USER_AGENT);
                c.setRequestProperty("Accept", "*/*");
                if (!bare && referer != null && !referer.isEmpty()) {
                    c.setRequestProperty("Referer", referer);
                    android.net.Uri r = android.net.Uri.parse(referer);
                    if (r.getScheme() != null && r.getHost() != null) c.setRequestProperty("Origin", r.getScheme() + "://" + r.getHost());
                }
                if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
                if (from >= 0) c.setRequestProperty("Range", "bytes=" + from + "-" + (len > 0 ? from + len - 1 : ""));
                return c;
            }
        };
    }

    /** A playlist, rewritten when read (fetched again each time for a live one). */
    private static final class Playlist implements LocalServer.Source {
        final Film f;
        final String url;
        String[] first;          // the first fetch, used once
        byte[] text;

        Playlist(Film f, String url, String[] first) { this.f = f; this.url = url; this.first = first; }

        @Override public synchronized long size() throws IOException {
            String[] got = first != null ? first : HlsGrab.fetch(f.net, url);
            first = null;
            text = rewrite(f, got[0], got[1]).getBytes(StandardCharsets.UTF_8);
            return text.length;
        }

        @Override public synchronized InputStream open(long offset) throws IOException {
            if (text == null) size();
            return new ByteArrayInputStream(text, (int) Math.min(offset, text.length), text.length);
        }

        @Override public String name() { return "index.m3u8"; }
    }

    private static final Pattern URI_ATTR = Pattern.compile("URI=\"([^\"]*)\"");

    private static String rewrite(Film f, String body, String base) throws IOException {
        StringBuilder out = new StringBuilder();
        String[] lines = body.split("\r?\n");
        if (body.contains("#EXT-X-STREAM-INF")) {
            // master: every quality (and sound-only playlist) becomes a playlist of ours
            boolean nextIsUri = false;
            for (String raw : lines) {
                String l = raw.trim();
                if (l.isEmpty()) continue;
                if (l.startsWith("#EXT-X-STREAM-INF")) { nextIsUri = true; out.append(l).append('\n'); continue; }
                if (l.startsWith("#EXT-X-MEDIA:") || l.startsWith("#EXT-X-I-FRAME-STREAM-INF")) {
                    out.append(replaceUri(l, u -> child(f, HlsGrab.resolve(base, u)))).append('\n');
                    continue;
                }
                if (!l.startsWith("#") && nextIsUri) {
                    out.append(child(f, HlsGrab.resolve(base, l))).append('\n');
                    nextIsUri = false;
                    continue;
                }
                out.append(l).append('\n');
            }
            return out.toString();
        }
        HlsGrab.Media m = HlsGrab.mediaOf(body, base);
        boolean fmp4 = m.initUrl != null;
        int k = 0;
        for (String raw : lines) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("#EXT-X-KEY:")) {
                String method = HlsGrab.attrs(l).getOrDefault("METHOD", "NONE");
                if (!"NONE".equals(method) && !"AES-128".equals(method)) out.append(l).append('\n');   // SAMPLE-AES: left as it is
                continue;                                                                            // AES-128: we decrypt
            }
            if (l.startsWith("#EXT-X-BYTERANGE:")) continue;                                         // we fetch the range
            if (l.startsWith("#EXT-X-MAP:")) {
                HlsGrab.Seg init = new HlsGrab.Seg();
                init.url = m.initUrl;
                init.rangeStart = m.initStart;
                init.rangeLen = m.initLen;
                out.append("#EXT-X-MAP:URI=\"").append(piece(f, init, null, -1, true, "init.mp4")).append("\"\n");
                continue;
            }
            if (l.startsWith("#")) { out.append(l).append('\n'); continue; }
            if (k < m.segs.size()) {
                out.append(piece(f, m.segs.get(k), m.segs, k, fmp4, fmp4 ? "s" + k + ".m4s" : "s" + k + ".ts")).append('\n');
                k++;
            }
        }
        return out.toString();
    }

    private interface Map1 { String to(String u) throws IOException; }

    private static String replaceUri(String line, Map1 fn) throws IOException {
        Matcher mm = URI_ATTR.matcher(line);
        if (!mm.find()) return line;
        return line.substring(0, mm.start(1)) + fn.to(mm.group(1)) + line.substring(mm.end(1));
    }

    private static String child(Film f, String url) throws IOException {
        String have = f.local.get("p:" + url);
        if (have != null) return have;
        String u = LocalServer.url(new Playlist(f, url, null));
        f.local.put("p:" + url, u);
        return u;
    }

    private static String key(HlsGrab.Seg s) { return s.url + "|" + s.rangeStart + "|" + s.rangeLen; }

    private static String piece(Film f, HlsGrab.Seg s, List<HlsGrab.Seg> all, int index, boolean raw, String name) throws IOException {
        String k = key(s);
        String have = f.local.get(k);
        if (have != null) return have;
        String u = LocalServer.url(new Piece(f, s, all, index, raw, name));
        f.local.put(k, u);
        return u;
    }

    /** Fetches, decrypts and cleans a piece into a file of the film's folder (once, even when asked twice at once). */
    private static java.io.File load(Film f, HlsGrab.Seg s, boolean raw, int idx) throws Exception {
        String k = key(s);
        synchronized (f.kept) {
            java.io.File have = f.kept.get(k);
            if (have != null && have.isFile()) return have;
        }
        if (f.closed) throw new IOException("Trình phát đã đóng");
        Object lock = f.busy.computeIfAbsent(k, x -> new Object());
        synchronized (lock) {
            synchronized (f.kept) {
                java.io.File have = f.kept.get(k);
                if (have != null && have.isFile()) return have;
            }
            try {
                long t0 = System.currentTimeMillis();
                HlsGrab.Step log = new HlsGrab.Step() {
                    @Override public void at(int a, int b, long c) { }
                    @Override public void log(String line) { NetLog.add("trình phát: " + line); }
                };
                byte[] d;
                try {
                    d = fetchPiece(f, s, idx, log);
                } catch (Exception e) {
                    NetLog.add("trình phát: mảnh " + idx + " (" + HlsGrab.host(s.url) + ") không lấy được sau "
                            + (System.currentTimeMillis() - t0) + " ms: " + e.getMessage());
                    throw e;
                }
                Integer way = HlsGrab.WAYS.get(HlsGrab.host(s.url));
                NetLog.add("trình phát: mảnh " + idx + " " + (d.length / 1024) + " KB trong " + (System.currentTimeMillis() - t0) + " ms ("
                        + HlsGrab.wayName(f.net, way == null ? 0 : way) + ", " + HlsGrab.host(s.url) + ")");
                int o = raw ? 0 : HlsGrab.tsStart(d);
                java.io.File out;
                synchronized (f.kept) { out = new java.io.File(f.dir, "p" + (f.n++) + ".bin"); }
                try (java.io.FileOutputStream fo = new java.io.FileOutputStream(out)) { fo.write(d, o, d.length - o); }
                synchronized (f.kept) { f.kept.put(k, out); }
                return out;
            } finally {
                f.busy.remove(k);
            }
        }
    }

    /** A piece, every way in turn ({@link HlsGrab#bytes}), with the ways tried written to "Nhật ký mạng". */
    private static byte[] fetchPiece(Film f, HlsGrab.Seg s, int idx, HlsGrab.Step log) throws Exception {
        for (int t = 0; ; t++) {
            try { return HlsGrab.anyWay(f.net, s, f.keys, idx, log, t + 1); }
            catch (HlsGrab.Refused e) { if (t >= 2) throw e; Thread.sleep(1500L * (t + 1)); }
        }
    }

    private static final class Piece implements LocalServer.Source {
        final Film f;
        final HlsGrab.Seg s;
        final List<HlsGrab.Seg> all;
        final int index;
        final boolean raw;
        final String name;

        Piece(Film f, HlsGrab.Seg s, List<HlsGrab.Seg> all, int index, boolean raw, String name) {
            this.f = f; this.s = s; this.all = all; this.index = index; this.raw = raw; this.name = name;
        }

        private java.io.File file() throws IOException {
            try {
                return load(f, s, raw, index);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException(e);
            }
        }

        @Override public long size() throws IOException {
            // the next pieces, asked before this one arrives, so they come side by side and the film does not stop
            if (all != null) {
                f.at = index;
                for (int n = index + 1; n <= index + AHEAD_PIECES && n < all.size(); n++) {
                    HlsGrab.Seg next = all.get(n);
                    if (f.busy.containsKey(key(next))) continue;
                    synchronized (f.kept) { if (f.kept.containsKey(key(next))) continue; }
                    int nn = n;
                    AHEAD.execute(() -> {
                        // the player moved on (a seek): a piece no longer near it is not fetched
                        if (f.closed || nn <= f.at || nn > f.at + AHEAD_PIECES + 1) return;
                        try { load(f, next, raw, nn); } catch (Throwable ignored) { }
                    });
                }
            }
            return file().length();
        }

        @Override public InputStream open(long offset) throws IOException {
            java.io.FileInputStream in = new java.io.FileInputStream(file());
            long left = offset;
            while (left > 0) {
                long k = in.skip(left);
                if (k <= 0) break;
                left -= k;
            }
            return in;
        }

        @Override public String name() { return name; }
    }
}
