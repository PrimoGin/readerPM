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

    private static final ExecutorService AHEAD = Executors.newFixedThreadPool(3);

    /** One film: its headers, AES keys, the local address of each piece, the pieces kept in memory. */
    private static final class Film {
        HlsGrab.Net net;
        final Map<String, byte[]> keys = new ConcurrentHashMap<>();
        final Map<String, String> local = new ConcurrentHashMap<>();
        final Map<String, byte[]> kept = new LinkedHashMap<String, byte[]>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 8; }
        };
    }

    /**
     * The local address that serves {@code url} cleaned for VLC, or null when it is not HLS.
     * Network work: call off the main thread.
     */
    static String wrap(String url, String referer, String ua, String cookie) throws IOException {
        Film f = new Film();
        f.net = (addr, from, len) -> {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(addr).openConnection();
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", ua != null && !ua.isEmpty() ? ua : PikPakApi.USER_AGENT);
            if (referer != null && !referer.isEmpty()) c.setRequestProperty("Referer", referer);
            if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            if (from >= 0) c.setRequestProperty("Range", "bytes=" + from + "-" + (len > 0 ? from + len - 1 : ""));
            return c;
        };
        String[] got = HlsGrab.fetch(f.net, url);
        if (!got[0].contains("#EXTM3U") && !got[0].contains("#EXTINF")) return null;
        return LocalServer.url(new Playlist(f, url, got));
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

    /** Fetches, decrypts and cleans a piece, keeping it in the film's small memory. */
    private static byte[] load(Film f, HlsGrab.Seg s, boolean raw) throws Exception {
        String k = key(s);
        synchronized (f.kept) {
            byte[] b = f.kept.get(k);
            if (b != null) return b;
        }
        byte[] d = HlsGrab.bytes(f.net, s, f.keys);
        if (!raw) {
            int o = HlsGrab.tsStart(d);
            if (o > 0) d = java.util.Arrays.copyOfRange(d, o, d.length);
        }
        synchronized (f.kept) { f.kept.put(k, d); }
        return d;
    }

    private static final class Piece implements LocalServer.Source {
        final Film f;
        final HlsGrab.Seg s;
        final List<HlsGrab.Seg> all;
        final int index;
        final boolean raw;
        final String name;
        volatile byte[] data;

        Piece(Film f, HlsGrab.Seg s, List<HlsGrab.Seg> all, int index, boolean raw, String name) {
            this.f = f; this.s = s; this.all = all; this.index = index; this.raw = raw; this.name = name;
        }

        @Override public long size() throws IOException {
            try {
                data = load(f, s, raw);
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException(e);
            }
            // the next two pieces, so the film does not stop between them
            if (all != null) for (int n = index + 1; n <= index + 2 && n < all.size(); n++) {
                HlsGrab.Seg next = all.get(n);
                AHEAD.execute(() -> { try { load(f, next, raw); } catch (Exception ignored) { } });
            }
            return data.length;
        }

        @Override public InputStream open(long offset) throws IOException {
            byte[] d = data;
            if (d == null) { size(); d = data; }
            return new ByteArrayInputStream(d, (int) Math.min(offset, d.length), d.length);
        }

        @Override public String name() { return name; }
    }
}
