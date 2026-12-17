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
cat > /tmp/find.py <<'PY'
import sys, re, xml.etree.ElementTree as ET
path, label = sys.argv[1], sys.argv[2]
mode = sys.argv[3] if len(sys.argv) > 3 else ""
exact = mode == "exact"
try: root = ET.parse(path).getroot()
except Exception: sys.exit(2)
best = None
for n in root.iter("node"):
    t = n.get("text") or ""; d = n.get("content-desc") or ""
    if not ((label == t or label == d) if exact else (label in t or label in d)): continue
    m = re.findall(r"\d+", n.get("bounds") or "")
    if len(m) != 4: continue
    x1, y1, x2, y2 = map(int, m); a = (x2 - x1) * (y2 - y1)
    if a > 0 and (best is None or a < best[0]): best = (a, (x1 + x2) // 2, (y1 + y2) // 2)
    if a > 0 and mode == "first": break
if best is None: sys.exit(1)
print(best[1], best[2])
PY
N=0
LOG=$O/steps.txt
note() { echo "[$(date +%T)] $*" >> $LOG; }
alive() { adb shell pidof $PKG > /dev/null 2>&1; }
dump() { # fresh UI dump into /tmp/ui.xml (+ copy for the record)
  rm -f /tmp/ui.xml
  for i in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml > /tmp/dumpout.txt 2>&1
    adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
    grep -q "<hierarchy" /tmp/ui.xml && return 0
    note "dump failed ($i): $(head -c 200 /tmp/dumpout.txt)"; sleep 3
  done
  return 1
}
shot() { # shot name — screenshot + what is focused + whether the app is alive + any new crash
  N=$((N+1)); local f=$(printf "%03d-%s" $N "$1")
  adb exec-out screencap -p > "$O/$f.png"
  local focus=$(adb shell dumpsys window | grep -m1 mCurrentFocus | tr -d '\r')
  alive && note "SHOT $f | alive | $focus" || note "SHOT $f | APP DEAD | $focus"
  local c=$(adb logcat -d -b crash | wc -l)
  if [ "$c" != "${CRASHES:-0}" ]; then note "!!! NEW CRASH LINES after $f"; adb logcat -d -b crash > "$O/$f-crash.txt"; CRASHES=$c; fi
  if adb shell dumpsys window | grep -q "Application Not Responding\|isn't responding"; then
    note "!!! ANR DIALOG at $f: $(adb shell dumpsys window | grep -m2 "Not Responding" | tr -d '\r')"
    adb shell dumpsys activity anr > "$O/$f-anr.txt" 2>&1
    adb shell "ls -la /data/anr; cat /data/anr/anr_* 2>/dev/null | head -300" >> "$O/$f-anr.txt" 2>&1
    adb logcat -d | grep -E "ANR in|Reason:|am_anr" | tail -20 >> "$O/$f-anr.txt"
    adb shell input keyevent KEYCODE_ENTER; sleep 3   # leave the dialog ("wait" / close)
  fi
  adb get-state > /dev/null 2>&1 || { note "!!! EMULATOR GONE after $f"; exit 1; }
}
xy() { # xy label [exact] — prints centre, scrolling down up to 4 times to find it
  for s in 0 1 2 3 4; do
    dump || return 1
    local p
    p=$(python3 /tmp/find.py /tmp/ui.xml "$1" $2) && [ -n "$p" ] && { echo $p; return 0; }
    [ "${NOSCROLL:-}" = 1 ] && return 1
    adb shell input swipe 540 1700 540 900 400; sleep 3
  done
  return 1
}
tap() { # tap label [wait] [exact]
  local p; p=$(xy "$1" $3) || { note "MISS '$1'"; return 1; }
  adb shell input tap $p; note "tap '$1' at $p"; sleep "${2:-7}"
}
back() { adb shell input keyevent KEYCODE_BACK; note "back"; sleep "${1:-5}"; }
launch() { # launch route theme [wait]
  adb shell am force-stop $PKG
  adb shell am start -n $ACT --es route "$1" --es theme "$2" > /dev/null; note "launch route=$1 theme=$2"; sleep "${3:-15}"
}
visit() { # visit label shotname — tap, screenshot, go back, screenshot where we landed
  tap "$1" 8 $3 || return
  shot "$2"
  back 6
  shot "$2-back"
}

adb logcat -c; adb logcat -b crash -c
CRASHES=0

# 1 · first run: onboarding → login (email typed, never sent)
adb shell pm clear $PKG
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell am start -n $ACT > /dev/null; sleep 20
shot onb-1
tap "다음" 7; shot onb-2
tap "이전" 6; shot onb-back-to-1
tap "다음" 6; tap "다음" 7; shot onb-3-themes
tap "화이트" 6; shot onb-3-white
tap "그래파이트" 6
tap "시작하기" 10; shot login
tap "you@example.com" 4 && { adb shell input text "tester@example.com"; sleep 4; shot login-typed; adb shell input keyevent KEYCODE_ESCAPE; sleep 3; shot login-kb-hidden; }
dump && cp /tmp/ui.xml $O/login-ui.xml
back 5; shot login-back

# 2 · home in three themes; tap every tile and come back
for th in graphite white cyber; do
  launch home $th 25
  shot "home-$th"
  dump && cp /tmp/ui.xml "$O/home-$th-ui.xml"
  NOSCROLL=1 visit "알림" "$th-inbox"
  NOSCROLL=1 visit "토론 시작" "$th-start-debate"
  visit "ASTRA 코어" "$th-core"
  visit "AI를 연결해 주세요" "$th-connect"
  launch home $th 20
  visit "모두 보기" "$th-tools"
  launch home $th 20
  visit "AI들에게 일 맡기기" "$th-tile-work"
  launch home $th 20
  visit "한 AI와 깊게" "$th-tile-chat"
  launch home $th 20
  visit "ASTRA가 기억할" "$th-tile-memory"
  launch home $th 20
  visit "프로젝트와 기억" "$th-projects"
  launch home $th 20
  visit "AI 연결하기" "$th-ai-connect"
  launch home $th 20
  NOSCROLL=1 tap "기록" 8 exact && shot "$th-tab-rooms"
  NOSCROLL=1 tap "AI" 8 exact && shot "$th-tab-ai"
  NOSCROLL=1 tap "설정" 8 exact && shot "$th-tab-settings"
  NOSCROLL=1 tap "홈" 10 exact && shot "$th-tab-home"
done

# 3 · the main screens, by route, with a light poke each
for r in new newwork newchat voice history projects memory; do
  launch $r graphite 15
  shot "screen-$r"
  dump && cp /tmp/ui.xml "$O/screen-$r-ui.xml"
  back 6; shot "screen-$r-back"
done
launch new graphite 15
tap "주제" 5 && { adb shell input text "test"; sleep 4; shot new-typed; adb shell input keyevent KEYCODE_ESCAPE; sleep 3; }
shot new-after

# 4 · connecting an AI: the three tabs
launch agent graphite 15
shot agent-claude
tap "초대 링크" 7; shot agent-tab-link
tap "초대 프롬프트" 7; shot agent-tab-prompt
tap "API 키" 7; shot agent-tab-key

# 5 · settings: theme change, reduce motion, text size
launch settings graphite 15
shot settings
NOSCROLL=1 tap "테마" 8 first; shot themes
tap "화이트" 8; shot themes-white
tap "사이버" 8; shot themes-cyber
tap "그래파이트" 8; shot themes-graphite
back 6; shot settings-after-themes
p=$(xy "움직임 줄이기") && { set -- $p; adb shell input tap 960 $2; sleep 6; shot reduce-on; }
NOSCROLL=1 tap "홈" 12 exact && shot home-reduced
launch settings graphite 15
p=$(xy "움직임 줄이기") && { set -- $p; adb shell input tap 960 $2; sleep 6; shot reduce-off; }
p=$(xy "글자 크기") && { set -- $p; y=$(( $2 + 110 )); adb shell input swipe 300 $y 1000 $y 600; sleep 6; shot textsize-max; }
launch home graphite 25; shot home-textsize-max
launch new graphite 15; shot new-textsize-max
launch settings graphite 15
p=$(xy "글자 크기") && { set -- $p; y=$(( $2 + 110 )); adb shell input swipe 1000 $y 60 $y 600; sleep 6; shot textsize-min; }
launch home graphite 25; shot home-textsize-min
launch settings graphite 15
p=$(xy "글자 크기") && { set -- $p; y=$(( $2 + 110 )); adb shell input tap 420 $y; sleep 6; shot textsize-mid; }

# 6 · full scale in and out
launch home graphite 25
NOSCROLL=1 tap "여러 AI를" 20 && shot fullscale-in
sleep 10; shot fullscale-later
back 8; shot fullscale-out
launch fullscale graphite 25; shot fullscale-route; back 8; shot fullscale-route-out

# 7 · rotation
launch home graphite 25
adb shell settings put system user_rotation 1; sleep 15; shot rot-home-land
launch new graphite 15
adb shell settings put system user_rotation 1; sleep 12; shot rot-new-land
adb shell settings put system user_rotation 0; sleep 12; shot rot-new-port
launch settings graphite 15
adb shell settings put system user_rotation 1; sleep 12; shot rot-settings-land
adb shell settings put system user_rotation 0; sleep 12; shot rot-settings-port

# 8 · rapid taps and back mashing
launch home graphite 25
p=$(NOSCROLL=1 xy "토론 시작") && { for i in 1 2 3 4 5 6 7 8; do adb shell input tap $p; done; sleep 10; shot rapid-start; }
for i in 1 2 3 4 5 6 7 8; do adb shell input keyevent KEYCODE_BACK; done; sleep 8; shot rapid-back
launch home graphite 25
p=$(NOSCROLL=1 xy "알림") && { adb shell input tap $p; adb shell input keyevent KEYCODE_BACK; adb shell input tap $p; adb shell input keyevent KEYCODE_BACK; adb shell input tap $p; sleep 8; shot rapid-inbox-mix; }
for i in 1 2 3 4 5 6 7 8 9 10; do adb shell input keyevent KEYCODE_BACK; done; sleep 6; shot back-mash-exit
adb shell am start -n $ACT > /dev/null; sleep 20; shot relaunch-after-exit

# evidence
adb logcat -d -b crash > $O/crash.txt
adb logcat -d | grep -E "AndroidRuntime|FATAL|ANR in|app.avo|Choreographer.*Skipped" | tail -400 > $O/log.txt
adb shell dumpsys activity anr > $O/anr-dumpsys.txt 2>&1
adb shell ls -la /data/anr > $O/anr-ls.txt 2>&1
adb shell "su 0 sh -c 'cat /data/anr/* 2>/dev/null | head -400'" > $O/anr-traces.txt 2>&1
adb shell dumpsys dropbox --print data_app_anr 2>/dev/null | head -300 > $O/anr-dropbox.txt
adb shell dumpsys dropbox --print data_app_crash 2>/dev/null | head -300 > $O/crash-dropbox.txt
grep -c "MISS\|DEAD\|CRASH\|ANR" $LOG > $O/problems-count.txt
ls -la $O
