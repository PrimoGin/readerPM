package com.sonhoang.pikpakreader; import java.io.*; import java.nio.file.*; import android.content.Context;
class AppDirs { static File keep(Context c,String n){ File f=new File("/tmp/mp/dev/files",n); f.mkdirs(); return f; } static void replace(File a,File b) throws IOException { Files.move(a.toPath(),b.toPath(),StandardCopyOption.REPLACE_EXISTING);} static void writeAtomic(File f,byte[] b) throws IOException { Files.write(f.toPath(),b);} }
class LocalMt { static void release(){} }
class TinyAsr { static boolean available(){return true;} }
class Updater { static long code=57; static long current(Context c){return code;} }
class PikPakApi { static String readAll(InputStream i) throws IOException { return new String(i.readAllBytes(),"UTF-8"); } }
class App { interface T<V>{V run() throws Exception;} interface D<V>{void on(V v);} interface F{void on(Exception e);} static <V> void bg(T<V> t,D<V> d,F f){ V v; try{v=t.run();}catch(Exception e){f.on(e);return;} d.on(v);} static String humanSize(long n){return n/1000000+" MB";} static String errorText(Exception e){return e.getMessage();} }
