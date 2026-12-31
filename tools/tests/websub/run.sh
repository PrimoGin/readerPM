#!/bin/bash
# Bài thử phụ đề của trang web (WebSub), dấu cách phụ đề PikPak (AiSubtitle.gap), lặp đoạn (AbLoop): bash tools/tests/websub/run.sh
set -e
cd "$(dirname "$0")/../../.."
W=$(mktemp -d); export LC_ALL=C.UTF-8
python3 - "$W" <<'P'
import re,sys,os
W=sys.argv[1]; J='app/src/main/java/com/sonhoang/pikpakreader/'; o=W+'/com/sonhoang/pikpakreader/'; os.makedirs(o)
def cut(s,head):    # tới dòng đóng ngoặc thụt lề 4 cách (kiểu viết của app)
    i=s.index(head); return s[i:s.index('\n    }',i)+6]+'\n'
f=open(J+'SubFile.java').read()
parts=[cut(f,'static final class Cue'),re.search(r'private static final Pattern TIME = .*?;\n',f,re.S)[0],re.search(r'private static final Pattern DRAW = .*?;\n',f)[0],re.search(r'private static final Pattern LETTER = .*?;\n',f)[0],re.search(r'private static final String\[\] LETTERS = .*?;\n',f,re.S)[0]]+[cut(f,h) for h in ('static List<Cue> parse(String','private static List<Cue> parseSrt','private static List<Cue> parseAss','private static String words(','static long time(String','private static String clean(','private static String letters(')]
open(o+'SubFile.java','w').write('package com.sonhoang.pikpakreader;import java.util.*;import java.util.regex.*;final class SubFile{'+'\n'.join(parts)+' static String decode(byte[] b){return new String(b,java.nio.charset.StandardCharsets.UTF_8);}}')
a=open(J+'AiSubtitle.java').read()
open(o+'AiSubtitle.java','w').write('package com.sonhoang.pikpakreader;final class AiSubtitle{'+cut(a,'static String gap(')+cut(a,'private static boolean unspaced(')+'}')
open(o+'WebSub.java','w').write(open(J+'WebSub.java').read())
open(o+'AbLoop.java','w').write(open(J+'AbLoop.java').read())
P
D=$W/com/sonhoang/pikpakreader
mkdir -p $W/android/{content,os,view,widget,graphics}
echo 'package android.content;public class Context{public android.content.Res getResources(){return new Res();}}' > $W/android/content/Context.java
echo 'package android.content;public class Res{public static class M{public float density=1;}public M getDisplayMetrics(){return new M();}}' > $W/android/content/Res.java
echo 'package android.os;public class Looper{public static Looper getMainLooper(){return null;}}' > $W/android/os/Looper.java
echo 'package android.os;public class Handler{public static Runnable next;public Handler(Looper l){}public void postDelayed(Runnable r,long t){next=r;}public void removeCallbacks(Runnable r){next=null;}}' > $W/android/os/Handler.java
echo 'package android.os;public class SystemClock{public static long now;public static long elapsedRealtime(){return now;}}' > $W/android/os/SystemClock.java
echo 'package android.view;public class Gravity{public static final int CENTER=1;}' > $W/android/view/Gravity.java
echo 'package android.graphics;public class Typeface{public static final int BOLD=1;}' > $W/android/graphics/Typeface.java
echo 'package android.widget;public class TextView{public interface C{void onClick(Object v);}public String t;public TextView(android.content.Context c){}public void setTextColor(int c){}public void setTextSize(float f){}public void setTypeface(Object o,int s){}public void setGravity(int g){}public void setMinWidth(int i){}public void setMinHeight(int i){}public void setPadding(int a,int b,int c,int d){}public void setBackgroundResource(int r){}public void setContentDescription(String s){}public void setOnClickListener(C c){}public void setText(String s){t=s;}public void setAlpha(float a){}}' > $W/android/widget/TextView.java
echo 'package com.sonhoang.pikpakreader;class R{static class drawable{static int bg_badge_dark;}}' > $D/R.java
echo 'package com.sonhoang.pikpakreader;class MovieActivity{static String time(long t){return t/60000+":"+String.format("%02d",t/1000%60);}}' > $D/MovieActivity.java
echo 'package com.sonhoang.pikpakreader;class AutoSub{static String langName(String l){switch(l){case "en":return "tiếng Anh";case "ja":return "tiếng Nhật";default:return l;}}static String iso2(String s){return s.equalsIgnoreCase("english")?"en":"";}}' > $D/AutoSub.java
echo 'package com.sonhoang.pikpakreader;class LocalSubs{static java.util.List<String> saved=new java.util.ArrayList<>();static Object save(android.content.Context c,String k,String t,String f,byte[] d){saved.add(f);return null;}}' > $D/LocalSubs.java
cat > $D/HlsGrab.java <<'X'
package com.sonhoang.pikpakreader;
class HlsGrab{interface Net{java.net.HttpURLConnection open(String u,long a,long b) throws java.io.IOException;}
 static String resolve(String b,String r){try{return new java.net.URL(new java.net.URL(b),r).toString();}catch(Exception e){return r;}}
 static byte[] readAll(java.io.InputStream i) throws java.io.IOException{return i.readAllBytes();}}
X
echo 'package com.sonhoang.pikpakreader;class HlsProxy{static HlsGrab.Net net(android.content.Context c,String r,String u,String k){return (a,f,l)->{java.net.HttpURLConnection h=(java.net.HttpURLConnection)new java.net.URL(a).openConnection(java.net.Proxy.NO_PROXY);h.setRequestProperty("Referer",r);return h;};}}' > $D/HlsProxy.java
cp tools/tests/websub/T.java $D/
javac -encoding UTF-8 -d $W/o $(find $W -name '*.java')
java -cp $W/o com.sonhoang.pikpakreader.T
