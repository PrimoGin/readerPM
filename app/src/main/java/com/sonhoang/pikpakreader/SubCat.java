package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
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
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SubtitleCat (subtitlecat.com): search by movie code, pick a language (Vietnamese first), attach to the movie. */
public final class SubCat {

    private SubCat() { }

    private static final String HOST = "https://www.subtitlecat.com";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36";

    /** {@code translate}: the player is to translate the file as the film plays (only when asked with {@code live}). */
    public interface Done { void attached(PikPakApi.PFile sub, boolean translate); }

    static class Result {
        String title, url, info, from = "";
        /** The languages of its page, once read (null: not read). */
        volatile List<Lang> langs;
    }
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
            if (from.find()) r.from = from.group(1).trim();
            if (!r.from.isEmpty()) info.append("từ ").append(fromLabel(r.from));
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

    /** Reads the pages of the first results side by side, so the list can say which have Vietnamese. A Japanese
     *  film ({@code japanese}): versions written from Japanese first, then Chinese, English last (Sơn 28/12), as the
     *  closest to translate from; other films: those with Vietnamese first.
     */
    static void readLanguages(List<Result> list, boolean japanese) {
        if (japanese) list.sort((x, y) -> Integer.compare(place(x), place(y)));
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            List<java.util.concurrent.Callable<Void>> jobs = new ArrayList<>();
            for (Result r : list.subList(0, Math.min(8, list.size())))
                jobs.add(() -> { r.langs = languages(r.url); return null; });
            ex.invokeAll(jobs, 12, java.util.concurrent.TimeUnit.SECONDS);   // a slow page: its line says nothing
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ex.shutdownNow();
        }
        if (!japanese) list.sort((x, y) -> Boolean.compare(hasVi(y), hasVi(x)));
    }

    private static int place(Result r) {
        String c = codeOf(r.from);
        return c.equals("ja") ? 0 : c.equals("zh") ? 1 : c.equals("en") ? 3 : 2;
    }

    static boolean hasVi(Result r) { return r.langs != null && of(r.langs, "vi") != null; }

    /** The first language whose code is {@code code} or starts with it ("zh" for zh-CN). */
    static Lang of(List<Lang> langs, String code) {
        for (Lang l : langs) if (l.code.equalsIgnoreCase(code)) return l;
        for (Lang l : langs) if (l.code.toLowerCase(Locale.ROOT).startsWith(code + "-")) return l;
        return null;
    }

    private static String codeOf(String from) {
        String f = from.toLowerCase(Locale.ROOT);
        return f.startsWith("japan") ? "ja" : f.startsWith("chin") ? "zh" : f.startsWith("kor") ? "ko" : f.startsWith("eng") ? "en" : "";
    }

    private static String fromLabel(String from) {
        String c = codeOf(from);
        return c.isEmpty() ? from : c.equals("zh") ? "tiếng Trung" : label(c).toLowerCase(Locale.ROOT);
    }

    /** What to translate into Vietnamese from: the language it was written in, else Japanese, Chinese, English, else what there is. */
    static Lang source(List<Lang> langs, String from) {
        String c = codeOf(from);
        Lang l = c.isEmpty() ? null : of(langs, c);
        for (String k : new String[]{"ja", "zh", "en"}) if (l == null) l = of(langs, k);
        if (l == null) for (Lang x : langs) if (!x.code.equalsIgnoreCase("vi")) return x;
        return l;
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

    /** The lines of an .srt; {@code times} takes the time line of each. */
    static String[] cues(byte[] srt, List<String> times) {
        String text = new String(srt, StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\uFEFF", "");
        List<String> cues = new ArrayList<>();
        for (String b : text.split("\n\\s*\n")) {
            String[] lines = b.trim().split("\n");
            int t = -1;
            for (int i = 0; i < lines.length && i < 3; i++) if (lines[i].contains("-->")) { t = i; break; }
            if (t < 0) continue;
            StringBuilder sb = new StringBuilder();
            for (int i = t + 1; i < lines.length; i++) {
                String l = lines[i].replaceAll("<[^>]+>", "").trim();
                if (!l.isEmpty()) sb.append(sb.length() > 0 ? " " : "").append(l);
            }
            times.add(lines[t].trim());
            cues.add(sb.toString());
        }
        return cues.toArray(new String[0]);
    }

    static byte[] srt(List<String> times, String[] lines) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < lines.length; k++)
            sb.append(k + 1).append('\n').append(times.get(k)).append('\n').append(lines[k]).append("\n\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Google's translation of {@code out}, in place; lines are sent in batches. */
    static void google(String[] out, BooleanSupplier stop, Progress progress) throws Exception {
        int i = 0;
        while (i < out.length) {
            if (stop.getAsBoolean()) throw new Exception("Đã huỷ");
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
    }

    /** One call of the online translator: null for a line it left out. */
    interface Online { String[] ask(List<Gemini.Item> context, List<String> lines) throws java.io.IOException; }

    private static final int BATCH = 40;

    /**
     * Translates {@code out} in place with Gemini or Groq, 40 lines at a time with the lines before them. What they
     * will not or cannot translate (held back, no calls left today) goes to Google, so the file is always whole.
     * Returns how many lines Google took.
     */
    static int online(Online by, String[] out, BooleanSupplier stop, Progress progress) throws Exception {
        String[] src = out.clone();
        List<Integer> todo = new ArrayList<>(), left = new ArrayList<>();
        for (int i = 0; i < src.length; i++) if (!src[i].isEmpty()) todo.add(i);
        boolean over = false;
        for (int at = 0; at < todo.size() && !over; at += BATCH) {
            List<Integer> want = new ArrayList<>(todo.subList(at, Math.min(todo.size(), at + BATCH)));
            List<Gemini.Item> context = new ArrayList<>();
            for (int k = Math.max(0, at - 6); k < at; k++) {
                int n = todo.get(k);
                if (!left.contains(n)) context.add(new Gemini.Item(src[n], out[n]));
            }
            for (int tries = 0; tries < 4 && !want.isEmpty(); tries++) {
                if (stop.getAsBoolean()) throw new Exception("Đã huỷ");
                List<String> texts = new ArrayList<>();
                for (int n : want) texts.add(src[n]);
                long rest = 0;
                try {
                    String[] tr = by.ask(context, texts);
                    List<Integer> miss = new ArrayList<>();
                    for (int k = 0; k < want.size(); k++) {
                        String t = k < tr.length ? tr[k] : null;
                        if (t == null || t.trim().isEmpty()) miss.add(want.get(k));
                        else out[want.get(k)] = t.trim().replace('\n', ' ');
                    }
                    if (miss.size() == want.size()) tries++;
                    want = miss;
                } catch (Gemini.NoAnswer e) {
                    break;
                } catch (Gemini.Refused e) {
                    if (e.daily || e.badKey) {
                        over = true;
                        want = new ArrayList<>(want);
                        want.addAll(todo.subList(Math.min(todo.size(), at + BATCH), todo.size()));
                        break;
                    }
                    rest = Math.min(60_000, Math.max(5_000, e.retryMs));
                } catch (java.io.IOException e) {
                    rest = 3_000;
                }
                for (long until = System.currentTimeMillis() + rest; System.currentTimeMillis() < until; Thread.sleep(200))
                    if (stop.getAsBoolean()) throw new Exception("Đã huỷ");
            }
            left.addAll(want);
            if (progress != null) progress.at(Math.min(todo.size(), at + BATCH), todo.size());
        }
        if (!left.isEmpty()) {
            String[] g = new String[left.size()];
            for (int k = 0; k < g.length; k++) g[k] = src[left.get(k)];
            google(g, stop, null);
            for (int k = 0; k < g.length; k++) out[left.get(k)] = g[k];
        }
        return left.size();
    }

    /** The translator Sơn chose for subtitles, or the other one when it has no calls left. */
    private static String[] cloud(Context c, String nameKey, String src, List<Gemini.Item> context, List<String> lines)
            throws java.io.IOException {
        return cloud(c, LocalMt.groqChosen(c), nameKey, src, context, lines);
    }

    /** As above, asking Groq ({@code wantGroq}) or Gemini first whatever Sơn chose for films. */
    static String[] cloud(Context c, boolean wantGroq, String nameKey, String src, List<Gemini.Item> context, List<String> lines)
            throws java.io.IOException {
        Gemini.NAMES.set(NameList.needed(NameList.load(c, nameKey), lines));
        try {
            boolean groq = Groq.ready(c), gem = Gemini.hasKey(c) && !Gemini.outToday(c);
            boolean first = groq && (wantGroq || !gem);
            try {
                return first ? Groq.translate(c, context, lines, "vi", src) : Gemini.translate(c, context, lines, "vi", src);
            } catch (Gemini.Refused e) {
                if (!(e.daily || e.badKey) || !(first ? gem : groq)) throw e;
                return first ? Gemini.translate(c, context, lines, "vi", src) : Groq.translate(c, context, lines, "vi", src);
            }
        } finally {
            Gemini.NAMES.remove();
        }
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

    /** What is being looked for, and where it goes. */
    private static final class Ask {
        String code, movieKey, nameKey, film;
        /** Asked from a player: Gemini / Groq translate while the film plays, not the whole file first. */
        boolean live;
        Done done;
    }

    /**
     * From a player: the code found in the film's name can be corrected first, also for films with no code.
     *
     * @param nameKey the list of names this film's translations use ({@link NameList#key})
     */
    static void ask(Activity a, String film, String movieKey, String nameKey, Done done) {
        String code = JavCode.find(film);
        android.widget.EditText ed = new android.widget.EditText(a);
        ed.setSingleLine(true);
        ed.setHint("Mã phim hoặc tên phim");
        ed.setText(code != null ? code : film == null ? "" : film);
        ed.setSelectAllOnFocus(true);
        int dp = Math.round(a.getResources().getDisplayMetrics().density);
        android.widget.FrameLayout box = new android.widget.FrameLayout(a);
        box.setPadding(dp * 20, dp * 8, dp * 20, 0);
        box.addView(ed);
        new AlertDialog.Builder(a).setTitle("Tìm trên SubtitleCat").setView(box)
                .setPositiveButton("Tìm", (d, w) -> {
                    String s = ed.getText().toString().trim();
                    if (s.isEmpty()) return;
                    Ask q = new Ask();
                    q.code = s;
                    q.movieKey = movieKey;
                    q.film = film;
                    q.nameKey = nameKey;
                    q.live = true;
                    q.done = done;
                    pick(a, q);
                })
                .setNegativeButton("Thôi", null)
                .show();
    }

    public static void pick(Activity a, String code, String movieKey, Done done) {
        Ask q = new Ask();
        q.code = code;
        q.movieKey = movieKey;
        q.nameKey = NameList.key(movieKey, null);
        q.done = done;
        pick(a, q);
    }

    /** The screen is gone, or the user closed the waiting box: nothing more is shown. */
    private static boolean left(Activity a, AlertDialog wait) {
        if (a.isFinishing() || a.isDestroyed()) return true;
        boolean closed = !wait.isShowing();
        wait.dismiss();
        return closed;
    }

    private static void pick(Activity a, Ask q) {
        AlertDialog wait = new AlertDialog.Builder(a).setTitle("SubtitleCat")
                .setMessage("Đang tìm phụ đề cho " + q.code + "…").setCancelable(true).show();
        App.bg(() -> {
            List<Result> list = search(q.code);
            if (!list.isEmpty()) {
                App.MAIN.post(() -> wait.setMessage("Có " + list.size() + " bản, đang xem bản nào có tiếng Việt…"));
                readLanguages(list, JavCode.find(q.code) != null);
            }
            return list;
        }, list -> {
            if (left(a, wait)) return;
            if (list.isEmpty()) {
                Toast.makeText(a, "SubtitleCat chưa có phụ đề cho " + q.code, Toast.LENGTH_LONG).show();
                return;
            }
            Ui.Sheet sh = new Ui.Sheet(a).header("SubtitleCat · " + q.code, list.size() + " bản phụ đề", null, 0);
            boolean ja = JavCode.find(q.code) != null;
            for (Result r : list) sh.add(R.drawable.ic_subtitles, r.title,
                    (ja && r == list.get(0) && place(r) == 0 ? "Nên chọn để dịch · " : "") + (r.langs == null ? "" : hasVi(r) ? "Có tiếng Việt · " : "Chưa có tiếng Việt · ") + r.info,
                    hasVi(r) ? "VI" : null, false, () -> chooseLanguage(a, r, q));
            sh.show();
        }, e -> {
            if (left(a, wait)) return;
            Toast.makeText(a, "Không tìm được trên SubtitleCat: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    private static void chooseLanguage(Activity a, Result r, Ask q) {
        if (r.langs != null) { showLanguages(a, r, q); return; }
        AlertDialog wait = new AlertDialog.Builder(a).setTitle(r.title).setMessage("Đang đọc các ngôn ngữ…").show();
        App.bg(() -> languages(r.url), langs -> {
            if (left(a, wait)) return;
            r.langs = langs;
            showLanguages(a, r, q);
        }, e -> {
            if (left(a, wait)) return;
            Toast.makeText(a, "Không đọc được trang phụ đề: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    private static void showLanguages(Activity a, Result r, Ask q) {
        List<Lang> langs = r.langs;
        if (langs.isEmpty()) {
            Toast.makeText(a, "Bản này chưa có file tải sẵn, chọn bản khác", Toast.LENGTH_LONG).show();
            return;
        }
        Lang vi = of(langs, "vi"), src = source(langs, r.from);
        Ui.Sheet sh = new Ui.Sheet(a).header(r.title, vi != null ? "Có sẵn tiếng Việt" : "Chưa có bản tiếng Việt", null, 0);
        if (vi != null) sh.add(R.drawable.ic_subtitles, vi.label, "Có sẵn, tải về dùng ngay", null, false, () -> fetch(a, vi, false, q));
        if (src != null) {
            sh.group();
            String from = "Từ bản " + src.label.toLowerCase(Locale.ROOT);
            if (q.live) {
                String eng = LocalMt.chosen(a) ? "Hy-MT3" : LocalMt.cloudName(a);
                sh.add(R.drawable.ic_translate, "Dịch bằng " + eng + " khi xem", from + ", hiện cả tiếng gốc · thường hay hơn bản dịch sẵn",
                        null, false, () -> fetch(a, src, true, q));
            } else if (Gemini.hasKey(a) || Groq.hasKey(a)) {
                sh.add(R.drawable.ic_translate, "Dịch bằng " + cloudName(a), from + ", dùng bảng tên riêng · mất vài phút, tốn lượt dịch trong ngày",
                        null, false, () -> translate(a, src, true, q));
            }
            if (vi == null) sh.add(R.drawable.ic_translate, "Dịch bằng Google", from + ", mất khoảng 10–30 giây", null, false,
                    () -> translate(a, src, false, q));
        }
        sh.group();
        for (Lang l : langs) if (l != vi) sh.add(R.drawable.ic_subtitles, l.label, null, null, false, () -> fetch(a, l, false, q));
        sh.show();
    }

    private static String cloudName(Context c) {
        return Gemini.hasKey(c) && Groq.hasKey(c) ? LocalMt.cloudName(c) : Groq.hasKey(c) ? "Groq" : "Gemini";
    }

    /** The site's number is in the name: two versions of one film never take each other's place (or saved translation). */
    private static PikPakApi.PFile keep(Activity a, Ask q, Lang l, String what, byte[] data) throws Exception {
        Matcher m = Pattern.compile("/subs/(\\d+)/").matcher(l.url);
        return LocalSubs.save(a, q.movieKey, q.film, q.code + " · SubtitleCat" + (m.find() ? " " + m.group(1) : "") + " · " + what + ".srt", data);
    }

    private static void fetch(Activity a, Lang l, boolean translate, Ask q) {
        AlertDialog wait = new AlertDialog.Builder(a).setTitle("Đang tải phụ đề").setMessage(l.label + "…").setCancelable(false).show();
        App.bg(() -> keep(a, q, l, l.label, download(l.url)), p -> {
            if (left(a, wait)) return;
            if (!translate) Toast.makeText(a, "Đã gắn phụ đề: " + p.name, Toast.LENGTH_LONG).show();
            q.done.attached(p, translate);
        }, e -> {
            if (left(a, wait)) return;
            Toast.makeText(a, "Chưa lấy được phụ đề: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    private static void translate(Activity a, Lang l, boolean online, Ask q) {
        String by = online ? cloudName(a) : "Google";
        boolean[] stop = {false};
        AlertDialog wait = new AlertDialog.Builder(a).setTitle("Đang dịch bằng " + by).setMessage("Đang tải bản " + l.label.toLowerCase(Locale.ROOT) + "…")
                .setCancelable(false).setNegativeButton("Huỷ", (d, w) -> stop[0] = true).show();
        int[] google = {0};
        Context app = a.getApplicationContext();
        App.bg(() -> {
            List<String> times = new ArrayList<>();
            String[] lines = cues(download(l.url), times);
            if (lines.length == 0) throw new Exception("file này không có câu nào");
            BooleanSupplier ended = () -> stop[0] || a.isDestroyed();
            Progress p = (x, total) -> App.MAIN.post(() -> wait.setMessage("Đã dịch " + x + "/" + total + " câu…"));
            String src = l.code.toLowerCase(Locale.ROOT).replaceAll("-.*", "");
            if (online) google[0] = online((context, texts) -> cloud(app, q.nameKey, src, context, texts), lines, ended, p);
            else google(lines, ended, p);
            return keep(a, q, l, "Tiếng Việt (" + by + ")", srt(times, lines));
        }, p -> {
            if (left(a, wait)) return;
            Toast.makeText(a, "Đã gắn phụ đề: " + p.name + (google[0] > 0 ? "\n" + google[0] + " câu " + by + " không dịch được, đã dùng Google" : ""),
                    Toast.LENGTH_LONG).show();
            q.done.attached(p, false);
        }, e -> {
            if (left(a, wait)) return;
            Toast.makeText(a, "Chưa dịch được phụ đề: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }
}
