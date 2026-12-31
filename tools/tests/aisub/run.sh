#!/bin/bash
# Phụ đề AI của PikPak nối lại khi mất kết nối: AiSubtitle.java thật với một máy chủ websocket trên máy.
# bash tools/tests/aisub/run.sh   (tải okhttp, okio, kotlin, mockwebserver, junit, org.json từ Maven Central vào $JARS, mặc định /tmp/aisub-jars)
set -e
cd "$(dirname "$0")/../../.."
export LC_ALL=C.UTF-8; unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
JARS=${JARS:-/tmp/aisub-jars}; mkdir -p "$JARS"; M=https://repo1.maven.org/maven2
for f in com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0 com/squareup/okhttp3/mockwebserver/4.12.0/mockwebserver-4.12.0 com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0 org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24 junit/junit/4.13.2/junit-4.13.2 org/json/json/20240303/json-20240303; do
  [ -s "$JARS/$(basename $f).jar" ] || curl -fsSL --retry 5 --retry-delay 5 --retry-all-errors -o "$JARS/$(basename $f).jar" "$M/$f.jar"; done
W=$(mktemp -d); A=$W/android/os; X=$W/androidx/media3; P=$W/com/sonhoang/pikpakreader
mkdir -p $A $W/androidx/annotation $W/android/view $X/common/util $X/exoplayer/audio $P
echo 'package androidx.annotation;public @interface NonNull{}' > $W/androidx/annotation/NonNull.java
echo 'package androidx.annotation;public @interface OptIn{Class<?>[] markerClass();}' > $W/androidx/annotation/OptIn.java
echo 'package androidx.media3.common.util;public @interface UnstableApi{}' > $X/common/util/UnstableApi.java
echo 'package androidx.media3.common;public class C{public static final int ENCODING_INVALID=0,ENCODING_PCM_16BIT=2;}' > $X/common/C.java
echo 'package androidx.media3.exoplayer.audio;public class TeeAudioProcessor{public interface AudioBufferSink{void flush(int a,int b,int c);void handleBuffer(java.nio.ByteBuffer b);}}' > $X/exoplayer/audio/TeeAudioProcessor.java
echo 'package android.view;public class ViewGroup{}' > $W/android/view/ViewGroup.java
echo 'package android.os;public class Looper{static Looper m=new Looper();public static Looper getMainLooper(){return m;}public static Looper myLooper(){return Thread.currentThread().getName().equals("main-loop")?m:null;}}' > $A/Looper.java
echo 'package android.os;import java.util.concurrent.*;public class Handler{public static ScheduledExecutorService E=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"main-loop");t.setDaemon(true);return t;});volatile int gen;public Handler(Looper l){}public boolean post(Runnable r){return postDelayed(r,0);}public boolean postDelayed(Runnable r,long ms){int g=gen;E.schedule(()->{if(g==gen)try{r.run();}catch(Throwable t){t.printStackTrace();}},ms/10,TimeUnit.MILLISECONDS);return true;}public void removeCallbacksAndMessages(Object o){gen++;}}' > $A/Handler.java
echo 'package com.sonhoang.pikpakreader;import org.json.*;class PikPakApi{static class ApiException extends java.io.IOException{}String url;volatile int asked;JSONObject aiSubtitleNode(String g){asked++;try{return new JSONObject().put("url",url);}catch(Exception e){return null;}}String accessToken(){return "x";}}' > $P/PikPakApi.java
echo 'package com.sonhoang.pikpakreader;class App{interface T<V>{V run() throws Exception;}interface D<V>{void ok(V v);}interface F{void err(Exception e);}static android.os.Handler H=new android.os.Handler(null);static <V> void bg(T<V> t,D<V> d,F f){new Thread(()->{try{V v=t.run();H.post(()->d.ok(v));}catch(Exception e){H.post(()->f.err(e));}}).start();}static String errorText(Exception e){return ""+e.getMessage();}}' > $P/App.java
cp app/src/main/java/com/sonhoang/pikpakreader/{AiSubtitle,SubEngine}.java tools/tests/aisub/T.java $P/
CP=$(ls "$JARS"/*.jar | tr '\n' ':')
javac -nowarn -encoding UTF-8 -cp "$CP" -d $W/o $(find $W -name '*.java')
java -Dstdout.encoding=UTF-8 -cp "$W/o:$CP" com.sonhoang.pikpakreader.T
