#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"

if [ ! -d "$JAVA_HOME" ]; then
  echo "Android Studio JDK not found at $JAVA_HOME"
  exit 1
fi

cd "$SCRIPT_DIR"
APP_URL_PROP=""
if [ -n "${1:-}" ]; then
  APP_URL_PROP="-PappUrl=$1"
fi

echo "Building Kirana Hub APK..."
./gradlew assembleDebug $APP_URL_PROP

APK_PATH="$SCRIPT_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [ -f "$APK_PATH" ]; then
  echo "APK ready: $APK_PATH"
  ls -lh "$APK_PATH"
fi
