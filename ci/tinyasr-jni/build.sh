#!/bin/bash
# Dựng libreaderpm_tinyasr.so: TinyASR của Telegram (github.com/dkaraush/tinyasr, Apache-2.0) + cầu JNI.
#   build.sh <thư mục nguồn tinyasr> <thư mục ra> android|host
set -euo pipefail
SRC=$1; OUT=$2; FOR=$3
HERE=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$OUT"
# App đã cắt câu bằng bộ dò giọng của mình. Bộ dò của TinyASR bỏ mất câu ngắn khi có tạp âm
# (đo 30/12/2026, 5 câu, ồn 5 dB: sai 15,5% -> 6,9%), nên cho nó coi mọi chỗ đều là lời nói.
grep -q 'parse_prob("vad_on")?.unwrap_or(0.5)' "$SRC/src/model.rs"
sed -i 's/parse_prob("vad_on")?.unwrap_or(0.5)/parse_prob("vad_on")?.unwrap_or(0.0)/; s/vad_on \* 0.7 } else { 0.35 }/vad_on * 0.7 } else { 0.0 }/' "$SRC/src/model.rs"
grep -q 'vad_on \* 0.7 } else { 0.0 }' "$SRC/src/model.rs"
cd "$SRC"
if [ "$FOR" = android ]; then
  rustup target add aarch64-linux-android
  cargo build --release --features c-api --target aarch64-linux-android
  A=target/aarch64-linux-android/release/libtinyasr.a
  CC=$ANDROID_NDK_LATEST_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang
  EXTRA="-Wl,-z,max-page-size=16384"
else
  cargo build --release --features c-api
  A=target/release/libtinyasr.a
  CC=gcc
  EXTRA="-I$JAVA_HOME/include -I$JAVA_HOME/include/linux -lpthread"
fi
$CC -O2 -fPIC -shared -Wall -Iinclude -o "$OUT/libreaderpm_tinyasr.so" "$HERE/tinyasr_jni.c" "$A" \
    -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,--no-undefined -s $EXTRA -lm -ldl
cp LICENSE "$OUT/LICENSE"
ls -la "$OUT"
