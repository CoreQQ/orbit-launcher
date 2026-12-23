set -x
S=shots
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell appops set dev.orbit.launcher REQUEST_INSTALL_PACKAGES allow
adb shell pm disable-user --user 0 com.google.android.tvlauncher
adb shell pm list packages | grep -i launcher
adb shell settings put system time_12_24 24
shot(){ sleep "${2:-1.5}"; adb exec-out screencap -p > $S/$1.png; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.4; done; }
ver(){ adb shell dumpsys package dev.orbit.launcher | grep versionName; }
ver > $S/start1.txt
adb logcat -c
adb shell input keyevent 3; shot 01-update-offered 12
k 19 19 21 21 21; shot 02-focused
k 23; shot 03-downloading 1; shot 04-confirm 12
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml $S/u.xml
P=$(python3 -c "
import re
s=open('shots/u.xml').read()
m=re.search(r'text=\"(?:INSTALL|Install|UPDATE|Update)\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')")
echo "tap $P" >> $S/start1.txt
[ -n "$P" ] && adb shell input tap $P
shot 05-after 25
ver >> $S/start1.txt; adb shell dumpsys activity activities | grep -m1 mResumed >> $S/start1.txt
adb shell input keyevent 3; shot 06-home 8
k 19 19 22 22 22 23; shot 07-settings 2
k 4; k 19 19 22 22 23; shot 08-store 6
adb logcat -d -b crash | grep -A8 "dev.orbit" | tail -40 > $S/log.txt
true
