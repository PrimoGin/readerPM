#!/bin/sh
# Runs the HLS download tests against the fake server.
# Needs a JDK and an Android jar to compile against: ANDROID_JAR=/path/to/android.jar (the SDK's platforms/android-XX)
# or Robolectric's android-all. org.json (the SDK jar holds only stubs of it) and OkHttp, which Gemini.java uses,
# are taken from Maven Central.
set -e
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
work=${TMPDIR:-/tmp}/readerpm-hlstest
mkdir -p "$work/out"
jar=${ANDROID_JAR:-$(ls "$ANDROID_HOME"/platforms/*/android.jar 2>/dev/null | tail -1)}
[ -f "$jar" ] || { echo "Thiếu ANDROID_JAR"; exit 2; }
m=https://repo1.maven.org/maven2
libs=""
for p in org/json/json/20250517/json-20250517.jar com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar \
         com/squareup/okio/okio-jvm/3.7.0/okio-jvm-3.7.0.jar org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24.jar; do
    f="$work/$(basename $p)"
    n=0
    while [ ! -s "$f" ] && [ $n -lt 6 ]; do
        code=$(curl -sSL -o "$f.part" -w '%{http_code}' "$m/$p" || true)
        if [ "$code" = 200 ]; then mv "$f.part" "$f"; else rm -f "$f.part"; n=$((n + 1)); sleep 2; fi
    done
    [ -s "$f" ] || { echo "Không tải được $p"; exit 2; }
    libs="$libs:$f"
done
src="$repo/app/src/main/java/com/sonhoang/pikpakreader"
javac -nowarn -encoding UTF-8 -d "$work/out" -cp "$jar$libs" -sourcepath "$repo/app/src/main/java" -implicit:class \
    "$src/HlsGrab.java" "$src/DlLog.java" "$src/HeardText.java" "$src/RetryRule.java" "$src/SubLook.java" "$src/NameList.java" "$src/Gemini.java" "$here/HlsTest.java"
port=$((18000 + $$ % 1000))
python3 -I "$here/srv.py" $port &
srv=$!
trap 'kill $srv' EXIT
sleep 1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "${libs#:}:$work/out:$jar" com.sonhoang.pikpakreader.HlsTest "http://127.0.0.1:$port"
