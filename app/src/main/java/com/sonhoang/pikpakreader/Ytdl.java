package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * yt-dlp inside the app (youtubedl-android: Python 3 and QuickJS). It is used only to find a page's real video
 * files; the files are then fetched by {@link DownloadService} over several connections and picture + sound are
 * joined with Android's MediaMuxer ({@link Mux}), so no ffmpeg is needed.
 *
 * <p>What this cannot do without ffmpeg: turn sound into MP3, join a picture and a sound of different families
 * (VP9 with AAC), save DASH segment lists (.mpd), live streams and protected (DRM) videos.
 */
final class Ytdl {

    private Ytdl() { }

    /** The yt-dlp put into the APK (app/build.gradle). */
    static final String BUNDLED = "2026.12.12";

    private static volatile boolean ready;

    /** Unpacks Python and yt-dlp the first time (a few seconds, about 40 MB in the app's own storage). */
    static synchronized void init(Context c) throws Exception {
        if (ready) return;
        Context app = c.getApplicationContext();
        // A new app version carries a newer yt-dlp: use it unless the user updated yt-dlp himself.
        int code = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionCode;
        android.content.SharedPreferences sp = app.getSharedPreferences("ytdl", Context.MODE_PRIVATE);
        if (sp.getInt("app_code", -1) != code) {
            String updated = sp.getString("updated", null);
            if (updated == null || updated.compareTo(BUNDLED) < 0) {
                File bin = new File(new File(new File(app.getNoBackupFilesDir(), YoutubeDL.baseName),
                        YoutubeDL.ytdlpDirName), YoutubeDL.ytdlpBin);
                //noinspection ResultOfMethodCallIgnored
                bin.delete();
                sp.edit().remove("updated").apply();
            }
        }
        YoutubeDL.getInstance().init(app);
        sp.edit().putInt("app_code", code).putBoolean("ready", true).apply();
        ready = true;
    }

    static boolean prepared(Context c) {
        return ready || c.getSharedPreferences("ytdl", Context.MODE_PRIVATE).getBoolean("ready", false);
    }

    /** The yt-dlp version in use. */
    static String version(Context c) {
        String v = c.getSharedPreferences("ytdl", Context.MODE_PRIVATE).getString("updated", null);
        return v != null ? v : BUNDLED;
    }

    // ------------------------------------------------------------------ reading a page

    static final class Format {
        String id, ext, vcodec, acodec, url, protocol, note;
        int height;
        long size;
        double tbr, abr;
        JSONObject headers;

        boolean hasVideo() { return vcodec != null && !"none".equals(vcodec); }
        boolean hasAudio() { return acodec != null && !"none".equals(acodec); }
        boolean http() { return "https".equals(protocol) || "http".equals(protocol); }
        boolean hls() { return protocol != null && protocol.startsWith("m3u8"); }
        String v() { return vcodec == null ? "" : vcodec.toLowerCase(Locale.ROOT); }
        String a() { return acodec == null ? "" : acodec.toLowerCase(Locale.ROOT); }
        boolean avc() { return v().startsWith("avc") || v().startsWith("h264"); }
        boolean vp9() { return v().startsWith("vp9") || v().startsWith("vp09") || v().startsWith("vp8"); }
        boolean av1() { return v().startsWith("av01") || v().startsWith("av1"); }
        boolean aac() { return a().startsWith("mp4a") || a().startsWith("aac"); }
        boolean opus() { return a().startsWith("opus") || a().startsWith("vorbis"); }
    }

    static final class Info {
        String title, page;
        boolean live;
        final List<Format> formats = new ArrayList<>();
    }

    /** One choice for the sheet: what is saved, and how. */
    static final class Choice {
        String label, sub;
        Format video, audio;   // audio null: one file with both (or a sound alone in video)
        boolean hls;
        long size;
        String ext;
        /** "mp3", "opus", "flac": the sound re-encoded by ffmpeg. */
        String conv;
    }

    /** Runs yt-dlp -J on a page, with the browser's cookies for that page. */
    static Info info(Context c, String page, String cookie, String referer) throws Exception {
        init(c);
        File dir = new File(c.getCacheDir(), "ytdl");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        YoutubeDLRequest r = new YoutubeDLRequest(page);
        r.addOption("-J");
        r.addOption("--no-playlist");
        r.addOption("--no-warnings");
        r.addOption("--no-cache-dir");
        File jar = null;
        if (cookie != null && !cookie.isEmpty()) {
            jar = new File(dir, "cookies-" + System.nanoTime() + ".txt");
            writeCookies(jar, page, cookie);
            r.addOption("--cookies", jar.getAbsolutePath());
        }
        if (referer != null && !referer.isEmpty() && !isYoutube(page)) r.addOption("--referer", referer);
        try {
            YoutubeDLResponse res = YoutubeDL.getInstance().execute(r, "info-" + System.nanoTime());
            String out = res.getOut();
            int at = out == null ? -1 : out.indexOf('{');
            if (at < 0) throw new Exception(firstError(res.getErr()));
            return parse(new JSONObject(out.substring(at)));
        } catch (com.yausername.youtubedl_android.YoutubeDLException e) {
            throw new Exception(firstError(e.getMessage()));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            if (jar != null) jar.delete();
        }
    }

    private static boolean isYoutube(String url) {
        String h = Uri.parse(url).getHost();
        return h != null && (h.endsWith("youtube.com") || h.endsWith("youtu.be"));
    }

    /** yt-dlp's own words cut to the first "ERROR:" line. */
    private static String firstError(String err) {
        if (err == null || err.trim().isEmpty()) return "yt-dlp không đọc được trang này";
        for (String l : err.split("\n")) {
            l = l.trim();
            if (l.startsWith("ERROR:")) {
                l = l.substring(6).trim();
                if (l.contains("Unsupported URL")) return "yt-dlp chưa hỗ trợ trang này";
                if (l.contains("Sign in") || l.contains("login")) return "Trang cần đăng nhập: hãy đăng nhập trong trình duyệt rồi thử lại";
                return l.length() > 180 ? l.substring(0, 180) + "…" : l;
            }
        }
        String t = err.trim();
        return t.length() > 180 ? t.substring(0, 180) + "…" : t;
    }

    /** The page's cookie header as a Netscape cookie file (what yt-dlp reads). */
    private static void writeCookies(File f, String page, String cookie) throws Exception {
        String host = Uri.parse(page).getHost();
        if (host == null) return;
        String domain = host.startsWith("www.") ? host.substring(3) : "." + host;
        long until = System.currentTimeMillis() / 1000 + 24 * 3600;
        StringBuilder b = new StringBuilder("# Netscape HTTP Cookie File\n");
        for (String part : cookie.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String name = part.substring(0, eq).trim(), value = part.substring(eq + 1).trim();
            if (name.isEmpty()) continue;
            b.append(domain).append("\tTRUE\t/\t").append(page.startsWith("https") ? "TRUE" : "FALSE").append('\t')
                    .append(until).append('\t').append(name).append('\t').append(value).append('\n');
        }
        try (FileWriter w = new FileWriter(f)) { w.write(b.toString()); }
    }

    private static Info parse(JSONObject o) {
        Info in = new Info();
        // a playlist page that slipped through: take its first entry
        if (o.has("entries") && !o.has("formats")) {
            JSONArray e = o.optJSONArray("entries");
            if (e != null && e.length() > 0 && e.optJSONObject(0) != null) o = e.optJSONObject(0);
        }
        in.title = o.optString("title", "video");
        in.page = o.optString("webpage_url", "");
        in.live = o.optBoolean("is_live", false);
        JSONArray fs = o.optJSONArray("formats");
        if (fs == null) {   // one file only
            fs = new JSONArray();
            fs.put(o);
        }
        for (int i = 0; i < fs.length(); i++) {
            JSONObject f = fs.optJSONObject(i);
            if (f == null || f.optString("url", "").isEmpty()) continue;
            Format x = new Format();
            x.id = f.optString("format_id");
            x.ext = f.optString("ext", "mp4");
            x.vcodec = f.isNull("vcodec") ? null : f.optString("vcodec", null);
            x.acodec = f.isNull("acodec") ? null : f.optString("acodec", null);
            // sites that do not say: a video file is taken to have both
            if (x.vcodec == null && x.acodec == null && !"m4a".equals(x.ext) && !"mp3".equals(x.ext)) {
                x.vcodec = "unknown";
                x.acodec = "unknown";
            }
            x.url = f.optString("url");
            x.protocol = f.optString("protocol", "https");
            x.note = f.optString("format_note", "");
            x.height = f.optInt("height", 0);
            x.size = f.optLong("filesize", 0);
            if (x.size <= 0) x.size = f.optLong("filesize_approx", 0);
            x.tbr = f.optDouble("tbr", 0);
            x.abr = f.optDouble("abr", 0);
            if (Double.isNaN(x.tbr)) x.tbr = 0;
            if (Double.isNaN(x.abr)) x.abr = 0;
            x.headers = f.optJSONObject("http_headers");
            if (x.note.contains("storyboard") || "mhtml".equals(x.ext)) continue;
            in.formats.add(x);
        }
        return in;
    }

    /**
     * What can be saved without ffmpeg (MediaMuxer only), best first: per height an MP4 (H.264 + AAC), or a WebM (VP9 + Opus) when
     * no H.264 is there; files that already have both; HLS; and the sound alone (M4A).
     */
    static List<Choice> choices(Info in) {
        return choices(in, false);
    }

    /**
     * With ffmpeg any picture can be joined with the best sound (into MP4, WebM or MKV, whichever
     * holds both without re-encoding), live streams can be recorded, and the sound can be saved as
     * MP3, Opus or FLAC.
     */
    static List<Choice> choices(Info in, boolean ffmpeg) {
        Format bestAac = null, bestOpus = null;
        for (Format f : in.formats) {
            if (f.hasVideo() || !f.hasAudio() || !f.http()) continue;
            if (f.aac() && (bestAac == null || rate(f) > rate(bestAac))) bestAac = f;
            if (f.opus() && (bestOpus == null || rate(f) > rate(bestOpus))) bestOpus = f;
        }
        Map<String, Choice> byKey = new LinkedHashMap<>();
        List<Format> sorted = new ArrayList<>(in.formats);
        Collections.sort(sorted, (a, b) -> a.height != b.height ? b.height - a.height : Double.compare(b.tbr, a.tbr));
        for (Format f : sorted) {
            if (!f.hasVideo()) continue;
            Choice ch = null;
            if (f.http() && f.hasAudio()) {
                ch = new Choice();
                ch.video = f;
                ch.ext = f.ext;
                ch.sub = "Có sẵn tiếng · " + f.ext.toUpperCase(Locale.ROOT);
            } else if (f.http() && f.avc() && bestAac != null) {
                ch = new Choice();
                ch.video = f;
                ch.audio = bestAac;
                ch.ext = "mp4";
                ch.sub = "MP4 · ghép hình và tiếng";
            } else if (f.http() && f.vp9() && bestOpus != null) {
                ch = new Choice();
                ch.video = f;
                ch.audio = bestOpus;
                ch.ext = "webm";
                ch.sub = "WebM · ghép hình và tiếng";
            } else if (ffmpeg && f.http() && (bestAac != null || bestOpus != null)) {
                ch = new Choice();
                ch.video = f;
                boolean webmish = f.vp9() || f.av1();
                ch.audio = webmish && bestOpus != null ? bestOpus : (bestAac != null ? bestAac : bestOpus);
                if (webmish && ch.audio.opus()) ch.ext = "webm";
                else if ((f.avc() || f.av1() || f.v().startsWith("hev") || f.v().startsWith("hvc")) && ch.audio.aac()) ch.ext = "mp4";
                else ch.ext = "mkv";
                ch.sub = ch.ext.toUpperCase(Locale.ROOT) + " · " + codecName(f) + " · ghép bằng ffmpeg";
            } else if (f.hls()) {
                ch = new Choice();
                ch.video = f;
                ch.hls = true;
                ch.ext = "mp4";
                if (!f.hasAudio() && f.vcodec != null && !"unknown".equals(f.vcodec)) {
                    Format a = null;
                    for (Format g : in.formats) if (g.hls() && !g.hasVideo() && g.hasAudio() && (a == null || rate(g) > rate(a))) a = g;
                    ch.audio = a;
                }
                ch.sub = in.live ? "Ghi trực tiếp · bấm tạm dừng để dừng và lưu" : "HLS · tải từng mảnh rồi gộp";
            }
            if (ch == null) continue;
            if (in.live && !ch.hls) continue;   // a live stream is only recorded through its HLS
            String res = f.height > 0 ? f.height + "p" : (f.note.isEmpty() ? f.id : f.note);
            ch.label = res;
            ch.size = f.size + (ch.audio != null ? ch.audio.size : 0);
            // one per height: an MP4 is liked better than a WebM, a direct file better than HLS
            Choice old = byKey.get(res);
            if (old == null || better(ch, old)) byKey.put(res, ch);
        }
        List<Choice> out = new ArrayList<>(byKey.values());
        Format snd = bestAac != null ? bestAac : bestOpus;
        if (snd != null && !in.live) {
            Choice a = new Choice();
            a.video = snd;
            a.ext = snd.aac() ? "m4a" : "webm";
            a.label = "Chỉ tiếng";
            a.sub = (snd.aac() ? "M4A" : "WebM (Opus)") + (snd.abr > 0 ? " · " + Math.round(snd.abr) + " kbps" : "");
            a.size = snd.size;
            out.add(a);
            if (ffmpeg) {
                // re-encoded from the best sound there is (Opus is usually the better source)
                Format best = bestOpus != null && (bestAac == null || rate(bestOpus) >= rate(bestAac) * 0.8) ? bestOpus : bestAac;
                String[][] kinds = {
                        {"mp3", "MP3", "Nghe được ở mọi máy · khoảng 190 kbps"},
                        {"opus", "Opus", "Nhỏ mà hay · 160 kbps"},
                        {"flac", "FLAC", "Không nén mất thêm · file lớn"}};
                for (String[] k : kinds) {
                    Choice c = new Choice();
                    c.video = best;
                    c.conv = k[0];
                    c.ext = k[0];
                    c.label = "Chỉ tiếng · " + k[1];
                    c.sub = k[2];
                    c.size = "flac".equals(k[0]) ? 0 : best.size;
                    out.add(c);
                }
            }
        }
        return out;
    }

    private static String codecName(Format f) {
        if (f.avc()) return "H.264";
        if (f.vp9()) return f.v().startsWith("vp8") ? "VP8" : "VP9";
        if (f.av1()) return "AV1";
        if (f.v().startsWith("hev") || f.v().startsWith("hvc")) return "H.265";
        return f.vcodec == null ? "?" : f.vcodec;
    }

    private static double rate(Format f) { return f.abr > 0 ? f.abr : f.tbr; }

    private static int score(Choice c) {
        if (c.hls) return 1;
        if ("mp4".equals(c.ext)) return c.video.avc() ? 5 : 4;   // H.264 plays everywhere
        if (c.audio == null) return 3;
        return 2;   // webm
    }

    private static boolean better(Choice a, Choice b) { return score(a) > score(b); }

    // ------------------------------------------------------------------ the sheet in the browser

    /** "Tải bằng yt-dlp": reads the page, then offers the qualities that can be saved. */
    static void offer(Activity a, String page, String cookie, String referer, String ua) {
        Island.show(prepared(a) ? "yt-dlp đang đọc trang…" : "Đang chuẩn bị yt-dlp lần đầu (vài giây)…", true);
        App.bg(() -> info(a, page, cookie, referer), in -> {
            if (a.isFinishing()) return;
            boolean ff = Ffmpeg.available(a);
            if (in.live && !ff) {
                Toasts.show(a, "Đây là phát trực tiếp, bản app này không có ffmpeg để ghi");
                return;
            }
            List<Choice> list = choices(in, ff);
            if (list.isEmpty()) {
                Toasts.show(a, in.live ? "Không tìm thấy luồng HLS để ghi" : "Không có dạng nào tải được");
                return;
            }
            Ui.Sheet s = new Ui.Sheet(a).title(in.title);
            for (Choice ch : list) {
                String trail = ch.size > 0 ? App.humanSize(ch.size) : null;
                s.add(ch.audio == null && !ch.video.hasVideo() ? R.drawable.ic_audio : R.drawable.ic_download,
                        ch.label, ch.sub, trail, false, () -> save(a, in, ch, cookie, referer, ua));
            }
            s.show();
        }, e -> Toasts.show(a, "yt-dlp: " + App.errorText(e)));
    }

    private static String fileName(Info in, Choice ch) {
        String t = in.title == null ? "video" : in.title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        if (t.length() > 120) t = t.substring(0, 120).trim();
        if (t.isEmpty()) t = "video";
        String q = ch.label.endsWith("p") ? " " + ch.label : "";
        if (in.live) q += " " + new java.text.SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(new java.util.Date());
        return t + q + "." + ch.ext;
    }

    private static void save(Activity a, Info in, Choice ch, String cookie, String referer, String ua) {
        String name = fileName(in, ch);
        if (ch.hls) {
            DownloadService.enqueueHls(a, ch.video.url, ch.audio == null ? null : ch.audio.url, name,
                    referer, cookie, ua, ch.video.headers);
        } else if (ch.audio != null || !ch.video.hasVideo()) {
            // picture + sound (or the sound alone): saved, then joined / put into its own box
            DownloadService.enqueueAv(a, ch.video.url, ch.audio == null ? null : ch.audio.url, name,
                    ch.video.headers, referer, cookie, ch.conv);
        } else {
            DownloadService.enqueueWithHeaders(a, ch.video.url, name, ch.video.headers, referer, cookie, ch.size);
        }
        Island.show("Đang tải · " + name, true);
    }

    // ------------------------------------------------------------------ settings

    static String summary(Context c) {
        return (prepared(c) ? "Bản " : "Chưa chuẩn bị · bản ") + version(c);
    }

    /** Version, and "Cập nhật yt-dlp" (YouTube changes often; a new yt-dlp usually fixes it). */
    static void settings(Activity a, Runnable done) {
        new Ui.Sheet(a).title("yt-dlp " + version(a))
                .add(R.drawable.ic_refresh, "Cập nhật yt-dlp", "Lấy bản mới nhất từ GitHub của yt-dlp", null, false,
                        () -> update(a, done))
                .add(R.drawable.ic_info, "Chuẩn bị ngay", prepared(a) ? "Đã chuẩn bị" : "Giải nén Python và yt-dlp (khoảng 40 MB)",
                        null, false, () -> {
                            Island.show("Đang chuẩn bị yt-dlp…", true);
                            App.bg(() -> { init(a); return true; }, ok -> {
                                Island.show("yt-dlp đã sẵn sàng", true);
                                if (done != null) done.run();
                            }, e -> Toasts.show(a, "yt-dlp: " + App.errorText(e)));
                        })
                .show();
    }

    private static void update(Activity a, Runnable done) {
        Island.show("Đang cập nhật yt-dlp…", true);
        App.bg(() -> {
            init(a);
            YoutubeDL.UpdateStatus st = YoutubeDL.getInstance().updateYoutubeDL(a, YoutubeDL.UpdateChannel._STABLE);
            String v = YoutubeDL.getInstance().versionName(a);
            if (v == null || v.isEmpty()) v = YoutubeDL.getInstance().version(a);
            if (st == YoutubeDL.UpdateStatus.DONE && v != null && !v.isEmpty()) {
                a.getSharedPreferences("ytdl", Context.MODE_PRIVATE).edit().putString("updated", v).apply();
            }
            return st == YoutubeDL.UpdateStatus.DONE ? "Đã cập nhật yt-dlp lên " + version(a) : "yt-dlp đã là bản mới nhất";
        }, msg -> {
            Island.show(msg, true);
            if (done != null) done.run();
        }, e -> Toasts.show(a, "Không cập nhật được yt-dlp: " + App.errorText(e)));
    }
}
