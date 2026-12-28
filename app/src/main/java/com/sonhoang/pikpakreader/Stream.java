package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Playing NAS files and torrents through {@link LocalServer} in the chosen player. */
public final class Stream {

    private Stream() { }

    static final String PREFIX = "nas:";

    /** NAS listing as PikPak-style files, so the library (posters, filters, metadata) works the same. */
    static List<PikPakApi.PFile> toFiles(Nas n, List<NasFs.Item> items) {
        List<PikPakApi.PFile> out = new ArrayList<>();
        for (NasFs.Item it : items) {
            PikPakApi.PFile f = new PikPakApi.PFile();
            f.id = PREFIX + n.id + ":" + it.path;
            f.nasPath = it.path;
            f.name = it.name;
            f.size = it.size;
            f.kind = it.dir ? "drive#folder" : "drive#file";
            f.thumbnail = "";
            out.add(f);
        }
        return out;
    }

    /** Folder path inside the NAS from a breadcrumb id ("" = root). */
    static String pathOf(Nas n, String id) {
        String p = PREFIX + n.id + ":";
        return id == null || !id.startsWith(p) ? "" : id.substring(p.length());
    }

    /** NAS of a file id "nas:<nas id>:<path>", or null. */
    static Nas nasOf(android.content.Context c, PikPakApi.PFile f) {
        if (f == null || f.id == null || !f.id.startsWith(PREFIX)) return null;
        String rest = f.id.substring(PREFIX.length());
        int k = rest.indexOf(':');
        return k < 0 ? null : Nas.get(c, rest.substring(0, k));
    }

    static boolean isNas(Library.Entry e) {
        return e != null && !e.videos.isEmpty() && e.videos.get(0).id != null && e.videos.get(0).id.startsWith(PREFIX);
    }

    private static int subRank(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.contains(".vi.") || n.contains("viet") || n.contains("_vi") || n.contains("-vi")) return 0;
        if (n.contains(".en.") || n.contains("eng")) return 1;
        return 2;
    }

    /**
     * Play a NAS movie with its subtitles (an .srt/.ass next to the video on the NAS, Vietnamese first,
     * then ones downloaded in the app) and remember it for "Đang xem dở".
     */
    public static void playNas(Activity a, Nas n, Library.Entry e, PikPakApi.PFile v, String player) {
        String p = player != null ? player : Prefs.player(a);
        if (Prefs.PLAYER_ASK.equals(p)) {
            PlayerLauncher.choosePlayer(a, chosen -> playNas(a, n, e, v, chosen));
            return;
        }
        String title = e != null ? e.name() : v.name;
        if (e != null) {
            MovieMeta meta = e.code == null ? null : MetaFetcher.cached(a, e.code);
            Prefs.addRecent(a, Library.toSaved(e, meta, null));
        }
        App.bg(() -> {
            String url = LocalServer.url(LocalServer.nasFile(n, v.nasPath, v.size));
            ArrayList<String> su = new ArrayList<>(), sn = new ArrayList<>();
            if (e != null) {
                for (PikPakApi.PFile s : LocalSubs.list(a, e.key, e.name())) { su.add(s.webContentLink); sn.add(s.name); }
                List<PikPakApi.PFile> side = new ArrayList<>();
                for (PikPakApi.PFile s : e.subs) if (s.nasPath != null) side.add(s);
                side.sort((x, y) -> Integer.compare(subRank(x.name), subRank(y.name)));
                for (PikPakApi.PFile s : side) {
                    su.add(LocalServer.url(LocalServer.nasFile(n, s.nasPath, s.size)));
                    sn.add(s.name);
                }
            }
            return new Object[]{url, su, sn};
        }, r -> {
            String url = (String) r[0];
            @SuppressWarnings("unchecked") ArrayList<String> su = (ArrayList<String>) r[1];
            @SuppressWarnings("unchecked") ArrayList<String> sn = (ArrayList<String>) r[2];
            if (Prefs.PLAYER_VLC.equals(p) || Prefs.PLAYER_EXO.equals(p)) {
                Class<?> target = Prefs.PLAYER_EXO.equals(p) ? PlayerActivity.class : VlcPlayerActivity.class;
                a.startActivity(new Intent(a, target)
                        .putExtra("url", url)
                        .putExtra("name", title)
                        .putExtra("fileId", v.id)
                        .putExtra("movieKey", e != null ? e.key : null)
                        .putExtra("resume", Prefs.resumeMs(a, v.id))
                        .putExtra("noCache", true)
                        .putStringArrayListExtra("subUrls", su)
                        .putStringArrayListExtra("subNames", sn));
            } else {
                Intent i = PlayerLauncher.externalIntent(a, url, p, title);
                for (int k = su.size() - 1; k >= 0; k--) if (su.get(k).startsWith("file:")) { su.remove(k); sn.remove(k); }
                if (!su.isEmpty()) {
                    i.putExtra("subs", su.stream().map(android.net.Uri::parse).toArray(android.net.Uri[]::new));
                    i.putExtra("subs.name", sn.toArray(new String[0]));
                    i.putExtra("subtitles_location", su.get(0));
                }
                if (p.startsWith("org.videolan.vlc")) i.putExtra("position", Prefs.resumeMs(a, v.id));
                else i.putExtra("position", (int) Prefs.resumeMs(a, v.id));
                try { a.startActivity(i); }
                catch (Exception ex) { Toast.makeText(a, "Không mở được trình phát này", Toast.LENGTH_LONG).show(); }
            }
        }, err -> Toast.makeText(a, "Không phát được: " + App.errorText(err), Toast.LENGTH_LONG).show());
    }

    /** Copy a NAS video into the app's temporary storage to watch without the NAS (Ngoại tuyến tab). */
    public static void tempNas(Activity a, Nas n, Library.Entry e, PikPakApi.PFile v) {
        int gb = Prefs.diskCacheGb(a);
        if (gb == 0) { Toast.makeText(a, "Bộ nhớ tạm cho video đang tắt (Cài đặt)", Toast.LENGTH_LONG).show(); return; }
        if (v.size > (long) gb * 1024 * 1024 * 1024) {
            Toast.makeText(a, "File lớn hơn giới hạn bộ nhớ tạm " + gb + " GB, tăng trong Cài đặt", Toast.LENGTH_LONG).show();
            return;
        }
        java.io.File d = MediaCache.dir(a);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        if (v.size > d.getUsableSpace() - 500L * 1024 * 1024) {
            Toast.makeText(a, "Máy không đủ chỗ trống", Toast.LENGTH_LONG).show();
            return;
        }
        App.bg(() -> LocalServer.url(LocalServer.nasFile(n, v.nasPath, v.size)), url -> {
            MediaCache.prefetch(a, v.id, url, v.size, v.name);
            try {
                MovieMeta meta = e.code == null ? null : MetaFetcher.cached(a, e.code);
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("id", v.id);
                o.put("name", v.name);
                o.put("size", v.size);
                o.put("key", e.key);
                o.put("code", e.code == null ? "" : e.code);
                o.put("title", meta != null ? meta.displayTitle() : "");
                o.put("cover", meta != null ? meta.cover : "");
                o.put("thumb", "");
                o.put("time", System.currentTimeMillis());
                Prefs.addOffline(a, o);
            } catch (Exception ignored) { }
            DownloadMeta.ensure(a, v.id, v.name);
            Toast.makeText(a, "Đang tải tạm từ " + n.name + ", xem tiến độ ở tab Ngoại tuyến", Toast.LENGTH_LONG).show();
        }, err -> Toast.makeText(a, App.errorText(err), Toast.LENGTH_LONG).show());
    }

    /** Start the default (or given) player on a local-server URL. {@code key} keeps the resume position. */
    /** A web link that plays as it is (TorBox's HTTPS links): in the chosen player. */
    public static void playUrl(Activity a, String url, String title, String key, String player) {
        String p = player != null ? player : Prefs.player(a);
        if (Prefs.PLAYER_ASK.equals(p)) {
            PlayerLauncher.choosePlayer(a, chosen -> playUrl(a, url, title, key, chosen));
            return;
        }
        if (Prefs.PLAYER_VLC.equals(p) || Prefs.PLAYER_EXO.equals(p)) {
            Class<?> target = Prefs.PLAYER_EXO.equals(p) ? PlayerActivity.class : VlcPlayerActivity.class;
            a.startActivity(new Intent(a, target)
                    .putExtra("url", url)
                    .putExtra("name", title)
                    .putExtra("fileId", key)
                    .putExtra("resume", key == null ? 0 : Prefs.resumeMs(a, key)));
        } else {
            PlayerLauncher.openStreamExternal(a, url, p, title, "", "", "");
        }
    }

    public static void play(Activity a, LocalServer.Source src, String title, String key, String player) {
        String p = player != null ? player : Prefs.player(a);
        if (Prefs.PLAYER_ASK.equals(p)) {
            PlayerLauncher.choosePlayer(a, chosen -> play(a, src, title, key, chosen));
            return;
        }
        App.bg(() -> LocalServer.url(src), url -> {
            if (Prefs.PLAYER_VLC.equals(p) || Prefs.PLAYER_EXO.equals(p)) {
                Class<?> target = Prefs.PLAYER_EXO.equals(p) ? PlayerActivity.class : VlcPlayerActivity.class;
                a.startActivity(new Intent(a, target)
                        .putExtra("url", url)
                        .putExtra("name", title)
                        .putExtra("fileId", key)
                        .putExtra("resume", key == null ? 0 : Prefs.resumeMs(a, key))
                        .putExtra("noCache", true));
            } else {
                PlayerLauncher.openStreamExternal(a, url, p, title, "", "", "");
            }
        }, e -> Toast.makeText(a, "Không phát được: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }
}
