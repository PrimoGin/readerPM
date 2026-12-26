package com.sonhoang.pikpakreader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Saves an HLS stream (an .m3u8 playlist of small pieces): reads the playlist, fetches the pieces
 * several at a time (each into its own file, so a stopped download keeps the pieces it has),
 * decrypts AES-128 pieces, then joins them into one file. The caller turns that into an MP4.
 */
final class HlsGrab {

    private HlsGrab() { }

    /** One quality of a master playlist. */
    static final class Variant {
        String url, audioUrl, resolution, codecs;
        long bandwidth;
        int height;

        String label() {
            String q = height > 0 ? height + "p" : resolution != null ? resolution : "Tự động";
            return q + (bandwidth > 0 ? " · " + String.format(java.util.Locale.ROOT, "%.1f", bandwidth / 1e6) + " Mb/s" : "");
        }
    }

    /** One piece of a media playlist. */
    static final class Seg {
        String url, keyUrl;
        byte[] iv;
        long seq, rangeStart = -1, rangeLen = -1;
        /** Length from its #EXTINF, in seconds (0 unknown). */
        double dur;
    }

    static final class Media {
        String initUrl;
        long initStart = -1, initLen = -1;
        final List<Seg> segs = new ArrayList<>();
        boolean live, sampleAes;
        double seconds;
    }

    interface Net {
        HttpURLConnection open(String url, long from, long len) throws IOException;

        /** The same request without the page's name (Referer, Origin): some picture and video stores refuse those. */
        default HttpURLConnection bare(String url, long from, long len) throws IOException { return open(url, from, len); }

        /** What the requests carry, for the log: "Referer, Origin, cookie" (never the values). */
        default String sends(boolean bare) { return bare ? "không Referer" : "Referer"; }

        /** A request asked one of the ways ({@link #BARE}, {@link #ROUTE}). */
        default HttpURLConnection open(String url, long from, long len, int way) throws IOException {
            return (way & BARE) != 0 ? bare(url, from, len) : open(url, from, len);
        }

        /** 2 when there is a second way to the server (through the splitting proxy and its DNS, or straight). */
        default int routes() { return 1; }

        /** The way to the server, for the log ("qua tách gói", "đi thẳng"). */
        default String routeName(int route) { return route == 0 ? "đường thường" : "đường thứ hai"; }

        /** How many times a broken connection is tried again on one way (a player waits: fewer, Sơn 26/12). */
        default int tries() { return 3; }

        /** The address the phone's own DNS gives for {@code host} when asked {@code way}, for the log ("" not known). */
        default String ip(String host, int way) { return ""; }
    }

    /** Ways of asking for a piece: without the page's name (Referer, Origin), and by the other route. */
    static final int BARE = 1, ROUTE = 2;

    /** Per server: the way that last gave a piece, asked first next time (also by the player and other jobs). */
    static final Map<String, Integer> WAYS = new java.util.concurrent.ConcurrentHashMap<>();

    static String host(String url) {
        try { return new URL(url).getHost(); } catch (Exception e) { return ""; }
    }

    /** The ways to try for a piece on {@code host}: the one that worked last first. */
    static int[] ways(Net net, String host) {
        int n = net.routes() > 1 ? 4 : 2;
        Integer best = WAYS.get(host);
        int b = best == null || best >= n ? 0 : best;
        int[] w = new int[n];
        w[0] = b;
        for (int k = 0, at = 1; k < n; k++) if (k != b) w[at++] = k;
        return w;
    }

    static String wayName(Net net, int way) {
        return ((way & BARE) != 0 ? "không Referer" : "có Referer") + ", " + net.routeName(way & ROUTE);
    }

    /** A fresh copy of the playlist being downloaded, for new addresses when the old ones ran out. */
    interface Renew {
        Media get() throws Exception;
    }


    static String text(Net net, String url) throws IOException { return fetch(net, url)[0]; }

    /** {body, address it finally came from}: follows redirects itself, also http to https,
     *  which HttpURLConnection will not do on its own. */
    static String[] fetch(Net net, String url) throws IOException {
        // a list kept from a page in the app's files (WebBrowserActivity.savedList): read as it is
        if (url.startsWith("file:")) {
            try (InputStream in = new FileInputStream(new File(java.net.URI.create(url)))) {
                return new String[]{new String(readAll(in), StandardCharsets.UTF_8), url};
            } catch (IllegalArgumentException e) {
                throw new IOException("Danh sách phim này không còn, anh mở lại trang để bắt lại");
            } catch (java.io.FileNotFoundException e) {
                throw new IOException("Danh sách phim này không còn, anh mở lại trang để bắt lại");
            }
        }
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = net.open(url, -1, -1);
            try {
                int code = c.getResponseCode();
                String loc = c.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) { url = resolve(url, loc); continue; }
                if (code >= 400) {
                    Refused r = refusal(c, code);
                    if (r != null) throw r;
                    throw new IOException("Máy chủ trả lỗi " + code);
                }
                String last = c.getURL() != null ? c.getURL().toString() : url;
                return new String[]{new String(readAll(c.getInputStream()), StandardCharsets.UTF_8), last};
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Chuyển hướng quá nhiều lần");
    }

    static byte[] readAll(InputStream in) throws IOException { return readAll(in, -1); }

    /** {@code hint}: the expected length (Content-Length), so a big piece is not copied over and over as it grows. */
    static byte[] readAll(InputStream in, long hint) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(hint > 0 && hint < 256L * 1024 * 1024 ? (int) hint + 1024 : 64 * 1024);
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = i.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    static String resolve(String base, String rel) {
        try { return new URL(new URL(base), rel.trim()).toString(); } catch (Exception e) { return rel.trim(); }
    }

    private static final Pattern ATTR = Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)");

    static Map<String, String> attrs(String line) {
        Map<String, String> m = new HashMap<>();
        int colon = line.indexOf(':');
        Matcher x = ATTR.matcher(colon < 0 ? line : line.substring(colon + 1));
        while (x.find()) {
            String v = x.group(2);
            if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) v = v.substring(1, v.length() - 1);
            m.put(x.group(1), v);
        }
        return m;
    }

    /** The qualities of a master playlist, best first; empty when the URL is already a media playlist. */
    static List<Variant> variants(Net net, String url) throws IOException {
        return variantsOf(text(net, url), url);
    }

    static List<Variant> variantsOf(String body, String url) {
        List<Variant> out = new ArrayList<>();
        if (!body.contains("#EXT-X-STREAM-INF")) return out;
        Map<String, String> audio = new HashMap<>();   // group -> uri (default one first)
        String[] lines = body.split("\r?\n");
        for (String l : lines) {
            if (!l.startsWith("#EXT-X-MEDIA:")) continue;
            Map<String, String> a = attrs(l);
            if (!"AUDIO".equals(a.get("TYPE")) || a.get("URI") == null) continue;
            String g = a.get("GROUP-ID");
            if (!audio.containsKey(g) || "YES".equals(a.get("DEFAULT"))) audio.put(g, resolve(url, a.get("URI")));
        }
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("#EXT-X-STREAM-INF")) continue;
            Map<String, String> a = attrs(lines[i]);
            String uri = null;
            for (int j = i + 1; j < lines.length; j++) {
                String s = lines[j].trim();
                if (s.isEmpty() || s.startsWith("#")) continue;
                uri = s;
                break;
            }
            if (uri == null) continue;
            Variant v = new Variant();
            v.url = resolve(url, uri);
            try { v.bandwidth = Long.parseLong(a.getOrDefault("BANDWIDTH", "0")); } catch (Exception ignored) { }
            v.resolution = a.get("RESOLUTION");
            v.codecs = a.get("CODECS");
            if (v.resolution != null && v.resolution.contains("x")) {
                try { v.height = Integer.parseInt(v.resolution.substring(v.resolution.indexOf('x') + 1)); } catch (Exception ignored) { }
            }
            String g = a.get("AUDIO");
            if (g != null) v.audioUrl = audio.get(g);
            out.add(v);
        }
        out.sort((x, y) -> x.height != y.height ? Integer.compare(y.height, x.height) : Long.compare(y.bandwidth, x.bandwidth));
        return out;
    }

    static Media media(Net net, String url) throws IOException {
        String body = text(net, url);
        if (body.contains("#EXT-X-STREAM-INF")) {   // a master playlist after all: take its best quality
            List<Variant> v = variantsOf(body, url);
            if (!v.isEmpty()) return media(net, v.get(0).url);
        }
        return mediaOf(body, url);
    }

    /** What the found-video list shows before a download: qualities, length, whether it is short or live. */
    static final class Info {
        boolean failed, master, live;
        String why = "";                       // short reason when failed
        final long at = System.currentTimeMillis();
        final List<Variant> variants = new ArrayList<>();
        double seconds;
        int segs;
        String firstSeg = "";

        /** Rough size of one quality from its bandwidth and the length (0 when unknown). */
        long size(Variant v) { return v.bandwidth > 0 && seconds > 0 && !live ? (long) (v.bandwidth / 8.0 * seconds) : 0; }
    }

    /** Reads a playlist (and, for a master, its best quality) without downloading any video. */
    static Info probe(Net net, String url) {
        Info in = new Info();
        try {
            String[] got = fetch(net, url);
            String body = got[0];
            url = got[1];
            if (!body.contains("#EXTM3U") && !body.contains("#EXTINF") && !body.contains("#EXT-X-STREAM-INF")) {
                in.failed = true;
                in.why = "không phải danh sách HLS";
                return in;
            }
            Media m;
            if (body.contains("#EXT-X-STREAM-INF")) {
                in.master = true;
                in.variants.addAll(variantsOf(body, url));
                if (in.variants.isEmpty()) { in.failed = true; in.why = "danh sách chất lượng rỗng"; return in; }
                String[] v = fetch(net, in.variants.get(0).url);
                m = mediaOf(v[0], v[1]);
            } else {
                m = mediaOf(body, url);
            }
            in.live = m.live;
            in.seconds = m.seconds;
            in.segs = m.segs.size();
            if (!m.segs.isEmpty()) {
                String f = m.segs.get(0).url;
                int q = f.indexOf('?');
                in.firstSeg = q < 0 ? f : f.substring(0, q);
            }
        } catch (java.net.SocketTimeoutException e) {
            in.failed = true;
            in.why = "máy chủ trả lời quá chậm";
        } catch (java.net.UnknownHostException e) {
            in.failed = true;
            in.why = "không tìm thấy máy chủ";
        } catch (Exception e) {
            in.failed = true;
            String msg = e.getMessage();
            in.why = msg != null && msg.startsWith("Máy chủ") ? msg.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + msg.substring(1)
                    : e.getClass().getSimpleName();
        }
        return in;
    }

    static Media mediaOf(String body, String url) {
        Media m = new Media();
        m.live = !body.contains("#EXT-X-ENDLIST") && !body.contains("#EXT-X-PLAYLIST-TYPE:VOD");
        long seq = 0;
        String keyUrl = null;
        byte[] keyIv = null;
        long nextRange = 0, rStart = -1, rLen = -1;
        double extinf = 0;
        for (String raw : body.split("\r?\n")) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                try { seq = Long.parseLong(l.substring(22).trim()); } catch (Exception ignored) { }
            } else if (l.startsWith("#EXT-X-KEY:")) {
                Map<String, String> a = attrs(l);
                String method = a.getOrDefault("METHOD", "NONE");
                if ("NONE".equals(method)) { keyUrl = null; keyIv = null; }
                else if ("AES-128".equals(method)) {
                    keyUrl = resolve(url, a.get("URI"));
                    keyIv = a.containsKey("IV") ? hex(a.get("IV")) : null;
                } else m.sampleAes = true;
            } else if (l.startsWith("#EXT-X-MAP:")) {
                Map<String, String> a = attrs(l);
                m.initUrl = resolve(url, a.get("URI"));
                String br = a.get("BYTERANGE");
                if (br != null) {
                    long[] r = range(br, 0);
                    m.initLen = r[0];
                    m.initStart = r[1];
                }
            } else if (l.startsWith("#EXTINF:")) {
                try {
                    String d = l.substring(8);
                    int c = d.indexOf(',');
                    extinf = Double.parseDouble(c < 0 ? d : d.substring(0, c));
                    m.seconds += extinf;
                } catch (Exception ignored) { }
            } else if (l.startsWith("#EXT-X-BYTERANGE:")) {
                long[] r = range(l.substring(17), nextRange);
                rLen = r[0];
                rStart = r[1];
            } else if (!l.startsWith("#")) {
                Seg s = new Seg();
                s.url = resolve(url, l);
                s.seq = seq++;
                s.dur = extinf;
                extinf = 0;
                s.keyUrl = keyUrl;
                s.iv = keyIv;
                if (rLen > 0) {
                    s.rangeStart = rStart;
                    s.rangeLen = rLen;
                    nextRange = rStart + rLen;
                    rLen = -1;
                }
                m.segs.add(s);
            }
        }
        return m;
    }

    /**
     * A playlist of pieces {@code k}.. of {@code m}, for ffmpeg to read from there (its -ss does not seek in HLS):
     * absolute addresses, the same keys and sequence numbers (AES IVs come from them), explicit byte ranges.
     */
    static String from(Media m, int k) {
        StringBuilder w = new StringBuilder();
        double top = 1;
        for (int i = k; i < m.segs.size(); i++) top = Math.max(top, m.segs.get(i).dur);
        w.append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:").append((long) Math.ceil(top))
                .append("\n#EXT-X-MEDIA-SEQUENCE:").append(m.segs.get(k).seq).append("\n#EXT-X-PLAYLIST-TYPE:VOD\n");
        if (m.initUrl != null) {
            w.append("#EXT-X-MAP:URI=\"").append(m.initUrl).append('"');
            if (m.initLen > 0) w.append(",BYTERANGE=\"").append(m.initLen).append('@').append(Math.max(0, m.initStart)).append('"');
            w.append('\n');
        }
        String key = "";
        for (int i = k; i < m.segs.size(); i++) {
            Seg g = m.segs.get(i);
            String kk = g.keyUrl == null ? "#EXT-X-KEY:METHOD=NONE"
                    : "#EXT-X-KEY:METHOD=AES-128,URI=\"" + g.keyUrl + "\"" + (g.iv != null ? ",IV=0x" + hexOf(g.iv) : "");
            if (!kk.equals(key) && !(key.isEmpty() && g.keyUrl == null)) w.append(kk).append('\n');
            key = kk;
            if (g.rangeLen > 0) w.append("#EXT-X-BYTERANGE:").append(g.rangeLen).append('@').append(Math.max(0, g.rangeStart)).append('\n');
            w.append(String.format(java.util.Locale.ROOT, "#EXTINF:%.3f,\n", g.dur)).append(g.url).append('\n');
        }
        return w.append("#EXT-X-ENDLIST\n").toString();
    }

    private static String hexOf(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
        return sb.toString();
    }

    /** "len[@start]" -> {len, start} */
    private static long[] range(String s, long next) {
        s = s.trim();
        int at = s.indexOf('@');
        long len = Long.parseLong(at < 0 ? s : s.substring(0, at));
        long start = at < 0 ? next : Long.parseLong(s.substring(at + 1));
        return new long[]{len, start};
    }

    private static byte[] hex(String s) {
        s = s.trim();
        if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        while (s.length() < 32) s = "0" + s;
        byte[] b = new byte[16];
        for (int i = 0; i < 16; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    interface Step {
        /** pieces done, bytes so far; throws to stop (pause / cancel). */
        void at(int segsDone, int segsTotal, long bytes) throws Exception;

        /** A line for the download's row while it lasts ({@code ms}): why it waits. */
        default void say(String text, long ms) { }

        /** A line for the download's log (no cookie, no full address). */
        default void log(String line) { }
    }

    /**
     * What the server answered instead of a piece or a list (403, 404, 410, 429, 5xx, or a web page), with a few
     * facts that are safe to paste: no cookie, no address.
     */
    static class Refused extends IOException {
        final int code;
        final long waitMs;
        final boolean block;
        final String facts;

        Refused(int code, long waitMs, boolean block, String facts) {
            super(reason(code, block));
            this.code = code;
            this.waitMs = waitMs;
            this.block = block;
            this.facts = facts;
        }

        static String reason(int code, boolean block) {
            if (code == 404 || code == 410) return "Mảnh không còn (" + code + ")";
            if (code == 429) return "Máy chủ báo tải quá nhanh (429)";
            if (code == 200) return "Máy chủ trả trang web thay vì đoạn phim";
            if (code >= 500) return "Máy chủ đang bận (" + code + ")";
            return "Máy chủ từ chối (" + code + ")" + (block ? ", trang chặn" : "");
        }
    }

    /** The server says a piece is not there (404, 410). */
    static final class Gone extends Refused {
        Gone(int code) { this(code, ""); }
        Gone(int code, String facts) { super(code, 0, false, facts); }
    }

    /** The playlist itself is refused when read again: its link ran out, a new one has to come from the page. */
    static final class Expired extends IOException {
        Expired(Refused cause) { super("Link hết hạn: đọc lại danh sách bị từ chối (" + cause.code + ")", cause); }
    }

    /** A refusal, or null when {@code code} is not one (another error). Reads at most 4 KB of the answer. */
    static Refused refusal(HttpURLConnection c, int code) {
        boolean busy = code == 429 || code == 502 || code == 503 || code == 504 || code >= 520 && code <= 530;
        if (code != 403 && code != 404 && code != 410 && code != 401 && !busy) return null;
        String server = c.getHeaderField("Server"), type = c.getHeaderField("Content-Type"), ra = c.getHeaderField("Retry-After");
        boolean ray = c.getHeaderField("CF-RAY") != null || c.getHeaderField("cf-ray") != null;
        String body = "";
        try {
            InputStream es = c.getErrorStream();
            if (es != null) try (InputStream in = es) {
                byte[] b = new byte[4096];
                int n, at = 0;
                while (at < b.length && (n = in.read(b, at, b.length - at)) > 0) at += n;
                body = new String(b, 0, at, StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) { }
        String block = blockPage(body);
        String said = jsonSays(body);
        long wait = 0;
        if (ra != null) {
            try { wait = Long.parseLong(ra.trim()) * 1000; } catch (NumberFormatException e) {
                try { wait = Math.max(0, new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US).parse(ra.trim()).getTime() - System.currentTimeMillis()); }
                catch (Exception ignored) { }
            }
        }
        StringBuilder f = new StringBuilder().append(code);
        if (server != null) f.append(" · máy chủ ").append(clip(server, 24));
        if (ray) f.append(" · có cf-ray");
        if (type != null) f.append(" · ").append(clip(type.split(";")[0].trim(), 30));
        if (ra != null) f.append(" · Retry-After ").append(wait / 1000).append(" s");
        if (block != null) f.append(" · trang chặn (").append(block).append(")");
        if (said != null) f.append(" · máy chủ nói: ").append(said);
        else if (block == null && !body.isEmpty()) f.append(" · trả ").append(body.trim().startsWith("<") ? "trang web" : "chữ").append(" ").append(body.length()).append(" byte");
        if (code == 404 || code == 410) return new Gone(code, f.toString());
        return new Refused(code, wait, block != null, f.toString());
    }

    private static final Pattern JSON_FIELD = Pattern.compile(
            "\"(code|status_code|statusCode|err_no|errno|errcode|error_code|message|msg|error|status_msg|reason|detail)\"\\s*:\\s*(\"([^\"]{0,120})\"|-?\\d+)");

    /** The code and message of a JSON error, without ids or tokens (long runs of letters and digits), or null. */
    static String jsonSays(String body) {
        if (body == null || !body.trim().startsWith("{")) return null;
        Matcher m = JSON_FIELD.matcher(body);
        StringBuilder b = new StringBuilder();
        int n = 0;
        while (m.find() && n < 4) {
            String v = m.group(3) != null ? m.group(3) : m.group(2);
            v = v.replaceAll("\\?\\S*", "").replaceAll("[A-Za-z0-9_\\-]{16,}", "…").replaceAll("https?://\\S+", "…").trim();
            if (b.length() > 0) b.append(", ");
            b.append(m.group(1)).append('=').append(clip(v, 60));
            n++;
        }
        return b.length() == 0 ? null : b.toString();
    }

    /** What kind of block page {@code body} is, or null. Only a few words are looked for; nothing is copied. */
    static String blockPage(String body) {
        if (body == null || body.isEmpty()) return null;
        String b = body.toLowerCase(java.util.Locale.ROOT);
        if (b.contains("just a moment") || b.contains("cf-chl") || b.contains("challenge-platform")) return "Cloudflare hỏi người hay máy";
        if (b.contains("attention required") || b.contains("you have been blocked") || b.contains("cloudflare")) return "Cloudflare";
        if (b.contains("captcha")) return "captcha";
        if (b.contains("access denied")) return "cấm truy cập";
        if (b.contains("too many requests") || b.contains("rate limit")) return "tải quá nhanh";
        return null;
    }

    private static String clip(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }

    /** Host and file name only, for the log: no query (tokens), no folder (often a key of its own). */
    static String safe(String url) {
        if (url.startsWith("file:")) return "danh sách lấy từ trang";
        try {
            URL u = new URL(url);
            String p = u.getPath();
            int k = p.lastIndexOf('/');
            return u.getHost() + (k > 0 ? "/…" : "") + (k >= 0 ? p.substring(k) : p);
        } catch (Exception e) { return "?"; }
    }

    /**
     * How fast one download may ask: as many connections as set, halved on each wave of refusals with a pause that
     * grows (5 s, 10 s … 2 min, or the server's Retry-After), one more connection after a run of good pieces. Kept
     * for the whole job, so a new try does not start at full speed again.
     */
    static final class Gate {
        static volatile long FIRST_PAUSE = 5_000, MAX_PAUSE = 120_000, MAX_RETRY_AFTER = 5 * 60_000, STALL = 5 * 60_000;
        static volatile int SPEED_UP_AFTER = 15;
        private int max, allowed, busy, okRun;
        private long until, pause, lastOk = System.currentTimeMillis();
        private boolean stopped;

        Gate(int max) { this.max = Math.max(1, max); allowed = this.max; }

        /** A new try: no one inside, the setting may have changed. Keeps the pace it had. */
        synchronized void start(int connections) {
            max = Math.max(1, connections);
            allowed = Math.max(1, Math.min(allowed, max));
            busy = 0;
            stopped = false;
            lastOk = System.currentTimeMillis();
        }

        synchronized void enter() throws InterruptedException {
            while (true) {
                if (stopped) throw new InterruptedException("dừng");
                long now = System.currentTimeMillis();
                if (now < until) { wait(Math.min(500, until - now)); continue; }
                if (busy < allowed) { busy++; return; }
                wait(500);
            }
        }

        synchronized void leave() { busy = Math.max(0, busy - 1); notifyAll(); }
        synchronized void stop() { stopped = true; notifyAll(); }

        /** Waits out a pause still running (before the list is read again). */
        void clear() throws InterruptedException {
            long w;
            while ((w = left()) > 0) Thread.sleep(Math.min(w, 500));
        }

        synchronized long left() { return Math.max(0, until - System.currentTimeMillis()); }
        synchronized int allowed() { return allowed; }

        synchronized void ok() {
            lastOk = System.currentTimeMillis();
            pause /= 2;
            if (++okRun >= SPEED_UP_AFTER && allowed < max) { allowed++; okRun = 0; }
        }

        /** A refusal: the first of a wave halves the connections and starts a pause. Returns how long to wait. */
        synchronized long refused(long retryAfter) {
            okRun = 0;
            long now = System.currentTimeMillis();
            if (now < until) return until - now;
            allowed = Math.max(1, allowed / 2);
            pause = pause <= 0 ? FIRST_PAUSE : Math.min(MAX_PAUSE, pause * 2);
            long w = Math.max(pause, Math.min(Math.max(0, retryAfter), MAX_RETRY_AFTER));
            until = now + w;
            return w;
        }

        /** No piece for a long time while refused: give this try up. */
        synchronized boolean stalled() { return System.currentTimeMillis() - lastOk > STALL; }
        synchronized long lastOk() { return lastOk; }
    }

    /**
     * The playlist one download works from. A piece the server refuses makes it read the playlist again for new
     * addresses, once for all the threads that wait on it (the iPhone app's HLSDownload.Book). The list itself
     * refused when read again means its link ran out ({@link #listRefused}).
     */
    static final class Book {
        private Media list;
        private int edition, got, gotAtRenewal = -1, missesInRow;
        private final Renew renew;
        private final Step log;
        private int sameTold;
        final java.util.Set<Integer> lost = java.util.concurrent.ConcurrentHashMap.newKeySet();
        /** Set when reading the list again was refused (403, 404, 410). */
        volatile Refused listRefused;
        /** Pieces the server did not give (404, 410): asked again in rounds after the others ({@link #ROUNDS}). */
        final java.util.Set<Integer> later = java.util.concurrent.ConcurrentHashMap.newKeySet();

        Book(Media list, Renew renew) { this(list, renew, null); }
        Book(Media list, Renew renew, Step log) { this.list = list; this.renew = renew; this.log = log; }

        synchronized Media list() { return list; }
        synchronized int edition() { return edition; }
        synchronized void arrived() { got++; missesInRow = 0; }

        private void log(String s) { if (log != null) log.log(s); }

        /**
         * Whether there is a newer list than edition {@code seen}; asks for one when not. Not asked again before a
         * piece came since the last time: a link that has run out would be read over and over.
         */
        synchronized boolean renewed(int seen) {
            if (edition > seen) return true;
            if (renew == null || got <= gotAtRenewal) return false;
            return readAgain();
        }

        /** Reads the list again now (once per round of the waiting pieces). */
        synchronized boolean readAgain() {
            if (renew == null) return false;
            gotAtRenewal = got;
            Media fresh;
            try { fresh = renew.get(); }
            catch (Refused e) {
                if (e.code == 403 || e.code == 404 || e.code == 410 || e.code == 401) listRefused = e;
                log("đọc lại danh sách: bị từ chối · " + e.facts);
                return false;
            }
            catch (Exception e) { log("đọc lại danh sách: lỗi " + e.getMessage()); return false; }
            if (fresh == null || fresh.segs.size() != list.segs.size()) {
                log("đọc lại danh sách: số mảnh khác (" + (fresh == null ? 0 : fresh.segs.size()) + " / " + list.segs.size() + "), bỏ qua");
                return false;
            }
            int moved = 0;
            for (int i = 0; i < fresh.segs.size(); i++) if (!fresh.segs.get(i).url.equals(list.segs.get(i).url)) moved++;
            if (moved == 0) {
                if (sameTold++ == 0) log("đọc lại danh sách: link mảnh y như cũ (không phải hết hạn)");
                return false;
            }
            log("đọc lại danh sách: " + moved + "/" + fresh.segs.size() + " link mảnh đã đổi, tải bằng link mới");
            list = fresh;
            edition++;
            return true;
        }

    }

    /**
     * The pauses before each round of asking again for the pieces the server did not give (404): about 6 minutes in
     * all, so a store that answers on and off has time to give them (Sơn 25/12: piece 2 came 11 s later).
     */
    static volatile long[] ROUNDS = {10_000, 20_000, 40_000, 60_000, 90_000, 120_000};

    /**
     * Fetches every piece of {@code m} into {@code dir} (keeps pieces already there), then joins them into
     * {@code out}. Refused pieces slow the download down ({@link Gate}); a piece the server does not have (404)
     * gets new addresses from {@code renew} (may be null), then is left out. Returns how many were left out.
     */
    static int grab(Net net, Media m, File dir, File out, int connections, Renew renew, Step step) throws Exception {
        return grab(net, m, dir, out, connections, renew, step, null);
    }

    static int grab(Net net, Media m, File dir, File out, int connections, Renew renew, Step step, Gate gate) throws Exception {
        if (m.sampleAes) throw new Exception("Video có khoá bảo vệ (SAMPLE-AES/DRM), không tải được");
        if (m.segs.isEmpty()) throw new Exception("Danh sách video trống");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        Map<String, byte[]> keys = new java.util.concurrent.ConcurrentHashMap<>();
        int total = m.segs.size();
        Book book = new Book(m, renew, step);
        Gate g = gate != null ? gate : new Gate(connections);
        g.start(Math.min(16, connections));
        // the init piece (fMP4) first: by the time the pieces are joined its link may have run out
        File init = new File(dir, "init.bin");
        if (m.initUrl != null && !init.exists()) {
            Seg is = new Seg();
            is.url = m.initUrl;
            is.rangeStart = m.initStart;
            is.rangeLen = m.initLen;
            byte[] d = bytes(net, is, null);
            File tmp = new File(dir, "init.part");
            try (OutputStream o = new FileOutputStream(tmp)) { o.write(d); }
            if (!tmp.renameTo(init)) throw new IOException("Không ghi được file tạm");
        }
        AtomicInteger nextIdx = new AtomicInteger(0);
        AtomicInteger done = new AtomicInteger(0);
        AtomicLong bytes = new AtomicLong(0);
        for (int i = 0; i < total; i++) {
            File f = seg(dir, i);
            if (f.exists()) { done.incrementAndGet(); bytes.addAndGet(f.length()); }
        }
        int had = done.get();
        AtomicReference<Exception> failed = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        int n = Math.max(1, Math.min(connections, 16));
        step.log("bắt đầu: có sẵn " + had + "/" + total + " mảnh · " + g.allowed() + "/" + n + " luồng · " + safe(m.segs.get(0).url));
        for (int t = 0; t < n; t++) {
            Thread th = new Thread(() -> {
                int i;
                while (failed.get() == null && (i = nextIdx.getAndIncrement()) < total) {
                    File f = seg(dir, i);
                    if (f.exists()) continue;
                    try {
                        fetchOne(net, book, g, keys, i, f, bytes, done, step);
                    } catch (Exception e) {
                        failed.compareAndSet(null, e);
                        g.stop();
                    }
                }
            }, "hls-" + t);
            threads.add(th);
            th.start();
        }
        while (true) {
            boolean alive = false;
            for (Thread t : threads) if (t.isAlive()) { alive = true; break; }
            try { step.at(done.get(), total, bytes.get()); } catch (Exception e) { if (failed.compareAndSet(null, e)) g.stop(); }
            if (!alive) break;
            Thread.sleep(300);
        }
        if (failed.get() != null) {
            step.log("lượt dừng ở " + done.get() + "/" + total + " mảnh: " + failed.get().getMessage());
            throw failed.get();
        }
        // the pieces the server did not give: asked again in rounds, the pauses growing, before any counts as lost
        // the rounds go on (the last pause again, up to twice as many) while a round still brings pieces
        int rounds = ROUNDS.length;
        for (int r = 0; r < rounds && !book.later.isEmpty(); r++) {
            long gap = ROUNDS[Math.min(r, ROUNDS.length - 1)];
            int left = book.later.size();
            step.log("vòng hỏi lại " + (r + 1) + "/" + rounds + ": còn " + left + " mảnh máy chủ chưa trả, chờ " + gap / 1000 + " giây");
            step.say("Còn " + left + " mảnh máy chủ chưa trả, hỏi lại sau " + Math.max(1, gap / 1000) + " giây (vòng " + (r + 1) + "/" + rounds + ")", gap);
            long until = System.currentTimeMillis() + gap;
            while (System.currentTimeMillis() < until) {
                step.at(done.get(), total, bytes.get());
                Thread.sleep(Math.min(300, Math.max(1, until - System.currentTimeMillis())));
            }
            g.clear();
            book.readAgain();
            if (book.listRefused != null) throw new Expired(book.listRefused);
            List<Integer> again = new ArrayList<>(book.later);
            java.util.Collections.sort(again);
            for (int i : again) {
                step.at(done.get(), total, bytes.get());
                File f = seg(dir, i);
                Media now = book.list();
                try {
                    g.enter();
                    try {
                        long got = piece(net, now.segs.get(i), keys, f, now.initUrl == null, i, step, r + 2);
                        bytes.addAndGet(got);
                        done.incrementAndGet();
                        book.arrived();
                        g.ok();
                        book.later.remove(i);
                        step.log("mảnh " + i + ": được ở vòng hỏi lại " + (r + 1));
                    } finally { g.leave(); }
                } catch (Gone e) {
                    // still not there: wait for the next round
                } catch (Refused e) {
                    long w = g.refused(e.waitMs);
                    step.say(e.getMessage() + ", chờ " + Math.max(1, w / 1000) + " giây", w);
                }
            }
            int got = left - book.later.size();
            if (got > 0) step.log("vòng " + (r + 1) + ": được " + got + ", còn " + book.later.size());
            if (got > 0 && r == rounds - 1 && rounds < ROUNDS.length * 2) rounds++;
        }
        book.lost.addAll(book.later);
        java.util.Set<Integer> lost = book.lost;
        if (!lost.isEmpty()) {
            List<Integer> l = new ArrayList<>(lost);
            java.util.Collections.sort(l);
            step.log("bỏ qua " + l.size() + " mảnh sau " + rounds + " vòng hỏi lại, máy chủ không còn: " + l);
        }
        if (lost.size() >= total) throw new MultiGet.Retry("Máy chủ không còn đoạn phim nào ở link này");
        if (!lost.isEmpty()) {
            int last = java.util.Collections.max(lost);
            boolean later = false;
            for (int i = last + 1; i < total && !later; i++) later = seg(dir, i).exists();
            if (!later) {
                // the gap is at the end: a link that ran out there looks the same; one kept piece is asked again
                Media now = book.list();
                for (int i = total - 1; i >= 0; i--) {
                    if (lost.contains(i) || !seg(dir, i).exists()) continue;
                    try { bytes(net, now.segs.get(i), keys); }
                    catch (Refused e) { throw book.listRefused != null ? new Expired(book.listRefused) : new MultiGet.Retry(e); }
                    break;
                }
            }
            if (tooMany(lost, total)) {
                step.log("thiếu " + lost.size() + "/" + total + " mảnh: quá nhiều để bỏ qua, lần sau hỏi lại các mảnh đó");
                throw new MultiGet.Retry(new Gone(404, "thiếu " + lost.size() + " mảnh"));
            }
            step.log("xong, bỏ qua " + lost.size() + " mảnh máy chủ không còn");
        }

        // join: the init piece (fMP4) first, then every piece in order; a piece the server no longer has is left out
        try (OutputStream o = new FileOutputStream(out)) {
            if (init.exists()) try (InputStream in = new FileInputStream(init)) { copy(in, o); }
            for (int i = 0; i < total; i++) {
                if (lost.contains(i)) continue;
                try (InputStream in = new FileInputStream(seg(dir, i))) { copy(in, o); }
            }
        }
        return lost.size();
    }

    /**
     * One piece, as patiently as the server needs. Every way is tried (with and without the page's name, by both
     * routes) before a piece counts as refused. Refused (403, 429, 5xx, a block page): everyone slows down and waits,
     * the piece is asked again; a 403 first reads the list again in case its links ran out. Not there (404, 410): new
     * addresses if the list has them, else the piece waits for the rounds after the others ({@link Book#later}).
     * Gives up when nothing came for a long time.
     */
    private static void fetchOne(Net net, Book book, Gate g, Map<String, byte[]> keys, int i, File f,
                                 AtomicLong bytes, AtomicInteger done, Step step) throws Exception {
        int refused = 0;
        boolean renewTried = false;
        while (true) {
            g.enter();
            int ed = book.edition();
            try {
                Media now = book.list();
                long got = piece(net, now.segs.get(i), keys, f, now.initUrl == null, i, step, 1);
                bytes.addAndGet(got);
                int d = done.incrementAndGet();
                book.arrived();
                g.ok();
                if (refused > 0) step.log("mảnh " + i + ": được sau " + refused + " lần bị từ chối · " + g.allowed() + " luồng");
                else if (d % 50 == 0) step.log("đã có " + d + " mảnh · " + g.allowed() + " luồng");
                return;
            } catch (Refused e) {
                if (book.listRefused != null) throw new Expired(book.listRefused);
                if (e instanceof Gone) {
                    if (book.renewed(ed)) continue;
                    if (book.listRefused != null) throw new Expired(book.listRefused);
                    book.later.add(i);
                    return;
                }
                if (refused < 2 || refused % 5 == 0) step.log("mảnh " + i + ": " + e.facts + " · gửi " + net.sends(false));
                if (!renewTried && (e.code == 403 || e.code == 401)) {
                    renewTried = true;
                    if (book.renewed(ed)) continue;
                    if (book.listRefused != null) throw new Expired(book.listRefused);
                }
                refused++;
                long w = g.refused(e.waitMs);
                step.say(e.getMessage() + ", chờ " + Math.max(1, w / 1000) + " giây, tải chậm lại còn " + g.allowed() + " luồng", w);
                if (g.stalled()) {
                    step.log("không tải thêm được mảnh nào trong " + Gate.STALL / 60000 + " phút: dừng lượt này");
                    throw new MultiGet.Retry(e);
                }
            } finally {
                g.leave();
            }
        }
    }

    /** Too many pieces left out to finish: over 5% of the film (at least 3), or over half. */
    static boolean tooMany(java.util.Set<Integer> gone, int total) {
        return gone.size() > Math.max(3, total / 20) || gone.size() * 2 > total;
    }

    /** False when a piece kept in {@code dir} is not the same in {@code m}: another film, or another quality. */
    static boolean same(Net net, Media m, File dir) throws Exception {
        return compare(net, m, dir) != 0;
    }

    /** 1: a piece kept in {@code dir} is the same in {@code m}; 0: it is not; -1: no piece to compare. */
    static int compare(Net net, Media m, File dir) throws Exception {
        for (int i = 0; i < m.segs.size(); i++) {
            File f = seg(dir, i);
            if (!f.exists()) continue;
            byte[] d = bytes(net, m.segs.get(i), new HashMap<>());
            int o = m.initUrl == null ? tsStart(d) : 0;
            if (f.length() != d.length - o) return 0;
            byte[] have;
            try (InputStream in = new FileInputStream(f)) { have = readAll(in, f.length()); }
            return java.util.Arrays.equals(have, java.util.Arrays.copyOfRange(d, o, d.length)) ? 1 : 0;
        }
        return -1;
    }

    static File seg(File dir, int i) { return new File(dir, String.format(java.util.Locale.ROOT, "s%06d.bin", i)); }

    /** Pieces and the joined file of a finished or cancelled download. */
    static void clean(File dir) {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    /** {@code round}: 1 the first ask, 2… the rounds after (for the log). */
    private static long piece(Net net, Seg s, Map<String, byte[]> keys, File f, boolean ts, int idx, Step log, int round) throws Exception {
        byte[] data = anyWay(net, s, keys, idx, log, round);
        int o0 = ts ? tsStart(data) : 0;       // a picture's header in front of the piece
        File tmp = new File(f.getPath() + ".part");
        try (OutputStream o = new FileOutputStream(tmp)) { o.write(data, o0, data.length - o0); }
        if (!tmp.renameTo(f)) throw new IOException("Không ghi được file tạm");
        return data.length - o0;
    }

    /**
     * A connection that has answered, following redirects itself (also http to https, which HttpURLConnection
     * will not do), asked one of the {@link #BARE} / {@link #ROUTE} ways.
     */
    private static HttpURLConnection answered(Net net, String url, long from, long len, int way) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = net.open(url, from, len, way);
            int code = c.getResponseCode();
            String loc = code >= 300 && code < 400 ? c.getHeaderField("Location") : null;
            if (loc == null) return c;
            c.disconnect();
            url = resolve(url, loc);
        }
        throw new IOException("Chuyển hướng quá nhiều lần");
    }

    /**
     * One piece, decrypted (AES-128); {@code keys} null: no key needed (an init piece). Used to compare a piece, for
     * the init piece and by the player: a refusal is asked again twice after a pause.
     */
    static byte[] bytes(Net net, Seg s, Map<String, byte[]> keys) throws Exception {
        for (int t = 0; ; t++) {
            try { return anyWay(net, s, keys, -1, null, 1); }
            catch (Refused e) { if (t >= 2) throw e; Thread.sleep(1500L * (t + 1)); }
        }
    }

    /**
     * One piece, every way in turn until one gives it: the way that worked last for this server first, then with
     * and without the page's name (Referer, Origin), by both routes. A refusal by speed (429, 5xx, a block page)
     * is thrown at once: another way would only ask faster. The way that worked is remembered ({@link #WAYS}).
     */
    static byte[] anyWay(Net net, Seg s, Map<String, byte[]> keys, int idx, Step log, int round) throws Exception {
        String host = host(s.url);
        int[] ways = ways(net, host);
        Refused first = null;
        Exception broken = null;
        boolean differ = false;
        String ip = "";
        StringBuilder tried = new StringBuilder();
        int deadRoutes = 0;
        for (int k = 0; k < ways.length; k++) {
            int w = ways[k];
            // a route that does not reach the server does not reach it without the page's name either
            if ((deadRoutes & (1 << ((w & ROUTE) == 0 ? 0 : 1))) != 0) continue;
            try {
                byte[] d = bytes(net, s, keys, w, idx, log);
                Integer was = WAYS.put(host, w);
                if (log != null && (was == null ? w != 0 : was != w))
                    log.log("mảnh " + idx + ": được khi " + wayName(net, w) + (tried.length() > 0 ? " (trước đó: " + tried + ")" : "")
                            + ", từ nay hỏi " + host + " kiểu này trước");
                return d;
            } catch (Refused e) {
                boolean sameEverywhere = e.code == 429 || e.code >= 500 || e.code == 200 || e.block;
                if (first == null) first = e;
                else if (!e.facts.equals(first.facts)) differ = true;
                if (tried.length() > 0) tried.append("; ");
                tried.append(wayName(net, w)).append(": ").append(e.code);
                if (ip.isEmpty()) ip = net.ip(host, w);
                if (sameEverywhere) {
                    if (log != null && round == 1) log.log("mảnh " + idx + ": " + wayName(net, w) + " → " + e.facts);
                    throw e;
                }
            } catch (MultiGet.Retry e) {
                // this way does not reach the server (its DNS refuses the name, the connection breaks): the next one
                if (broken == null) broken = e;
                deadRoutes |= 1 << ((w & ROUTE) == 0 ? 0 : 1);
                if (tried.length() > 0) tried.append("; ");
                tried.append(wayName(net, w)).append(": không tới được");
                if (log != null) log.log("mảnh " + idx + ": " + wayName(net, w) + " không tới được máy chủ (" + e.getMessage() + ")");
            }
        }
        if (first != null) {
            // one line for every way (Sơn 26/12: four lines a piece made the log too long to paste)
            if (log != null && round == 1)
                log.log("mảnh " + idx + ": " + (differ || broken != null ? tried + " · lần đầu " : first.code + " ở cả " + ways.length + " cách · ") + first.facts
                        + (ip.isEmpty() ? "" : " · IP theo DNS máy " + ip));
            throw first;
        }
        throw broken;
    }

    /** One way: a refusal is thrown at once ({@link Refused}); a broken connection is tried again three times. */
    static byte[] bytes(Net net, Seg s, Map<String, byte[]> keys, int way, int idx, Step log) throws Exception {
        Exception last = null;
        for (int t = 0, n = Math.max(1, net.tries()); t < n; t++) {
            try {
                return once(net, s, keys, way);
            } catch (Refused e) {
                throw e;
            } catch (IOException e) {
                last = e;
                if (log != null) log.log("mảnh " + idx + ": lỗi mạng (" + e.getClass().getSimpleName() + ": " + e.getMessage() + "), thử lại");
                if (e instanceof java.net.UnknownHostException) break;
                Thread.sleep(1500L * (t + 1));
            }
        }
        throw new MultiGet.Retry(last);
    }

    private static byte[] once(Net net, Seg s, Map<String, byte[]> keys, int way) throws Exception {
        HttpURLConnection c = null;
        try {
            c = answered(net, s.url, s.rangeStart, s.rangeLen, way);
            int code = c.getResponseCode();
            if (code >= 400) {
                Refused r = refusal(c, code);
                if (r != null) throw r;
                throw new IOException("Máy chủ trả lỗi " + code);
            }
            byte[] data = readAll(c.getInputStream(), c.getContentLengthLong());
            if (webPage(data)) {
                String type = c.getHeaderField("Content-Type");
                String block = blockPage(new String(data, 0, Math.min(data.length, 4096), StandardCharsets.UTF_8));
                throw new Refused(200, 0, true, "200 · " + (type == null ? "?" : clip(type.split(";")[0].trim(), 30))
                        + " · trang web " + data.length + " byte" + (block != null ? " · trang chặn (" + block + ")" : ""));
            }
            if (s.keyUrl != null && keys != null) {
                byte[] key = keys.get(s.keyUrl);
                if (key == null) {
                    HttpURLConnection k = answered(net, s.keyUrl, -1, -1, way);
                    try {
                        int kc = k.getResponseCode();
                        if (kc >= 400) {
                            Refused r = refusal(k, kc);
                            if (r != null) throw r;
                            throw new IOException("Máy chủ trả lỗi " + kc + " (khoá giải mã)");
                        }
                        key = readAll(k.getInputStream());
                    } finally { k.disconnect(); }
                    if (key.length != 16) throw new Exception("Khoá giải mã video không đúng");
                    keys.put(s.keyUrl, key);
                }
                byte[] iv = s.iv;
                if (iv == null) {
                    iv = new byte[16];
                    long q = s.seq;
                    for (int i = 15; i >= 8; i--) { iv[i] = (byte) q; q >>>= 8; }
                }
                Cipher ci = Cipher.getInstance("AES/CBC/PKCS5Padding");
                ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
                data = ci.doFinal(data);
            }
            return data;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** A web page came instead of a piece (a block or "wait" page answered with 200). */
    static boolean webPage(byte[] d) {
        int i = 0;
        while (i < d.length && i < 64 && (d[i] == ' ' || d[i] == '\n' || d[i] == '\r' || d[i] == '\t' || d[i] == (byte) 0xEF || d[i] == (byte) 0xBB || d[i] == (byte) 0xBF)) i++;
        if (d.length - i < 5 || d[i] != '<') return false;
        String head = new String(d, i, Math.min(15, d.length - i), StandardCharsets.US_ASCII).toLowerCase(java.util.Locale.ROOT);
        return head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("<head");
    }

    /**
     * Where an MPEG-TS piece really starts: some sites put a picture's header (PNG, JPEG, GIF) in front of each
     * piece so it looks like an image; players find the 0x47 sync bytes anyway. 0 when it starts clean or is not TS.
     */
    static int tsStart(byte[] d) {
        if (d.length >= 377 && d[0] == 0x47 && d[188] == 0x47) return 0;
        int lim = Math.min(d.length - 377, picture(d) ? 4 * 1024 * 1024 : 64 * 1024);
        for (int o = 0; o < lim; o++)
            if (d[o] == 0x47 && d[o + 188] == 0x47 && d[o + 376] == 0x47 && (o + 564 >= d.length || d[o + 564] == 0x47)) return o;
        return 0;
    }

    /** A real picture (PNG, JPEG, GIF, WebP) stands in front: it can be large. */
    private static boolean picture(byte[] d) {
        if (d.length < 4) return false;
        int a = d[0] & 255, b = d[1] & 255, c = d[2] & 255, e = d[3] & 255;
        return a == 0x89 && b == 'P' && c == 'N' && e == 'G' || a == 0xFF && b == 0xD8 && c == 0xFF
                || a == 'G' && b == 'I' && c == 'F' && e == '8' || a == 'R' && b == 'I' && c == 'F' && e == 'F';
    }

    private static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] b = new byte[256 * 1024];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
    }
}
