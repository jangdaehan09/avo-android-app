#!/bin/bash
# Installs the APK, opens screens in every theme, and saves screenshots plus any crash log.
set -x
mkdir -p shots
adb install -r apk/*.apk
PKG=app.avo.debug
shot() { # name route theme wait
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.avo.MainActivity --es route "$2" --es theme "$3" > /dev/null
  sleep "${4:-6}"
  adb exec-out screencap -p > "shots/$1.png"
}
adb logcat -c
for th in graphite white stone midnight christmas halloween summer spring autumn nature cyber retro luxury fracture; do
  shot "home-$th" home $th 9
done
for r in onboarding login otp new agents agent history projects memory voice settings themes studio usage newchat inbox; do
  shot "$r" $r midnight 5
done
shot fullscale fullscale midnight 9
adb logcat -d -b crash > shots/crash.txt
adb logcat -d | grep -E "AndroidRuntime|app.avo|FATAL" | tail -300 > shots/log.txt
ls -la shots
