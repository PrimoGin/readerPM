package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SubtitleCat (subtitlecat.com): search by movie code, pick a language (Vietnamese first), attach to the movie. */
public final class SubCat {

    private SubCat() { }

    private static final String HOST = "https://www.subtitlecat.com";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36";

    public interface Done { void attached(String subId); }

    static class Result { String title, url, info; }
    static class Lang { String code, label, url; }

    // ------------------------------------------------------------------ site

    private static Document page(String url) throws Exception {
        return Jsoup.connect(url).userAgent(UA).timeout(20000).followRedirects(true).get();
    }

    static List<Result> search(String code) throws Exception {
        return results(page(HOST + "/index.php?search=" + URLEncoder.encode(code, "UTF-8")));
    }

    /** A subtitle's own page, however the site writes the link ("subs/889/…", "/subs/889/…" or in full). */
    private static final Pattern SUB_PAGE = Pattern.compile("/subs/\\d+/[^?#]+\\.html?(?:[?#].*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FOUND = Pattern.compile("(\\d[\\d,.]*)\\s+subtitles?\\s+found", Pattern.CASE_INSENSITIVE);

    static List<Result> results(Document d) throws Exception {
        List<Result> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Element a : d.select("a[href]")) {
            String href = a.absUrl("href");
            if (!SUB_PAGE.matcher(href).find() || !seen.add(href)) continue;
            Result r = new Result();
            r.title = a.text().trim();
            r.url = ascii(href);
            Element row = a.closest("tr");
            String text = row != null ? row.text() : a.parent() != null ? a.parent().text() : "";
            StringBuilder info = new StringBuilder();
            Matcher from = Pattern.compile("translated from ([A-Za-z ()]+?)\\)").matcher(text);
            if (from.find()) info.append("dịch từ ").append(from.group(1).trim());
            Matcher dl = Pattern.compile("(\\d+) downloads").matcher(text);
            if (dl.find()) info.append(info.length() > 0 ? " · " : "").append(dl.group(1)).append(" lượt tải");
            Matcher ln = Pattern.compile("(\\d+) languages").matcher(text);
            if (ln.find()) info.append(info.length() > 0 ? " · " : "").append(ln.group(1)).append(" ngôn ngữ");
            r.info = info.toString();
            if (!r.title.isEmpty()) out.add(r);
        }
        // the site says it has some and none was read here: its page changed, which is not "no subtitles"
        Matcher f = FOUND.matcher(d.text());
        if (out.isEmpty() && f.find() && !f.group(1).replaceAll("[,.]", "").matches("0+"))
            throw new Exception("trang có " + f.group(1) + " bản nhưng app không đọc được danh sách");
        return out;
    }

    /** An address with spaces or letters like 繁中 in it, written the way servers take it. */
    private static String ascii(String u) {
        try { return new java.net.URI(u.replace(" ", "%20")).toASCIIString(); }
        catch (Exception e) { return u.replace(" ", "%20"); }
    }

    private static String label(String code) {
        switch (code.toLowerCase(Locale.ROOT)) {
            case "vi": return "Tiếng Việt";
            case "en": return "Tiếng Anh";
            case "zh-cn": case "zh": return "Tiếng Trung (giản thể)";
            case "zh-tw": return "Tiếng Trung (phồn thể)";
            case "ja": return "Tiếng Nhật";
            case "ko": return "Tiếng Hàn";
            case "th": return "Tiếng Thái";
            case "id": return "Tiếng Indonesia";
            case "ms": return "Tiếng Mã Lai";
            case "fr": return "Tiếng Pháp";
            case "es": case "es-419": return "Tiếng Tây Ban Nha";
            case "de": return "Tiếng Đức";
            case "ru": return "Tiếng Nga";
            case "pt": case "pt-br": return "Tiếng Bồ Đào Nha";
            default: return code;
        }
    }

    /** Languages offered as ready .srt files on a subtitle page; Vietnamese, English, Chinese, Japanese first. */
    static List<Lang> languages(String pageUrl) throws Exception {
        return languages(page(pageUrl));
    }

    static List<Lang> languages(Document d) {
        List<Lang> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Pattern p = Pattern.compile("-([A-Za-z]{2,3}(?:-[A-Za-z0-9]{2,4})?)\\.srt$", Pattern.CASE_INSENSITIVE);
        for (Element a : d.select("a[href]")) {
            String raw = a.attr("href");
            if (!raw.toLowerCase(Locale.ROOT).endsWith(".srt")) continue;
            String abs = a.absUrl("href");
            if (abs.isEmpty()) abs = HOST + (raw.startsWith("/") ? raw : "/" + raw);
            Matcher m = p.matcher(raw);
            String code = m.find() ? m.group(1) : "?";
            if (!seen.add(code.toLowerCase(Locale.ROOT))) continue;
            Lang l = new Lang();
            l.code = code;
            l.label = label(code);
            l.url = ascii(abs);
            out.add(l);
        }
        String[] order = {"vi", "en", "zh-cn", "zh", "zh-tw", "ja", "ko", "th"};
        out.sort((x, y) -> Integer.compare(rank(order, x.code), rank(order, y.code)));
        return out;
    }

    private static int rank(String[] order, String code) {
        for (int i = 0; i < order.length; i++) if (order[i].equalsIgnoreCase(code)) return i;
        return order.length;
    }

    static byte[] download(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Referer", HOST + "/");
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 10 * 1024 * 1024) throw new Exception("File quá lớn, không phải phụ đề");
            }
            byte[] data = bo.toByteArray();
            String head = new String(data, 0, Math.min(400, data.length), StandardCharsets.UTF_8).trim();
            if (head.startsWith("<")) throw new Exception("SubtitleCat không trả file phụ đề, thử ngôn ngữ khác");
            return data;
        } finally {
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ machine translation to Vietnamese

    interface Progress { void at(int done, int total); }

    /** Translates the text of an .srt into Vietnamese, keeping numbers and times; lines are sent in batches. */
    static byte[] translateSrt(byte[] srt, Progress progress) throws Exception {
        String text = new String(srt, StandardCharsets.UTF_8).replace("\r\n", "\n").replace("﻿", "");
        String[] blocks = text.split("\n\\s*\n");
        List<String> cues = new ArrayList<>();
        List<String[]> heads = new ArrayList<>();
        for (String b : blocks) {
            String[] lines = b.trim().split("\n");
            int t = -1;
            for (int i = 0; i < lines.length && i < 3; i++) if (lines[i].contains("-->")) { t = i; break; }
            if (t < 0) continue;
            StringBuilder sb = new StringBuilder();
            for (int i = t + 1; i < lines.length; i++) {
                String l = lines[i].replaceAll("<[^>]+>", "").trim();
                if (!l.isEmpty()) sb.append(sb.length() > 0 ? " " : "").append(l);
            }
            heads.add(new String[]{t > 0 ? lines[0].trim() : String.valueOf(heads.size() + 1), lines[t].trim()});
            cues.add(sb.toString());
        }
        String[] out = cues.toArray(new String[0]);
        int i = 0;
        while (i < out.length) {
            int start = i, len = 0;
            StringBuilder chunk = new StringBuilder();
            while (i < out.length && len + out[i].length() < 3500) {
                chunk.append(out[i].replace('\n', ' ')).append('\n');
                len += out[i].length() + 1;
                i++;
            }
            if (i == start) { chunk.append(out[i]).append('\n'); i++; }
            String[] tr = gtx(chunk.toString()).split("\n", -1);
            int count = i - start;
            if (tr.length >= count) {
                for (int k = 0; k < count; k++) if (!tr[k].trim().isEmpty()) out[start + k] = tr[k].trim();
            } else {
                for (int k = start; k < i; k++) {           // lines merged: one by one for this batch
                    if (out[k].isEmpty()) continue;
                    String one = gtx(out[k]).trim();
                    if (!one.isEmpty()) out[k] = one;
                }
            }
            if (progress != null) progress.at(i, out.length);
        }
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < out.length; k++) {
            sb.append(k + 1).append('\n').append(heads.get(k)[1]).append('\n').append(out[k]).append("\n\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String gtx(String q) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=vi&dt=t").openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
        try (OutputStream o = c.getOutputStream()) {
            o.write(("q=" + URLEncoder.encode(q, "UTF-8")).getBytes(StandardCharsets.UTF_8));
        }
        String body;
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            body = bo.toString("UTF-8");
        } finally {
            c.disconnect();
        }
        JSONArray parts = new JSONArray(body).optJSONArray(0);
        if (parts == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONArray seg = parts.optJSONArray(i);
            if (seg != null) sb.append(seg.optString(0, ""));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ flow

    public static void pick(Activity a, String code, String movieKey, Done done) {
        AlertDialog wait = new AlertDialog.Builder(a).setTitle("SubtitleCat")
                .setMessage("Đang tìm phụ đề cho " + code + "…").setCancelable(true).show();
        App.bg(() -> search(code), list -> {
            wait.dismiss();
            if (list.isEmpty()) {
                Toast.makeText(a, "SubtitleCat chưa có phụ đề cho " + code, Toast.LENGTH_LONG).show();
                return;
            }
            Ui.Sheet sh = new Ui.Sheet(a).header("SubtitleCat · " + code, list.size() + " bản phụ đề", null, 0);
            for (Result r : list) sh.add(R.drawable.ic_subtitles, r.title, r.info, null, false,
                    () -> chooseLanguage(a, r, code, movieKey, done));
            sh.show();
        }, e -> {
            wait.dismiss();
            Toast.makeText(a, "Không vào được SubtitleCat: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    private static void chooseLanguage(Activity a, Result r, String code, String movieKey, Done done) {
        AlertDialog wait = new AlertDialog.Builder(a).setTitle(r.title).setMessage("Đang đọc các ngôn ngữ…").show();
        App.bg(() -> languages(r.url), langs -> {
            wait.dismiss();
            if (langs.isEmpty()) {
                Toast.makeText(a, "Bản này chưa có file tải sẵn, chọn bản khác", Toast.LENGTH_LONG).show();
                return;
            }
            Lang vi = null, en = null;
            for (Lang l : langs) {
                if ("vi".equalsIgnoreCase(l.code)) vi = l;
                if ("en".equalsIgnoreCase(l.code)) en = l;
            }
            Ui.Sheet sh = new Ui.Sheet(a).header(r.title, vi != null ? "Có sẵn tiếng Việt" : "Chưa có bản tiếng Việt", null, 0);
            for (Lang l : langs) {
                sh.add(R.drawable.ic_subtitles, l.label, "vi".equalsIgnoreCase(l.code) ? "Có sẵn" : null, null, false,
                        () -> fetch(a, l, null, code, movieKey, done));
            }
            Lang src = en != null ? en : langs.get(0);
            if (vi == null) {
                sh.group().add(R.drawable.ic_translate, "Dịch máy sang tiếng Việt", "Từ bản " + src.label.toLowerCase()
                        + " (Google dịch, mất khoảng 10–30 giây)", null, false, () -> fetch(a, src, "vi", code, movieKey, done));
            }
            sh.show();
        }, e -> {
            wait.dismiss();
            Toast.makeText(a, "Không đọc được trang phụ đề: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    private static void fetch(Activity a, Lang l, String translateTo, String code, String movieKey, Done done) {
        AlertDialog wait = new AlertDialog.Builder(a).setTitle(translateTo == null ? "Đang tải phụ đề" : "Đang dịch sang tiếng Việt")
                .setMessage(l.label + "…").setCancelable(false).show();
        App.bg(() -> {
            byte[] data = download(l.url);
            if (translateTo != null) {
                data = translateSrt(data, (x, total) -> App.MAIN.post(() ->
                        wait.setMessage("Đã dịch " + x + "/" + total + " câu…")));
            }
            String name = code + " · SubtitleCat · " + (translateTo != null ? "Tiếng Việt (dịch máy)" : l.label) + ".srt";
            return LocalSubs.save(a, movieKey, name, data);
        }, p -> {
            wait.dismiss();
            Toast.makeText(a, "Đã gắn phụ đề: " + p.name, Toast.LENGTH_LONG).show();
            done.attached(p.id);
        }, e -> {
            wait.dismiss();
            Toast.makeText(a, "Chưa lấy được phụ đề: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }
}
