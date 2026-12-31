# Hy-MT3: một câu mô hình không làm nổi thì để tiếng gốc, mô hình hỏng thật thì báo lỗi (LocalMt.java thật, bộ sinh chữ giả).
import os,re,subprocess,tempfile
J=os.path.join(os.path.dirname(os.path.abspath(__file__)),'../../../app/src/main/java/com/sonhoang/pikpakreader/')
s=open(J+'LocalMt.java',encoding='utf8').read()
s=re.sub(r'private static native byte\[\] nGenerate\((.*?)\);',r'private static byte[] nGenerate(\1) { return T.gen(new String(prompt, StandardCharsets.UTF_8)); }',s,flags=re.S)
s=s.replace('System.loadLibrary("readerpm_llama");','').replace('private static native long nInit(String path, int nCtx, int threads);','private static long nInit(String path, int nCtx, int threads) { return 1; }')
d=tempfile.mkdtemp(); os.makedirs(d+'/android/content')
open(d+'/android/content/Context.java','w').write('package android.content;public class Context{public static final int MODE_PRIVATE=0;public SharedPreferences getSharedPreferences(String n,int m){return null;}}')
open(d+'/android/content/SharedPreferences.java','w').write('package android.content;public interface SharedPreferences{String getString(String a,String b);E edit();interface E{E putString(String a,String b);void apply();}}')
open(d+'/LocalMt.java','w',encoding='utf8').write(s)
open(d+'/T.java','w',encoding='utf8').write('''package com.sonhoang.pikpakreader; import java.util.*;
class Gemini { static class Item { String text,done; } } class NameList { static class Name{} static String terms(List<Name> n,String t,boolean z){return "";} }
class CrashLog { static void mark(Object c,String s){} static void done(Object c){} }
class ModelPack { static ModelPack HYMT=new ModelPack(); boolean ready(Object c){return true;} java.io.File file(Object c,String n){return new java.io.File(n);} }
public class T {
 static boolean dead; static int calls;
 static byte[] gen(String p){ calls++; if(dead||p.contains("POISON")) return null; return "xin chào".getBytes(java.nio.charset.StandardCharsets.UTF_8); }
 static int bad; static void ok(String w,boolean b){ if(!b)bad++; System.out.println((b?"PASS ":"FAIL ")+w); }
 static String[] tr(String... l) throws Exception { return LocalMt.translate(null,null,Arrays.asList(l),Arrays.asList(),"vi",null,()->false); }
 public static void main(String[] z) throws Exception {
  String[] r=tr("good morning","POISON line","see you"); ok("câu hỏng để tiếng gốc, câu khác vẫn dịch",r[0].equals("xin chào")&&r[1].equals("")&&r[2].equals("xin chào"));
  dead=true; boolean t=false; try{ tr("good morning"); }catch(java.io.IOException e){ t=true; } ok("mô hình hỏng: báo lỗi, không bỏ câu",t);
  System.out.println("SAI: "+bad); System.exit(bad>0?1:0);
 }}''')
subprocess.run(['javac','-nowarn','-encoding','UTF-8','-d',d+'/o']+[os.path.join(a,f) for a,_,fs in os.walk(d) for f in fs if f.endswith('.java')],check=True)
subprocess.run(['java','-Dstdout.encoding=UTF-8','-cp',d+'/o','com.sonhoang.pikpakreader.T'],check=True)
