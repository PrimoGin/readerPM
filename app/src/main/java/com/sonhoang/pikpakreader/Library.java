package com.sonhoang.pikpakreader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Turns a raw folder listing into folders, movies (videos grouped by code) and other files. */
public final class Library {

    private Library() { }

    public static final int FOLDER = 0, MOVIE = 1, FILE = 2;
    /** A saved share link (shareId/sharePass/linkTitle) and the shortcut row to the list of them. */
    public static final int LINK = 3, LINKS = 4;

    public static class Entry implements java.io.Serializable {
        public int type;
        public PikPakApi.PFile file;                       // FOLDER / FILE
        public String key = "";                            // MOVIE: code or "file:<id>"
        public String code;                                // MOVIE: null when no code found
        public final ArrayList<PikPakApi.PFile> videos = new ArrayList<>();
        public final ArrayList<PikPakApi.PFile> subs = new ArrayList<>();
        public String shareId, sharePass, linkTitle;

        public String name() {
            if (type == LINK || type == LINKS) return linkTitle;
            if (type != MOVIE) return file.name;
            return code != null ? code : stripExt(videos.get(0).name);
        }

        public long totalSize() {
            long s = 0;
            for (PikPakApi.PFile f : videos) s += f.size;
            return s;
        }

        public String thumbnail() {
            for (PikPakApi.PFile f : videos) if (f.thumbnail != null && !f.thumbnail.isEmpty()) return f.thumbnail;
            return "";
        }
    }

    public static List<Entry> build(List<PikPakApi.PFile> files) {
        List<Entry> folders = new ArrayList<>(), movies = new ArrayList<>(), others = new ArrayList<>();
        Map<String, Entry> byKey = new LinkedHashMap<>();
        List<PikPakApi.PFile> subs = new ArrayList<>();

        for (PikPakApi.PFile f : files) {
            if (f.isFolder()) {
                Entry e = new Entry();
                e.type = FOLDER;
                e.file = f;
                folders.add(e);
            } else if (f.isVideo()) {
                String code = JavCode.find(f.name);
                String key = code != null ? code : "file:" + f.id;
                Entry e = byKey.get(key);
                if (e == null) {
                    e = new Entry();
                    e.type = MOVIE;
                    e.key = key;
                    e.code = code;
                    byKey.put(key, e);
                    movies.add(e);
                }
                e.videos.add(f);
            } else if (f.isSubtitle()) {
                subs.add(f);
            } else {
                Entry e = new Entry();
                e.type = FILE;
                e.file = f;
                others.add(e);
            }
        }

        // attach subtitles to the movie with the same code or the same base name
        for (PikPakApi.PFile s : subs) {
            Entry target = null;
            String code = JavCode.find(s.name);
            if (code != null) target = byKey.get(code);
            if (target == null) {
                String base = stripExt(s.name).toLowerCase(Locale.ROOT);
                for (Entry m : movies) {
                    for (PikPakApi.PFile v : m.videos) {
                        String vb = stripExt(v.name).toLowerCase(Locale.ROOT);
                        if (base.startsWith(vb) || vb.startsWith(base)) { target = m; break; }
                    }
                    if (target != null) break;
                }
            }
            if (target != null) target.subs.add(s);
            else {
                Entry e = new Entry();
                e.type = FILE;
                e.file = s;
                others.add(e);
            }
        }
        // versions: biggest (usually best quality) first; "part 1, part 2" kept in name order
        for (Entry m : movies) {
            m.videos.sort((a, b) -> {
                boolean pa = a.name.matches("(?i).*(cd|part|pt)[-_ ]?[1-9].*");
                boolean pb = b.name.matches("(?i).*(cd|part|pt)[-_ ]?[1-9].*");
                if (pa && pb) return PikPakApi.naturalCompare(a.name, b.name);
                return Long.compare(b.size, a.size);
            });
        }
        movies.sort((a, b) -> PikPakApi.naturalCompare(a.name(), b.name()));

        List<Entry> out = new ArrayList<>(folders);
        out.addAll(movies);
        out.addAll(others);
        return out;
    }

    public static String stripExt(String n) {
        int i = n == null ? -1 : n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : (n == null ? "" : n);
    }

    /** Lower case without Vietnamese/other accents ("Đi" -> "di"), for searching. */
    public static String fold(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd');
        return n;
    }

    // ------------------------------------------------------------------ saved list (JSON)

    public static JSONObject toSaved(Entry e, MovieMeta meta, PikPakApi.Share share) {
        JSONObject o = new JSONObject();
        try {
            o.put("key", e.key);
            o.put("code", e.code == null ? "" : e.code);
            o.put("title", meta != null ? meta.displayTitle() : e.name());
            o.put("cover", meta != null ? meta.cover : "");
            o.put("thumb", e.thumbnail());
            o.put("videos", files(e.videos));
            o.put("subs", files(e.subs));
            if (share != null) {
                o.put("shareId", share.id);
                o.put("sharePass", share.passCode);
            }
            o.put("time", System.currentTimeMillis());
        } catch (JSONException ignored) { }
        return o;
    }

    public static Entry fromSaved(JSONObject o) {
        Entry e = new Entry();
        e.type = MOVIE;
        e.key = o.optString("key", "");
        String code = o.optString("code", "");
        e.code = code.isEmpty() ? null : code;
        readFiles(o.optJSONArray("videos"), e.videos);
        readFiles(o.optJSONArray("subs"), e.subs);
        String sid = o.optString("shareId", "");
        if (!sid.isEmpty()) {
            e.shareId = sid;
            e.sharePass = o.optString("sharePass", "");
        }
        return e.videos.isEmpty() ? null : e;
    }

    public static PikPakApi.Share savedShare(JSONObject o) {
        String id = o.optString("shareId", "");
        return id.isEmpty() ? null : new PikPakApi.Share(id, o.optString("sharePass", ""));
    }

    private static JSONArray files(List<PikPakApi.PFile> list) throws JSONException {
        JSONArray a = new JSONArray();
        for (PikPakApi.PFile f : list) {
            JSONObject x = new JSONObject();
            x.put("id", f.id);
            x.put("name", f.name);
            x.put("size", f.size);
            x.put("thumb", f.thumbnail == null ? "" : f.thumbnail);
            x.put("mime", f.mimeType == null ? "" : f.mimeType);
            if (f.nasPath != null) x.put("nas", f.nasPath);
            a.put(x);
        }
        return a;
    }

    private static void readFiles(JSONArray a, List<PikPakApi.PFile> out) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.optJSONObject(i);
            if (x == null) continue;
            PikPakApi.PFile f = new PikPakApi.PFile();
            f.id = x.optString("id", "");
            f.name = x.optString("name", "");
            f.size = x.optLong("size", 0);
            f.thumbnail = x.optString("thumb", "");
            f.mimeType = x.optString("mime", "");
            if (x.has("nas")) f.nasPath = x.optString("nas");
            f.kind = "drive#file";
            out.add(f);
        }
    }
}
