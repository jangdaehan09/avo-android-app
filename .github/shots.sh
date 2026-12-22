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
# every home, then the main screens and the filled demo rooms (debug-only routes demo-*) in a dark, a light, a busy and a pixel theme
for th in graphite white stone midnight christmas halloween summer spring autumn nature cyber retro luxury fracture; do
  shot "home-$th" home $th 14
done
for th in graphite white autumn retro; do
  for r in settings themes agents agent studio memory usage login; do shot "$r-$th" $r $th 8; done
done
for th in graphite white christmas cyber retro; do
  for r in demo-debate demo-debate-wait demo-work demo-work-invite demo-chat demo-new demo-result; do shot "$r-$th" $r $th 8; done
done
# typing into the home ask bar keeps the order of the letters, also after a quick chip filled it
for th in graphite christmas; do
  shot "type-$th-0" home $th 14
  adb shell input tap 500 1840; sleep 4; adb shell input text "neon"; sleep 5; adb exec-out screencap -p > "shots/type-$th-1.png"
done
live() { # name route theme wait: with motion on
  alive || return
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.avo.MainActivity --es route "$2" --es theme "$3" --ez still false > /dev/null
  sleep "$4"; adb exec-out screencap -p > "shots/$1.png"
}
for th in graphite christmas cyber retro; do live "live-home-$th" home $th 30; done
timeout 30 adb shell dumpsys gfxinfo $PKG | head -40 > shots/gfx.txt
timeout 30 adb logcat -d -b crash > shots/crash.txt
timeout 30 adb logcat -d | grep -E "AndroidRuntime|app.avo|FATAL" | tail -300 > shots/log.txt
timeout 30 adb logcat -d -s AvoFS:D chromium:E > shots/fs-console.txt
ls -la shots
