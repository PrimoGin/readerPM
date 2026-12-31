package com.sonhoang.pikpakreader;

import android.content.Context;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A subtitle a web page has for its film (the iPhone app's WebSubtitle, 30/12/2026): a {@code <track>}, a .vtt / .srt /
 * .ass the page loaded, or a subtitle stream of an HLS list (many small pieces, joined here). capture.js finds them.
 * The players get the address "websub:…" ({@link #address}); its words are fetched when it is first shown.
 */
final class WebSub {

    static final String SCHEME = "websub:";
    private static final int MOST = 60;

    final String url;
    String name, lang;
    /** What the page itself received, when it did; else fetched from {@link #url} as the page would. */
    volatile String text;
    String referer = "", ua = "", cookie = "";

    WebSub(String url, String name, String lang) {
        this.url = url;
        this.name = name == null ? "" : name.trim();
        this.lang = lang == null ? "" : lang.trim().toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ the ones of one page

    /** The subtitles found on a page. Main thread. */
    static final class Page {
        private final Map<String, WebSub> all = new LinkedHashMap<>();
        private final Map<String, Integer> kinds = new java.util.HashMap<>();
        private final Set<String> not = new HashSet<>();

        void clear() { all.clear(); kinds.clear(); not.clear(); }

        /** Pictures for the seek bar, not talk (known once its words were read). */
        void drop(String url) { not.add(url); all.remove(url); }

        void found(String url, String text, String name, String lang, String referer, String ua, String cookie) {
            boolean has = text != null && !text.isEmpty();
            if (has && !speech(text)) { if (url != null && !url.isEmpty()) drop(url); return; }
            if (url == null || url.isEmpty()) {
                if (!has) return;
                url = "page:" + Integer.toHexString(text.hashCode()) + "-" + text.length();
            }
            if (not.contains(url) || PICTURES.matcher(url).find()) return;
            WebSub old = all.get(url);
            WebSub s = new WebSub(url, name, lang);
            if (old != null) {
                if (has) old.text = text;
                if (!s.name.isEmpty()) old.name = s.name;
                if (!s.lang.isEmpty()) old.lang = s.lang;
                return;
            }
            // names that differ only in their numbers, more than eight and none labelled: pieces of one stream
            String kind = url.replaceAll("[?#].*$", "").replaceAll("\\d+", "#");
            int n = kinds.merge(kind, 1, Integer::sum);
            if (n > 8 && s.name.isEmpty() && s.lang.isEmpty()) {
                all.values().removeIf(x -> x.name.isEmpty() && x.lang.isEmpty()
                        && x.url.replaceAll("[?#].*$", "").replaceAll("\\d+", "#").equals(kind));
                return;
            }
            if (all.size() >= MOST) return;
            if (has) s.text = text;
            s.referer = referer == null ? "" : referer;
            s.ua = ua == null ? "" : ua;
            s.cookie = cookie == null ? "" : cookie;
            all.put(url, s);
        }

        /** Vietnamese first, then English, then as found. */
        List<WebSub> list() {
            List<WebSub> out = new ArrayList<>(all.values());
            out.sort((a, b) -> Integer.compare(a.rank(), b.rank()));
            return out;
        }
    }

    private static final Pattern PICTURES = Pattern.compile("thumb|sprite|storyboard", Pattern.CASE_INSENSITIVE);

    static boolean speech(String text) {
        return !text.contains("#xywh=") && text.contains("-->") || text.contains("Dialogue:");
    }

    int rank() {
        String w = (lang + " " + name).toLowerCase(Locale.ROOT);
        if (lang.startsWith("vi") || w.contains("việt") || w.contains("viet")) return 0;
        return lang.startsWith("en") || w.contains("english") || w.contains("tiếng anh") ? 1 : 2;
    }

    /** "Tiếng Việt", "Tiếng Anh · CC"; the page's own words when it names no language. */
    String title() {
        String code = lang.replaceAll("[^a-z].*$", "");
        String l = code.isEmpty() || code.equals("und") ? "" : "vi".equals(code) ? "tiếng Việt" : AutoSub.langName(code);
        if (l.equals(code)) l = "";
        if (!l.isEmpty()) l = l.substring(0, 1).toUpperCase(new Locale("vi")) + l.substring(1);
        if (l.isEmpty()) return name.isEmpty() ? "Phụ đề của trang" : name;
        return name.length() < 4 || l.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT)) || AutoSub.iso2(name).equals(code) ? l
                : l + " · " + name;
    }

    // ------------------------------------------------------------------ for the players

    private static final Map<String, WebSub> KEPT = new java.util.concurrent.ConcurrentHashMap<>();

    /** The address the players and {@link SubFile} read it by, while the app runs. */
    String address() {
        String id = SCHEME + Integer.toHexString(url.hashCode()) + "-" + url.length();
        if (KEPT.size() > 200) KEPT.clear();
        KEPT.put(id, this);
        return id;
    }

    /** A name the subtitle panel shows and knows how to read ({@link SubDeck#readable}). */
    String fileName() { return title().replaceAll("[\\\\/:*?\"<>|]", " ").trim() + " (của trang).vtt"; }

    /** The words behind an {@link #address}. Blocks. */
    static byte[] read(Context c, String address) throws IOException {
        WebSub s = KEPT.get(address);
        if (s == null) throw new IOException("phụ đề này chỉ có lúc trang còn mở, anh mở lại trang nhé");
        return s.words(c).getBytes(StandardCharsets.UTF_8);
    }

    synchronized String words(Context c) throws IOException {
        if (text != null) return text;
        if (!url.startsWith("http")) throw new IOException("phụ đề này chỉ có lúc trang còn mở, anh mở lại trang nhé");
        HlsGrab.Net net = HlsProxy.net(c, referer, ua, cookie);
        String[] got = fetch(net, url);
        String t = got[0];
        if (t.trim().startsWith("#EXTM3U")) t = join(net, t, got[1]);
        else if (!speech(t)) throw new IOException("file này không có lời thoại");
        text = t;
        return t;
    }

    /** {words, address it came from}: follows redirects, and reads old encodings too. */
    private static String[] fetch(HlsGrab.Net net, String url) throws IOException {
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = net.open(url, -1, -1);
            try {
                int code = c.getResponseCode();
                String loc = c.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) { url = HlsGrab.resolve(url, loc); continue; }
                if (code >= 400) throw new IOException("máy chủ trả lỗi " + code);
                byte[] d = HlsGrab.readAll(c.getInputStream());
                if (d.length > 8 << 20) throw new IOException("file quá lớn, không phải phụ đề");
                return new String[]{SubFile.decode(d), c.getURL() != null ? c.getURL().toString() : url};
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("bị chuyển hướng quá nhiều lần");
    }

    /** All the pieces of a subtitle stream. One piece missing loses a few lines, not the film's subtitles. */
    private static String join(HlsGrab.Net net, String list, String base) throws IOException {
        if (list.contains("METHOD=AES") || list.contains("METHOD=SAMPLE")) throw new IOException("phụ đề của phim này bị khoá");
        List<String> parts = new ArrayList<>();
        List<Long> starts = new ArrayList<>();
        double at = 0, len = 0;
        for (String l : list.split("\r?\n")) {
            if (l.startsWith("#EXTINF:")) {
                try { len = Double.parseDouble(l.substring(8).split(",")[0].trim()); } catch (RuntimeException e) { len = 0; }
            }
            if (l.trim().isEmpty() || l.startsWith("#")) continue;
            parts.add(HlsGrab.resolve(base, l.trim()));
            starts.add(Math.round(at * 1000));
            at += len;
            len = 0;
        }
        if (parts.isEmpty() || parts.size() > 4000) throw new IOException("danh sách phụ đề trống");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> jobs = new ArrayList<>();
            for (String p : parts) jobs.add(pool.submit(() -> {
                try { return fetch(net, p)[0]; }
                catch (IOException e) { return fetch(net, p)[0]; }
            }));
            List<String> texts = new ArrayList<>();
            boolean any = false;
            for (Future<String> j : jobs) {
                String t = "";
                try { t = j.get(); any = true; }
                catch (java.util.concurrent.ExecutionException ignored) { }
                catch (InterruptedException e) { throw new IOException("đã dừng"); }
                texts.add(t);
            }
            if (!any) throw new IOException("máy chủ không đưa phụ đề");
            return srt(merge(texts, starts));
        } finally {
            pool.shutdownNow();
        }
    }

    private static final Pattern TICKS = Pattern.compile("MPEGTS:(\\d+)"), LOCAL = Pattern.compile("LOCAL:([\\d:.]+)");

    /** Every piece may count time by itself (X-TIMESTAMP-MAP): the first one is the zero. Lines cut between two pieces come once. */
    static List<SubFile.Cue> merge(List<String> pieces) { return merge(pieces, null); }

    /** @param starts where each piece begins in the film, ms, as the list says (null: not known) */
    static List<SubFile.Cue> merge(List<String> pieces, List<Long> starts) {
        Long first = null;
        for (int i = 0; i < pieces.size() && first == null; i++) {
            first = zero(pieces.get(i));
            if (first == null || i == 0 || starts == null) continue;
            // the first ones are missing: where the film begins is worked out from this one, when each counts for itself
            boolean each = false, known = false;
            for (int k = i + 1; k < pieces.size() && !known; k++) {
                Long z = zero(pieces.get(k));
                long span = starts.get(k) - starts.get(i);
                if (z == null || span <= 0) continue;
                known = true;
                each = (z - first) * 2 > span;
            }
            if (!known) {
                List<SubFile.Cue> c = SubFile.parse(pieces.get(i));
                each = !c.isEmpty() && c.get(c.size() - 1).start < starts.get(i);
            }
            if (each) first -= starts.get(i);
        }
        Set<String> seen = new HashSet<>();
        List<SubFile.Cue> out = new ArrayList<>();
        for (String p : pieces) {
            Long zero = zero(p);
            long shift = zero == null ? 0 : zero - first;
            for (SubFile.Cue c : SubFile.parse(p))
                if (seen.add(c.start + shift + "|" + (c.end + shift) + "|" + c.text)) out.add(new SubFile.Cue(c.start + shift, c.end + shift, c.text));
        }
        out.sort((a, b) -> Long.compare(a.start, b.start));
        return out;
    }

    /** What a piece's own 0:00 is on the stream's clock, ms (its X-TIMESTAMP-MAP); null when it does not say. */
    private static Long zero(String p) {
        int at = p.indexOf("X-TIMESTAMP-MAP");
        if (at < 0) return null;
        int end = p.indexOf('\n', at);
        String line = p.substring(at, end < 0 ? p.length() : end);
        Matcher m = TICKS.matcher(line), l = LOCAL.matcher(line);
        return m.find() && l.find() && SubFile.time(l.group(1)) >= 0 ? Long.parseLong(m.group(1)) / 90 - SubFile.time(l.group(1)) : null;
    }

    static String srt(List<SubFile.Cue> cues) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (SubFile.Cue c : cues) b.append(++n).append('\n').append(clock(c.start)).append(" --> ").append(clock(c.end)).append('\n').append(c.text).append("\n\n");
        return b.toString();
    }

    private static String clock(long t) {
        t = Math.max(0, t);
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", t / 3_600_000, t / 60_000 % 60, t / 1000 % 60, t % 1000);
    }

    // ------------------------------------------------------------------ for a download

    /** The film is being downloaded: its page's subtitles go into the subtitle folder under its name. Blocks; how many. */
    static int keep(Context c, Collection<WebSub> subs, String film) {
        int n = 0;
        Set<String> used = new HashSet<>();
        for (WebSub s : subs) {
            if (n >= 4) break;
            try {
                String t = s.words(c);
                if (SubFile.parse(t).isEmpty()) continue;
                String code = s.lang.replaceAll("[^a-z].*$", "");
                String tail = !code.isEmpty() ? code : s.rank() == 0 ? "vi" : s.rank() == 1 ? "en" : s.title();
                // two in one language ("English", "English SDH"): the page's name for it, else a number, tells them apart
                if (used.contains(tail) && !s.name.isEmpty()) tail += "." + (s.name.length() > 40 ? s.name.substring(0, 40) : s.name).trim();
                String one = tail;
                for (int k = 2; used.contains(tail); k++) tail = one + " " + k;
                LocalSubs.save(c, null, film, film + "." + tail + (t.contains("[Events]") ? ".ass" : t.startsWith("WEBVTT") ? ".vtt" : ".srt"),
                        t.getBytes(StandardCharsets.UTF_8));
                used.add(tail);
                n++;
            } catch (Exception ignored) { }
        }
        return n;
    }
}
