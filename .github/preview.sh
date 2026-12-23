set -x
S=shots
adb install -r st.apk || true
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m speed -f dev.orbit.launcher | tee $S/compile.txt
adb shell settings put system time_12_24 24
shot(){ sleep "${2:-1.5}"; adb exec-out screencap -p > $S/$1.png; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.35; done; }
adb logcat -c
adb shell am start -W -n dev.orbit.launcher/.MainActivity | tee $S/start1.txt
shot 01-home 5
k 22; shot 02-right
k 20 20; shot 03-down
k 20 20; shot 04-deep
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n dev.orbit.launcher/.MainActivity; shot 05-homekey
adb shell input keyevent --longpress 23; shot 06-menu
k 4; shot 07-menu-closed
k 19 22 22 23; shot 08-settings 2
k 23 23; shot 09-theme 2
k 4; shot 10-back-home 2
k 19 22 23; shot 11-install 3
k 4
adb shell dumpsys gfxinfo dev.orbit.launcher reset >/dev/null
for i in 1 2 3; do k 20 20 22 22 20 19 19 19; done
adb shell dumpsys gfxinfo dev.orbit.launcher | head -30 > $S/gfx.txt
adb shell am force-stop dev.orbit.launcher
adb shell am start -W -n dev.orbit.launcher/.MainActivity | tee $S/start2.txt
shot 12-second-start 0.3
adb logcat -d | grep -E "AndroidRuntime|FATAL|dev.orbit" | tail -80 > $S/log.txt
true
