#!/usr/bin/env bash
# Installs the APK on an emulator, opens the screens, starts the floating pet and fails on any crash.
set -euo pipefail
PKG=com.kayga.livingpet
mkdir -p shots
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
for S in HOME PET CHAT VOICE GAMES PET_SETTINGS LANGUAGE ANIMATION PRIVACY AI; do
  adb shell am start -W -n $PKG/.MainActivity --es screen $S >/dev/null
  sleep 4
  adb exec-out screencap -p > shots/$S.png
done
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $PKG/.MainActivity --es screen HOME --ez float true >/dev/null
sleep 3
adb shell input keyevent KEYCODE_HOME
sleep 5
adb exec-out screencap -p > shots/FLOATING.png
adb shell dumpsys activity services $PKG | grep -q OverlayService
adb logcat -d > shots/logcat.txt
if grep -A20 "FATAL EXCEPTION" shots/logcat.txt; then echo "The app crashed"; exit 1; fi
