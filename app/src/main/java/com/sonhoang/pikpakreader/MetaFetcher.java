package com.sonhoang.pikpakreader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Looks up movie metadata on the web by code: r18.dev (DMM data, JSON) first, JavBus as fallback,
 * then optionally translates title / tags / plot to Vietnamese. Results are cached on disk.
 */
public final class MetaFetcher {

    public interface Callback { void done(MovieMeta meta); }   // meta == null -> not found

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0 Mobile Safari/537.36";
    private static final long NOT_FOUND_RETRY_MS = 3L * 24 * 3600 * 1000;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Map<String, MovieMeta> MEMORY = new HashMap<>();
    private static final Map<String, List<Callback>> WAITING = new HashMap<>();

    private MetaFetcher() { }

    /** Cached metadata without any network call (null if not fetched yet). */
    public static synchronized MovieMeta cached(Context c, String code) {
        MovieMeta m = MEMORY.get(code);
        if (m != null) return m;
        File f = file(c, code);
        if (!f.exists()) return null;
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            if (o.optBoolean("notFound", false)) return null;
            m = MovieMeta.fromJson(o);
            MEMORY.put(code, m);
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    /** Get metadata (cache first, then web). Callback runs on the UI thread. */
    public static void get(Context ctx, String code, boolean force, Callback cb) {
        final Context c = ctx.getApplicationContext();
        if (!force) {
            MovieMeta m = cached(c, code);
            if (m != null) { cb.done(m); return; }
            if (recentlyNotFound(c, code)) { cb.done(null); return; }
        }
        synchronized (MetaFetcher.class) {
            List<Callback> w = WAITING.get(code);
            if (w != null) { w.add(cb); return; }
            w = new ArrayList<>();
            w.add(cb);
            WAITING.put(code, w);
        }
        POOL.execute(() -> {
            // a refresh that finds nothing must not wipe what we already had
            final MovieMeta old = force ? cached(c, code) : null;
            MovieMeta m = null;
            boolean[] netErr = {false};
            try {
                m = fetch(c, code, netErr);
            } catch (Exception e) {
                netErr[0] = true;
            }
            if (m == null && old != null) m = old;
            else if (m != null || !netErr[0]) save(c, code, m);   // don't remember "not found" after a network error
            final MovieMeta result = m;
            List<Callback> list;
            synchronized (MetaFetcher.class) {
                list = WAITING.remove(code);
                if (result != null) MEMORY.put(code, result);
            }
            if (list != null) {
                for (Callback x : list) App.MAIN.post(() -> x.done(result));
            }
        });
    }

    /**
     * For batch runs, off the UI thread: 2 already had it, 1 found now, 0 not found, -1 network error.
     */
    static int fetchNow(Context ctx, String code) {
        Context c = ctx.getApplicationContext();
        if (cached(c, code) != null) return 2;
        if (recentlyNotFound(c, code)) return 0;
        boolean[] netErr = {false};
        MovieMeta m = null;
        try { m = fetch(c, code, netErr); } catch (Exception e) { netErr[0] = true; }
        if (m != null || !netErr[0]) save(c, code, m);
        if (m != null) synchronized (MetaFetcher.class) { MEMORY.put(code, m); }
        return m != null ? 1 : netErr[0] ? -1 : 0;
    }

    public static synchronized void clearCache(Context c) {
        MEMORY.clear();
        File dir = AppDirs.metaDir(c);
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    // ------------------------------------------------------------------ fetching

    private static boolean isNetwork(Exception e) {
        String msg = e.getMessage();
        return !(msg != null && msg.startsWith("HTTP 4")) && !(e instanceof org.json.JSONException);
    }

    private static MovieMeta fetch(Context c, String code, boolean[] netErr) throws Exception {
        if (code.startsWith("FC2-")) return null;   // no public source for FC2 here
        MovieMeta m = null;
        try { m = fromR18Dev(code); } catch (Exception e) { if (isNetwork(e)) netErr[0] = true; }
        if (m == null || m.cover.isEmpty()) {
            MovieMeta jb = null;
            try { jb = fromJavBus(Prefs.javbusHost(c), code); } catch (Exception e) { if (isNetwork(e)) netErr[0] = true; }
            if (m == null) m = jb;
            else if (jb != null) merge(m, jb);
        }
        if (m == null) return null;
        m.code = code;
        if (Prefs.translateOn(c)) {
            try { translate(c, m); } catch (Exception ignored) { }
        }
        return m;
    }

    private static MovieMeta fromR18Dev(String code) throws Exception {
        JSONObject first = null;
        for (String id : new String[]{code, code.toLowerCase(Locale.ROOT)}) {
            try {
                first = new JSONObject(get("https://r18.dev/videos/vod/movies/detail/-/dvd_id="
                        + URLEncoder.encode(id, "UTF-8") + "/json", null));
                if (!first.optString("content_id", "").isEmpty()) break;
            } catch (Exception ignored) { first = null; }
        }
        String cid = first == null ? JavCode.contentId(code) : first.optString("content_id", JavCode.contentId(code));
        JSONObject o = new JSONObject(get("https://r18.dev/videos/vod/movies/detail/-/combined="
                + URLEncoder.encode(cid, "UTF-8") + "/json", null));

        MovieMeta m = new MovieMeta();
        m.source = "r18.dev";
        m.titleJa = o.optString("title_ja", "");
        m.title = o.optString("title_en", "");
        if (m.title.isEmpty()) m.title = o.optString("title", "");
        m.plot = o.optString("comment_en", "");
        m.cover = o.optString("jacket_full_url", "").replace("ps.jpg", "pl.jpg");
        m.releaseDate = o.optString("release_date", "");
        if (m.releaseDate.length() > 10) m.releaseDate = m.releaseDate.substring(0, 10);
        m.runtimeMin = o.optInt("runtime_mins", 0);
        m.maker = first(o.optString("maker_name_en", ""), o.optString("maker_name_ja", ""));
        m.label = first(o.optString("label_name_en", ""), o.optString("label_name_ja", ""));
        m.series = first(o.optString("series_name_en", ""), o.optString("series_name_ja", ""));
        m.trailer = o.optString("sample_url", "");

        JSONArray dirs = o.optJSONArray("directors");
        if (dirs != null && dirs.length() > 0 && dirs.optJSONObject(0) != null) {
            JSONObject d = dirs.optJSONObject(0);
            m.director = first(d.optString("name_romaji", ""), d.optString("name_kanji", ""));
        }
        JSONArray cats = o.optJSONArray("categories");
        if (cats != null) {
            for (int i = 0; i < cats.length(); i++) {
                JSONObject x = cats.optJSONObject(i);
                if (x == null) continue;
                String t = first(x.optString("name_en", ""), x.optString("name_ja", ""));
                if (!t.isEmpty()) m.tags.add(t);
            }
        }
        JSONArray acts = o.optJSONArray("actresses");
        if (acts != null) {
            for (int i = 0; i < acts.length(); i++) {
                JSONObject x = acts.optJSONObject(i);
                if (x == null) continue;
                MovieMeta.Actor a = new MovieMeta.Actor();
                a.name = x.optString("name_romaji", "");
                a.nameJa = x.optString("name_kanji", "");
                String img = x.optString("image_url", "");
                if (!img.isEmpty() && !img.startsWith("http")) img = "https://pics.dmm.co.jp/mono/actjpgs/" + img;
                a.photo = img;
                m.actors.add(a);
            }
        }
        JSONArray gal = o.optJSONArray("gallery");
        if (gal != null) {
            for (int i = 0; i < gal.length(); i++) {
                JSONObject x = gal.optJSONObject(i);
                if (x == null) continue;
                String u = first(x.optString("image_full", ""), x.optString("image_thumb", ""));
                if (!u.isEmpty()) m.gallery.add(u);
            }
        }
        if (m.cover.isEmpty() && m.titleJa.isEmpty() && m.title.isEmpty()) return null;
        return m;
    }

    private static MovieMeta fromJavBus(String host, String code) throws Exception {
        String url = host + "/en/" + code;
        String html = get(url, host + "/");
        Document doc = Jsoup.parse(html, url);
        Element h3 = doc.selectFirst("div.container h3");
        if (h3 == null) h3 = doc.selectFirst("h3");
        if (h3 == null) return null;

        MovieMeta m = new MovieMeta();
        m.source = "JavBus";
        String t = h3.text().trim();
        if (t.toUpperCase(Locale.ROOT).startsWith(code.toUpperCase(Locale.ROOT))) t = t.substring(code.length()).trim();
        m.titleJa = t;   // JavBus titles are the Japanese originals

        Element big = doc.selectFirst("a.bigImage");
        if (big != null) m.cover = big.absUrl("href");
        if (m.cover.isEmpty()) {
            Element img = doc.selectFirst("a.bigImage img");
            if (img != null) m.cover = img.absUrl("src");
        }

        for (Element p : doc.select("div.info p")) {
            Element head = p.selectFirst("span.header");
            if (head == null) continue;
            String h = head.text().toLowerCase(Locale.ROOT);
            Element a = p.selectFirst("a");
            String val = a != null ? a.text().trim() : p.ownText().trim();
            if (val.isEmpty()) {
                String all = p.text().trim();
                val = all.length() > head.text().length() ? all.substring(head.text().length()).trim() : "";
            }
            if (h.contains("release") || h.contains("發行日期") || h.contains("发行日期")) m.releaseDate = p.ownText().trim();
            else if (h.contains("length") || h.contains("長度") || h.contains("长度")) {
                String digits = p.ownText().replaceAll("\\D+", "");
                if (!digits.isEmpty()) m.runtimeMin = Integer.parseInt(digits);
            } else if (h.contains("director") || h.contains("導演") || h.contains("导演")) m.director = val;
            else if (h.contains("studio") || h.contains("製作商") || h.contains("制作商")) m.maker = val;
            else if (h.contains("label") || h.contains("發行商") || h.contains("发行商")) m.label = val;
            else if (h.contains("series") || h.contains("系列")) m.series = val;
        }
        for (Element g : doc.select("span.genre label a")) {
            String x = g.text().trim();
            if (!x.isEmpty() && !m.tags.contains(x)) m.tags.add(x);
        }
        for (Element box : doc.select("a.avatar-box")) {
            MovieMeta.Actor ac = new MovieMeta.Actor();
            Element img = box.selectFirst("img");
            Element span = box.selectFirst("span");
            ac.name = span != null ? span.text().trim() : (img != null ? img.attr("title") : "");
            if (img != null) {
                String src = img.absUrl("src");
                if (!src.contains("nowprinting")) ac.photo = src;
            }
            if (!ac.name.isEmpty()) m.actors.add(ac);
        }
        if (m.actors.isEmpty()) {
            for (Element a : doc.select("div.star-name a")) {
                MovieMeta.Actor ac = new MovieMeta.Actor();
                ac.name = a.text().trim();
                if (!ac.name.isEmpty()) m.actors.add(ac);
            }
        }
        for (Element s : doc.select("#sample-waterfall a.sample-box")) {
            String u = s.absUrl("href");
            if (!u.isEmpty()) m.gallery.add(u);
        }
        if (m.cover.isEmpty() && m.titleJa.isEmpty()) return null;
        return m;
    }

    /** Fill empty fields of a from b. */
    private static void merge(MovieMeta a, MovieMeta b) {
        if (a.cover.isEmpty()) a.cover = b.cover;
        if (a.titleJa.isEmpty()) a.titleJa = b.titleJa;
        if (a.releaseDate.isEmpty()) a.releaseDate = b.releaseDate;
        if (a.runtimeMin == 0) a.runtimeMin = b.runtimeMin;
        if (a.maker.isEmpty()) a.maker = b.maker;
        if (a.label.isEmpty()) a.label = b.label;
        if (a.series.isEmpty()) a.series = b.series;
        if (a.director.isEmpty()) a.director = b.director;
        if (a.tags.isEmpty()) a.tags = b.tags;
        if (a.actors.isEmpty()) a.actors = b.actors;
        if (a.gallery.isEmpty()) a.gallery = b.gallery;
    }

    // ------------------------------------------------------------------ translation (Google, no key)

    /** Vietnamese of tags already translated once (tags repeat across movies), kept on disk. */
    private static Map<String, String> tagVi;

    private static synchronized Map<String, String> tagCache(Context c) {
        if (tagVi == null) {
            tagVi = new HashMap<>();
            try {
                File f = new File(AppDirs.metaDir(c), "_tags_vi.json");
                if (f.exists()) {
                    JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                    java.util.Iterator<String> it = o.keys();
                    while (it.hasNext()) { String k = it.next(); tagVi.put(k, o.optString(k)); }
                }
            } catch (Exception ignored) { }
        }
        return tagVi;
    }

    private static synchronized void saveTagCache(Context c) {
        try {
            File f = new File(AppDirs.metaDir(c), "_tags_vi.json");
            AppDirs.writeAtomic(f, new JSONObject(tagVi).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    /**
     * Title, new tags and plot in ONE request (one line each); falls back to separate requests when
     * the translation does not come back line for line.
     */
    private static void translate(Context c, MovieMeta m) throws Exception {
        String src = (!m.titleJa.isEmpty() ? m.titleJa : m.title).replace('\n', ' ').trim();
        String plot = m.plot.replace('\n', ' ').trim();
        Map<String, String> cache = tagCache(c);
        List<String> unknown = new ArrayList<>();
        synchronized (MetaFetcher.class) {
            for (String t : m.tags) if (!cache.containsKey(t) && !unknown.contains(t)) unknown.add(t);
        }
        List<String> lines = new ArrayList<>();
        if (!src.isEmpty()) lines.add(src);
        lines.addAll(unknown);
        if (!plot.isEmpty()) lines.add(plot);
        if (!lines.isEmpty()) {
            String[] out = gtx(String.join("\n", lines)).split("\n");
            if (out.length == lines.size()) {
                int i = 0;
                if (!src.isEmpty()) m.titleVi = out[i++].trim();
                synchronized (MetaFetcher.class) {
                    for (String t : unknown) cache.put(t, capitalize(out[i++].trim()));
                }
                if (!plot.isEmpty()) m.plotVi = out[i].trim();
            } else {
                if (!src.isEmpty()) m.titleVi = gtx(src);
                if (!plot.isEmpty()) m.plotVi = gtx(plot);
                for (String t : unknown) {
                    String v = capitalize(gtx(t).trim());
                    synchronized (MetaFetcher.class) { cache.put(t, v); }
                }
            }
            if (!unknown.isEmpty()) saveTagCache(c);
        }
        if (!m.tags.isEmpty()) {
            m.tagsVi = new ArrayList<>();
            synchronized (MetaFetcher.class) {
                for (String t : m.tags) m.tagsVi.add(cache.containsKey(t) ? cache.get(t) : t);
            }
        }
    }

    private static String gtx(String text) throws Exception {
        String url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=vi&dt=t&q="
                + URLEncoder.encode(text, "UTF-8");
        JSONArray root = new JSONArray(get(url, null));
        JSONArray parts = root.optJSONArray(0);
        if (parts == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONArray seg = parts.optJSONArray(i);
            if (seg != null) sb.append(seg.optString(0, ""));
        }
        return sb.toString().trim();
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(new Locale("vi")) + s.substring(1);
    }

    // ------------------------------------------------------------------ helpers

    private static String first(String a, String b) { return a == null || a.isEmpty() ? (b == null ? "" : b) : a; }

    static String get(String url, String referer) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9,ja;q=0.8");
        c.setRequestProperty("Cookie", "existmag=all; age=verified; dv=1");
        if (referer != null) c.setRequestProperty("Referer", referer);
        int code = c.getResponseCode();
        if (code >= 400) { c.disconnect(); throw new IOException("HTTP " + code + " " + url); }
        try (InputStream in = c.getInputStream()) {
            return PikPakApi.readAll(in);
        } finally {
            c.disconnect();
        }
    }

    private static File file(Context c, String code) {
        File dir = AppDirs.metaDir(c);
        return new File(dir, code.replaceAll("[^A-Za-z0-9_-]", "_") + ".json");
    }

    private static boolean recentlyNotFound(Context c, String code) {
        File f = file(c, code);
        if (!f.exists()) return false;
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            return o.optBoolean("notFound", false)
                    && System.currentTimeMillis() - o.optLong("time", 0) < NOT_FOUND_RETRY_MS;
        } catch (Exception e) {
            return false;
        }
    }

    private static void save(Context c, String code, MovieMeta m) {
        try {
            JSONObject o = m != null ? m.toJson() : new JSONObject();
            if (m == null) {
                o.put("notFound", true);
                o.put("time", System.currentTimeMillis());
            }
            AppDirs.writeAtomic(file(c, code), o.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
        // found at last: it leaves the "không tìm thấy" list in Settings
        if (m != null) MetaMissing.remove(c, code);
    }

    /** Drops a "not found" mark so the next fetch asks the sites again (for "Thử lại"). */
    static void forgetNotFound(Context ctx, String code) {
        Context c = ctx.getApplicationContext();
        if (!recentlyNotFound(c, code)) return;
        //noinspection ResultOfMethodCallIgnored
        file(c, code).delete();
    }
}
