#!/usr/bin/env bash
set -e

PKG="com.kitsumed.shizucallrecorder"
APK="app/build/outputs/apk/debug/app-debug.apk"

ADB="${ADB:-adb}"
if ! command -v "$ADB" >/dev/null 2>&1; then
  ADB="$(cd "$(dirname "$0")/../platform-tools" && pwd)/adb"
fi

echo "Installing $APK ..."
"$ADB" install -r -g "$APK"

echo "Whitelisting $PKG from battery optimisation ..."
"$ADB" shell dumpsys deviceidle whitelist +"$PKG"

echo "Launching $PKG/.MainActivity ..."
"$ADB" shell am start -n "$PKG"/.MainActivity
