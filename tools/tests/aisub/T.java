package com.sonhoang.pikpakreader;
import java.util.*; import java.util.concurrent.*; import okhttp3.*; import okhttp3.mockwebserver.*;
public class T {
  static final List<WebSocket> in = new CopyOnWriteArrayList<>(); static final List<String> said = new CopyOnWriteArrayList<>(), notes = new CopyOnWriteArrayList<>();
  static volatile String shown = ""; static volatile long pos;
  static int bad; static void ok(String w, boolean b) { if (!b) bad++; System.out.println((b ? "PASS " : "FAIL ") + w); }
  static boolean until(BooleanSupplier c) throws Exception { for (int i = 0; i < 300; i++) { if (c.get()) return true; Thread.sleep(10); } return false; }
  interface BooleanSupplier { boolean get(); }
  static void ui(Runnable r) throws Exception { android.os.Handler.E.submit(r).get(); }
  static long starts() { return said.stream().filter(s -> s.contains("\"start\"")).count(); }
  static AiSubtitle a;
  static void sound() { a.feed(new short[3200], 3200, 1000); }
  static WebSocket last() { return in.get(in.size() - 1); }
  /** Đứt mạng: bên máy khách nhận lỗi. */
  static void cut() throws Exception { java.lang.reflect.Field f = AiSubtitle.class.getDeclaredField("ws"); f.setAccessible(true); ((WebSocket) f.get(a)).cancel(); }
  static void open(MockWebServer s, PikPakApi api) throws Exception {
    in.clear(); said.clear(); notes.clear(); api.asked = 0;
    a = new AiSubtitle(api, new AiSubtitle.View() {
      public void show(String t) { shown = t; } public void show(String t, String o) { } public void note(String m) { notes.add(m); } public void hold(boolean p) { }
      public android.view.ViewGroup overlay() { return null; } public long position() { return pos; } }, "f", "g", "m", "vi");
    ui(() -> a.connect(api.aiSubtitleNode("g"), "x"));
    until(() -> in.size() == 1); Thread.sleep(80); sound(); until(() -> starts() == 1);
  }
  public static void main(String[] z) { try { run(); } catch (Throwable t) { t.printStackTrace(); System.exit(1); } }
  static void run() throws Exception {
    MockWebServer s = new MockWebServer(); boolean[] refuse = {false};
    s.setDispatcher(new okhttp3.mockwebserver.Dispatcher() { public MockResponse dispatch(RecordedRequest r) {
      if (refuse[0]) return new MockResponse().setResponseCode(403);
      return new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
        public void onOpen(WebSocket w, Response r2) { in.add(w); } public void onMessage(WebSocket w, String t) { said.add(t); }
        public void onClosing(WebSocket w, int c, String y) { w.close(1000, null); } }); } });
    s.start(); PikPakApi api = new PikPakApi(); api.url = s.url("/").toString();
    open(s, api); ok("bật được", in.size() == 1 && starts() == 1);
    last().close(1000, "bye"); ok("máy chủ đóng: tự nối lại", until(() -> in.size() == 2)); Thread.sleep(80); sound(); ok("và gửi tiếng tiếp", until(() -> starts() == 2)); ok("chưa làm phiền", notes.isEmpty());
    last().send("{\"type\":\"stop\"}"); ok("máy chủ báo dừng: tự nối lại", until(() -> in.size() == 3)); Thread.sleep(300); ok("chỉ nối một lần", in.size() == 3);
    Thread.sleep(80); sound(); until(() -> starts() == 3);
    ui(a::pause); cut(); Thread.sleep(400); ok("đang dừng phim: chưa nối", in.size() == 3);
    ui(a::resume); ok("phát tiếp: nối lại", until(() -> in.size() == 4)); Thread.sleep(80); sound(); ok("và có tiếng gửi đi ngay", until(() -> starts() == 4));
    // mất kết nối, phát tiếp trước khi nối xong
    cut(); Thread.sleep(30); ui(a::pause); ui(a::resume); ok("dừng rồi phát lúc đang nối lại", until(() -> in.size() == 5)); Thread.sleep(400); ok("không nối hai lần", in.size() == 5); sound(); ok("vẫn gửi tiếng", until(() -> starts() == 5));
    // sớm, muộn
    pos = 2000; last().send("{\"type\":\"tokens\",\"tokens\":[{\"text\":\"chào.\",\"start_ms\":1500,\"end_ms\":2500,\"is_final\":true}]}"); ok("chữ hiện đúng giờ", until(() -> shown.equals("chào.")));
    ui(() -> a.setOffset(3000)); ok("muộn 3 giây: chưa hiện", shown.isEmpty()); pos = 5000; ok("tới giờ thì hiện", until(() -> shown.equals("chào.")));
    ui(() -> a.setOffset(0)); ok("về gốc: đã qua", until(() -> shown.isEmpty()));
    ui(a::close); Thread.sleep(300); ok("tắt thì thôi", in.size() == 5);
    open(s, api); for (int i = 0; i < 8; i++) { int n = in.size(); last().close(1000, ""); if (!until(() -> in.size() > n)) break; }
    ok("đóng mãi thì thôi và báo một lần", in.size() == 6 && notes.size() == 1); System.out.println(notes); ui(a::close);
    open(s, api); for (int i = 0; i < 8; i++) { int n = in.size(); last().send("{\"type\":\"tokens\",\"tokens\":[{\"text\":\"a\",\"start_ms\":0,\"end_ms\":10}]}"); Thread.sleep(40); last().close(1000, ""); if (!until(() -> in.size() > n)) break; }
    ok("có chữ giữa các lần thì nối mãi", in.size() == 9 && notes.isEmpty()); ui(a::close);
    open(s, api); refuse[0] = true; last().close(1000, ""); until(() -> !notes.isEmpty()); Thread.sleep(300); ok("403 thì thôi", notes.size() == 1 && notes.get(0).contains("403")); ui(a::close);
    System.out.println("SAI: " + bad); System.exit(bad > 0 ? 1 : 0);
  }
}
