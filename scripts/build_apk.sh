#!/usr/bin/env bash
# 构建安卓 APK（检查 JDK / Android SDK，并注入后端地址）
#
# 用法：
#   API_BASE_URL=https://your-domain.com/api/ bash scripts/build_apk.sh
#   bash scripts/build_apk.sh --debug        # 默认就是 debug
#   bash scripts/build_apk.sh --release      # 需要自行配置签名
set -euo pipefail

APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$APP_DIR/android"
BUILD_TYPE="debug"
[[ "${1:-}" == "--release" ]] && BUILD_TYPE="release"

info() { printf '\033[36m[ELEM]\033[0m %s\n' "$*"; }
fail() { printf '\033[31m[ELEM]\033[0m %s\n' "$*" >&2; exit 1; }

API_BASE_URL="${API_BASE_URL:-https://your-domain.com/api/}"
[[ "$API_BASE_URL" == */ ]] || API_BASE_URL="$API_BASE_URL/"

# ---------- JDK ----------
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then
  JAVA_BIN="$JAVA_HOME/bin/java"
else
  JAVA_BIN="$(command -v java || true)"
fi
[[ -n "$JAVA_BIN" ]] || fail "未找到 Java。请安装 JDK 17+（https://adoptium.net/）并设置 JAVA_HOME"
JAVA_VERSION="$("$JAVA_BIN" -version 2>&1 | head -n1)"
info "使用 Java：$JAVA_VERSION"

# ---------- Android SDK ----------
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_DIR" && -f "$ANDROID_DIR/local.properties" ]]; then
  SDK_DIR="$(grep -E '^sdk.dir=' "$ANDROID_DIR/local.properties" | cut -d= -f2- | sed 's#\\\\#/#g')"
fi
if [[ -z "$SDK_DIR" || ! -d "$SDK_DIR" ]]; then
  fail "未找到 Android SDK。请安装 Android Studio 或 cmdline-tools，并设置 ANDROID_HOME（https://developer.android.com/studio#command-line-tools-only）"
fi
info "Android SDK：$SDK_DIR"
[[ -x "$ANDROID_DIR/gradlew" ]] || chmod +x "$ANDROID_DIR/gradlew"

info "后端地址：$API_BASE_URL"
cd "$ANDROID_DIR"
./gradlew "assemble${BUILD_TYPE^}" -PAPI_BASE_URL="$API_BASE_URL"

APK="$ANDROID_DIR/app/build/outputs/apk/$BUILD_TYPE/app-$BUILD_TYPE.apk"
[[ -f "$APK" ]] || fail "构建完成但未找到 APK：$APK"
info "构建成功：$APK"
