package com.sonhoang.pikpakreader;

import java.io.*;
import java.net.*;
import java.util.concurrent.atomic.AtomicInteger;

/** WebFrag.greet: silent server once, then an answer on the next way; plain request passes at once. */
public final class FragTest {
    static int ok, bad;
    static void chk(String name, boolean c) { System.out.println((c ? "PASS " : "FAIL ") + name); if (c) ok++; else bad++; }

    public static void main(String[] a) throws Exception {
        WebFrag.quietMs = 800;
        java.lang.reflect.Method greet = WebFrag.class.getDeclaredMethod("greet", String.class, int.class, Socket.class, byte[].class, Socket.class, java.util.concurrent.atomic.AtomicLong.class, String[].class);
        greet.setAccessible(true);
        byte[] hello = new byte[300];
        hello[0] = 0x16; hello[1] = 3; hello[2] = 1; hello[3] = 1; hello[4] = (byte) 39;   // record of 295 bytes
        // server: the first connection reads the greeting and stays silent, the next ones answer "OK"
        ServerSocket srv = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        AtomicInteger conns = new AtomicInteger();
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    Socket s = srv.accept();
                    int n = conns.incrementAndGet();
                    new Thread(() -> {
                        try {
                            DataInputStream in = new DataInputStream(s.getInputStream());
                            byte[] got = new byte[300];
                            in.readFully(got);
                            if (n == 1) { Thread.sleep(3000); s.close(); return; }
                            s.getOutputStream().write("OK".getBytes());
                            s.getOutputStream().flush();
                            Thread.sleep(500);
                            s.close();
                        } catch (Exception ignored) { }
                    }).start();
                }
            } catch (IOException ignored) { }
        });
        t.setDaemon(true);
        t.start();
        // the "browser" side: a socket pair through a local server
        ServerSocket side = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"));
        Socket browser = new Socket("127.0.0.1", side.getLocalPort());
        Socket client = side.accept();
        Socket up = new Socket("127.0.0.1", srv.getLocalPort());
        Socket ans = (Socket) greet.invoke(null, "127.0.0.1", srv.getLocalPort(), up, hello, client, new java.util.concurrent.atomic.AtomicLong(), new String[1]);
        browser.setSoTimeout(2000);
        byte[] b = new byte[2];
        int n = browser.getInputStream().read(b);
        chk("im lặng lần 1 -> nối lại kiểu khác, trình duyệt nhận được trả lời", ans != null && n == 2 && new String(b).equals("OK") && conns.get() == 2);
        chk("nhật ký ghi kiểu không trả lời và kiểu được", NetLog.LINES.stream().anyMatch(l -> l.contains("không trả lời"))
                && NetLog.LINES.stream().anyMatch(l -> l.contains("được khi tách kiểu")));
        // second time: the remembered way is used first, one connection only
        int before = conns.get();
        Socket browser2 = new Socket("127.0.0.1", side.getLocalPort());
        Socket client2 = side.accept();
        Socket ans2 = (Socket) greet.invoke(null, "127.0.0.1", srv.getLocalPort(), new Socket("127.0.0.1", srv.getLocalPort()), hello, client2, new java.util.concurrent.atomic.AtomicLong(), new String[1]);
        browser2.setSoTimeout(2000);
        int n2 = browser2.getInputStream().read(b);
        chk("lần sau dùng ngay kiểu đã được (1 kết nối)", ans2 != null && n2 == 2 && conns.get() == before + 1);
        // not TLS: passed at once, without waiting for an answer
        long t0 = System.currentTimeMillis();
        Socket ans3 = (Socket) greet.invoke(null, "127.0.0.1", srv.getLocalPort(), new Socket("127.0.0.1", srv.getLocalPort()), "GET /".getBytes(), client2, new java.util.concurrent.atomic.AtomicLong(), new String[1]);
        chk("không phải TLS: gửi đi ngay, không chờ", ans3 != null && System.currentTimeMillis() - t0 < 300);
        // order of the ways
        chk("thứ tự: kiểu đã nhớ, kiểu đã chọn, các kiểu khác, cuối cùng không tách",
                WebFrag.order("both", "many").toString().equals("[many, both, tcp, tls, slow, slow2, plain]"));
        java.util.Set<String> cut = new java.util.HashSet<>(java.util.Arrays.asList("both", "many"));
        chk("kiểu bị cắt giữa lúc bắt tay thì bỏ qua", WebFrag.order("both", null, cut).toString().equals("[tcp, tls, slow, slow2, plain]"));
        java.util.Set<String> all = new java.util.HashSet<>(WebFrag.order("both", null));
        chk("kiểu nào cũng bị cắt thì thử lại tất cả", WebFrag.order("both", null, all).size() == 7 && all.isEmpty());
        // 15bl: every way failed on this network -> the server goes straight
        for (String m : WebFrag.MODES) WebFrag.failed("h1", "h1|other", m);
        chk("thiếu kiểu không tách thì chưa đi thẳng", !WebFrag.direct("h1"));
        WebFrag.failed("h1", "h1|other", "plain");
        chk("mọi kiểu đều hỏng thì đi thẳng", WebFrag.direct("h1") && NetLog.LINES.stream().anyMatch(l -> l.contains("từ nay trang này đi thẳng")));
        chk("tải lại tối đa 2 lần ngay sau khi chuyển", WebFrag.takeReload("h1") && WebFrag.takeReload("h1") && !WebFrag.takeReload("h1"));
        WebFrag.directFailed("h1");
        chk("lỗi ngay sau khi chuyển thì vẫn đi thẳng (trình duyệt có thể chưa nhận quy tắc mới)", WebFrag.direct("h1"));
        chk("trang khác không đi thẳng", !WebFrag.direct("h2"));
        // a server that cuts every way: greet gives up and the server goes straight
        ServerSocket rst = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        Thread tr = new Thread(() -> {
            try {
                while (true) {
                    Socket s = rst.accept();
                    s.setSoLinger(true, 0);
                    s.getInputStream().read(new byte[300]);
                    s.close();   // reset
                }
            } catch (IOException ignored) { }
        });
        tr.setDaemon(true);
        tr.start();
        Socket browser4 = new Socket("127.0.0.1", side.getLocalPort());
        Socket client4 = side.accept();
        Object ans4 = greet.invoke(null, "127.0.0.1", rst.getLocalPort(), new Socket("127.0.0.1", rst.getLocalPort()), hello, client4, new java.util.concurrent.atomic.AtomicLong(), new String[1]);
        chk("máy chủ cắt mọi kiểu: bỏ cuộc và đi thẳng", ans4 == null && WebFrag.direct("127.0.0.1"));
        System.out.println("TỔNG: " + ok + " đúng, " + bad + " sai");
        System.exit(bad == 0 ? 0 : 1);
    }
}
