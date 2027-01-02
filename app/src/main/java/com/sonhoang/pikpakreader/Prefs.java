package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Settings, watched marks, "Danh sách" (saved movies) and resume positions. */
public final class Prefs {

    private Prefs() { }

    // player choice values
    public static final String PLAYER_ASK = "ask";
    public static final String PLAYER_EXO = "exo";
    public static final String PLAYER_VLC = "vlc";
    // any other value = package name of an external player app

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ settings

    public static String player(Context c) { return sp(c).getString("player", PLAYER_VLC); }
    public static void setPlayer(Context c, String v) { sp(c).edit().putString("player", v).apply(); }

    /** Playback buffer: 0 = bình thường, 1 = lớn, 2 = rất lớn. */
    public static int bufferLevel(Context c) { return sp(c).getInt("buffer", 1); }
    public static void setBufferLevel(Context c, int v) { sp(c).edit().putInt("buffer", v).apply(); }
    public static final String[] BUFFER_NAMES = {
            "Bình thường (~50 giây)", "Lớn (~3 phút, tối đa 150 MB)", "Rất lớn (~10 phút, tối đa 300 MB)"};
    /** Seconds of video to keep ahead of the play position. */
    public static int bufferSeconds(Context c) { return new int[]{50, 180, 600}[bufferLevel(c)]; }
    /** RAM ceiling for ExoPlayer's buffer, bytes (high-bitrate video hits this before the seconds). */
    public static int bufferBytes(Context c) { return new int[]{0, 150, 300}[bufferLevel(c)] * 1024 * 1024; }

    /** Video cache on the phone's storage, in GB (0 = off). Takes effect after the app restarts. */
    public static int diskCacheGb(Context c) { return sp(c).getInt("disk_cache_gb", 5); }
    public static void setDiskCacheGb(Context c, int v) { sp(c).edit().putInt("disk_cache_gb", v).apply(); }
    public static final int[] DISK_CACHE_CHOICES = {0, 2, 5, 10, 20, 50};

    /** Folder chosen for downloads (SAF tree URI), "" = Download/PikPak. */
    public static String downloadTree(Context c) { return sp(c).getString("dl_tree", ""); }
    public static void setDownloadTree(Context c, String v) { sp(c).edit().putString("dl_tree", v).apply(); }
    /** Connections per file when downloading (like MDM's "connections per download"). */
    public static int dlConnections(Context c) { return sp(c).getInt("dl_conns", 8); }
    public static void setDlConnections(Context c, int v) { sp(c).edit().putInt("dl_conns", v).apply(); }
    public static final int[] DL_CONN_CHOICES = {1, 2, 4, 8, 16};
    /** Files downloaded at the same time. */
    public static int dlParallel(Context c) { return sp(c).getInt("dl_parallel", 2); }
    public static void setDlParallel(Context c, int v) { sp(c).edit().putInt("dl_parallel", v).apply(); }
    public static final int[] DL_PARALLEL_CHOICES = {1, 2, 3, 4};
    /** Ask before saving a file a web page starts (else it is saved at once). */
    public static boolean dlAskWeb(Context c) { return sp(c).getBoolean("dl_ask_web", true); }
    public static void setDlAskWeb(Context c, boolean v) { sp(c).edit().putBoolean("dl_ask_web", v).apply(); }
    public static boolean downloadAsked(Context c) { return sp(c).getBoolean("dl_asked", false); }
    public static void setDownloadAsked(Context c) { sp(c).edit().putBoolean("dl_asked", true).apply(); }

    public static boolean metadataOn(Context c) { return sp(c).getBoolean("meta_on", true); }
    public static void setMetadataOn(Context c, boolean v) { sp(c).edit().putBoolean("meta_on", v).apply(); }

    public static boolean translateOn(Context c) { return sp(c).getBoolean("translate_on", true); }
    public static void setTranslateOn(Context c, boolean v) { sp(c).edit().putBoolean("translate_on", v).apply(); }

    public static String javbusHost(Context c) { return sp(c).getString("javbus_host", "https://www.javbus.com"); }
    public static void setJavbusHost(Context c, String v) {
        String h = v.trim();
        if (!h.startsWith("http")) h = "https://" + h;
        while (h.endsWith("/")) h = h.substring(0, h.length() - 1);
        sp(c).edit().putString("javbus_host", h).apply();
    }

    /** Phụ đề AI: pause after the start or a jump until about a minute of lines is ready (Sơn 20/12). */
    public static boolean aiWait(Context c) { return sp(c).getBoolean("ai_wait", true); }
    public static void setAiWait(Context c, boolean v) { sp(c).edit().putBoolean("ai_wait", v).apply(); }

    /** Phụ đề AI: which model hears foreign films (Sơn 20/12): "auto" (SenseVoice, then Parakeet/Haas/Moonshine), "qwen3", "nano" (23/12) or "tiny" (30/12). */
    public static String aiAsr(Context c) { return sp(c).getString("ai_asr", "auto"); }
    public static void setAiAsr(Context c, String v) { sp(c).edit().putString("ai_asr", v).apply(); }

    /** Phụ đề AI: clean each line with DPDFNet (noise, music) before it is heard (Sơn 20/12). */
    public static boolean aiDenoise(Context c) { return sp(c).getBoolean("ai_denoise", true); }
    /** Phụ đề AI: lines that are only breathing or moaning are left out (Sơn 28/12: a switch, on). */
    public static boolean aiSkipSounds(Context c) { return sp(c).getBoolean("ai_skip_sounds", true); }
    public static void setAiSkipSounds(Context c, boolean v) { sp(c).edit().putBoolean("ai_skip_sounds", v).apply(); }
    public static void setAiDenoise(Context c, boolean v) { sp(c).edit().putBoolean("ai_denoise", v).apply(); }

    /** Phụ đề AI: read a web film's (HLS) sound ahead of the picture, costs extra data (Sơn 19/12). */
    public static boolean aiWebAhead(Context c) { return sp(c).getBoolean("ai_web_ahead", true); }
    public static void setAiWebAhead(Context c, boolean v) { sp(c).edit().putBoolean("ai_web_ahead", v).apply(); }

    public static boolean pipOn(Context c) { return sp(c).getBoolean("pip", true); }
    public static void setPipOn(Context c, boolean v) { sp(c).edit().putBoolean("pip", v).apply(); }

    public static long lengthMs(Context c, String fileId) { return sp(c).getLong("len_" + fileId, 0); }

    /** Key of the movie whose "Đang xem dở" bar was closed (comes back for another movie). */
    public static String resumeBarHidden(Context c) { return sp(c).getString("resume_bar_hidden", ""); }
    /** Privacy: what was being watched stays off the Library's front page (still under the "Đang xem dở" chip). */
    public static boolean privateHome(Context c) { return sp(c).getBoolean("private_home", true); }
    public static void setPrivateHome(Context c, boolean v) { sp(c).edit().putBoolean("private_home", v).apply(); }

    /** Privacy: posters of movies being watched are blurred until opened. */
    public static boolean blurResume(Context c) { return sp(c).getBoolean("blur_resume", true); }
    public static void setBlurResume(Context c, boolean v) { sp(c).edit().putBoolean("blur_resume", v).apply(); }

    /** #396: discreet mode, switched with the eye in the Library: every poster blurred, codes only. */
    public static boolean privacyMode(Context c) { return sp(c).getBoolean("privacy_mode", false); }
    public static void setPrivacyMode(Context c, boolean v) { sp(c).edit().putBoolean("privacy_mode", v).apply(); }

    /** #016: the user's own stars for a movie, 0 = none. */
    public static int rating(Context c, String key) { return sp(c).getInt("rate_" + key, 0); }
    public static void setRating(Context c, String key, int v) { sp(c).edit().putInt("rate_" + key, v).apply(); }

    public static void setResumeBarHidden(Context c, String key) { sp(c).edit().putString("resume_bar_hidden", key).apply(); }

    // ------------------------------------------------------------------ browser tabs and history

    public static String tabs(Context c) { return sp(c).getString("tabs", "[]"); }
    public static int tabActive(Context c) { return sp(c).getInt("tab_active", 0); }
    public static void saveTabs(Context c, String json, int active) {
        sp(c).edit().putString("tabs", json).putInt("tab_active", active).apply();
    }

    /** Pages visited in the browser, newest first: {url, title, time}. */
    public static List<JSONObject> history(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("history", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        } catch (JSONException ignored) { }
        return out;
    }

    public static void addHistory(Context c, String url, String title) {
        JSONArray a = new JSONArray();
        try {
            JSONObject o = new JSONObject();
            o.put("url", url);
            o.put("title", title == null ? "" : title);
            o.put("time", System.currentTimeMillis());
            a.put(o);
        } catch (JSONException ignored) { }
        int n = 1;
        for (JSONObject o : history(c)) {
            if (url.equals(o.optString("url"))) continue;
            if (n++ >= 300) break;
            a.put(o);
        }
        sp(c).edit().putString("history", a.toString()).apply();
    }

    public static void clearHistory(Context c) { sp(c).edit().putString("history", "[]").apply(); }

    public static boolean doneNotify(Context c) { return sp(c).getBoolean("done_notify", true); }
    public static void setDoneNotify(Context c, boolean v) { sp(c).edit().putBoolean("done_notify", v).apply(); }

    /** Sơn 20/12: TorBox rows in the magnet sheet, the Torrent page and the library's sources; off hides them all. */
    public static boolean torboxOn(Context c) { return sp(c).getBoolean("torbox_on", true); }
    public static void setTorboxOn(Context c, boolean v) { sp(c).edit().putBoolean("torbox_on", v).apply(); }

    public static boolean torrentWifiOnly(Context c) { return sp(c).getBoolean("torrent_wifi", true); }
    public static void setTorrentWifiOnly(Context c, boolean v) { sp(c).edit().putBoolean("torrent_wifi", v).apply(); }

    public static boolean gridMode(Context c) { return sp(c).getBoolean("grid", true); }
    public static void setGridMode(Context c, boolean v) { sp(c).edit().putBoolean("grid", v).apply(); }

    // ------------------------------------------------------------------ code used for metadata

    /** Code to look up for a movie: the user's manual choice if any, else the detected one (may be null). */
    public static String metaCode(Context c, Library.Entry e) {
        String a = sp(c).getString("alias_" + e.key, "");
        return a.isEmpty() ? e.code : a;
    }

    public static void setAlias(Context c, String key, String code) {
        sp(c).edit().putString("alias_" + key, code == null ? "" : code).apply();
    }

    // ------------------------------------------------------------------ watched

    public static boolean isWatched(Context c, String key) {
        return sp(c).getStringSet("watched", new HashSet<>()).contains(key);
    }

    public static void setWatched(Context c, String key, boolean watched) {
        Set<String> s = new HashSet<>(sp(c).getStringSet("watched", new HashSet<>()));
        if (watched) s.add(key); else s.remove(key);
        sp(c).edit().putStringSet("watched", s).apply();
    }

    // ------------------------------------------------------------------ resume position

    public static long resumeMs(Context c, String fileId) { return sp(c).getLong("pos_" + fileId, 0); }

    /** Save position; near the end it counts as finished and marks the movie watched. */
    public static void saveResume(Context c, String fileId, String movieKey, long posMs, long lengthMs) {
        SharedPreferences.Editor e = sp(c).edit();
        if (lengthMs > 0 && posMs > lengthMs - 120_000 && posMs > lengthMs * 0.9) {
            e.remove("pos_" + fileId).remove("len_" + fileId);
            e.apply();
            if (movieKey != null) setWatched(c, movieKey, true);
            return;
        }
        if (posMs > 15_000) e.putLong("pos_" + fileId, posMs).putLong("len_" + fileId, lengthMs);
        e.apply();
    }

    /** The same film under another key from now on: its place goes along (a place kept there already stays). */
    static void moveResume(Context c, String from, String to) {
        SharedPreferences p = sp(c);
        if (from == null || from.equals(to) || !p.contains("pos_" + from)) return;
        SharedPreferences.Editor e = p.edit();
        if (!p.contains("pos_" + to))
            e.putLong("pos_" + to, p.getLong("pos_" + from, 0)).putLong("len_" + to, p.getLong("len_" + from, 0));
        e.remove("pos_" + from).remove("len_" + from).apply();
    }

    public static void clearResume(Context c, String fileId) {
        sp(c).edit().remove("pos_" + fileId).remove("len_" + fileId).apply();
    }

    /** 0..1 progress for the card's bar, or -1 if never started. */
    public static float progress(Context c, String fileId) {
        long p = sp(c).getLong("pos_" + fileId, 0), l = sp(c).getLong("len_" + fileId, 0);
        return p > 0 && l > 0 ? Math.min(1f, (float) p / l) : -1f;
    }

    // ------------------------------------------------------------------ temporary copies made by "Lưu rồi phát"

    public static List<JSONObject> tempCopies(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("temp_copies", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        } catch (JSONException ignored) { }
        return out;
    }

    public static void addTempCopy(Context c, String fileId, String name, long size, String movieKey) {
        List<JSONObject> list = tempCopies(c);
        JSONArray a = new JSONArray();
        try {
            JSONObject o = new JSONObject();
            o.put("id", fileId);
            o.put("name", name);
            o.put("size", size);
            o.put("key", movieKey == null ? "" : movieKey);
            o.put("time", System.currentTimeMillis());
            a.put(o);
        } catch (JSONException ignored) { }
        for (JSONObject o : list) if (!fileId.equals(o.optString("id"))) a.put(o);
        sp(c).edit().putString("temp_copies", a.toString()).apply();
    }

    public static void removeTempCopies(Context c, java.util.Collection<String> ids) {
        JSONArray a = new JSONArray();
        for (JSONObject o : tempCopies(c)) if (!ids.contains(o.optString("id"))) a.put(o);
        sp(c).edit().putString("temp_copies", a.toString()).apply();
    }

    // ------------------------------------------------------------------ recently played (for "Tiếp tục xem")

    public static List<JSONObject> recent(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("recent", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        } catch (JSONException ignored) { }
        return out;
    }

    public static void addRecent(Context c, JSONObject entry) {
        String key = entry.optString("key");
        JSONArray a = new JSONArray();
        a.put(entry);
        int n = 1;
        for (JSONObject o : recent(c)) {
            if (key.equals(o.optString("key"))) continue;
            if (n++ >= 20) break;
            a.put(o);
        }
        sp(c).edit().putString("recent", a.toString()).apply();
    }

    // ------------------------------------------------------------------ "Ngoại tuyến": videos kept on the phone

    /** Records of "Tải tạm" videos: {id, name, size, key, code, title, cover, shareId, sharePass, time}. */
    public static List<JSONObject> offline(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("offline", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        } catch (JSONException ignored) { }
        return out;
    }

    public static void addOffline(Context c, JSONObject o) {
        String id = o.optString("id");
        JSONArray a = new JSONArray();
        a.put(o);
        for (JSONObject x : offline(c)) if (!id.equals(x.optString("id"))) a.put(x);
        sp(c).edit().putString("offline", a.toString()).apply();
    }

    /** Fills a missing title/cover into a "Tải tạm" entry (keeps the list order). */
    public static synchronized void fillOffline(Context c, String id, String code, String title, String cover) {
        JSONArray a = new JSONArray();
        boolean changed = false;
        for (JSONObject x : offline(c)) {
            if (id.equals(x.optString("id"))) {
                try {
                    if (x.optString("cover").isEmpty() && cover != null && !cover.isEmpty()) { x.put("cover", cover); changed = true; }
                    if (x.optString("title").isEmpty() && title != null && !title.isEmpty()) { x.put("title", title); changed = true; }
                    if (x.optString("code").isEmpty() && code != null && !code.isEmpty()) { x.put("code", code); changed = true; }
                } catch (JSONException ignored) { }
            }
            a.put(x);
        }
        if (changed) sp(c).edit().putString("offline", a.toString()).apply();
    }

    public static void removeOffline(Context c, String id) {
        JSONArray a = new JSONArray();
        for (JSONObject x : offline(c)) if (!id.equals(x.optString("id"))) a.put(x);
        sp(c).edit().putString("offline", a.toString()).apply();
    }

    public static void clearOffline(Context c) { sp(c).edit().putString("offline", "[]").apply(); }

    // ------------------------------------------------------------------ browser bookmarks

    public static List<JSONObject> bookmarks(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("bookmarks", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        } catch (JSONException ignored) { }
        return out;
    }

    public static boolean isBookmarked(Context c, String url) {
        for (JSONObject o : bookmarks(c)) if (url.equals(o.optString("url"))) return true;
        return false;
    }

    public static void setBookmark(Context c, String url, String title, boolean on) {
        JSONArray a = new JSONArray();
        if (on) {
            try {
                JSONObject o = new JSONObject();
                o.put("url", url);
                o.put("title", title == null || title.isEmpty() ? url : title);
                a.put(o);
            } catch (JSONException ignored) { }
        }
        for (JSONObject o : bookmarks(c)) if (!url.equals(o.optString("url"))) a.put(o);
        sp(c).edit().putString("bookmarks", a.toString()).apply();
    }

    public static boolean adblockOn(Context c) { return sp(c).getBoolean("adblock", true); }
    public static void setAdblockOn(Context c, boolean v) { sp(c).edit().putBoolean("adblock", v).apply(); }

    /** Browser's round movie-info button: right or left side, and height (0 top .. 1 bottom). */
    public static boolean infoDotEnd(Context c) { return sp(c).getBoolean("info_dot_end", true); }
    public static float infoDotY(Context c) { return sp(c).getFloat("info_dot_y", 1f); }
    public static void setInfoDot(Context c, boolean end, float y) {
        sp(c).edit().putBoolean("info_dot_end", end).putFloat("info_dot_y", y).apply();
    }

    /** The in-app browser screen (the phone's own WebView with Brave's ad blocker; GeckoView was removed). */
    public static Class<?> browserClass(Context c) { return WebBrowserActivity.class; }
    /** Ad blocking in the WebView browser (Brave's engine). */
    public static boolean webAdblockOn(Context c) { return sp(c).getBoolean("web_adblock", true); }
    public static void setWebAdblockOn(Context c, boolean v) { sp(c).edit().putBoolean("web_adblock", v).apply(); }

    /** AdGuard DNS: the WebView ad blocker also loads AdGuard's DNS list (ad and tracker domains). */
    public static boolean adguardDns(Context c) { return sp(c).getBoolean("adguard_dns", false); }
    public static void setAdguardDns(Context c, boolean v) { sp(c).edit().putBoolean("adguard_dns", v).apply(); }

    /** WebView: a site the carrier blocks (connection refused, name not found) is loaded again through AdGuard DNS. */
    public static boolean webDohOn(Context c) { return sp(c).getBoolean("web_doh", true); }
    public static void setWebDohOn(Context c, boolean v) { sp(c).edit().putBoolean("web_doh", v).apply(); }

    /** Which DNS-over-HTTPS service the WebView browser uses for blocked sites (see WebDoh.DNS). */
    public static String webDns(Context c) { return sp(c).getString("web_dns", "adguard"); }
    public static void setWebDns(Context c, String v) { sp(c).edit().putString("web_dns", v).apply(); }
    /** NextDNS configuration ID (from my.nextdns.io), empty for none. */
    public static String nextDnsId(Context c) { return sp(c).getString("nextdns_id", ""); }
    public static void setNextDnsId(Context c, String v) { sp(c).edit().putString("nextdns_id", v).apply(); }
    /** WebView: load every page through the chosen DNS, not only blocked sites (test). */
    public static boolean webDnsAll(Context c) { return sp(c).getBoolean("web_dns_all", false); }
    public static void setWebDnsAll(Context c, boolean v) { sp(c).edit().putBoolean("web_dns_all", v).apply(); }
    /** WebView: HTTPS goes through a proxy on the phone that sends the first packet in pieces (passes SNI blocking). */
    public static boolean webFrag(Context c) { return sp(c).getBoolean("web_frag", true); }
    public static void setWebFrag(Context c, boolean v) { sp(c).edit().putBoolean("web_frag", v).apply(); }
    /** How that proxy cuts the packet: both, tcp, tls or many (see WebFrag.MODES). */
    public static String webFragMode(Context c) { return sp(c).getString("web_frag_mode", "both"); }
    public static void setWebFragMode(Context c, String v) { sp(c).edit().putString("web_frag_mode", v).apply(); }

    // ------------------------------------------------------------------ saved share links

    /** Share links kept in the app: [{id, pass, title, time}], newest first. */
    public static List<JSONObject> shareLinks(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("share_links", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(o);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    private static void writeShareLinks(Context c, List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        sp(c).edit().putString("share_links", a.toString()).apply();
    }

    /** Add (or update) a link. A null/empty title keeps the old one. Returns true if it was new. */
    public static boolean addShareLink(Context c, String id, String pass, String title) {
        List<JSONObject> list = shareLinks(c);
        for (JSONObject o : list) {
            if (id.equals(o.optString("id"))) {
                try {
                    if (pass != null && !pass.isEmpty()) o.put("pass", pass);
                    if (title != null && !title.isEmpty() && o.optBoolean("autoTitle", true)) o.put("title", title);
                } catch (JSONException ignored) { }
                writeShareLinks(c, list);
                return false;
            }
        }
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("pass", pass == null ? "" : pass);
            o.put("title", title == null || title.isEmpty() ? "Link " + id : title);
            o.put("autoTitle", true);
            o.put("time", System.currentTimeMillis());
        } catch (JSONException ignored) { }
        list.add(0, o);
        writeShareLinks(c, list);
        return true;
    }

    public static void renameShareLink(Context c, String id, String title) {
        List<JSONObject> list = shareLinks(c);
        for (JSONObject o : list) {
            if (id.equals(o.optString("id"))) {
                try {
                    o.put("title", title);
                    o.put("autoTitle", false);
                } catch (JSONException ignored) { }
            }
        }
        writeShareLinks(c, list);
    }

    public static void removeShareLink(Context c, String id) {
        List<JSONObject> list = shareLinks(c), keep = new ArrayList<>();
        for (JSONObject o : list) if (!id.equals(o.optString("id"))) keep.add(o);
        writeShareLinks(c, keep);
    }

    // ------------------------------------------------------------------ "Danh sách" (saved movies)

    /** Saved movie: enough to reopen it later (key, title, cover and its files). */
    public static List<JSONObject> savedList(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("saved", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(o);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    public static boolean isSaved(Context c, String key) {
        for (JSONObject o : savedList(c)) if (key.equals(o.optString("key"))) return true;
        return false;
    }

    public static void setSaved(Context c, String key, JSONObject entry, boolean saved) {
        List<JSONObject> list = savedList(c);
        JSONArray out = new JSONArray();
        if (saved && entry != null) out.put(entry);
        for (JSONObject o : list) if (!key.equals(o.optString("key"))) out.put(o);
        sp(c).edit().putString("saved", out.toString()).apply();
    }

    // ---- browser search engine (Google by default, DuckDuckGo as the alternative)
    public static boolean searchDdg(Context c) { return "ddg".equals(sp(c).getString("search", "google")); }
    public static void setSearchDdg(Context c, boolean v) { sp(c).edit().putString("search", v ? "ddg" : "google").apply(); }
    public static String searchName(Context c) { return searchDdg(c) ? "DuckDuckGo" : "Google"; }
    public static String searchUrl(Context c, String q) {
        String e;
        try { e = java.net.URLEncoder.encode(q, "UTF-8"); } catch (Exception x) { e = q; }
        return (searchDdg(c) ? "https://duckduckgo.com/?q=" : "https://www.google.com/search?q=") + e;
    }
}
