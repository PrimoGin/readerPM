#!/bin/bash
# BKAI bkai-gipformer-rs, bản int8 (ĐH Bách khoa Hà Nội, CC BY-NC 4.0): file nguyên gốc, chỉ đổi tên, lên release asr-models.
set -euo pipefail
M=bkai-foundation-models/bkai-gipformer-rs
HAVE=$(gh release view asr-models --repo $REPO --json assets -q '.assets[].name')
mkdir -p /tmp/bkai && cd /tmp/bkai
REV=$(curl -fsSL https://huggingface.co/api/models/$M | python3 -c 'import json,sys; print(json.load(sys.stdin)["sha"])')
echo "bản $REV"
curl -fsSL "https://huggingface.co/api/models/$M/tree/$REV/onnx-int8" > tree.json
get() {   # tên gốc, tên trên release
  if ! echo "$HAVE" | grep -qx "$2"; then
    curl -fsSL --retry 4 -o "$2" "https://huggingface.co/$M/resolve/$REV/onnx-int8/$1"
    python3 - "$1" "$2" <<'P'
import hashlib,json,sys
x=next(t for t in json.load(open('tree.json')) if t['path'].endswith('/'+sys.argv[1])); b=open(sys.argv[2],'rb').read(); h=hashlib.sha256(b).hexdigest()
assert len(b)==x['size'] and x.get('lfs',{}).get('oid',h)==h, sys.argv
print(sys.argv[2],len(b),h,'khớp LFS' if 'lfs' in x else '(không LFS)')
P
    gh release upload asr-models "$2" --repo $REPO
  fi
}
get tokens.txt vi-bkai-tokens.txt
get decoder.onnx vi-bkai-decoder.onnx
get joiner.onnx vi-bkai-joiner.int8.onnx
get encoder.onnx vi-bkai-encoder.int8.onnx
if ! echo "$HAVE" | grep -qx vi-bkai-LICENSE.txt; then
  G=https://raw.githubusercontent.com/bkai-research/bkai-gipformer-rs/4e2eb1ceeb73a647bd0df336229eafec93de76ae
  { echo "bkai-gipformer-rs (int8), Foundation Models Lab, BKAI, Đại học Bách khoa Hà Nội. https://huggingface.co/$M ($REV)"
    echo "CC BY-NC 4.0: chỉ dùng phi thương mại. File giữ nguyên, chỉ đổi tên."; echo; curl -fsSL $G/NOTICE; echo; curl -fsSL $G/LICENSE; } > vi-bkai-LICENSE.txt
  gh release upload asr-models vi-bkai-LICENSE.txt --repo $REPO
fi
