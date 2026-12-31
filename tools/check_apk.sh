#!/bin/bash
# Tải APK từ release và kiểm: bash tools/check_apk.sh <test|latest> <số bản, vd 4.9.2> ["chuỗi mới cần có" ...]
set -euo pipefail
TAG=$1 VER=$2; shift 2; HERE=$(cd "$(dirname "$0")" && pwd); D=$(mktemp -d); cd "$D"
curl -fsSL -D h -o a.apk "https://github.com/PrimoGin/readerPM-Public-APK/releases/download/$TAG/readerPM-arm64-v8a.apk"
grep -i '^last-modified' h | tail -1; echo "$(stat -c %s a.apk) byte"
unzip -tq a.apk
python3 -I "$HERE/cert.py" a.apk | tee c; grep -q c7506ac4b341 c || { echo "SAI CHỨNG CHỈ"; exit 1; }
unzip -qo a.apk 'classes*.dex' AndroidManifest.xml -d d
python3 -I -c "import sys;b=open('d/AndroidManifest.xml','rb').read();v=sys.argv[1];ok=v.encode('utf-16le') in b or v.encode() in b;print('số bản',v,'đúng' if ok else 'SAI');sys.exit(not ok)" "$VER"
cat d/*.dex > all.dex
for k in "$@"; do grep -aqF -- "$k" all.dex && echo "có: $k" || { echo "THIẾU: $k"; exit 1; }; done
