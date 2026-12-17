package com.sonhoang.pikpakreader;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every movie the app has seen in a listing (PikPak, shared links, NAS), so search finds it from anywhere.
 * Kept as one JSON file of saved entries keyed by movie key; written in the background.
 */
public final class MovieIndex {

    private MovieIndex() { }

    private static final int MAX = 20000;
    private static LinkedHashMap<String, JSONObject> map;
    private static boolean dirty;
    private static final Object SAVE = new Object();

    private static File file(Context c) { return new File(AppDirs.sub(c, "meta"), "_index.json"); }

    private static synchronized LinkedHashMap<String, JSONObject> load(Context c) {
        if (map == null) {
            map = new LinkedHashMap<>();
            try {
                File f = file(c);
                if (f.exists()) {
                    JSONObject o = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                    java.util.Iterator<String> it = o.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        JSONObject v = o.optJSONObject(k);
                        if (v != null) map.put(k, v);
                    }
                }
            } catch (Exception ignored) { }
        }
        return map;
    }

    /** Remember the movies of a listing (call off the UI thread). */
    public static void add(Context ctx, List<Library.Entry> entries, PikPakApi.Share share) {
        Context c = ctx.getApplicationContext();
        synchronized (MovieIndex.class) {
            LinkedHashMap<String, JSONObject> m = load(c);
            for (Library.Entry e : entries) {
                if (e.type != Library.MOVIE || e.videos.isEmpty()) continue;
                JSONObject o = Library.toSaved(e, null, share);
                m.remove(e.key);
                m.put(e.key, o);
                dirty = true;
            }
            while (m.size() > MAX) m.remove(m.keySet().iterator().next());
        }
        save(c);
    }

    private static void save(Context c) {
        LinkedHashMap<String, JSONObject> copy;
        synchronized (MovieIndex.class) {
            if (!dirty || map == null) return;
            dirty = false;
            copy = new LinkedHashMap<>(map);   // turn it into text outside the lock: searches need not wait
        }
        synchronized (SAVE) {
            String json = new JSONObject((Map<?, ?>) copy).toString();
            try { AppDirs.writeAtomic(file(c), json.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        }
    }

    public static synchronized int size(Context c) { return load(c).size(); }

    /** The movie last seen under this key (its code), or null. */
    public static Library.Entry find(Context c, String key) {
        JSONObject o;
        synchronized (MovieIndex.class) { o = load(c).get(key); }
        return o == null ? null : Library.fromSaved(o);
    }

    /** Every movie the app has seen, in any folder. */
    public static List<Library.Entry> all(Context c) {
        List<JSONObject> all;
        synchronized (MovieIndex.class) { all = new ArrayList<>(load(c).values()); }
        List<Library.Entry> out = new ArrayList<>();
        for (JSONObject o : all) {
            Library.Entry e = Library.fromSaved(o);
            if (e != null && !e.videos.isEmpty()) out.add(e);
        }
        return out;
    }

    /**
     * Walks the whole PikPak drive once so every movie is known (for search and "Xem gì hôm nay").
     * Runs off the UI thread; {@code progress} gets the folders read so far.
     */
    public static int scanDrive(Context ctx, PikPakApi api, java.util.function.IntConsumer progress) throws Exception {
        Context c = ctx.getApplicationContext();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        todo.add("");
        int folders = 0;
        while (!todo.isEmpty() && folders < 4000) {
            String id = todo.poll();
            if (!seen.add(id)) continue;
            List<PikPakApi.PFile> files;
            try { files = api.list(id); } catch (Exception e) { if (folders == 0) throw e; continue; }
            folders++;
            for (PikPakApi.PFile f : files) if (f.isFolder()) todo.add(f.id);
            add(c, Library.build(files), null);
            if (progress != null) progress.accept(folders);
        }
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putLong("drive_scanned", System.currentTimeMillis()).apply();
        return folders;
    }

    public static class Hit {
        public Library.Entry entry;
        public JSONObject saved;
        public MovieMeta meta;
    }

    private static boolean has(String hay, String q) {
        return hay != null && !hay.isEmpty() && Library.fold(hay).contains(q);
    }

    /** Movies whose code, file name, title, actor or tag contains the query (accents ignored). */
    public static List<Hit> search(Context c, String query, int limit) {
        String q = Library.fold(query.trim());
        List<Hit> out = new ArrayList<>();
        if (q.isEmpty()) return out;
        List<JSONObject> all;
        synchronized (MovieIndex.class) { all = new ArrayList<>(load(c).values()); }
        for (int i = all.size() - 1; i >= 0 && out.size() < limit; i--) {   // newest first
            JSONObject o = all.get(i);
            Library.Entry e = Library.fromSaved(o);
            if (e == null) continue;
            MovieMeta m = e.code == null ? null : MetaFetcher.cached(c, e.code);
            boolean ok = has(e.code, q) || has(e.videos.get(0).name, q);
            if (!ok && m != null) {
                ok = has(m.title, q) || has(m.titleVi, q) || has(m.titleJa, q) || has(m.series, q) || has(m.maker, q);
                for (MovieMeta.Actor a : m.actors) if (has(a.name, q) || has(a.nameJa, q)) ok = true;
                for (String t : m.tags) if (has(t, q)) ok = true;
                for (String t : m.tagsVi) if (has(t, q)) ok = true;
            }
            if (!ok) continue;
            Hit h = new Hit();
            h.entry = e;
            h.saved = o;
            h.meta = m;
            out.add(h);
        }
        return out;
    }

    /** Actors among the hits whose name matches, with how many movies each has. */
    public static LinkedHashMap<String, Integer> actors(List<Hit> hits, String query) {
        String q = Library.fold(query.trim());
        LinkedHashMap<String, Integer> out = new LinkedHashMap<>();
        for (Hit h : hits) {
            if (h.meta == null) continue;
            for (MovieMeta.Actor a : h.meta.actors) {
                if (has(a.name, q) || has(a.nameJa, q)) out.put(a.name, out.containsKey(a.name) ? out.get(a.name) + 1 : 1);
            }
        }
        return out;
    }
}
