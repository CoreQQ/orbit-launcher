@echo off
rem Installs the newest orbit-launcher-*.apk from this folder and precompiles it
rem Usage: orbit-update.bat [TV_IP]
cd /d "%~dp0"
set "IP=%~1"
if "%IP%"=="" set "IP=192.168.1.9"
set "T=%IP%:5555"
set "ADB=adb"
if exist "%~dp0adb.exe" set "ADB=%~dp0adb.exe"
set "LOG=%~dp0orbit-update-log.txt"
set "APK="
for /f "delims=" %%f in ('dir /b /o-d orbit-launcher-*.apk 2^>nul') do if not defined APK set "APK=%%f"
echo === Orbit update %date% %time% === > "%LOG%"
if not defined APK (
  echo No orbit-launcher-*.apk found >> "%LOG%"
  goto end
)
echo APK: %APK% >> "%LOG%"
"%ADB%" connect %T% >> "%LOG%" 2>&1
"%ADB%" -s %T% wait-for-device
"%ADB%" -s %T% install -r "%APK%" >> "%LOG%" 2>&1
echo Compiling, about a minute...
"%ADB%" -s %T% shell cmd package compile -m speed -f dev.orbit.launcher >> "%LOG%" 2>&1
"%ADB%" -s %T% shell dumpsys package dev.orbit.launcher | findstr versionName >> "%LOG%" 2>&1
"%ADB%" -s %T% shell input keyevent KEYCODE_HOME >> "%LOG%" 2>&1
:end
echo === done === >> "%LOG%"
type "%LOG%"
pause
