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
adb logcat -c
# r6-d2: the room screens, filled with the debug-only demo data (RoomDemo.kt), in six themes
top() { # name: the same screen, scrolled back to its start
  alive || return
  adb shell input swipe 540 900 540 1900 200; sleep 1; adb shell input swipe 540 900 540 1900 200; sleep 2
  adb exec-out screencap -p > "shots/$1.png"
}
for th in graphite white midnight christmas cyber retro; do
  for r in demo-debate demo-debate-wait demo-debate-done demo-work demo-work-plan demo-work-invite demo-chat; do
    shot "$r-$th" $r $th 8
    case $r in demo-debate|demo-work) top "$r-$th-top";; esac
  done
done
for th in graphite white midnight; do
  for r in demo-result demo-debate-stance demo-new demo-newwork demo-newchat; do shot "$r-$th" $r $th 8; done
done
for th in stone halloween luxury fracture; do
  for r in demo-debate-done demo-work; do shot "$r-$th" $r $th 8; done
done
live() { adb get-state 2>/dev/null | grep -q device; }
shot() { # name route theme wait
  alive || { echo "EMULATOR GONE before $1" >> shots/focus.txt; return; }
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.avo.MainActivity --es route "$2" --es theme "$3" --ez still true > /dev/null
  sleep "${4:-10}"
  adb shell dumpsys window | grep -E "mCurrentFocus" >> shots/focus.txt
  adb exec-out screencap -p > "shots/$1.png"
  alive || echo "EMULATOR DIED during $1" >> shots/focus.txt
}
adb logcat -c
# r6-d2: the room screens, filled with the debug-only demo data (RoomDemo.kt), in six themes
for th in graphite white midnight christmas cyber retro; do
  for r in demo-debate demo-debate-wait demo-debate-done demo-work demo-work-plan demo-chat; do
    shot "$r-$th" $r $th 9
  done
done
for th in graphite white; do
  for r in demo-result demo-work-invite demo-debate-stance demo-new demo-newwork demo-newchat; do
    shot "$r-$th" $r $th 9
  done
done
for th in stone halloween; do
  for r in demo-debate-done demo-work; do shot "$r-$th" $r $th 9; done
done
live() { # name route theme wait
  alive || { echo "EMULATOR GONE before $1" >> shots/focus.txt; return; }
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/app.avo.MainActivity --es route "$2" --es theme "$3" --ez still false > /dev/null
  sleep "$4"
  adb exec-out screencap -p > "shots/$1.png"
}
live live-demo-chat-graphite demo-chat graphite 12
live live-demo-debate-christmas demo-debate christmas 12
timeout 30 adb shell dumpsys gfxinfo $PKG | head -40 > shots/gfx.txt
timeout 30 adb logcat -d -b crash > shots/crash.txt
timeout 30 adb logcat -d | grep -E "AndroidRuntime|app.avo|FATAL" | tail -300 > shots/log.txt
timeout 30 adb logcat -d -s AvoFS:D chromium:E > shots/fs-console.txt
ls -la shots
