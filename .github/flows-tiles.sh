#!/bin/bash
# taps every theme tile where it is drawn and checks that the choice is stored
mkdir -p flows/t; P=app.avo.debug
adb install -r apk/*.apk >/dev/null 2>&1 || adb install -r $(find . -name "*.apk" | head -1)
pref() { adb shell "run-as $P cat shared_prefs/*.xml" | grep -o 'name="theme">[a-z]*' | head -1; }
adb logcat -b crash -c
for spec in "themes" "onboarding"; do
  adb shell am force-stop $P; adb shell am start -n $P/app.avo.MainActivity --es route $spec --es theme white --ez still true >/dev/null; sleep 20
  adb shell "rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml" ; adb pull /sdcard/u.xml flows/$spec.xml >/dev/null
  adb exec-out screencap -p > flows/t/$spec.png
done
adb shell am force-stop $P; adb shell am start -n $P/app.avo.MainActivity --es route themes --es theme white --ez still true >/dev/null; sleep 15
python3 - <<'PY'
import re,subprocess,time
sh=lambda c:subprocess.run(['adb','shell',c],capture_output=True,text=True).stdout
N={'graphite':'그래파이트','white':'화이트','stone':'스톤','midnight':'미드나잇','christmas':'크리스마스','halloween':'할로윈','summer':'여름','spring':'봄','autumn':'가을','nature':'자연','cyber':'사이버','retro':'레트로','luxury':'럭셔리','fracture':'균열'}
out=open('flows/tiles.txt','w')
for k,name in list(N.items())[::-1]+[('white','화이트')]:
    ok=False
    for t in range(5):
        sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); x=sh('cat /sdcard/u.xml')
        c=[m for m in re.findall(r'<node [^>]*>',x) if name in m and 'bounds' in m]
        if c:
            a,b,p,q=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',c[-1]).groups())
            if q-b>10 and b>220 and q<2150:
                sh(f'input tap {(a+p)//2} {(b+q)//2}'); time.sleep(5)
                got=re.search(r'name="theme">([a-z]*)',sh('run-as app.avo.debug sh -c "cat shared_prefs/*.xml"')); got=got and got[1]; ok=got==k
                print(k,'OK' if ok else 'BAD',got,c[-1][:400],file=out,flush=True); break
        sh('input swipe 540 1500 540 900 600' if t<2 else 'input swipe 540 900 540 1700 600'); time.sleep(3)
    else: print(k,'NOTFOUND',file=out,flush=True)
PY
adb logcat -b crash -d > flows/crash.txt; cp flows/tiles.txt flows/steps.txt; cat flows/tiles.txt; exit 0
