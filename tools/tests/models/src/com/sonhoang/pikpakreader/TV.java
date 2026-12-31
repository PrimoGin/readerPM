package com.sonhoang.pikpakreader; import java.io.*; import java.nio.file.*;
/** Mô hình tiếng Việt lên bản BKAI bằng ci/models.json thật (31/12/2026). */
public class TV extends T { public static void main(String[] z) throws Exception { ModelPack V=ModelPack.VIET; File d=V.dir(c);
  for(String f:new File("/tmp/mp/old").list()) Files.copy(Paths.get("/tmp/mp/old/"+f),new File(d,f).toPath());
  ok("đang có bản cũ",V.ready(c)&&V.update(c)==null);
  c.getSharedPreferences("",0).edit().putLong("at",System.currentTimeMillis()).apply(); boolean[] h={false,false,false};
  ModelNews.check(c,()->h[0]=true); ok("vừa hỏi: mở app không hỏi lại",!h[0]&&V.update(c)==null);
  ModelNews.ask(c,(o,n)->{h[1]=o;h[2]=n;}); ok("mở trang là hỏi ngay",h[1]&&h[2]);
  ModelNews.ask(c,(o,n)->{h[1]=o;h[2]=n;}); ok("hỏi lại: không có gì khác",h[1]&&!h[2]);
  String told=ModelNews.tell(c); ok("nhắc một lần",told!=null&&told.contains("BKAI")&&ModelNews.tell(c)==null); System.out.println("  "+told);
  Files.move(Paths.get("/tmp/mp/srv/models.json"),Paths.get("/tmp/mp/srv/x")); 
  ok("mời BKAI",V.update(c)!=null&&V.update(c).name.equals("BKAI")); System.out.println("  "+ModelNews.waiting(c)+" | "+V.update(c).downloadSize+" | "+V.update(c).note);
  okhttp3.OkHttpClient.cutAfter=2; dl(V); ok("đứt mạng: bản cũ còn dùng được",V.ready(c)&&V.file(c,"encoder.int8.onnx").length()==70876129L);
  okhttp3.OkHttpClient.cutAfter=-1; dl(V); ok("lên BKAI, bản cũ đã dọn",V.version(c).equals("BKAI")&&V.update(c)==null&&!new File(d,"encoder.int8.onnx").exists());
  for(String f:new String[]{"silero_vad.onnx","tokens.txt","decoder.onnx","joiner.int8.onnx","encoder.int8.onnx"}) ok("có "+f,V.file(c,f).isFile());
  V.offer(null); ok("mất danh sách vẫn dùng",V.version(c).equals("BKAI")); System.out.println("  "+V.summary(c)+"\nSAI "+bad); }}
