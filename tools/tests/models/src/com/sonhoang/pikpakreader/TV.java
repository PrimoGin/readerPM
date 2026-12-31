package com.sonhoang.pikpakreader; import java.io.*; import java.nio.file.*;
/** Mô hình tiếng Việt lên bản BKAI bằng ci/models.json thật (31/12/2026). */
public class TV extends T { public static void main(String[] z) throws Exception { ModelPack V=ModelPack.VIET; File d=V.dir(c);
  for(String f:new File("/tmp/mp/old").list()) Files.copy(Paths.get("/tmp/mp/old/"+f),new File(d,f).toPath());
  ok("đang có bản cũ",V.ready(c)&&V.update(c)==null);
  ModelNews.check(c,()->{}); ok("mời BKAI",V.update(c)!=null&&V.update(c).name.equals("BKAI")); System.out.println("  "+ModelNews.waiting(c)+" | "+V.update(c).downloadSize+" | "+V.update(c).note);
  okhttp3.OkHttpClient.cutAfter=2; dl(V); ok("đứt mạng: bản cũ còn dùng được",V.ready(c)&&V.file(c,"encoder.int8.onnx").length()==70876129L);
  okhttp3.OkHttpClient.cutAfter=-1; dl(V); ok("lên BKAI, bản cũ đã dọn",V.version(c).equals("BKAI")&&V.update(c)==null&&!new File(d,"encoder.int8.onnx").exists());
  for(String f:new String[]{"silero_vad.onnx","tokens.txt","decoder.onnx","joiner.int8.onnx","encoder.int8.onnx"}) ok("có "+f,V.file(c,f).isFile());
  V.offer(null); ok("mất danh sách vẫn dùng",V.version(c).equals("BKAI")); System.out.println("  "+V.summary(c)+"\nSAI "+bad); }}
