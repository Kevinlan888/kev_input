#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNILIBS_DIR="$REPO_ROOT/app/src/main/jniLibs/arm64-v8a"
CPP_INCLUDE_DIR="$REPO_ROOT/app/src/main/cpp/include"
ASSETS_RIME_DIR="$REPO_ROOT/app/src/main/assets/rime"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

mkdir -p "$JNILIBS_DIR" "$CPP_INCLUDE_DIR" "$ASSETS_RIME_DIR"

# Pin to Trime v3.3.13 and its matching librime commit: Trime v3.3.14+ builds
# librime_jni.so with -fvisibility=hidden and --exclude-libs,ALL, which hides
# rime_get_api and breaks linking against libkev_rime_jni.so.
LIBRIME_COMMIT="56737cd29a4d393a104a2098ece3697aa2810465"
TRIME_TAG="v3.3.13"
TRIME_APK_URL="https://github.com/osfans/trime/releases/download/${TRIME_TAG}/com.osfans.trime-v3.3.13-0-gb5cad1a4-arm64-v8a-release.apk"

echo "1/3 Fetching rime_api.h (${LIBRIME_COMMIT:0:8})..."
curl -fsSL -H "User-Agent: KevInput-CI" \
  "https://raw.githubusercontent.com/rime/librime/${LIBRIME_COMMIT}/src/rime_api.h" \
  -o "$CPP_INCLUDE_DIR/rime_api.h"

echo "2/3 Fetching standalone arm64-v8a librime_jni.so from osfans/trime ${TRIME_TAG}..."
curl -fsSL -L -H "User-Agent: KevInput-CI" "$TRIME_APK_URL" -o "$TMP_DIR/trime.apk"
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
