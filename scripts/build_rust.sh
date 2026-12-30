#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE_DIR="$ROOT_DIR/cad_core"
JNI_OUT="$ROOT_DIR/app/src/main/jniLibs"
KT_OUT="$ROOT_DIR/app/src/main/java"
PROFILE="${1:-release}"

export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  LATEST_NDK="$(ls -1d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -z "$LATEST_NDK" ]]; then
    echo "ERROR: Android NDK not found under $ANDROID_HOME/ndk" >&2
    exit 1
  fi
  export ANDROID_NDK_HOME="$LATEST_NDK"
fi

echo "==> Building cad_core for arm64-v8a ($PROFILE) using NDK: $ANDROID_NDK_HOME"
mkdir -p "$JNI_OUT" "$KT_OUT"

CARGO_FLAGS=()
TARGET_SUBDIR="debug"
if [[ "$PROFILE" == "release" ]]; then
  CARGO_FLAGS+=(--release)
  TARGET_SUBDIR="release"
fi

(
  cd "$ROOT_DIR"
  cargo ndk -t arm64-v8a --platform 29 -o "$JNI_OUT" build -p cad_core "${CARGO_FLAGS[@]}"
)

HOST_SO_PATH="$ROOT_DIR/target/debug/libcad_core.so"
echo "==> Building unstripped host cdylib for UniFFI metadata extraction"
(
  cd "$ROOT_DIR"
  cargo build -p cad_core --lib
)
echo "==> Generating UniFFI Kotlin bindings from $HOST_SO_PATH"
(
  cd "$ROOT_DIR"
  cargo run -p cad_core --features bindgen-cli --bin uniffi-bindgen -- generate \
    --library "$HOST_SO_PATH" \
    --language kotlin \
    --out-dir "$KT_OUT" \
    --config "$CORE_DIR/uniffi.toml"
)

echo "==> Done:"
ls -lh "$JNI_OUT/arm64-v8a/libcad_core.so"
find "$KT_OUT/com/s25cad/core" -maxdepth 2 -type f 2>/dev/null || true
