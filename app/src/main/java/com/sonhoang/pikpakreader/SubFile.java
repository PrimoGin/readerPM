package com.sonhoang.pikpakreader;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * The film's own subtitles, for translating them ({@link AutoSub#SUB_VI}): which ones there are (subtitle files
 * opened with the film, the ones saved for it, files beside a video on the phone, and text subtitles inside a
 * video file on the phone), and their lines. SRT, WebVTT and ASS/SSA are read here; a subtitle inside the video
 * is taken out with the app's ffmpeg first (only for files on the phone: a film on the internet would have to be
 * read whole, which costs its whole size in data).
 */
final class SubFile {

    private SubFile() { }

    /** One subtitle line: when it shows, and its text on one line. */
    static final class Cue {
        final long start, end;
        final String text;
        Cue(long start, long end, String text) { this.start = start; this.end = end; this.text = text; }
    }

    /** A subtitle that can be translated. */
    static final class Source {
        /** Stays the same for the same subtitle of the same film (to remember the choice and the translations). */
        final String id;
        final String name, detail;
        /** A subtitle file (file:, http…), or null for one inside the video. */
        final String url;
        /** For one inside the video: its number among the video's subtitles (ffmpeg's 0:s:N). */
        final int stream;
        Source(String id, String name, String detail, String url, int stream) {
            this.id = id; this.name = name; this.detail = detail; this.url = url; this.stream = stream;
        }
    }

    private static final String[] EXT = {".srt", ".vtt", ".ass", ".ssa"};
    private static final long MAX_BYTES = 8L * 1024 * 1024;

    // ------------------------------------------------------------------ what there is

    /**
     * The subtitles this film has. Blocks (reads folders, asks ffmpeg about a video file on the phone).
     *
     * @param subUrls  the subtitle files the player opened with the film (may be null)
     * @param movieKey the library movie, for the subtitles saved with it (may be null)
     */
    static List<Source> sources(Context c, String videoUrl, List<String> subUrls, List<String> subNames, String movieKey) {
        List<Source> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (subUrls != null) {
            for (int i = 0; i < subUrls.size(); i++) {
                String u = subUrls.get(i);
                if (u == null || u.isEmpty()) continue;
                String n = subNames != null && i < subNames.size() && subNames.get(i) != null ? subNames.get(i) : "Phụ đề " + (i + 1);
                if (seen.add(key(u, n))) out.add(new Source("f:" + n, n, "Phụ đề mở cùng phim", u, -1));
            }
        }
        if (movieKey != null && !movieKey.isEmpty()) {
            for (PikPakApi.PFile f : LocalSubs.list(c, movieKey)) {
                if (!isSub(f.name) || !seen.add(key(f.webContentLink, f.name))) continue;
                out.add(new Source("f:" + f.name, f.name, "Đã lưu cho phim này", f.webContentLink, -1));
            }
        }
        File video = videoFile(videoUrl);
        if (video != null) {
            // subtitle files beside the video, named after it ("Phim.srt", "Phim.en.srt")
            File dir = video.getParentFile();
            File[] fs = dir == null ? null : dir.listFiles();
            if (fs != null) {
                List<String> films = new ArrayList<>();
                for (File f : fs) if (DownloadMeta.isVideoName(f.getName())) films.add(f.getName());
                java.util.Arrays.sort(fs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File f : fs) {
                    String n = f.getName();
                    if (!f.isFile() || !isSub(n) || !beside(n, video.getName(), films)) continue;
                    String u = Uri.fromFile(f).toString();
                    if (!seen.add(key(u, n))) continue;
                    out.add(new Source("f:" + n, n, "Cạnh file phim", u, -1));
                }
            }
            if (Ffmpeg.available(c)) out.addAll(inside(c, video));
        }
        return out;
    }

    /** True when the film is a file on the phone, so subtitles inside it can be taken out. */
    static boolean canLookInside(String videoUrl) { return videoFile(videoUrl) != null; }

    private static String key(String url, String name) {
        String u = url == null ? "" : url;
        int q = u.indexOf('?');
        return (q < 0 ? u : u.substring(0, q)) + "|" + (name == null ? "" : name);
    }

    private static boolean isSub(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        for (String e : EXT) if (n.endsWith(e)) return true;
        return false;
    }

    /** Whether subtitle {@code sub} is named after {@code video}: "Phim 1.vi.srt" is for "Phim 1.mkv", "Phim 10.srt" is not. */
    static boolean beside(String sub, String video, List<String> films) {
        if (!named(sub, video)) return false;
        // "Phim" and "Phim 2" in one folder: "Phim 2.srt" is for the longer name
        for (String o : films) if (stripExt(o).length() > stripExt(video).length() && named(sub, o)) return false;
        return true;
    }

    private static boolean named(String sub, String video) {
        String s = stripExt(sub).toLowerCase(Locale.ROOT), v = stripExt(video).toLowerCase(Locale.ROOT);
        return s.startsWith(v) && (s.length() == v.length() || !Character.isLetterOrDigit(s.codePointAt(v.length())));
    }

    private static String stripExt(String n) {
        int d = n.lastIndexOf('.');
        return d > 0 ? n.substring(0, d) : n;
    }

    static File videoFile(String url) {
        if (url == null) return null;
        File f = null;
        if (url.startsWith("file:")) {
            String p = Uri.parse(url).getPath();
            if (p != null) f = new File(p);
        } else if (url.startsWith("/")) f = new File(url);
        return f != null && f.isFile() && f.canRead() ? f : null;
    }

    /** Text subtitles inside the video, as ffmpeg lists them. Picture subtitles (PGS, DVD) can't be read: left out. */
    private static List<Source> inside(Context c, File video) {
        List<Source> out = new ArrayList<>();
        String info;
        try {
            info = Ffmpeg.probe(c, video.getAbsolutePath(), 20_000);
        } catch (Exception e) {
            return out;
        }
        Pattern st = Pattern.compile("^\\s*Stream #\\d+:\\d+(?:\\[[^]]*])?(?:\\(([^)]*)\\))?: (\\w+): (\\w+)(.*)$");
        Pattern title = Pattern.compile("^\\s+title\\s*:\\s*(.+)$");
        int subIndex = -1;
        String[] cur = null;   // lang, codec, title, default
        int curIndex = -1;
        List<String[]> found = new ArrayList<>();
        List<Integer> idx = new ArrayList<>();
        for (String line : info.split("\n")) {
            Matcher m = st.matcher(line);
            if (m.find()) {
                if (cur != null) { found.add(cur); idx.add(curIndex); }
                cur = null;
                if (!"Subtitle".equals(m.group(2))) continue;
                subIndex++;
                String codec = m.group(3).toLowerCase(Locale.ROOT);
                if (!(codec.equals("subrip") || codec.equals("srt") || codec.equals("ass") || codec.equals("ssa")
                        || codec.equals("webvtt") || codec.equals("mov_text") || codec.equals("text"))) continue;
                cur = new String[]{m.group(1) == null ? "" : m.group(1), codec, "", m.group(4).contains("(default)") ? "1" : ""};
                curIndex = subIndex;
                continue;
            }
            if (cur != null) {
                Matcher t = title.matcher(line);
                if (t.find() && cur[2].isEmpty()) cur[2] = t.group(1).trim();
            }
        }
        if (cur != null) { found.add(cur); idx.add(curIndex); }
        for (int i = 0; i < found.size(); i++) {
            String[] f = found.get(i);
            int n = idx.get(i);
            String lang = langName(f[0]);
            String name = !f[2].isEmpty() ? f[2] : !lang.isEmpty() ? lang : "Phụ đề " + (n + 1);
            StringBuilder d = new StringBuilder("Trong file phim");
            if (!lang.isEmpty() && !name.equals(lang)) d.append(" · ").append(lang);
            d.append(" · ").append(f[1].toUpperCase(Locale.ROOT));
            if (!f[3].isEmpty()) d.append(" · mặc định");
            out.add(new Source("s:" + n + ":" + f[0] + ":" + f[2], name, d.toString(), null, n));
        }
        return out;
    }

    private static String langName(String code) {
        if (code == null || code.isEmpty() || code.equals("und")) return "";
        try {
            String n = new Locale(code).getDisplayLanguage(new Locale("vi"));
            return n == null || n.isEmpty() || n.equalsIgnoreCase(code) ? code : n;
        } catch (Exception e) {
            return code;
        }
    }

    // ------------------------------------------------------------------ the lines

    /** Reads a subtitle's lines. Blocks: downloads a web file, or has ffmpeg take one out of the video. */
    static List<Cue> load(Context c, Source s, String videoUrl) throws Exception {
        byte[] data;
        if (s.url == null) {
            File video = videoFile(videoUrl);
            if (video == null) throw new IOException("không đọc được file phim");
            data = extract(c, video, s.stream);
        } else {
            data = read(s.url);
        }
        return parse(decode(data));
    }

    /** ffmpeg writes the subtitle as SRT; kept in the cache while the video stays the same. */
    private static byte[] extract(Context c, File video, int stream) throws Exception {
        String tag = Integer.toHexString((video.getAbsolutePath() + "|" + video.length() + "|" + video.lastModified()).hashCode());
        File dir = new File(c.getCacheDir(), "subx");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("không tạo được thư mục tạm");
        File out = new File(dir, tag + "-" + stream + ".srt");
        if (!out.isFile() || out.length() == 0) {
            File tmp = new File(dir, tag + "-" + stream + ".part.srt");
            List<String> args = new ArrayList<>();
            args.add("-i"); args.add(video.getAbsolutePath());
            args.add("-map"); args.add("0:s:" + stream);
            args.add("-c:s"); args.add("srt");
            args.add("-f"); args.add("srt");
            args.add(tmp.getAbsolutePath());
            Ffmpeg.run(c, args, null, null);
            if (!tmp.isFile() || tmp.length() == 0) throw new IOException("phụ đề này trống");
            if (!tmp.renameTo(out)) throw new IOException("không lưu được phụ đề tạm");
        }
        return java.nio.file.Files.readAllBytes(out.toPath());
    }

    private static volatile OkHttpClient http;

    private static byte[] read(String url) throws IOException {
        if (url.startsWith(WebSub.SCHEME)) return WebSub.read(App.MAIN_CONTEXT, url);
        if (url.startsWith("file:") || url.startsWith("/")) {
            File f = url.startsWith("/") ? new File(url) : new File(Uri.parse(url).getPath());
            if (f.length() > MAX_BYTES) throw new IOException("file phụ đề quá lớn");
            return java.nio.file.Files.readAllBytes(f.toPath());
        }
        if (http == null) http = new OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS).build();
        try (Response r = http.newCall(new Request.Builder().url(url).build()).execute()) {
            if (!r.isSuccessful() || r.body() == null) throw new IOException("tải phụ đề lỗi " + r.code());
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = r.body().byteStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    b.write(buf, 0, n);
                    if (b.size() > MAX_BYTES) throw new IOException("file phụ đề quá lớn");
                }
            }
            return b.toByteArray();
        }
    }

    /**
     * The words of a subtitle file in whatever writing it was saved: UTF-8, UTF-16 (with its mark or not), Japanese
     * (Shift-JIS, EUC-JP), Vietnamese or Western Windows files, else GB18030 (old Chinese files).
     * Tested by tools/tests/subfile.
     */
    static String decode(byte[] d) {
        if (d.length >= 3 && (d[0] & 0xff) == 0xef && (d[1] & 0xff) == 0xbb && (d[2] & 0xff) == 0xbf)
            return new String(d, 3, d.length - 3, StandardCharsets.UTF_8);
        if (d.length >= 2 && (d[0] & 0xff) == 0xff && (d[1] & 0xff) == 0xfe)
            return new String(d, 2, d.length - 2, StandardCharsets.UTF_16LE);
        if (d.length >= 2 && (d[0] & 0xff) == 0xfe && (d[1] & 0xff) == 0xff)
            return new String(d, 2, d.length - 2, StandardCharsets.UTF_16BE);
        // the numbers and times of a subtitle are plain letters: in UTF-16 every other byte of them is 0
        int even = 0, odd = 0;
        for (int i = 0; i < d.length; i++) if (d[i] == 0) { if ((i & 1) == 0) even++; else odd++; }
        if (odd > d.length / 10 && odd > even * 4) return new String(d, StandardCharsets.UTF_16LE);
        if (even > d.length / 10 && even > odd * 4) return new String(d, StandardCharsets.UTF_16BE);

        String u = new String(d, StandardCharsets.UTF_8);
        int bad = count(u, 0xFFFD, 0xFFFD);
        if (bad == 0 || bad * 50 < others(u)) return u;        // a broken letter or two: still UTF-8
        String ja = as(d, "Shift_JIS");
        if (kana(ja)) return ja;
        ja = as(d, "EUC-JP");
        if (kana(ja)) return ja;
        if (oneByte(d)) {
            // đ and ư are at these places in Vietnamese files; no Western language has both there
            boolean dd = false, uw = false;
            for (byte b : d) { int c = b & 0xff; dd |= c == 0xF0 || c == 0xD0; uw |= c == 0xFD || c == 0xDD; }
            String w = as(d, dd && uw ? "windows-1258" : "windows-1252");
            if (w != null) return java.text.Normalizer.normalize(w, java.text.Normalizer.Form.NFC);
        }
        String zh = as(d, "GB18030");
        return zh != null ? zh : new String(d, StandardCharsets.ISO_8859_1);
    }

    private static String as(byte[] d, String charset) {
        try { return new String(d, Charset.forName(charset)); } catch (Exception e) { return null; }
    }

    private static int count(String s, int from, int to) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= from && s.charAt(i) <= to) n++;
        return n;
    }

    /** Letters that are not plain ASCII. */
    private static int others(String s) { return count(s, 0x80, 0xFFFF); }

    /** Japanese read with the right table: much hiragana, next to nothing unreadable. */
    private static boolean kana(String s) {
        if (s == null) return false;
        int all = others(s);
        return all > 0 && count(s, 0x3041, 0x3096) * 5 >= all && count(s, 0xFFFD, 0xFFFD) * 50 < all;
    }

    /** One byte a letter (accents here and there among plain letters), not two as in Chinese. */
    private static boolean oneByte(byte[] d) {
        int high = 0, plain = 0, runs = 0, single = 0, run = 0;
        for (int i = 0; i <= d.length; i++) {
            int c = i < d.length ? d[i] & 0xff : 0;
            if (c >= 0x80) { high++; run++; continue; }
            if (run > 0) { runs++; if ((run & 1) == 1) single++; run = 0; }
            if (c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z') plain++;
        }
        return runs > 0 && single * 10 >= runs * 3 && high * 100 < (high + plain) * 45;
    }

    /**
     * Which subtitle this is, for the name of its translation: "tu", the language of its words (xx: not sure) and four
     * letters made from them. Letters only: digits there would read as a film's code ({@link JavCode}).
     */
    static String tag(List<Cue> cues) {
        int h = 17, kana = 0, hangul = 0, han = 0, viet = 0, words = 0, english = 0;
        for (Cue q : cues) {
            h = h * 31 + q.text.hashCode();
            kana += count(q.text, 0x3041, 0x30FA);
            hangul += count(q.text, 0xAC00, 0xD7A3);
            han += count(q.text, 0x4E00, 0x9FFF);
            for (int i = 0; i < q.text.length(); i++) if ("đĐăĂơƠưƯ".indexOf(q.text.charAt(i)) >= 0) viet++;
            viet += count(q.text, 0x1EA0, 0x1EF9);
            for (String w : q.text.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
                if (w.isEmpty()) continue;
                words++;
                if (w.equals("the") || w.equals("you") || w.equals("and") || w.equals("is") || w.equals("it")) english++;
            }
        }
        int n = Math.max(1, cues.size());
        String l = kana > n / 2 ? "ja" : hangul > n ? "ko" : han > n ? "zh" : viet > n / 2 ? "vi" : english > 0 && english * 25 >= words ? "en" : "xx";
        h ^= h >>> 16;
        StringBuilder b = new StringBuilder("tu").append(l);
        for (int i = 0; i < 4; i++) b.append((char) ('a' + (h >>> i * 4 & 15)));
        return b.toString();
    }

    // ------------------------------------------------------------------ reading SRT, WebVTT and ASS

    private static final Pattern TIME = Pattern.compile(
            "((?:\\d+:)?\\d{1,2}:\\d{1,2}[,.]\\d{1,3})\\s*-->\\s*((?:\\d+:)?\\d{1,2}:\\d{1,2}[,.]\\d{1,3})");

    static List<Cue> parse(String text) {
        String t = text.replace("\r\n", "\n").replace('\r', '\n');
        List<Cue> out = t.contains("[Events]") && t.contains("Dialogue:") ? parseAss(t) : parseSrt(t);
        out.sort((a, b) -> Long.compare(a.start, b.start));
        return out;
    }

    private static List<Cue> parseSrt(String t) {
        List<Cue> out = new ArrayList<>();
        String[] ls = t.split("\n");
        for (int i = 0; i < ls.length; i++) {
            Matcher m = TIME.matcher(ls[i]);
            if (!m.find()) continue;
            long s = time(m.group(1)), e = time(m.group(2));
            List<String> said = new ArrayList<>();
            int j = i + 1;
            for (; j < ls.length && !ls[j].trim().isEmpty(); j++) {
                if (TIME.matcher(ls[j]).find()) {
                    // no empty line between two: the last row here is the next one's number, not words
                    if (!said.isEmpty() && said.get(said.size() - 1).matches("\\d+")) said.remove(said.size() - 1);
                    break;
                }
                said.add(ls[j].trim());
            }
            i = j - 1;
            String x = clean(String.join(" ", said));
            if (s >= 0 && e > s && !x.isEmpty()) out.add(new Cue(s, e, x));
        }
        return out;
    }

    private static List<Cue> parseAss(String t) {
        List<Cue> out = new ArrayList<>();
        int iStart = 1, iEnd = 2, iText = 9, fields = 10;
        boolean events = false;
        for (String line : t.split("\n")) {
            String l = line.trim();
            if (l.startsWith("[")) { events = l.equalsIgnoreCase("[Events]"); continue; }
            if (!events) continue;
            if (l.regionMatches(true, 0, "Format:", 0, 7)) {
                String[] f = l.substring(7).split(",");
                fields = f.length;
                for (int k = 0; k < f.length; k++) {
                    String n = f[k].trim().toLowerCase(Locale.ROOT);
                    if (n.equals("start")) iStart = k;
                    else if (n.equals("end")) iEnd = k;
                    else if (n.equals("text")) iText = k;
                }
                continue;
            }
            if (!l.regionMatches(true, 0, "Dialogue:", 0, 9)) continue;
            String[] p = l.substring(9).split(",", fields);
            if (p.length <= Math.max(iText, Math.max(iStart, iEnd))) continue;
            long s = time(p[iStart].trim()), e = time(p[iEnd].trim());
            String x = words(p[iText]).replace("\\N", " ").replace("\\n", " ").replace("\\h", " ");
            x = clean(x);
            if (s >= 0 && e > s && !x.isEmpty()) out.add(new Cue(s, e, x));
        }
        // ASS often holds the same line twice (a sign, an effect): keep one
        List<Cue> one = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Cue q : out) if (seen.add(q.start + "|" + q.end + "|" + q.text)) one.add(q);
        return one;
    }

    private static final Pattern DRAW = Pattern.compile("\\\\p(\\d+)");

    /** The text of an ASS line without its {…} orders, and without what lies between {\\p1} and {\\p0}: a drawing, not words. */
    private static String words(String t) {
        StringBuilder b = new StringBuilder();
        boolean draws = false;
        for (int i = 0; i < t.length(); i++) {
            int end = t.charAt(i) == '{' ? t.indexOf('}', i) : -1;
            if (end < 0) { if (!draws) b.append(t.charAt(i)); continue; }
            Matcher m = DRAW.matcher(t.substring(i, end));
            while (m.find()) draws = !m.group(1).matches("0+");
            i = end;
        }
        return b.toString();
    }

    /** "01:02:03,456", "02:03.456", "0:02:03.45" → milliseconds; -1 when it can't be read. */
    static long time(String s) {
        try {
            String[] p = s.trim().split(":");
            String last = p[p.length - 1];
            int dot = Math.max(last.indexOf(','), last.indexOf('.'));
            long sec = Long.parseLong(dot < 0 ? last : last.substring(0, dot));
            long ms = 0;
            if (dot >= 0) {
                String f = last.substring(dot + 1);
                if (f.length() > 3) f = f.substring(0, 3);
                ms = Long.parseLong(f);
                for (int k = f.length(); k < 3; k++) ms *= 10;
            }
            long min = p.length >= 2 ? Long.parseLong(p[p.length - 2].trim()) : 0;
            long h = p.length >= 3 ? Long.parseLong(p[p.length - 3].trim()) : 0;
            return ((h * 60 + min) * 60 + sec) * 1000 + ms;
        } catch (Exception e) {
            return -1;
        }
    }

    // Android refuses a pattern with a bare "}" (desktop Java takes it): tools/tests/regex/check.py looks for them
    /** Drops tags (<i>, <font …>, {\an8}) and extra spaces. */
    private static String clean(String s) {
        return letters(s.replaceAll("<[^>]{0,200}>", "").replaceAll("\\{\\\\[^}]*\\}", "")).replaceAll("\\s+", " ").trim();
    }

    private static final Pattern LETTER = Pattern.compile("&(#\\d{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,6});");
    private static final String[] LETTERS = {"amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'", "nbsp", " ", "lrm", "", "rlm", "",
            "hellip", "…", "ndash", "–", "mdash", "—", "lsquo", "‘", "rsquo", "’", "ldquo", "“", "rdquo", "”"};

    /** Letters written the way of web pages: &quot; &#39; &#x27; … An unknown one stays as it is. */
    private static String letters(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = LETTER.matcher(s);
        StringBuilder b = new StringBuilder();
        int from = 0;
        while (m.find()) {
            String n = m.group(1), t = null;
            if (n.charAt(0) == '#') {
                boolean hex = n.charAt(1) == 'x' || n.charAt(1) == 'X';
                int c = Integer.parseInt(n.substring(hex ? 2 : 1), hex ? 16 : 10);
                if (c == 160) t = " ";
                else if (c >= 32 && c <= 0x10FFFF && (c < 0xD800 || c > 0xDFFF)) t = new String(Character.toChars(c));
            } else for (int i = 0; i < LETTERS.length; i += 2) if (LETTERS[i].equals(n)) t = LETTERS[i + 1];
            b.append(s, from, m.start()).append(t == null ? m.group() : t);
            from = m.end();
        }
        return b.append(s, from, s.length()).toString();
    }
}
