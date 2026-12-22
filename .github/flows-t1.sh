#!/bin/bash
# Drives the app by hand on the emulator: finds elements with `uiautomator dump`, taps, types and goes back
# through the main flows, saving a screenshot per step plus crash / ANR evidence. Never sends a real sign-in mail.
set -x
O=flows; mkdir -p $O
PKG=app.avo.debug
ACT=$PKG/app.avo.MainActivity
adb root; sleep 5; adb wait-for-device
adb install -r apk/*.apk
sleep 40
adb shell input keyevent KEYCODE_HOME; adb shell input keyevent KEYCODE_BACK
adb shell settings put global animator_duration_scale 0.5
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
python3 -c "import PIL" 2>/dev/null || pip install -q pillow 2>/dev/null || pip install -q --break-system-packages pillow 2>/dev/null || sudo apt-get install -y -q python3-pil >/dev/null 2>&1 || true
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
# a quarter of the pixels, same dp layout: the software GPU draws 4x faster and typed keys stop being dropped as stale
adb shell wm size 540x1140; adb shell wm density 220; sleep 5
# t1: scripted core-flow checks with a screenshot per step (see .github/t1.py); results in flows/t1.jsonl, flows/t1-summary.txt
python3 .github/t1.py
ls -la $O | head -50
