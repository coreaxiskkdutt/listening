#!/usr/bin/env bash
set -e

PKG="com.kitsumed.shizucallrecorder"
PORT=27641
ADB="${ADB:-adb}"

APK="$($ADB shell pm path "$PKG" | head -1 | sed 's/^package://')"
if [ -z "$APK" ]; then
  echo "App not installed. Build and install the APK first." >&2
  exit 1
fi

TOKEN="$($ADB shell cat "/sdcard/Android/data/$PKG/files/bridge.token" 2>/dev/null | tr -d '\r\n')"
if [ -z "$TOKEN" ]; then
  echo "Warning: bridge token not found - open Listening once, then run this again." >&2
fi

echo "Starting privileged ADB recorder (uid 2000) on port $PORT ..."
$ADB shell "CLASSPATH=$APK setsid nohup /system/bin/app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder serve $PORT $TOKEN </dev/null >/dev/null 2>&1 &"

echo "Verifying..."
$ADB shell "CLASSPATH=$APK /system/bin/app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder ping $PORT $TOKEN"
