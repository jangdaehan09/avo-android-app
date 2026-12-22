#!/bin/bash
# Tester t3: robustness / stress run (see .github/stress-t3.py). Same emulator setup as flows.sh.
set -x
O=flows; mkdir -p $O/t $O/s
PKG=app.avo.debug
adb root; sleep 5; adb wait-for-device
adb install -r apk/*.apk
sleep 40
adb shell input keyevent KEYCODE_HOME; adb shell input keyevent KEYCODE_BACK
adb shell settings put global animator_duration_scale 0.5
adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell getprop ro.build.version.sdk > $O/device.txt; adb shell wm size >> $O/device.txt; adb shell wm density >> $O/device.txt
python3 -c "import PIL" 2>/dev/null || pip install -q pillow 2>/dev/null || pip install -q --break-system-packages pillow 2>/dev/null || true
# every warning/error for the whole run, filtered to the app's pids afterwards (pids.txt)
adb logcat -G 16M; adb logcat -c
adb logcat -v threadtime '*:W' > $O/logcat-w.txt 2>/dev/null &
LC=$!
SEEDS="${SEEDS:-11 22}" FX_SECS="${FX_SECS:-150}" MONKEY_N="${MONKEY_N:-2000}" timeout 9000 python3 .github/stress-t3.py ${PHASES:-ABCDEF}
kill $LC 2>/dev/null
adb shell settings put system font_scale 1.0; adb shell wm density reset
ls -la $O | head -60
