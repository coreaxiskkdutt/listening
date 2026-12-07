@echo off
setlocal
set PKG=com.kitsumed.shizucallrecorder
set PORT=27641

for /f "tokens=2 delims=:" %%i in ('adb shell pm path %PKG%') do set APK=%%i
if "%APK%"=="" (
  echo App not installed. Build and install the APK first.
  exit /b 1
)

set TOKEN=
for /f "usebackq delims=" %%t in (`adb shell cat /sdcard/Android/data/%PKG%/files/bridge.token 2^>nul`) do set TOKEN=%%t
if "%TOKEN%"=="" echo Warning: bridge token not found - open Listening once, then run this again.

echo Starting privileged ADB recorder (uid 2000) on port %PORT% ...
adb shell "CLASSPATH=%APK% setsid nohup /system/bin/app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder serve %PORT% %TOKEN% </dev/null >/dev/null 2>&1 &"

echo Verifying...
adb shell "CLASSPATH=%APK% /system/bin/app_process /system/bin com.kitsumed.shizucallrecorder.shell.ShellRecorder ping %PORT% %TOKEN%"
endlocal
