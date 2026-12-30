package com.sonhoang.pikpakreader;
import java.nio.*; import java.nio.file.*;
public class RunTiny {
  static float[] f(String p) throws Exception { ByteBuffer b=ByteBuffer.wrap(Files.readAllBytes(Paths.get(p))).order(ByteOrder.LITTLE_ENDIAN); float[] x=new float[b.remaining()/4]; b.asFloatBuffer().get(x); return x; }
  public static void main(String[] a) throws Exception {
    for (String names : new String[]{"", "ヤンバルクイナ\n気象庁"}) {
      TinyAsr t=new TinyAsr("/tmp/ta/ja.tzf","/tmp/ta/vad.onnx","ja",names,2);
      for (int i=0;i<5;i++) System.out.println(t.hear(f("/tmp/ta/j"+i+".f32")));
      System.out.println("ngan 0,2s ["+t.hear(new float[3200])+"] rong ["+t.hear(new float[0])+"]");
      t.release(); System.out.println("sau dong ["+t.hear(new float[3200])+"]"); }
    TinyAsr v=new TinyAsr("/tmp/ta/vi.tzf","/tmp/ta/vad.onnx","vi","",2);
    for (int i=0;i<4;i++) System.out.println(v.hear(f("/tmp/ta/v"+i+".f32"))); v.release();
    TinyAsr z=new TinyAsr("/tmp/ta/m/zh.tzf","/tmp/ta/vad.onnx","zh","",2); System.out.println(z.hear(f("/tmp/ta/z.f32"))); z.release();
    TinyAsr k=new TinyAsr("/tmp/ta/m/ko.tzf","/tmp/ta/vad.onnx","ko","",2); System.out.println(k.hear(f("/tmp/ta/k.f32"))); k.release();
    TinyAsr e=new TinyAsr("/tmp/ta/m/en-ru-uk.tzf","/tmp/ta/vad.onnx","en","",2); System.out.println(e.hear(f("/tmp/ta/e.f32"))); e.release();
    try { new TinyAsr("/tmp/ta/ja.tzf","/khong/co","ja","",2); } catch (IllegalStateException x) { System.out.println("loi: "+x.getMessage()); }
    long n=0; for (String l: Files.readAllLines(Paths.get("/proc/self/status"))) if (l.startsWith("VmHWM")) System.out.println(l);
  }}
