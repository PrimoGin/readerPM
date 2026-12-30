package com.sonhoang.pikpakreader; import java.io.*; import java.nio.file.*; import java.util.*; import android.content.Context;
public class T { static int bad; static Context c=new Context(); static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w);} 
 static void dl(ModelPack m) throws Exception { String[] e={null}; boolean[] d={false}; ModelPack.Listener l=(g,t,done,err)->{ if(done) d[0]=true; if(err!=null) e[0]=err;}; m.listen(l); m.download(c); while(m.downloading()) Thread.sleep(50); Thread.sleep(100); m.unlisten(l); System.out.println("  done="+d[0]+" err="+e[0]); }
 static String tree() throws Exception { StringBuilder b=new StringBuilder(); try(var s=Files.walk(Paths.get("/tmp/mp/dev/files/models/haas"))){ s.filter(Files::isRegularFile).sorted().forEach(p->b.append(p.toString().replace("/tmp/mp/dev/files/models/haas/","")).append(' ')); } return b.toString(); }
 public static void main(String[] z) throws Exception { ModelPack H=ModelPack.HAAS; File d=H.dir(c); String V="/tmp/models/sherpa-onnx-nemo-haas-ja-v1.0-int8/";
  ok("chưa có gì",!H.ready(c)&&H.update(c)==null&&H.version(c).isEmpty()); System.out.println(H.summary(c));
  for(String f:new String[]{"tokens.txt","decoder.int8.onnx","joiner.int8.onnx","encoder.int8.onnx"}) Files.copy(Paths.get(V+f),new File(d,f).toPath());
  ok("có v1.0: vẫn dùng được",H.ready(c)&&H.version(c).equals("v1.0")&&H.file(c,"encoder.int8.onnx").isFile()&&!H.file(c,"encoder.int4.onnx").isFile());
  ok("báo có v1.5",H.update(c)!=null&&ModelNews.waiting(c).equals("Haas-ja v1.5")); System.out.println(H.summary(c)+" | "+ModelNews.waiting(c));
  okhttp3.OkHttpClient.cutAfter=3; dl(H); ok("đứt mạng: bản cũ còn nguyên",H.version(c).equals("v1.0")&&H.update(c)!=null); System.out.println(H.summary(c)+"\n  "+tree());
  okhttp3.OkHttpClient.cutAfter=-1; dl(H); ok("lên v1.5, dọn v1.0",H.version(c).equals("v1.5")&&H.update(c)==null&&ModelNews.waiting(c).isEmpty()&&!new File(d,"encoder.int8.onnx").exists()&&H.file(c,"encoder.int4.weights").length()==346660864L&&H.file(c,"silero_vad.onnx").isFile()); System.out.println(H.summary(c)+"\n  "+tree());
  // bản mới từ danh sách
  byte[] x="thu".getBytes(); Files.write(Paths.get("/tmp/mp/srv/haas-x.bin"),x); String sha=""; for(byte q:java.security.MessageDigest.getInstance("SHA-256").digest(x)) sha+=String.format("%02x",q&255);
  String part="{\"asset\":\"haas-x.bin\",\"local\":\"encoder.int4.onnx\",\"size\":3,\"sha256\":\""+sha+"\"}";
  Files.writeString(Paths.get("/tmp/mp/srv/models.json"),"{\"v\":1,\"packs\":{\"haas\":{\"n\":3,\"name\":\"v1.6\",\"app\":58,\"size\":\"3 B\",\"parts\":["+part+"]}}}");
  boolean[] ch={false}; ModelNews.check(c,()->ch[0]=true); ok("app cũ hơn mức cần: không mời",ch[0]&&H.update(c)==null);
  Updater.code=58; c.getSharedPreferences("",0).edit().putLong("at",0).putString("json","").apply(); ModelNews.check(c,()->{}); ok("đủ mức: mời v1.6",H.update(c)!=null&&H.update(c).name.equals("v1.6"));
  dl(H); ok("lên v1.6 từ danh sách",H.version(c).equals("v1.6")); System.out.println("  "+tree());
  H.offer(null); ok("danh sách mất tên v1.6: vẫn dùng",H.ready(c)&&H.version(c).equals("v1.6")&&H.update(c)==null);
  ok("mục sai bị bỏ",ModelNews.edition(new org.json.JSONObject("{\"n\":4,\"name\":\"v2\",\"parts\":["+part.replace("encoder.int4.onnx","../x")+"]}"))==null);
  H.delete(c); ok("xoá sạch",!H.ready(c)&&H.onDisk(c)==0);
  System.out.println("SAI "+bad); }}
