#!/bin/bash
# Tester 2: settings, themes, studio, usage, tools, memory, AI connections, library, onboarding/login checks
# (see .github/flows-t2.py). Never sends a real sign-in mail.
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
python3 -c "import PIL" 2>/dev/null || pip install -q pillow 2>/dev/null || pip install -q --break-system-packages pillow 2>/dev/null || sudo apt-get install -y -q python3-pil >/dev/null 2>&1 || true
python3 .github/flows-t2.py ${T2:-all}
cat $O/summary.txt
ls -la $O | head -50
