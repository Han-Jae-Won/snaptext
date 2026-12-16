#!/usr/bin/env bash
# Downloads the RapidOCR ONNX models into app/src/main/assets/models/.
# Source: RapidOCR's official model hub (same URLs and SHA256 as rapidocr 3.10 default_models.yaml).
set -euo pipefail
BASE="https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/onnx"
DEST="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets/models"
mkdir -p "$DEST"

fetch() { # name url sha256
  local out="$DEST/$1"
  if [ -f "$out" ] && echo "$3  $out" | sha256sum -c --status; then
    echo "ok (cached) $1"; return
  fi
  curl -fL --retry 3 -o "$out" "$2"
  if [ -n "$3" ]; then echo "$3  $out" | sha256sum -c; fi
}

fetch det.onnx "$BASE/PP-OCRv5/det/ch_PP-OCRv5_det_mobile.onnx" "4d97c44a20d30a81aad087d6a396b08f786c4635742afc391f6621f5c6ae78ae"
fetch cls.onnx "$BASE/PP-OCRv4/cls/ch_ppocr_mobile_v2.0_cls_mobile.onnx" "e47acedf663230f8863ff1ab0e64dd2d82b838fceb5957146dab185a89d6215c"
fetch rec.onnx "$BASE/PP-OCRv5/rec/korean_PP-OCRv5_rec_mobile.onnx" "cd6e2ea50f6943ca7271eb8c56a877a5a90720b7047fe9c41a2e541a25773c9b"
fetch rec_en.onnx "$BASE/PP-OCRv5/rec/en_PP-OCRv5_rec_mobile.onnx" "c3461add59bb4323ecba96a492ab75e06dda42467c9e3d0c18db5d1d21924be8"
ls -la "$DEST"
