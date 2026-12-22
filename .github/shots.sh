#!/bin/bash
# Installs the APK, opens screens in every theme, and saves screenshots plus any crash log.
set -x
mkdir -p shots
# can the emulator take a screenshot at all, before our app runs?
adb exec-out screencap -p > shots/launcher.png; alive2=$(adb get-state 2>/dev/null); echo "LAUNCHER SHOT: $(stat -c%s shots/launcher.png) bytes, state=$alive2" >> shots/focus.txt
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
  adb shell am start -n $PKG/app.avo.MainActivity --es route "$2" --es theme "$3" --ez still true > /dev/null
  sleep "${4:-10}"
  adb shell dumpsys window | grep -E "mCurrentFocus" >> shots/focus.txt
  adb exec-out screencap -p > "shots/$1.png"
  alive || echo "EMULATOR DIED during $1" >> shots/focus.txt
}
# the same screen, scrolled down once or twice (call right after shot)
down() { # name times
  alive || return
  for _ in $(seq 1 "${2:-1}"); do adb shell input swipe 540 1750 540 500 350; sleep 1; done
  sleep 2; adb exec-out screencap -p > "shots/$1.png"
}
tap() { alive || return; adb shell input tap "$2" "$3"; sleep 3; adb exec-out screencap -p > "shots/$1.png"; }
shot warmup settings graphite 25
adb logcat -c
# d3: every non-room screen in six themes (dark glass, light, seasonal, pixel, cut-corner, photo-heavy), the homes, and a few room screens to check shared parts
for th in graphite white christmas retro cyber autumn; do
  for r in login otp agents agent history projects memory voice settings themes studio usage tools onboarding; do
    shot "$r-$th" $r $th 9
    case $r in settings|themes) down "$r-$th-2"; down "$r-$th-3" 2;; studio|agents) down "$r-$th-2" 2;; onboarding) tap "$r-$th-2" 540 2090; tap "$r-$th-3" 700 2090;; esac
  done
done
for th in graphite white stone midnight christmas halloween summer spring autumn nature cyber retro luxury fracture; do
  shot "home-$th" home $th 12
done
for th in stone midnight halloween summer spring nature luxury fracture; do
  for r in settings agent tools; do shot "$r-$th" $r $th 9; done
done
for th in graphite retro white christmas; do shot "kit-$th" kit $th 12; down "kit-$th-2" 1; down "kit-$th-3" 3; down "kit-$th-4" 3; done
for r in new newchat newwork inbox; do
  shot "$r-graphite" $r graphite 9
  shot "$r-midnight" $r midnight 9
done
timeout 30 adb shell dumpsys gfxinfo $PKG | head -40 > shots/gfx.txt
timeout 30 adb logcat -d -b crash > shots/crash.txt
timeout 30 adb logcat -d | grep -E "AndroidRuntime|app.avo|FATAL" | tail -300 > shots/log.txt
timeout 30 adb logcat -d -s AvoFS:D chromium:E > shots/fs-console.txt
ls -la shots
