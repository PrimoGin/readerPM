package com.sonhoang.pikpakreader;
import java.util.*;
public class T {
    static int bad, all;
    static void chk(String n, boolean ok) { all++; System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) bad++; }
    static long pos; static List<Long> seeks = new ArrayList<>();
    static void run(long ms) { android.os.SystemClock.now += ms; Runnable r = android.os.Handler.next; if (r != null) r.run(); }
    public static void main(String[] a) throws Exception {
        // --- giờ của từng mẩu
        String p1 = "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\n\n00:01.000 --> 00:03.000\nmột\n\n00:05.000 --> 00:07.000\nhai";
        String p2 = "WEBVTT\nX-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:1440000\n\n00:00.000 --> 00:01.000\nhai nối\n\n00:02.000 --> 00:04.000\nba";
        List<SubFile.Cue> m = WebSub.merge(Arrays.asList(p1, p2, ""));
        chk("mẩu sau tính giờ riêng được dời đúng 6 giây", m.size() == 4 && m.get(3).start == 8000 && m.get(3).text.equals("ba"));
        chk("câu lặp ở chỗ nối chỉ giữ một", WebSub.merge(Arrays.asList(p1, p1)).size() == 2);
        List<Long> at = Arrays.asList(0L, 6000L, 12000L);
        String p3 = p2.replace("1440000", "1980000").replace("ba", "bốn");
        chk("mẩu đầu hỏng: giờ vẫn đúng", WebSub.merge(Arrays.asList("", p2, p3), at).get(1).start == 8000 && WebSub.merge(Arrays.asList("", p2, p3), at).get(3).start == 14000);
        chk("chỉ còn một mẩu: giờ vẫn đúng", WebSub.merge(Arrays.asList("", p2, ""), at).get(1).start == 8000);
        String q2 = "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\n\n00:08.000 --> 00:09.000\nx", q3 = q2.replace("00:08", "00:14").replace("00:09", "00:15");
        chk("mẩu ghi giờ cả phim thì không dời", WebSub.merge(Arrays.asList("", q2, q3), at).get(0).start == 8000 && WebSub.merge(Arrays.asList("", q2, ""), at).get(0).start == 8000);
        chk("đủ mẩu đầu thì như cũ", WebSub.merge(Arrays.asList(p1, p2, ""), at).get(3).start == 8000);
        chk("ghi ra SRT rồi đọc lại y như cũ", SubFile.parse(WebSub.srt(m)).get(3).start == 8000);
        // --- danh sách của một trang
        WebSub.Page g = new WebSub.Page();
        g.found("https://a/en.vtt", "", "English", "en", "", "", "");
        g.found("https://a/vi.vtt", "", "", "vi", "", "", "");
        g.found("https://a/thumbs.vtt", "", "", "", "", "", "");
        g.found("https://a/x.vtt", "WEBVTT\n\n00:01.000 --> 00:02.000\ns.jpg#xywh=0,0,1,1", "", "", "", "", "");
        chk("tiếng Việt lên đầu, ảnh thanh tua bị bỏ", g.list().size() == 2 && g.list().get(0).lang.equals("vi"));
        chk("tên hiện ra", g.list().get(0).title().equals("Tiếng Việt") && g.list().get(1).title().equals("Tiếng Anh") && g.list().get(0).fileName().equals("Tiếng Việt (của trang).vtt"));
        for (int i = 0; i < 40; i++) g.found("https://a/seg-" + i + ".vtt", "", "", "", "", "", "");
        chk("một luồng cắt thành nhiều mẩu không nhãn thì không liệt kê từng mẩu", g.list().size() == 2);
        g.found("", p1, "Phụ đề", "", "", "", ""); g.found("", p1, "Phụ đề", "", "", "", "");
        chk("phụ đề chỉ có trong trang: nhận một lần, đọc được", g.list().size() == 3 && g.list().get(2).words(null).equals(p1));
        // --- máy chủ thật nhỏ: luồng phụ đề HLS thiếu một mẩu
        com.sun.net.httpserver.HttpServer s = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            String u = x.getRequestURI().getPath(), ref = x.getRequestHeaders().getFirst("Referer"), t = null;
            if ("trang".equals(ref)) t = u.equals("/s/list.m3u8") ? "#EXTM3U\n#EXTINF:6,\n1.vtt\n#EXTINF:6,\nmat.vtt\n#EXTINF:6,\n2.vtt\n" : u.equals("/s/1.vtt") ? p1 : u.equals("/s/2.vtt") ? p2 : u.equals("/khoa.m3u8") ? "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128\n1.vtt" : null;
            byte[] b = t == null ? new byte[0] : t.getBytes("UTF-8");
            x.sendResponseHeaders(t == null ? 404 : 200, b.length == 0 ? -1 : b.length); if (b.length > 0) x.getResponseBody().write(b); x.close();
        });
        s.start(); String base = "http://127.0.0.1:" + s.getAddress().getPort();
        WebSub h = new WebSub(base + "/s/list.m3u8", "", "vi"); h.referer = "trang";
        chk("luồng phụ đề HLS: ghép đủ, thiếu một mẩu vẫn dùng được", SubFile.parse(h.words(null)).size() == 4);
        chk("trình phát đọc qua địa chỉ websub:", new String(WebSub.read(null, h.address()), "UTF-8").contains("ba"));
        WebSub k = new WebSub(base + "/khoa.m3u8", "", ""); k.referer = "trang"; String why = "";
        try { k.words(null); } catch (java.io.IOException e) { why = e.getMessage(); }
        chk("phụ đề bị khoá thì nói rõ", why.contains("bị khoá"));
        chk("tải phim thì cất phụ đề theo tên phim", WebSub.keep(null, Arrays.asList(h, k), "Phim A") == 1 && LocalSubs.saved.get(0).equals("Phim A.vi.srt"));
        LocalSubs.saved.clear(); List<WebSub> two = new ArrayList<>();
        for (String[] x : new String[][]{{"English", "en"}, {"English SDH", "en"}, {"", "en"}, {"Việt", "vi"}}) { WebSub w = new WebSub("page:" + x[0], x[0], x[1]); w.text = p1; two.add(w); }
        WebSub.keep(null, two, "Phim A"); System.out.println(LocalSubs.saved);
        chk("hai phụ đề cùng tiếng ra hai tên", new HashSet<>(LocalSubs.saved).size() == 4 && LocalSubs.saved.get(0).equals("Phim A.en.vtt") && LocalSubs.saved.get(1).equals("Phim A.en.English SDH.vtt"));
        h.text = null; s.removeContext("/"); s.createContext("/", x -> { String u = x.getRequestURI().getPath(), t = u.endsWith("m3u8") ? "#EXTM3U\n#EXTINF:6.0,\nmat.vtt\n#EXTINF:6.0,\n2.vtt\n#EXTINF:6,a\n3.vtt\n" : u.endsWith("2.vtt") ? p2 : u.endsWith("3.vtt") ? p3 : null;
            byte[] b = t == null ? new byte[0] : t.getBytes("UTF-8"); x.sendResponseHeaders(t == null ? 404 : 200, b.length == 0 ? -1 : b.length); if (b.length > 0) x.getResponseBody().write(b); x.close(); });
        chk("luồng HLS hỏng mẩu đầu: đúng giờ", SubFile.parse(h.words(null)).get(1).start == 8000);
        s.stop(0);
        // --- dấu cách
        chk("PikPak: này, + người", AiSubtitle.gap("này,", "người").equals(" ") && AiSubtitle.gap("đây", "ấy").equals(" "));
        chk("đã có cách, dấu câu, chữ Nhật và Trung thì không thêm", AiSubtitle.gap("này, ", "a").isEmpty() && AiSubtitle.gap("này", ", a").isEmpty()
                && AiSubtitle.gap("これは", "ペン").isEmpty() && AiSubtitle.gap("你好", "吗").isEmpty() && AiSubtitle.gap("", "a").isEmpty());
        chk("tiếng Hàn có cách", AiSubtitle.gap("안녕", "하세요").equals(" "));
        // --- lặp đoạn
        AbLoop l = new AbLoop(new android.content.Context(), new AbLoop.Host() {
            public long at() { return pos; } public void seek(long ms) { seeks.add(ms); pos = ms; } public void say(String t) { } });
        pos = 10000; l.tap(); pos = 10300; l.tap(); chk("bấm hai lần liền: coi là đặt lại đầu đoạn", !l.on());
        pos = 15000; l.tap(); chk("đặt cuối là quay về đầu ngay", l.on() && seeks.size() == 1 && pos == 10300);
        pos = 15100; run(300); chk("vừa nhảy xong, trình phát còn báo giờ cũ: không nhảy hai lần", seeks.size() == 1);
        pos = 12000; run(1000); chk("đang trong đoạn thì để yên", seeks.size() == 1);
        pos = 15000; run(100); chk("tới cuối thì về đầu", seeks.size() == 2 && pos == 10300);
        chk("hết phim đúng lúc đang lặp", l.ended() && seeks.size() == 3);
        l.tap(); chk("bấm lần ba là thôi", !l.on() && !l.ended());
        System.out.println("TỔNG: " + (all - bad) + "/" + all);
        System.exit(bad);
    }
}
