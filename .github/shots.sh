#!/bin/bash
# Installs the APK, opens screens in every theme, and saves screenshots plus any crash log.
set -x
mkdir -p shots
adb install -r apk/*.apk
PKG=app.avo.debug
# let the slow software-rendered emulator settle, then clear any system dialog
sleep 40
adb shell input keyevent KEYCODE_HOME; adb shell input keyevent KEYCODE_BACK
adb shell settings put global window_animation_scale 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell pm grant $PKG android.permission.RECORD_AUDIO 2>/dev/null
alive() { adb get-state 2>/dev/null | grep -q device; }
shot() { # name route theme wait
  alive || { echo "EMULATOR GONE before $1" >> shots/focus.txt; return; }
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.avo.MainActivity --es route "$2" --es theme "$3" > /dev/null
  sleep "${4:-10}"
  adb shell dumpsys window | grep -E "mCurrentFocus" >> shots/focus.txt
  adb exec-out screencap -p > "shots/$1.png"
  alive || echo "EMULATOR DIED during $1" >> shots/focus.txt
}
adb logcat -c
# --- diagnosis: is it the app or the emulator? ---
diag() { sleep "$2"; if alive; then echo "DIAG ALIVE after $1" >> shots/focus.txt; else echo "DIAG DEAD after $1" >> shots/focus.txt; fi; }
curl -sL -o /tmp/old.apk https://github.com/jangdaehan09/avo-android-app/releases/download/build-28/app-debug.apk || true
if [ -s /tmp/old.apk ]; then
  adb install -r -d /tmp/old.apk
  adb shell am start -n $PKG/app.avo.MainActivity --es route home --es theme graphite > /dev/null; diag old-graphite-home 60
  adb exec-out screencap -p > shots/diag-old.png
  adb install -r -d apk/*.apk
fi
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.avo.MainActivity --es route settings --es theme midnight > /dev/null; diag new-settings-midnight 25
adb exec-out screencap -p > shots/diag-settings.png
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.avo.MainActivity --es route home --es theme midnight > /dev/null; diag new-home-midnight 45
adb exec-out screencap -p > shots/diag-home-midnight.png
# ---
for th in graphite white stone midnight christmas halloween summer spring autumn nature cyber retro luxury fracture; do
  shot "home-$th" home $th 14
done
for r in onboarding login otp new agents agent history projects memory voice settings themes studio usage newchat inbox newwork tools; do
  shot "$r" $r midnight 10
done
# the other screens in the default graphite glass, and two in a light theme
for r in login otp new agents agent history memory settings usage newchat newwork; do
  shot "$r-graphite" $r graphite 10
done
for r in settings agent; do
  shot "$r-white" $r white 10
done
shot fullscale fullscale midnight 9
sleep 14; adb exec-out screencap -p > shots/fullscale-2.png
# the animated home: a late shot after the opening has had time to play, plus frame timings
shot home-graphite-late home graphite 45
timeout 30 adb shell dumpsys gfxinfo $PKG | head -40 > shots/gfx.txt
timeout 30 adb logcat -d -b crash > shots/crash.txt
timeout 30 adb logcat -d | grep -E "AndroidRuntime|app.avo|FATAL" | tail -300 > shots/log.txt
timeout 30 adb logcat -d -s AvoFS:D chromium:E > shots/fs-console.txt
ls -la shots
