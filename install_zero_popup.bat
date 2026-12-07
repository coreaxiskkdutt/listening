@echo off
setlocal
set PKG=com.kitsumed.shizucallrecorder
set APK=app\build\outputs\apk\debug\app-debug.apk

set ADB=adb
where adb >nul 2>nul
if errorlevel 1 set ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe

echo Installing %APK% ...
%ADB% install -r -g %APK%
if errorlevel 1 goto :fail

echo Whitelisting %PKG% from battery optimisation ...
%ADB% shell dumpsys deviceidle whitelist +%PKG%

echo Launching %PKG%/.MainActivity ...
%ADB% shell am start -n %PKG%/.MainActivity
goto :end

:fail
echo Installation failed.
exit /b 1

:end
endlocal
