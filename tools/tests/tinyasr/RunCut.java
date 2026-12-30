package com.sonhoang.pikpakreader;
import java.nio.*; import java.nio.file.*; import java.util.*;
public class RunCut { public static void main(String[] a) throws Exception {
 TinyAsr t=new TinyAsr("/tmp/ta/ja.tzf","/tmp/ta/vad.onnx","ja","",2); double au=0; long w=0,p=0;
 for(int i=0;Files.exists(Paths.get("/tmp/ta/tc/"+i+".f32"));i++){ ByteBuffer b=ByteBuffer.wrap(Files.readAllBytes(Paths.get("/tmp/ta/tc/"+i+".f32"))).order(ByteOrder.LITTLE_ENDIAN); float[] x=new float[b.remaining()/4]; b.asFloatBuffer().get(x); au+=x.length/16000.0;
  long n=System.nanoTime(); String whole=t.hear(x); w+=System.nanoTime()-n; int[] at=TalkCut.cuts(x); List<TalkCut.Part> q=new ArrayList<>(); n=System.nanoTime();
  for(int j=0;j+1<at.length;j++){ int d=at[j+1]-at[j]; if(at.length>2&&(d>48000||j+2<at.length&&d<19200)) System.out.println("X\tmau sai co "+d); String s=t.hear(Arrays.copyOfRange(x,at[j],at[j+1])); if(!s.isEmpty()) q.add(new TalkCut.Part(at[j],at[j+1],s)); } p+=System.nanoTime()-n;
  if(at.length>2&&TalkCut.better(whole,q)){ StringBuilder s=new StringBuilder(); for(TalkCut.Part z:TalkCut.lines(q)) s.append(String.format(Locale.ROOT,"[%.1f-%.1f]",z.from/16000.0,z.to/16000.0)).append(z.text).append(" / "); System.out.println("P\t"+i+"\t"+s);} else System.out.println("W\t"+i+"\t"+whole); }
 System.out.printf(Locale.ROOT,"T\ttieng %.0fs, nghe ca cau %.1fs, nghe mau %.1fs%n",au,w/1e9,p/1e9); t.release(); }}
