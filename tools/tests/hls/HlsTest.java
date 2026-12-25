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

    static HlsGrab.Net net(boolean page) {
        return new HlsGrab.Net() {
            HttpURLConnection mk(String u, long from, long len, boolean bare) throws IOException {
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(10000);
                if (page && !bare) c.setRequestProperty("Referer", base + "/page");
                return c;
            }
            @Override public HttpURLConnection open(String u, long from, long len) throws IOException { return mk(u, from, len, false); }
            @Override public HttpURLConnection bare(String u, long from, long len) throws IOException { return mk(u, from, len, true); }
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
        for (int i = 0; e != null && i < 4; i++, e = e.getCause()) if (e instanceof HlsGrab.Gone) return true;
        return false;
    }

    static int grab(String url, File dir, File out, int conns, boolean renew, HlsGrab.Step step) throws Exception {
        HlsGrab.Net n = net(true);
        HlsGrab.Media m = HlsGrab.media(n, url);
        return HlsGrab.grab(n, m, dir, out, conns, renew ? () -> HlsGrab.media(n, url) : null, step);
    }

    public static void main(String[] a) throws Exception {
        base = a[0];
        HlsGrab.Step none = (s, t, b) -> { };

        // the playlist itself runs out partway: the try ends as "ran out", the saved pieces stay for a new link
        File d = fresh("A"), out = new File(d.getPath() + ".ts");
        Exception got = null;
        try { grab(base + "/A.m3u8?exp=" + 4, d, out, 2, true, none); } catch (Exception e) { got = e; }
        String[] kept = d.list();
        chk("A: link danh sách hết hạn -> báo hết hạn (Gone), giữ " + (kept == null ? 0 : kept.length) + " mảnh",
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
