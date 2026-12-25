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
    }

    /** A fresh copy of the playlist being downloaded, for new addresses when the old ones ran out. */
    interface Renew {
        Media get() throws Exception;
    }

    /** The server says a piece is not there (403, 404, 410): the link ran out, or the piece is missing. */
    static final class Gone extends IOException {
        Gone(int code) { super("Máy chủ trả lỗi " + code); }
    }

    static String text(Net net, String url) throws IOException { return fetch(net, url)[0]; }

    /** {body, address it finally came from}: follows redirects itself, also http to https,
     *  which HttpURLConnection will not do on its own. */
    static String[] fetch(Net net, String url) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = net.open(url, -1, -1);
            try {
                int code = c.getResponseCode();
                String loc = c.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) { url = resolve(url, loc); continue; }
                if (code == 403 || code == 404 || code == 410) throw new Gone(code);
                if (code >= 400) throw new IOException("Máy chủ trả lỗi " + code);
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
    }

    /**
     * The playlist one download works from. A piece the server refuses (403, 404, 410) makes it read the playlist
     * again for new addresses, once for all the threads that wait on it; still refused, the piece is left out and
     * counted. Many left out means the link itself ran out (the rules of the iPhone app, HLSDownload.Book).
     */
    static final class Book {
        private Media list;
        private int edition, got, gotAtRenewal = -1, missesInRow;
        private final Renew renew;
        final java.util.Set<Integer> lost = java.util.concurrent.ConcurrentHashMap.newKeySet();

        Book(Media list, Renew renew) { this.list = list; this.renew = renew; }

        synchronized Media list() { return list; }
        synchronized int edition() { return edition; }
        synchronized void arrived() { got++; missesInRow = 0; }

        /**
         * Whether there is a newer list than edition {@code seen}; asks for one when not. Not asked again before a
         * piece came since the last time: a link that has run out would be read over and over.
         */
        synchronized boolean renewed(int seen) {
            if (edition > seen) return true;
            if (renew == null || got <= gotAtRenewal) return false;
            gotAtRenewal = got;
            Media fresh;
            try { fresh = renew.get(); } catch (Exception e) { return false; }
            if (fresh == null || fresh.segs.size() != list.segs.size()) return false;    // another film or quality
            boolean moved = false;
            for (int i = 0; i < fresh.segs.size() && !moved; i++) moved = !fresh.segs.get(i).url.equals(list.segs.get(i).url);
            if (!moved) return false;
            list = fresh;
            edition++;
            return true;
        }

        /** A piece left out; throws when that many mean the link ran out. */
        synchronized void lose(int i, Gone e) throws MultiGet.Retry {
            lost.add(i);
            missesInRow++;
            if (missesInRow > 6 || tooMany(lost, list.segs.size())) throw new MultiGet.Retry(e);
        }
    }

    /**
     * Fetches every piece of {@code m} into {@code dir} (keeps pieces already there), then joins them into
     * {@code out}. A refused piece gets new addresses from {@code renew} (may be null), then is left out when the
     * server still does not have it. Returns how many were left out.
     */
    static int grab(Net net, Media m, File dir, File out, int connections, Renew renew, Step step) throws Exception {
        if (m.sampleAes) throw new Exception("Video có khoá bảo vệ (SAMPLE-AES/DRM), không tải được");
        if (m.segs.isEmpty()) throw new Exception("Danh sách video trống");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        Map<String, byte[]> keys = new java.util.concurrent.ConcurrentHashMap<>();
        int total = m.segs.size();
        Book book = new Book(m, renew);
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
        AtomicReference<Exception> failed = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        int n = Math.max(1, Math.min(connections, 16));
        for (int t = 0; t < n; t++) {
            Thread th = new Thread(() -> {
                int i;
                while (failed.get() == null && (i = nextIdx.getAndIncrement()) < total) {
                    File f = seg(dir, i);
                    if (f.exists()) continue;
                    try {
                        // refused: new addresses first (no waiting: a link that ran out will not come back),
                        // then the same address three times more (some servers refuse only while busy)
                        int renewals = 0;
                        boolean slow = false;
                        while (true) {
                            int ed = book.edition();
                            Media now = book.list();
                            try {
                                long got = piece(net, now.segs.get(i), keys, f, now.initUrl == null, slow ? 3 : 1);
                                bytes.addAndGet(got);
                                done.incrementAndGet();
                                book.arrived();
                                break;
                            } catch (Gone e) {
                                if (renewals < 2 && book.renewed(ed)) { renewals++; continue; }
                                if (!slow) { slow = true; continue; }
                                book.lose(i, e);
                                break;
                            }
                        }
                    } catch (Exception e) {
                        failed.compareAndSet(null, e);
                    }
                }
            }, "hls-" + t);
            threads.add(th);
            th.start();
        }
        while (true) {
            boolean alive = false;
            for (Thread t : threads) if (t.isAlive()) { alive = true; break; }
            try { step.at(done.get(), total, bytes.get()); } catch (Exception e) { failed.compareAndSet(null, e); }
            if (!alive) break;
            Thread.sleep(300);
        }
        if (failed.get() != null) throw failed.get();
        java.util.Set<Integer> lost = book.lost;
        if (lost.size() >= total) throw new MultiGet.Retry("Máy chủ không còn đoạn phim nào ở link này");
        if (!lost.isEmpty()) {
            // a link that ran out just before the end also looks like a few missing pieces: one kept piece is asked
            // for again, and when it is gone too the link ran out (the missing pieces are fetched with a new one)
            Media now = book.list();
            for (int i = 0; i < total; i++) {
                if (lost.contains(i) || !seg(dir, i).exists()) continue;
                try { bytes(net, now.segs.get(i), keys); } catch (Gone e) { throw new MultiGet.Retry(e); }
                break;
            }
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

    /** So many pieces gone that it is the link: over 2% of the film (at least 3), over half, or 7 in a row. */
    static boolean tooMany(java.util.Set<Integer> gone, int total) {
        if (gone.size() > Math.max(3, total / 50) || gone.size() * 2 > total) return true;
        for (int i : gone) {
            int n = 1;
            while (n < 7 && gone.contains(i + n)) n++;
            if (n == 7) return true;
        }
        return false;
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

    private static long piece(Net net, Seg s, Map<String, byte[]> keys, File f, boolean ts, int goneTries) throws Exception {
        byte[] data = bytes(net, s, keys, goneTries);
        int o0 = ts ? tsStart(data) : 0;       // a picture's header in front of the piece
        File tmp = new File(f.getPath() + ".part");
        try (OutputStream o = new FileOutputStream(tmp)) { o.write(data, o0, data.length - o0); }
        if (!tmp.renameTo(f)) throw new IOException("Không ghi được file tạm");
        return data.length - o0;
    }

    /**
     * A connection that has answered, following redirects itself (also http to https, which HttpURLConnection
     * will not do). {@code bare}: without the page's name.
     */
    private static HttpURLConnection answered(Net net, String url, long from, long len, boolean bare) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = bare ? net.bare(url, from, len) : net.open(url, from, len);
            int code = c.getResponseCode();
            String loc = code >= 300 && code < 400 ? c.getHeaderField("Location") : null;
            if (loc == null) return c;
            c.disconnect();
            url = resolve(url, loc);
        }
        throw new IOException("Chuyển hướng quá nhiều lần");
    }

    /** One piece, decrypted (AES-128), with retries. {@code keys} null: no key needed (an init piece). */
    static byte[] bytes(Net net, Seg s, Map<String, byte[]> keys) throws Exception { return bytes(net, s, keys, 3); }

    /** {@code goneTries}: how many refusals (403, 404, 410) before it gives up with {@link Gone}. */
    static byte[] bytes(Net net, Seg s, Map<String, byte[]> keys, int goneTries) throws Exception {
        Exception last = null;
        boolean bare = false;
        for (int t = 0; t < 4; t++) {
            HttpURLConnection c = null;
            try {
                c = answered(net, s.url, s.rangeStart, s.rangeLen, bare);
                int code = c.getResponseCode();
                if (code == 403 && !bare) {
                    // picture stores often refuse a request that names another site: once more without it
                    bare = true;
                    t--;
                    continue;
                }
                if (code == 403 || code == 404 || code == 410) throw new Gone(code);
                if (code >= 400) throw new IOException("Máy chủ trả lỗi " + code);
                byte[] data = readAll(c.getInputStream(), c.getContentLengthLong());
                if (s.keyUrl != null && keys != null) {
                    byte[] key = keys.get(s.keyUrl);
                    if (key == null) {
                        HttpURLConnection k = answered(net, s.keyUrl, -1, -1, false);
                        try {
                            int kc = k.getResponseCode();
                            if (kc == 403 || kc == 404 || kc == 410) throw new Gone(kc);
                            if (kc >= 400) throw new IOException("Máy chủ trả lỗi " + kc + " (khoá giải mã)");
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
            } catch (IOException e) {
                last = e;
                // some servers say 404 only because they are busy: three times before it counts
                if (e instanceof Gone && t >= goneTries - 1) throw e;
                Thread.sleep(1500L * (t + 1));
            } finally {
                if (c != null) c.disconnect();
            }
        }
        if (last instanceof Gone) throw (Gone) last;
        throw new MultiGet.Retry(last);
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
