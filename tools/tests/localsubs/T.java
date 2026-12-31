package com.sonhoang.pikpakreader;
import android.content.Context; import java.io.File; import java.nio.file.*;
public class T {
  static int bad; static void ok(String w, boolean b) { if (!b) bad++; System.out.println((b ? "PASS " : "FAIL ") + w); }
  static Context c = new Context();
  static String save(String key, String title, String name, String data) throws Exception { return LocalSubs.save(c, key, title, name, data.getBytes("UTF-8")).name; }
  static String read(String n) throws Exception { return new String(Files.readAllBytes(new File(LocalSubs.dir(c), n).toPath()), "UTF-8"); }
  static void put(String n, String data) throws Exception { Files.write(new File(LocalSubs.dir(c), n).toPath(), data.getBytes("UTF-8")); }
  public static void main(String[] a) throws Exception {
    ok("lưu mới", save(null, "Phim A", "Phim A.vi.srt", "một").equals("Phim A.vi.srt"));
    ok("lưu lại thì đè file của app", save(null, "Phim A", "Phim A.vi.srt", "hai").equals("Phim A.vi.srt") && read("Phim A.vi.srt").equals("hai"));
    put("Phim A.vi.srt", "Sơn sửa tay");
    ok("file Sơn sửa tay: không đè", save(null, "Phim A", "Phim A.vi.srt", "ba").equals("Phim A.vi (2).srt") && read("Phim A.vi.srt").equals("Sơn sửa tay"));
    ok("lần nữa: đè bản (2), không ra (3)", save(null, "Phim A", "Phim A.vi.srt", "bốn").equals("Phim A.vi (2).srt") && read("Phim A.vi (2).srt").equals("bốn"));
    put("ABC-123.srt", "tự chép"); ok("file tự chép có mã phim: không đè", save(null, "ABC-123", "ABC-123.srt", "tải về").equals("ABC-123 (2).srt") && read("ABC-123.srt").equals("tự chép"));
    put("Phim B.srt", "giống"); ok("cùng nội dung: không ra bản thứ hai", save(null, "Phim B", "Phim B.srt", "giống").equals("Phim B.srt") && save(null, "Phim B", "Phim B.srt", "khác").equals("Phim B (2).srt"));
    put("la.srt", "x"); LocalSubs.tie(c, "la.srt", "k1", "Phim C"); ok("file gắn tay với phim: không đè", save("k1", "Phim C", "la.srt", "y").equals("la (2).srt") && read("la.srt").equals("x"));
    put("Phim D.ai.sensevoice.vi.srt", "cũ"); ok("file AI từ lần cài trước: ghi lại đúng tên", save(null, "Phim D", "Phim D.ai.sensevoice.vi.srt", "mới").equals("Phim D.ai.sensevoice.vi.srt"));
    c.getSharedPreferences("sub_notes", 0).edit().putString("Phim E.srt", "t:phim e"); put("Phim E.srt", "bản trước"); ok("file app lưu từ bản cũ: vẫn đè", save(null, "Phim E", "Phim E.srt", "mới").equals("Phim E.srt"));
    ok("phim khác trùng tên: có số", save("k9", "Khác", "Phim E.srt", "z").equals("Phim E (2).srt"));
    c.getSharedPreferences("s", 0).edit().putString("offsets", "{\"f1|file:Phim E.srt\":{\"ms\":1500,\"at\":1},\"f2|file:Phim E.srt\":{\"ms\":-500,\"at\":2},\"f1|file:X Phim E.srt\":{\"ms\":7,\"at\":3}}");
    File r = LocalSubs.rename(c, new File(LocalSubs.dir(c), "Phim E.srt"), "Tên mới");
    ok("đổi tên: sớm muộn theo cùng", r != null && SubLook.offset(c, "f1|file:Tên mới.srt") == 1500 && SubLook.offset(c, "f2|file:Tên mới.srt") == -500 && SubLook.offset(c, "f1|file:Phim E.srt") == 0 && SubLook.offset(c, "f1|file:X Phim E.srt") == 7);
    ok("đổi tên: vẫn của phim đó, app không đè", LocalSubs.list(c, null, "Phim E").stream().anyMatch(f -> f.name.equals("Tên mới.srt")) && save(null, "Phim E", "Tên mới.srt", "q").equals("Tên mới (2).srt"));
    ok("không để lại file tạm", LocalSubs.dir(c).list((d, n) -> n.endsWith(".tmp")).length == 0);
    System.out.println("SAI: " + bad); if (bad > 0) System.exit(1);
  }
}
