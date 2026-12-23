set -x
S=shots; BT=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -1); PLAT=$(ls -d $ANDROID_HOME/platforms/android-* | sort -V | tail -1)/android.jar
i=0
for spec in "Films:FFE50914:b" "Music:FF1DB954:i" "Player:FFFF8800:i" "Center:FF17B2E7:b" "Browser:FF4285F4:i" "Photos:FFFFC107:i" "Games:FF8E44AD:b" "Files:FF009688:i" "News:FFD32F2F:i" "Weather:FF03A9F4:b" "Radio:FFFF4081:i" "Camera:FF607D8B:i" "Karaoke:FFE91E63:b" "Torrents:FF43A047:i" "Podcasts:FF7E57C2:i" "Sports:FF2E7D32:b" "Remote:FF9E9E9E:i" "Kids:FFFFEB3B:i" "Maps:FF34A853:i" "Clock:FF3F51B5:i" "Notes:FFFF7043:i" "Terminal:FFFFFFFF:i"; do
 IFS=: read n c t <<< "$spec"; i=$((i+1)); d=/tmp/a$i; mkdir -p $d/res/drawable; low=$(echo $n | tr A-Z a-z)
 echo "<vector xmlns:android='http://schemas.android.com/apk/res/android' android:width='96dp' android:height='96dp' android:viewportWidth='96' android:viewportHeight='96'><path android:fillColor='#$c' android:pathData='M48,4a44,44 0,1 1,-1 0z'/><path android:fillColor='#FFFFFFFF' android:pathData='M38,28L70,48L38,68z'/></vector>" > $d/res/drawable/ic.xml
 echo "<vector xmlns:android='http://schemas.android.com/apk/res/android' android:width='320dp' android:height='180dp' android:viewportWidth='320' android:viewportHeight='180'><path android:fillColor='#$c' android:pathData='M0,0h320v180h-320z'/><path android:fillColor='#FFFFFFFF' android:pathData='M135,60L195,90L135,120z'/></vector>" > $d/res/drawable/bn.xml
 B=""; [ $t = b ] && B="android:banner='@drawable/bn'"
 echo "<manifest xmlns:android='http://schemas.android.com/apk/res/android' package='test.$low' android:versionCode='1' android:versionName='1.0'><uses-sdk android:minSdkVersion='24' android:targetSdkVersion='28'/><application android:label='$n' android:icon='@drawable/ic' $B android:hasCode='false'><activity android:name='android.app.Activity'><intent-filter><action android:name='android.intent.action.MAIN'/><category android:name='android.intent.category.LEANBACK_LAUNCHER'/></intent-filter></activity></application></manifest>" > $d/m.xml
 $BT/aapt2 compile --dir $d/res -o $d/r.zip && $BT/aapt2 link -o $d/u.apk -I $PLAT --manifest $d/m.xml $d/r.zip && $BT/apksigner sign --ks keystore/orbit.jks --ks-pass pass:orbitlauncher $d/u.apk && adb install -r $d/u.apk
done
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd package compile -m speed -f dev.orbit.launcher
adb shell settings put system time_12_24 24
shot(){ sleep "${2:-1.5}"; adb exec-out screencap -p > $S/$1.png; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.35; done; }
fav(){ adb shell input keyevent --longpress 23; sleep 1; k 20 23; sleep 0.5; }
adb logcat -c
adb shell am start -W -n dev.orbit.launcher/.MainActivity
shot 01-grid 6
fav; shot 02-fav1
k 20 22; fav; k 22; fav; k 22; fav; k 20; fav; k 22; fav
shot 03-favs
k 20 20; shot 04-deep
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n dev.orbit.launcher/.MainActivity; shot 05-homekey
k 22 22; shot 06-fav3
adb shell input keyevent --longpress 23; sleep 1; k 20 20 23 21 21; shot 07-moving; k 23; shot 08-moved
k 20 22; adb shell input keyevent --longpress 23; sleep 1; k 20 20 23; shot 09-hidden; k 22; shot 10-after-hide
k 23; sleep 2; adb shell dumpsys activity activities | grep -m1 mResumed | tee $S/launched.txt
adb shell input keyevent 4; shot 11-returned 2
adb shell am force-stop dev.orbit.launcher
adb shell am start -W -n dev.orbit.launcher/.MainActivity | tee $S/start2.txt
shot 12-second-start 0.2
adb logcat -d -b crash | tail -60 > $S/log.txt
true
