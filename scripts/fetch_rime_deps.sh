#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNILIBS_DIR="$REPO_ROOT/app/src/main/jniLibs/arm64-v8a"
CPP_INCLUDE_DIR="$REPO_ROOT/app/src/main/cpp/include"
ASSETS_RIME_DIR="$REPO_ROOT/app/src/main/assets/rime"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

mkdir -p "$JNILIBS_DIR" "$CPP_INCLUDE_DIR" "$ASSETS_RIME_DIR"

echo "1/3 Fetching rime_api.h..."
curl -fsSL -H "User-Agent: KevInput-CI" \
  "https://raw.githubusercontent.com/rime/librime/master/src/rime_api.h" \
  -o "$CPP_INCLUDE_DIR/rime_api.h"

echo "2/3 Fetching standalone arm64-v8a librime_jni.so from osfans/trime..."
TRIME_URL="$(curl -fsSL -H "User-Agent: KevInput-CI" \
  "https://api.github.com/repos/osfans/trime/releases/latest" \
  | python3 -c 'import json, re, sys
data = json.load(sys.stdin)
for a in data.get("assets", []):
    if re.search(r"arm64-v8a.*\.apk$", a["name"]):
        print(a["browser_download_url"])
        break
')"
if [ -z "$TRIME_URL" ]; then
  echo "Failed to resolve arm64-v8a APK from osfans/trime releases" >&2
  exit 1
fi
curl -fsSL -L -H "User-Agent: KevInput-CI" "$TRIME_URL" -o "$TMP_DIR/trime.apk"
unzip -q -o "$TMP_DIR/trime.apk" "lib/arm64-v8a/librime_jni.so" -d "$TMP_DIR/trime"
cp -f "$TMP_DIR/trime/lib/arm64-v8a/librime_jni.so" "$JNILIBS_DIR/librime_jni.so"

echo "3/3 Fetching slim rime-ice assets..."
curl -fsSL -L -H "User-Agent: KevInput-CI" \
  "https://github.com/iDvel/rime-ice/archive/refs/heads/main.zip" \
  -o "$TMP_DIR/rime-ice.zip"
unzip -q -o "$TMP_DIR/rime-ice.zip" -d "$TMP_DIR/rime-ice"
SRC_ROOT="$TMP_DIR/rime-ice/rime-ice-main"

for f in default.yaml rime.lua \
         double_pinyin.schema.yaml double_pinyin_flypy.schema.yaml double_pinyin_mspy.schema.yaml \
         double_pinyin_sogou.schema.yaml double_pinyin_abc.schema.yaml double_pinyin_jiajia.schema.yaml \
         double_pinyin_ziguang.schema.yaml rime_ice.schema.yaml \
         rime_ice.dict.yaml melt_eng.schema.yaml melt_eng.dict.yaml \
         radical_pinyin.schema.yaml radical_pinyin.dict.yaml \
         symbols_v.yaml symbols_caps_v.yaml custom_phrase.txt; do
  if [ -f "$SRC_ROOT/$f" ]; then
    cp -f "$SRC_ROOT/$f" "$ASSETS_RIME_DIR/$f"
  fi
done

for d in cn_dicts en_dicts opencc lua; do
  if [ -d "$SRC_ROOT/$d" ]; then
    rm -rf "$ASSETS_RIME_DIR/$d"
    cp -r "$SRC_ROOT/$d" "$ASSETS_RIME_DIR/$d"
  fi
done

echo "Done! Rime native libraries and assets are ready."
