package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Parcelable;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

/** Chooses a player (VLC in-app, ExoPlayer in-app or an installed app) and starts playback. */
public final class PlayerLauncher {

    private PlayerLauncher() { }

    public interface Chosen { void go(String player); }

    /** Id of the placeholder subtitle meaning "play without subtitles". */
    public static final String NO_SUB = "__none__";

    public static PikPakApi.PFile noSubtitle() {
        PikPakApi.PFile f = new PikPakApi.PFile();
        f.id = NO_SUB;
        f.name = "Không dùng phụ đề";
        return f;
    }

    public static class Choice {
        public final String id, label;
        Choice(String id, String label) { this.id = id; this.label = label; }
    }

    /** Players this phone can use: the two built in, plus installed video apps. */
    public static List<Choice> choices(Context c) {
        List<Choice> out = new ArrayList<>();
        out.add(new Choice(Prefs.PLAYER_VLC, "VLC (trong app) – phát mọi định dạng"));
        out.add(new Choice(Prefs.PLAYER_EXO, "ExoPlayer (trong app) – nhẹ, mượt"));
        PackageManager pm = c.getPackageManager();
        Intent probe = new Intent(Intent.ACTION_VIEW);
        probe.setDataAndType(Uri.parse("https://example.com/video.mp4"), "video/*");
        List<ResolveInfo> apps = pm.queryIntentActivities(probe, 0);
        for (ResolveInfo r : apps) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName())) continue;
            boolean dup = false;
            for (Choice x : out) if (x.id.equals(pkg)) { dup = true; break; }
            if (dup) continue;
            out.add(new Choice(pkg, "App: " + r.loadLabel(pm)));
        }
        return out;
    }

    public static String label(Context c, String id) {
        if (Prefs.PLAYER_ASK.equals(id)) return "Hỏi mỗi lần phát";
        for (Choice x : choices(c)) if (x.id.equals(id)) return x.label;
        return id;
    }

    public static void choosePlayer(Activity a, Chosen cb) {
        List<Choice> list = choices(a);
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = list.get(i).label;
        new AlertDialog.Builder(a)
                .setTitle("Phát bằng")
                .setItems(labels, (d, w) -> cb.go(list.get(w).id))
                .show();
    }

    /**
     * Play one video of a movie.
     * @param player null = the default from settings
     * @param sub    subtitle file to use; null = the movie's first subtitle (if any)
     */
    public static void play(BaseActivity act, Library.Entry e, PikPakApi.PFile video, String player,
                            PikPakApi.PFile sub) {
        LocalSubs.attach(act, e);
        String p = player != null ? player : Prefs.player(act);
        if (Prefs.PLAYER_ASK.equals(p)) {
            choosePlayer(act, chosen -> play(act, e, video, chosen, sub));
            return;
        }
        final String chosen = p;
        act.resolve(video, file -> {
            List<PikPakApi.PFile> subs = new ArrayList<>();
            if (sub != null) {
                if (!NO_SUB.equals(sub.id)) subs.add(sub);     // NO_SUB = user picked "no subtitles"
            } else if (e != null && !e.subs.isEmpty()) {
                subs.add(e.subs.get(0));
            }
            act.resolveAll(subs, resolvedSubs -> launch(act, e, file, chosen, resolvedSubs, sub != null && NO_SUB.equals(sub.id)));
        });
    }

    // ------------------------------------------------------------------ web streams (from the browser)

    /** Installed player (MX Player, Just Player…) with the page's headers in MX Player's intent format. */
    public static void openStreamExternal(Activity a, String u, String pkg, String title, String referer,
                                          String ua, String cookie) {
        String mime = u.contains(".m3u8") ? "application/x-mpegURL" : u.contains(".mpd") ? "application/dash+xml" : "video/*";
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse(u), mime);
        if (pkg != null) i.setPackage(pkg);
        i.putExtra("title", title);
        List<String> h = new ArrayList<>();
        if (referer != null && !referer.isEmpty()) { h.add("Referer"); h.add(referer); }
        if (ua != null && !ua.isEmpty()) { h.add("User-Agent"); h.add(ua); }
        if (cookie != null && !cookie.isEmpty()) { h.add("Cookie"); h.add(cookie); }
        if (!h.isEmpty()) i.putExtra("headers", h.toArray(new String[0]));
        try {
            a.startActivity(pkg == null ? Intent.createChooser(i, "Mở bằng") : i);
        } catch (Exception e) {
            try {
                i.setDataAndType(Uri.parse(u), "video/*");
                a.startActivity(i);
            } catch (Exception e2) {
                android.widget.Toast.makeText(a, "Không mở được bằng app này", android.widget.Toast.LENGTH_SHORT).show();
            }
        }
    }

    /** "Link" button of a web video: copy the stream address or hand it to another player. */
    public static void linkMenu(Activity a, String u, String title, String referer, String ua, String cookie) {
        String[] items = {"📋  Sao chép link luồng video", "↗  Mở bằng trình phát khác (MX, Just Player…)",
                "ⓘ  Xem link"};
        new AlertDialog.Builder(a)
                .setTitle("Link video")
                .setItems(items, (d, w) -> {
                    if (w == 0) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("video", u));
                        android.widget.Toast.makeText(a, "Đã chép link (một số trang cần kèm Referer: "
                                + (referer == null ? "" : Uri.parse(referer).getHost()) + ")",
                                android.widget.Toast.LENGTH_LONG).show();
                    } else if (w == 1) {
                        List<Choice> all = choices(a);
                        List<Choice> ext = new ArrayList<>();
                        for (Choice c : all) if (!c.id.equals(Prefs.PLAYER_VLC) && !c.id.equals(Prefs.PLAYER_EXO)) ext.add(c);
                        if (ext.isEmpty()) {
                            android.widget.Toast.makeText(a, "Chưa cài trình phát ngoài nào", android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String[] names = new String[ext.size()];
                        for (int i = 0; i < names.length; i++) names[i] = ext.get(i).label;
                        new AlertDialog.Builder(a).setTitle("Mở bằng")
                                .setItems(names, (d2, w2) -> openStreamExternal(a, u, ext.get(w2).id, title, referer, ua, cookie))
                                .show();
                    } else {
                        android.widget.TextView t = new android.widget.TextView(a);
                        t.setText(u + (referer == null || referer.isEmpty() ? "" : "\n\nReferer: " + referer));
                        t.setTextIsSelectable(true);
                        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
                        t.setPadding(pad, pad / 2, pad, 0);
                        new AlertDialog.Builder(a).setTitle("Link video").setView(t).setPositiveButton("Đóng", null).show();
                    }
                })
                .show();
    }

    /**
     * Play a video kept on the phone by "Tải tạm" without asking PikPak (works with no signal). The URL is a
     * placeholder ({@link MediaCache#offlineUrl}): ExoPlayer reads everything from the cache by file id, VLC and
     * other apps get it through the app's own server.
     *
     * @param player null: the one chosen in Settings
     */
    public static void playOffline(Activity c, String fileId, String fileName, String title,
                                   String movieKey, PikPakApi.PFile sub, String player) {
        String p = player != null ? player : Prefs.player(c);
        if (Prefs.PLAYER_ASK.equals(p)) {
            choosePlayer(c, chosen -> playOffline(c, fileId, fileName, title, movieKey, sub, chosen));
            return;
        }
        String fake = MediaCache.offlineUrl(fileId, fileName);
        if (!Prefs.PLAYER_VLC.equals(p) && !Prefs.PLAYER_EXO.equals(p)) {
            App.bg(() -> MediaCache.serve(c, fake), url -> {
                try { c.startActivity(externalIntent(c, url, p, title)); }
                catch (Exception e) { Ui.snack(c, "Không mở được app này, chọn trình phát khác nhé"); }
            }, e -> Ui.snack(c, "Không mở được phim: " + App.errorText(e)));
            return;
        }
        ArrayList<String> su = new ArrayList<>(), sn = new ArrayList<>();
        if (sub != null && LocalSubs.isLocal(sub)) { su.add(sub.webContentLink); sn.add(sub.name); }
        else if (sub == null && movieKey != null) {
            List<PikPakApi.PFile> local = LocalSubs.list(c, movieKey);
            if (!local.isEmpty()) { su.add(local.get(0).webContentLink); sn.add(local.get(0).name); }
        }
        c.startActivity(new Intent(c, Prefs.PLAYER_VLC.equals(p) ? VlcPlayerActivity.class : PlayerActivity.class)
                .putExtra("url", fake)
                .putExtra("orig", fake)
                .putExtra("name", title)
                .putExtra("fileId", fileId)
                .putExtra("movieKey", movieKey)
                .putExtra("resume", Prefs.resumeMs(c, fileId))
                .putExtra("subsOff", sub != null && NO_SUB.equals(sub.id))
                .putStringArrayListExtra("subUrls", su)
                .putStringArrayListExtra("subNames", sn));
    }

    /** VIEW intent for an external player app on a URL. */
    static Intent externalIntent(android.content.Context c, String url, String pkg, String title) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse(url), "video/*");
        i.setPackage(pkg);
        i.putExtra("title", title);
        return i;
    }

    /** Play a file that already has fresh links (e.g. a copy just saved to the drive). */
    public static void playResolved(BaseActivity act, Library.Entry e, PikPakApi.PFile file, String player,
                                    PikPakApi.PFile sub) {
        LocalSubs.attach(act, e);
        String p = player != null ? player : Prefs.player(act);
        if (Prefs.PLAYER_ASK.equals(p)) {
            choosePlayer(act, chosen -> playResolved(act, e, file, chosen, sub));
            return;
        }
        List<PikPakApi.PFile> subs = new ArrayList<>();
        if (sub != null) {
            if (!NO_SUB.equals(sub.id)) subs.add(sub);
        } else if (e != null && !e.subs.isEmpty()) {
            subs.add(e.subs.get(0));
        }
        final String chosen = p;
        act.resolveAll(subs, resolvedSubs -> launch(act, e, file, chosen, resolvedSubs, sub != null && NO_SUB.equals(sub.id)));
    }

    private static void launch(BaseActivity act, Library.Entry e, PikPakApi.PFile file, String player,
                               List<PikPakApi.PFile> subs, boolean subsOff) {
        String key = e != null && e.type == Library.MOVIE ? e.key : "file:" + file.id;
        String title = e != null && e.type == Library.MOVIE && e.code != null ? e.code : Library.stripExt(file.name);
        if (e != null && e.type == Library.MOVIE) {
            String mc = Prefs.metaCode(act, e);
            MovieMeta meta = mc == null ? null : MetaFetcher.cached(act, mc);
            Prefs.addRecent(act, Library.toSaved(e, meta, act.share));
        }
        long resume = Prefs.resumeMs(act, file.id);
        if (resume == 0 && e != null && !e.videos.isEmpty()) resume = Prefs.resumeMs(act, e.videos.get(0).id);
        ArrayList<String> subUrls = new ArrayList<>(), subNames = new ArrayList<>();
        for (PikPakApi.PFile s : subs) {
            subUrls.add(s.originalLink());
            subNames.add(s.name);
        }

        if (Prefs.PLAYER_VLC.equals(player) || Prefs.PLAYER_EXO.equals(player)) {
            boolean vlc = Prefs.PLAYER_VLC.equals(player);
            // VLC copes with anything, so give it the original; ExoPlayer gets PikPak's transcoded stream if any
            String url = vlc ? file.bestLink(false) : file.bestLink(true);
            String fallback = vlc ? file.bestLink(true) : file.bestLink(false);
            // something of this file is already on the phone: use the original link so the cached bytes match
            if (!vlc && (MediaCache.isRunning(file.id) || MediaCache.cachedBytes(act, file.id, file.size) > 0)) {
                url = file.originalLink();
                fallback = null;
            }
            Intent i = new Intent(act, vlc ? VlcPlayerActivity.class : PlayerActivity.class)
                    .putExtra("url", url)
                    .putExtra("fallback", fallback)
                    .putExtra("name", title)
                    .putExtra("fileId", file.id)
                    .putExtra("orig", file.originalLink())
                    .putExtra("movieKey", key)
                    .putExtra("resume", resume)
                    .putExtra("subsOff", subsOff)
                    .putStringArrayListExtra("subUrls", subUrls)
                    .putStringArrayListExtra("subNames", subNames);
            if (e != null && e.videos.size() > 1 && !Stream.isNas(e)) {
                // the next version / episode plays when this one ends
                ArrayList<String> ids = new ArrayList<>(), names = new ArrayList<>();
                boolean after = false;
                for (PikPakApi.PFile v : e.videos) {
                    if (after) { ids.add(v.id); names.add(v.name); }
                    if (v.id.equals(file.id)) after = true;
                }
                i.putStringArrayListExtra("nextIds", ids).putStringArrayListExtra("nextNames", names);
                if (act.share != null) i.putExtra("share", act.share);
            }
            act.startActivity(i);
            return;
        }

        // external app: it cannot read files inside this app, so only pass web subtitle links
        for (int k = subUrls.size() - 1; k >= 0; k--) {
            if (subUrls.get(k).startsWith("file:")) { subUrls.remove(k); subNames.remove(k); }
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse(file.bestLink(false)), "video/*");
        i.setPackage(player);
        i.putExtra("title", title);
        if (player.startsWith("org.videolan.vlc")) {
            i.putExtra("position", resume);              // VLC: long, ms
            if (!subUrls.isEmpty()) i.putExtra("subtitles_location", subUrls.get(0));
        } else {
            i.putExtra("position", (int) resume);        // MX Player / Just Player / mpv: int, ms
            i.putExtra("return_result", true);
            if (!subUrls.isEmpty()) {
                Parcelable[] uris = new Parcelable[subUrls.size()];
                for (int k = 0; k < uris.length; k++) uris[k] = Uri.parse(subUrls.get(k));
                i.putExtra("subs", uris);
                i.putExtra("subs.name", subNames.toArray(new String[0]));
                i.putExtra("subs.enable", new Parcelable[]{uris[0]});
            }
        }
        try {
            act.startActivity(i);
            Prefs.setWatched(act, key, true);
        } catch (Exception ex) {
            act.toast("Không mở được app này, chọn trình phát khác nhé");
        }
    }
}
