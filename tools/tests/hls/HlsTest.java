package com.sonhoang.pikpakreader;

import java.io.*;
import java.net.*;
import java.util.*;

/**
 * Tests of the HLS download (HlsGrab), the reading of translations (Gemini.parse) and the made-up words filter
 * (HeardText) against the fake server srv.py. Run with run.sh. Prints PASS / FAIL per case; exit code = failures.
 */
public class HlsTest {
    static int ok, bad;
    static String base;

    static void chk(String name, boolean c) { if (c) ok++; else bad++; System.out.println((c ? "PASS " : "FAIL ") + name); }

    static HlsGrab.Net net(boolean page) { return net(page, false); }

    /** {@code two}: a second route, marked by a header the fake server can see. */
    static HlsGrab.Net net(boolean page, boolean two) {
        return new HlsGrab.Net() {
            HttpURLConnection mk(String u, long from, long len, boolean bare, boolean other) throws IOException {
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(10000);
                if (page && !bare) c.setRequestProperty("Referer", base + "/page");
                if (other) c.setRequestProperty("X-Test-Route", "two");
                return c;
            }
            @Override public HttpURLConnection open(String u, long from, long len) throws IOException { return mk(u, from, len, false, false); }
            @Override public HttpURLConnection bare(String u, long from, long len) throws IOException { return mk(u, from, len, true, false); }
            @Override public HttpURLConnection open(String u, long from, long len, int way) throws IOException {
                return mk(u, from, len, (way & HlsGrab.BARE) != 0, (way & HlsGrab.ROUTE) != 0);
            }
            @Override public int routes() { return two ? 2 : 1; }
        };
    }

    static int[] counts() throws IOException {
        String[] p = HlsGrab.text(net(false), base + "/count").trim().split(" ");
        return new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])};
    }

    static File fresh(String n) {
        File d = new File(System.getProperty("java.io.tmpdir"), "hlstest-" + n);
        HlsGrab.clean(d);
        return d;
    }

    /** The joined film is pieces 0..59 in order, each 20 packets, minus {@code without}. */
    static boolean film(File f, Set<Integer> without) throws IOException {
        byte[] d;
        try (InputStream in = new FileInputStream(f)) { d = HlsGrab.readAll(in); }
        int at = 0;
        for (int i = 0; i < 60; i++) {
            if (without.contains(i)) continue;
            if (at + 3760 > d.length || d[at] != 0x47 || (d[at + 1] & 255) != i) return false;
            at += 3760;
        }
        return at == d.length;
    }

    /** A piece like the server's: 20 TS packets, the second byte telling which piece it is. */
    static byte[] tsPiece(int i) {
        byte[] b = new byte[188 * 20];
        for (int k = 0; k < 20; k++) { b[k * 188] = 0x47; b[k * 188 + 1] = (byte) i; }
        return b;
    }

    static boolean ranOut(Throwable e) {
        for (int i = 0; e != null && i < 4; i++, e = e.getCause()) if (e instanceof HlsGrab.Expired) return true;
        return false;
    }

    /** The joined film is pieces 0..n-1 in order (the server's second byte is the number mod 256), minus {@code without}. */
    static boolean filmOf(File f, int n, Set<Integer> without) throws IOException {
        byte[] d;
        try (InputStream in = new FileInputStream(f)) { d = HlsGrab.readAll(in); }
        int at = 0;
        for (int i = 0; i < n; i++) {
            if (without.contains(i)) continue;
            if (at + 3760 > d.length || d[at] != 0x47 || (d[at + 1] & 255) != i % 256) return false;
            at += 3760;
        }
        return at == d.length;
    }

    /** A step that keeps the log lines. */
    static HlsGrab.Step logged(List<String> lines) {
        return new HlsGrab.Step() {
            @Override public void at(int s, int t, long b) { }
            @Override public void log(String line) { synchronized (lines) { lines.add(line); } }
        };
    }

    static int grab(String url, File dir, File out, int conns, boolean renew, HlsGrab.Step step) throws Exception {
        HlsGrab.Net n = net(true);
        HlsGrab.Media m = HlsGrab.media(n, url);
        return HlsGrab.grab(n, m, dir, out, conns, renew ? () -> HlsGrab.media(n, url) : null, step);
    }

    public static void main(String[] a) throws Exception {
        base = a[0];
        HlsGrab.Step none = (s, t, b) -> { };
        // short pauses so the tests run in seconds (the app: 5 s doubling to 2 min, gives a try up after 5 min)
        HlsGrab.Gate.FIRST_PAUSE = 150;
        HlsGrab.Gate.MAX_PAUSE = 1200;
        HlsGrab.Gate.STALL = 4000;
        HlsGrab.Gate.SPEED_UP_AFTER = 4;
        HlsGrab.ROUNDS = new long[]{200, 300, 400, 500, 600, 700};

        // the playlist itself runs out partway: the try ends as "ran out", the saved pieces stay for a new link
        File d = fresh("A"), out = new File(d.getPath() + ".ts");
        Exception got = null;
        try { grab(base + "/A.m3u8?exp=" + 4, d, out, 2, true, none); } catch (Exception e) { got = e; }
        String[] kept = d.list();
        chk("A: link danh sách hết hạn -> báo hết hạn (Expired), giữ " + (kept == null ? 0 : kept.length) + " mảnh",
                got != null && ranOut(got) && kept != null && kept.length > 5);

        // pieces signed for 0.8 s: they run out many times in one film, each time the playlist is read again
        int[] c0 = counts();
        d = fresh("B"); out = new File(d.getPath() + ".ts");
        long t0 = System.currentTimeMillis();
        int lost = grab(base + "/B.m3u8?life=0.5", d, out, 2, true, none);
        int[] c1 = counts();
        int lists = c1[1] - c0[1];
        boolean whole = film(out, Collections.emptySet());
        chk("B: link mảnh hết hạn " + (lists - 1) + " lần trong một phim (cần hơn 8) -> tải xong một lượt, bỏ " + lost
                + " mảnh, " + (whole ? "đủ và đúng thứ tự" : "THIẾU") + " (" + (System.currentTimeMillis() - t0) / 1000 + " s)",
                lost == 0 && lists > 9 && whole);

        // two pieces gone for good: left out, the rest joined in order
        d = fresh("C"); out = new File(d.getPath() + ".ts");
        lost = grab(base + "/C.m3u8", d, out, 4, true, none);
        chk("C: 2 mảnh máy chủ không còn -> bỏ qua 2 mảnh, phim còn lại đúng thứ tự", lost == 2 && film(out, new HashSet<>(Arrays.asList(7, 40))));

        // refused when the page is named: asked again without it
        d = fresh("D"); out = new File(d.getPath() + ".ts");
        lost = grab(base + "/D.m3u8", d, out, 4, true, none);
        chk("D: 403 khi có Referer -> hỏi lại không Referer, đủ phim", lost == 0 && film(out, Collections.emptySet()));

        d = fresh("E"); out = new File(d.getPath() + ".ts");
        lost = grab(base + "/E.m3u8", d, out, 4, true, none);
        chk("E: mảnh chuyển hướng -> đi theo, đủ phim", lost == 0 && film(out, Collections.emptySet()));

        d = fresh("F"); out = new File(d.getPath() + ".ts");
        lost = grab(base + "/F.m3u8", d, out, 4, true, none);
        chk("F: mảnh có đầu ảnh PNG giả -> cắt khi lưu, đủ phim", lost == 0 && film(out, Collections.emptySet()));

        // stopped partway (pause, app closed): the next try only fetches what is missing
        d = fresh("G"); out = new File(d.getPath() + ".ts");
        try {
            grab(base + "/C.m3u8?c=G", d, out, 2, true, (s, t, b) -> { if (s >= 20) throw new Exception("dừng"); });
        } catch (Exception ignored) { }
        String[] half = d.list();
        c0 = counts();
        lost = grab(base + "/C.m3u8?c=G", d, out, 4, true, none);
        c1 = counts();
        chk("G: dừng giữa chừng rồi tải tiếp -> chỉ tải phần còn thiếu (" + (c1[0] - c0[0]) + " mảnh), đủ phim",
                half != null && half.length >= 20 && c1[0] - c0[0] <= 60 - half.length + 2 && lost == 0 && film(out, Collections.emptySet()));

        // a link that is the same film: one saved piece compared
        HlsGrab.Media again = HlsGrab.media(net(true), base + "/C.m3u8?c=G");
        chk("H: so link mới với phần đã tải -> cùng phim", HlsGrab.compare(net(true), again, d) == 1);
        File swap = fresh("H2");
        swap.mkdirs();
        // a piece of another film under the same number
        try (OutputStream o = new FileOutputStream(HlsGrab.seg(swap, 3))) { o.write(tsPiece(9)); }
        chk("H: phim khác -> không nhận", HlsGrab.compare(net(true), again, swap) == 0 && HlsGrab.compare(net(true), again, fresh("H3")) == -1);

        // refused by rate: more than 2 pieces at once get a Cloudflare 403 page; the download slows down and finishes
        List<String> log = new ArrayList<>();
        d = fresh("I"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nI = net(true);
        HlsGrab.Gate gI = new HlsGrab.Gate(8);
        t0 = System.currentTimeMillis();
        lost = HlsGrab.grab(nI, HlsGrab.media(nI, base + "/I.m3u8"), d, out, 8, () -> HlsGrab.media(nI, base + "/I.m3u8"), logged(log), gI);
        String all = String.join("\n", log);
        chk("I: máy chủ từ chối khi tải quá nhiều luồng (403 trang Cloudflare) -> tự giảm luồng, tải đủ phim, không bỏ mảnh"
                        + " (" + (System.currentTimeMillis() - t0) / 1000 + " s, còn " + gI.allowed() + " luồng)",
                lost == 0 && film(out, Collections.emptySet()) && all.contains("trang chặn (Cloudflare)") && all.contains("cf-ray"));
        chk("I: không coi là hết hạn, không bỏ mảnh vì bị từ chối", !all.contains("bỏ qua") && all.contains("y như cũ"));

        log.clear();
        d = fresh("J"); out = new File(d.getPath() + ".ts");
        t0 = System.currentTimeMillis();
        HlsGrab.Net nJ = net(true);
        lost = HlsGrab.grab(nJ, HlsGrab.media(nJ, base + "/J.m3u8"), d, out, 4, null, logged(log), null);
        long tookJ = System.currentTimeMillis() - t0;
        chk("J: 429 kèm Retry-After 1 giây -> chờ theo máy chủ rồi tải đủ (" + tookJ + " ms)",
                lost == 0 && film(out, Collections.emptySet()) && tookJ >= 1000 && String.join("\n", log).contains("Retry-After 1 s"));

        log.clear();
        d = fresh("K"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nK = net(true);
        lost = HlsGrab.grab(nK, HlsGrab.media(nK, base + "/K.m3u8?n=200"), d, out, 4, () -> HlsGrab.media(nK, base + "/K.m3u8?n=200"), logged(log), null);
        Set<Integer> gap = new HashSet<>();
        for (int k = 50; k <= 57; k++) gap.add(k);
        chk("K: mất hẳn 8 mảnh liền giữa phim (trước đây 7 mảnh liền là dừng) -> tải tiếp phần sau, bỏ 8 mảnh, đúng thứ tự",
                lost == 8 && filmOf(out, 200, gap));

        log.clear();
        d = fresh("M"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nM = net(true);
        got = null;
        HlsGrab.Gate gM = new HlsGrab.Gate(4);
        try { HlsGrab.grab(nM, HlsGrab.media(nM, base + "/M.m3u8"), d, out, 4, () -> HlsGrab.media(nM, base + "/M.m3u8"), logged(log), gM); }
        catch (Exception e) { got = e; }
        kept = d.list();
        all = String.join("\n", log);
        chk("M: mảnh bị 403 mãi mà danh sách không đổi -> không báo hết hạn, không mở lại trang, báo đúng \"" + (got == null ? "" : got.getMessage())
                        + "\", giữ " + (kept == null ? 0 : kept.length) + " mảnh",
                got != null && !ranOut(got) && got.getMessage().contains("từ chối (403)") && kept != null && kept.length >= 30
                        && all.contains("y như cũ") && all.contains("403 ở cả 2 cách"));
        chk("M: tốc độ giữ cho lượt sau (còn " + gM.allowed() + " luồng)", gM.allowed() == 1);

        log.clear();
        d = fresh("P"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nP = net(true);
        lost = HlsGrab.grab(nP, HlsGrab.media(nP, base + "/P.m3u8"), d, out, 4, null, logged(log), null);
        chk("P: máy chủ trả trang \"Just a moment\" với mã 200 thay cho mảnh -> không lưu trang đó, chờ rồi tải lại, đủ phim",
                lost == 0 && film(out, Collections.emptySet()) && String.join("\n", log).contains("trang web"));

        // a store that answers 404 now and then (Sơn's log 25/12): asked again in rounds, nothing lost
        HlsGrab.WAYS.clear();
        log.clear();
        d = fresh("R"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nR = net(true);
        lost = HlsGrab.grab(nR, HlsGrab.media(nR, base + "/R.m3u8"), d, out, 2, () -> HlsGrab.media(nR, base + "/R.m3u8"), logged(log), null);
        all = String.join("\n", log);
        chk("R: kho trả 404 lúc có lúc không (1/3 lần hỏi) -> để dành mảnh lỗi, hỏi lại các vòng sau, đủ phim, không bỏ mảnh",
                lost == 0 && film(out, Collections.emptySet()));
        chk("R: nhật ký ghi lời máy chủ (code, message) mà bỏ mã yêu cầu dài",
                all.contains("máy chủ nói: code=40400, message=object not found, request id …") && !all.contains("20261225195919AB12"));
        chk("R: nhật ký gọn, mỗi mảnh một dòng cho mọi cách thử, \"y như cũ\" chỉ ghi một lần",
                all.contains("404 ở cả 2 cách") && !all.contains("→") && all.split("y như cũ", -1).length <= 2);

        HlsGrab.WAYS.clear();
        log.clear();
        d = fresh("S"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nS = net(true);
        lost = HlsGrab.grab(nS, HlsGrab.media(nS, base + "/S.m3u8"), d, out, 2, null, logged(log), null);
        all = String.join("\n", log);
        chk("S: 404 khi gửi tên trang (Referer) -> hỏi lại không gửi, nhớ cách đó cho máy chủ này, đủ phim",
                lost == 0 && film(out, Collections.emptySet()) && all.contains("được khi không Referer") && all.contains("từ nay hỏi")
                        && HlsGrab.WAYS.get("127.0.0.1") == HlsGrab.BARE);

        HlsGrab.WAYS.clear();
        log.clear();
        d = fresh("T"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nT = net(true, true);
        lost = HlsGrab.grab(nT, HlsGrab.media(nT, base + "/T.m3u8"), d, out, 2, null, logged(log), null);
        chk("T: chỉ đường thứ hai lấy được mảnh (đường kia 404) -> đổi đường, nhớ đường đó, đủ phim",
                lost == 0 && film(out, Collections.emptySet()) && (HlsGrab.WAYS.get("127.0.0.1") & HlsGrab.ROUTE) != 0);

        HlsGrab.WAYS.clear();
        log.clear();
        d = fresh("U"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nU = net(true);
        lost = HlsGrab.grab(nU, HlsGrab.media(nU, base + "/U.m3u8"), d, out, 2, null, logged(log), null);
        all = String.join("\n", log);
        chk("U: 2 mảnh 404 một lúc rồi mới có -> tải các mảnh khác trước, hỏi lại theo vòng, đủ phim",
                lost == 0 && film(out, Collections.emptySet()) && all.contains("được ở vòng hỏi lại"));

        // a list found only in the page (blob:), kept in the app's files: read from file:, pieces from the server
        String text = HlsGrab.text(net(false), base + "/E.m3u8?real=1").replace("/s", base + "/s");
        File keptList = new File(System.getProperty("java.io.tmpdir"), "hlstest-kept.m3u8");
        try (OutputStream o = new FileOutputStream(keptList)) { o.write(text.getBytes("UTF-8")); }
        d = fresh("W"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nW = net(true);
        String fileUrl = keptList.toURI().toString();
        lost = HlsGrab.grab(nW, HlsGrab.media(nW, fileUrl), d, out, 2, () -> HlsGrab.media(nW, fileUrl), none, null);
        Exception gone = null;
        try { HlsGrab.media(nW, new File(keptList.getPath() + ".mất").toURI().toString()); } catch (Exception e) { gone = e; }
        chk("W: danh sách lấy từ trang lưu trong máy (file:) -> đọc được, tải đủ phim; file mất thì báo mở lại trang",
                lost == 0 && film(out, Collections.emptySet()) && gone != null && gone.getMessage().contains("mở lại trang")
                        && HlsGrab.safe(fileUrl).equals("danh sách lấy từ trang"));

        // the log holds no query (tokens) and no folder of an address
        log.clear();
        d = fresh("B2"); out = new File(d.getPath() + ".ts");
        HlsGrab.Net nB = net(true);
        HlsGrab.grab(nB, HlsGrab.media(nB, base + "/B.m3u8?life=0.5"), d, out, 2, () -> HlsGrab.media(nB, base + "/B.m3u8?life=0.5"), logged(log), null);
        all = String.join("\n", log);
        chk("Nhật ký: ghi link mảnh đã đổi, không có chuỗi sau dấu ? (token) của link", all.contains("link mảnh đã đổi") && !all.contains("exp=") && !all.contains("?"));
        chk("Nhật ký: link chỉ còn tên máy và tên file", HlsGrab.safe("https://cdn.example.com/stream/abc123/film-1080.m3u8?t=1&sig=x").equals("cdn.example.com/…/film-1080.m3u8"));
        File lf = new File(System.getProperty("java.io.tmpdir"), "hlstest-log.txt");
        DlLog.delete(lf);
        StringBuilder line = new StringBuilder();
        for (int k = 0; k < 200; k++) line.append("x");
        for (int k = 0; k < 1000; k++) DlLog.add(lf, "dòng " + k + " " + line);
        String lt = DlLog.read(lf);
        chk("Nhật ký: giữ dưới " + DlLog.CAP / 1024 + " KB, còn dòng mới nhất (" + lf.length() / 1024 + " KB)",
                lf.length() <= DlLog.CAP && lt.contains("dòng 999 ") && !lt.contains("dòng 0 ") && lt.startsWith("…"));

        // the tries of a download: a link running out many times with progress between never uses them up
        int tries = 0, dec = RetryRule.AGAIN;
        for (int k = 0; k < 30 && dec == RetryRule.AGAIN; k++) {
            int[] x = RetryRule.after(tries, 8, true, true, true, true);
            dec = x[0]; tries = x[1];
        }
        chk("Lượt thử: 30 lần hỏng mà lần nào cũng tải thêm được -> không bao giờ dừng", dec == RetryRule.AGAIN && tries == 0);
        int steps = 0;
        while (dec == RetryRule.AGAIN && steps < 50) { int[] x = RetryRule.after(tries, 8, true, false, true, true); dec = x[0]; tries = x[1]; steps++; }
        chk("Lượt thử: không tải thêm được -> sau 9 lần thì dừng và giữ phần đã tải", dec == RetryRule.HOLD && steps == 9);
        int[] off = RetryRule.after(8, 8, true, false, false, false);
        chk("Lượt thử: hết lượt, không có mảnh nào để giữ -> báo lỗi", off[0] == RetryRule.FAIL);
        chk("Lượt thử: mất mạng không tính lượt", RetryRule.after(3, 8, true, false, false, true)[1] == 3);

        // translations read back
        String[] r = Gemini.parse("[{\"i\":0,\"t\":\"Xin chào\"},{\"i\":2,\"t\":\"Ba\"}]", 3);
        chk("parse: câu thiếu -> hỏi lại (null)", r[1] == null && "Xin chào".equals(r[0]));
        r = Gemini.parse("[{\"i\":0,\"t\":\"Một\"},{\"i\":1,\"t\":\"\"}]", 2);
        chk("parse: câu trả về rỗng -> hỏi lại (null)", r[1] == null);
        r = Gemini.parse("[{\"i\":0,\"t\":\"Một\"},{\"i\":1,\"t\":\"\"},{\"i\":2,\"t\":\"Ha", 3);
        chk("parse: trả lời bị cụt, câu rỗng -> hỏi lại (null)", r != null && "Một".equals(r[0]) && r[1] == null && r[2] == null);

        // where a TS piece starts
        chk("tsStart: TS sạch -> 0", HlsGrab.tsStart(tsPiece(1)) == 0);
        byte[] png = new byte[2_000_000];
        png[0] = (byte) 0x89; png[1] = 'P'; png[2] = 'N'; png[3] = 'G';
        byte[] both = Arrays.copyOf(png, png.length + 3760);
        System.arraycopy(tsPiece(1), 0, both, png.length, 3760);
        chk("tsStart: PNG 2 MB trước TS", HlsGrab.tsStart(both) == 2_000_000);
        byte[] fake = new byte[5000 + 3760];
        fake[0] = (byte) 0x89; fake[1] = 'P'; fake[2] = 'N'; fake[3] = 'G';
        fake[1000] = 0x47; fake[1188] = 0x47; fake[1376] = 0x47;
        System.arraycopy(tsPiece(1), 0, fake, 5000, 3760);
        chk("tsStart: 3 byte 0x47 tình cờ trong ảnh không bị cắt nhầm", HlsGrab.tsStart(fake) == 5000);

        // words made up from music
        chk("HeardText: \"The.\" là chữ bịa", HeardText.noise("The.", "auto"));
        chk("HeardText: 1-2 chữ Latinh trong phim Nhật là chữ bịa", HeardText.noise("Thank you", "ja"));
        chk("HeardText: câu tiếng Nhật thật được giữ", !HeardText.noise("ありがとう", "ja"));
        chk("HeardText: câu tiếng Anh thật được giữ", !HeardText.noise("I told you so.", "en"));

        // subtitle look and names
        chk("SubLook: chữ sớm muộn", SubLook.words(0).equals("Đúng giờ gốc") && SubLook.words(1500).equals("Muộn 1,5 giây")
                && SubLook.words(-100).equals("Sớm 0,1 giây"));
        List<NameList.Name> before = NameList.parse("Li Xiaoyao = Lý Tiêu Dao\nZhao Ling'er = Triệu Linh Nhi\ndòng hỏng\n = x");
        chk("NameList: đọc bảng tên, bỏ dòng hỏng", before.size() == 2 && before.get(0).translated.equals("Lý Tiêu Dao"));
        List<NameList.Name> after = NameList.parse("Li Xiaoyao = Lý Tiêu Diêu\nZhao Ling'er = Triệu Linh Nhi\nLin Yueru = Lâm Nguyệt Như");
        List<String> ch = NameList.changed(before, after);
        chk("NameList: chỉ những tên đổi được dịch lại", ch.size() == 2 && ch.contains("li xiaoyao") && ch.contains("lin yueru"));
        Gemini.NAMES.set(after);
        String sys = Gemini.system("vi", "zh");
        Gemini.NAMES.remove();
        chk("NameList: bảng tên nằm trong lời dặn bộ dịch", sys.contains("Lâm Nguyệt Như") && !Gemini.system("vi", "zh").contains("Lâm Nguyệt Như"));
        List<NameList.Name> many = new ArrayList<>();
        for (int k = 0; k < 50; k++) many.add(new NameList.Name("N" + (100 + k), "Tên" + k));
        chk("NameList: bảng dài chỉ gửi tên có trong đoạn đang dịch", NameList.needed(many, Arrays.asList("hello N107", "N142 left")).size() == 2);

        System.out.println("TỔNG: " + ok + " đúng, " + bad + " sai");
        System.exit(bad);
    }
}
