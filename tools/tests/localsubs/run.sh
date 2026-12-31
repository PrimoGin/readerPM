#!/bin/bash
# Thư mục phụ đề: không đè file Sơn tự để vào, đổi tên giữ chỉnh sớm/muộn (LocalSubs, SubLook.renamed thật): bash tools/tests/localsubs/run.sh
# Cần org.json: lấy từ $JARS như tools/tests/aisub/run.sh (chạy bài đó trước).
set -e
cd "$(dirname "$0")/../../.."; export LC_ALL=C.UTF-8; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
JARS=${JARS:-/tmp/aisub-jars}; W=$(mktemp -d); P=$W/com/sonhoang/pikpakreader; J=app/src/main/java/com/sonhoang/pikpakreader
mkdir -p $P $W/android/{content,net,os}
echo 'package android.content;import java.util.*;public interface SharedPreferences{String getString(String k,String d);Editor edit();class Editor{Map<String,String> m;public Editor putString(String k,String v){m.put(k,v);return this;}public Editor remove(String k){m.remove(k);return this;}public Editor clear(){m.clear();return this;}public void apply(){}}}' > $W/android/content/SharedPreferences.java
cat > $W/android/content/Context.java <<'X'
package android.content;import java.util.*;
public class Context{public static final int MODE_PRIVATE=0;static Map<String,Map<String,String>> all=new HashMap<>();public Context getApplicationContext(){return this;}
 static class E extends SharedPreferences.Editor{}
 public SharedPreferences getSharedPreferences(String n,int m){Map<String,String> x=all.computeIfAbsent(n,k->new HashMap<>());return new SharedPreferences(){public String getString(String k,String d){return x.getOrDefault(k,d);}public Editor edit(){Editor e=new Editor();try{java.lang.reflect.Field f=Editor.class.getDeclaredField("m");f.setAccessible(true);f.set(e,x);}catch(Exception q){throw new RuntimeException(q);}return e;}};}}
X
echo 'package android.content;public class Intent{public boolean getBooleanExtra(String k,boolean d){return d;}public java.util.ArrayList<String> getStringArrayListExtra(String k){return null;}public Intent putStringArrayListExtra(String k,java.util.ArrayList<String> v){return this;}}' > $W/android/content/Intent.java
echo 'package android.net;public class Uri{public static Uri fromFile(java.io.File f){return new Uri();}}' > $W/android/net/Uri.java
echo 'package android.os;public class Environment{public static String DIRECTORY_DOWNLOADS="D";public static java.io.File getExternalStoragePublicDirectory(String s){return new java.io.File(System.getProperty("dl"));}}' > $W/android/os/Environment.java
python3 - $P $J <<'X'
import sys
P,J=sys.argv[1:]
def cut(f,h):
    s=open(J+'/'+f+'.java',encoding='utf8').read(); i=s.index('    '+h); return s[i:s.index('\n    }\n',i)+7]
w=lambda n,t:open(P+'/'+n+'.java','w',encoding='utf8').write('package com.sonhoang.pikpakreader;import android.content.*;import java.io.*;import java.util.*;import org.json.*;\n'+t)
w('SubLook','class SubLook{static SharedPreferences sp(Context c){return c.getSharedPreferences("s",0);}'+cut('SubLook','static long offset(')+cut('SubLook','static void renamed(')+'static String key(String f,String s){return f+"|"+s;}}')
w('AppDirs','class AppDirs{static File base(Context c){return new File(System.getProperty("own"));}static File keep(Context c,String n){File f=new File(System.getProperty("own"),n+"-k");f.mkdirs();return f;}'+cut('AppDirs','public static void writeAtomic(')+cut('AppDirs','public static void replace(')+'}')
w('AutoSub','class AutoSub{'+cut('AutoSub','static String subLabel(')+'static String langName(String l){return l;}}')
w('PikPakApi','class PikPakApi{static class PFile{String id,name,kind,webContentLink;long size;}}')
w('Library','class Library{static class Entry{String key;List<PikPakApi.PFile> subs;String name(){return "";}}}')
w('AutoSubUi','class AutoSubUi{static ArrayList<String> with(ArrayList<String> a,String b){return new ArrayList<>();}}')
w('SettingsDialog','class SettingsDialog{static void wipe(File f){}}')
X
cp $J/{LocalSubs,JavCode}.java tools/tests/localsubs/T.java $P/
javac -nowarn -encoding UTF-8 -cp "$JARS/json-20240303.jar" -d $W/o $(find $W -name '*.java') 2>&1 | grep -v '^Note' || true
java -Ddl=$W/dl -Down=$W/own -Dstdout.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "$W/o:$JARS/json-20240303.jar" com.sonhoang.pikpakreader.T
