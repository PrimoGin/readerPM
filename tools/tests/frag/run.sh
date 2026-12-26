#!/bin/sh
# Test of WebFrag's greeting retry (15bi): a server silent after the first greeting must lead to a second
# connection split another way, whose answer reaches the browser. Needs ANDROID_JAR (android-all.jar).
set -e
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
work=$(mktemp -d)
mkdir -p "$work/src/com/sonhoang/pikpakreader" "$work/out"
cp "$repo/app/src/main/java/com/sonhoang/pikpakreader/WebFrag.java" "$work/src/com/sonhoang/pikpakreader/"
cp -r "$here/stub/." "$work/src/"
cp "$here/FragTest.java" "$work/src/com/sonhoang/pikpakreader/"
javac -nowarn -encoding UTF-8 -d "$work/out" -cp "$ANDROID_JAR" $(find "$work/src" -name '*.java')
java -cp "$work/out:$ANDROID_JAR" com.sonhoang.pikpakreader.FragTest
rm -rf "$work"
