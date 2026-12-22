#!/usr/bin/env python3
"""Tester 2: every control outside the room flows (settings, themes, studio, usage, tools, memory, AI connections,
history, projects, voice, onboarding, login/OTP). Each toggle/slider/segment is pressed, its stored value is read
back from the app's SharedPreferences (adb root), and the screen is reopened after `am force-stop` to prove it
persisted. All 14 themes are picked one by one and rendered. Back is checked on every in-app path.
Never sends a sign-in mail (the mail buttons are never pressed).

Output in flows/: steps.txt, checks.jsonl (one record per check, ok true/false), t/*.jpg, s/*.jpg, crash.txt.
"""
import json, os, re, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import explore as E  # reuse its adb helpers (dump, clickables, shot, launch, ...)

O = E.O; PKG = E.PKG; ACT = E.ACT
CHK = open(O + "/checks.jsonl", "a", buffering=1)
FAILS = []
SHOTN = [0]

THEMES = [("graphite", "그래파이트"), ("white", "화이트"), ("stone", "스톤"), ("midnight", "미드나잇"), ("christmas", "크리스마스"),
          ("halloween", "할로윈"), ("summer", "여름"), ("spring", "봄"), ("autumn", "가을"), ("nature", "자연"), ("cyber", "사이버"),
          ("retro", "레트로"), ("luxury", "럭셔리"), ("fracture", "균열")]


def note(s): E.note("[t2] " + s)


# The shared helpers read the window focus with a plain grep, which came back empty here, and re-read an old dump file when
# uiautomator could not get a quiet screen. Both gave false failures, so this script brings its own.
STUCK = []


def _focus():
    return " ".join(E.sh("dumpsys activity activities | grep -a -E 'ResumedActivity'", 25).split())


def _dump():
    for i in range(4):
        E.sh("rm -f /sdcard/ui.xml")
        if i == 2: E.sh("settings put global animator_duration_scale 0"); time.sleep(1)
        out = E.sh("uiautomator dump /sdcard/ui.xml", 45)
        x = E.sh("cat /sdcard/ui.xml 2>/dev/null", 20)
        if "<hierarchy" in x:
            if i >= 2: E.sh("settings put global animator_duration_scale 0.5")
            try: return E.ET.fromstring(x[x.index("<hierarchy"):])
            except Exception as e: E.note(f"dump parse failed: {e}")
        E.note(f"dump failed ({i + 1}): {out.strip()[:120]}")
        if not E.device_ok(): E.note("!!! EMULATOR GONE"); E.finish(); sys.exit(1)
        time.sleep(1)
    E.sh("settings put global animator_duration_scale 0.5")
    if not STUCK:  # once per launch: is the process there, and what is its main thread doing?
        STUCK.append(1); pid = E.sh(f"pidof {PKG}").strip(); n = time.strftime("%H%M%S")
        E.note(f"!!! no readable screen, pid={pid or 'NONE'} {_focus()[:160]}")
        tr = E.sh(f"debuggerd -b {pid}", 60)[:15000] if pid else ""
        open(f"{O}/stuck-{n}.txt", "w").write(tr + "\n\n" + E.run(["logcat", "-d", "-t", "1500"], 40)); E.shot(f"{O}/t/stuck-{n}.jpg", 360)
    return E.ET.fromstring("<hierarchy/>")


E.focus = _focus; E.dump = _dump; E.ours = lambda: PKG in _focus()


def check(name, ok, **k):
    k.update(name=name, ok=bool(ok))
    CHK.write(json.dumps(k, ensure_ascii=False) + "\n")
    note(("PASS " if ok else "FAIL ") + name + " " + json.dumps({a: b for a, b in k.items() if a not in ("name", "ok")}, ensure_ascii=False)[:300])
    if not ok: FAILS.append(name)
    return ok


def snap(tag, size=360):
    SHOTN[0] += 1
    return E.shot(f"{O}/t/{SHOTN[0]:03d}-{tag}.jpg", size)


def prefs():
    """The app's plain settings file, read as root."""
    x = E.sh(f"cat /data/data/{PKG}/shared_prefs/avo.xml", 20)
    d = {}
    for m in re.finditer(r'<(string|boolean|int|long|float) name="([^"]+)"(?: value="([^"]*)")?\s*/?>(?:([^<]*)</string>)?', x):
        typ, k, v, s = m.groups()
        d[k] = s if typ == "string" else v
    return d


def start(route=None, theme=None, still=True, wait=12, clear=False):
    E.sh(f"am force-stop {PKG}"); STUCK.clear()
    if clear: E.sh(f"pm clear {PKG}"); E.sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS"); time.sleep(2)
    a = f"am start -n {ACT}"
    if route: a += f" --es route {route}"
    if theme: a += f" --es theme {theme}"
    if still: a += " --ez still true"
    E.sh(a); time.sleep(wait)
    for _ in range(3):
        if E.ours(): break
        E.sh("input keyevent KEYCODE_BACK"); time.sleep(2); E.sh(a); time.sleep(6)
    time.sleep(1.5)  # let SharedPreferences.apply() land before anyone reads the file


def nodes(root):
    out = []
    if root is None: return out
    for n in root.iter("node"):
        if n.get("package") and n.get("package") != PKG: continue
        x1, y1, x2, y2 = E.bounds(n)
        out.append(dict(text=(n.get("text") or "").strip(), desc=(n.get("content-desc") or "").strip(), cls=(n.get("class") or "").split(".")[-1],
                        clickable=n.get("clickable") == "true", checkable=n.get("checkable") == "true", checked=n.get("checked") == "true",
                        enabled=n.get("enabled") == "true", b=(x1, y1, x2, y2), c=((x1 + x2) // 2, (y1 + y2) // 2)))
    return out


def texts(root): return [n["text"] or n["desc"] for n in nodes(root) if n["text"] or n["desc"]]


def has_text(root, s, exact=False):
    return any((t == s) if exact else (s in t) for t in texts(root))


def tap(x, y, wait=2.5): E.sh(f"input tap {x} {y}"); time.sleep(wait)


def find_text(root, s, exact=False):
    for n in nodes(root):
        t = n["text"] or n["desc"]
        if t and ((t == s) if exact else (s in t)): return n
    return None


def lv(r, label, value):
    """A slider row: its label and its value are two texts now ("글자 크기" ... "130%")."""
    return has_text(r, label, True) and has_text(r, value, True)


def find_click(root, s, exact=True):
    for c in E.clickables(root):
        if (c["label"] == s) if exact else (s in c["label"]): return c
    if root is not None:   # a tile is named by its description ("미드나잇 테마") while its texts say other things
        for n in root.iter("node"):
            if n.get("clickable") == "true" and (n.get("content-desc") or "") == s:
                x1, y1, x2, y2 = E.bounds(n)
                return dict(label=s, b=(x1, y1, x2, y2), c=((x1 + x2) // 2, (y1 + y2) // 2), w=x2 - x1, h=y2 - y1, checked=n.get("checked"))
    return None


def scroll_to(s, exact=True, max_scroll=8, click=True, up_first=False):
    """Scrolls down until a clickable (or a text when click=False) labelled s is on screen and not under the bottom bars."""
    if up_first:
        for _ in range(4): E.sh("input swipe 540 700 540 1900 300"); time.sleep(0.6)
        time.sleep(1.5)
    ys = []
    for i in range(max_scroll + 1):
        root = E.dump()
        n = find_click(root, s, exact) if click else find_text(root, s, exact)
        ys.append(n["c"][1] if n else None)
        if n is not None and n["c"][1] < 1900 and (n["c"][1] > 200 or i == 0): return root, n
        if n is not None and n["c"][1] >= 1900 and not (len(ys) > 1 and ys[-2] == ys[-1]):
            E.sh("input swipe 540 1600 540 1000 500"); time.sleep(2.5); continue
        if n is not None and len(ys) > 1 and ys[-2] == ys[-1] and n["c"][1] < 2050: return root, n   # end of the page: it won't come higher
        E.scroll_down()
    note(f"scroll_to '{s}' gave up, seen at y={ys}"); snap("lost-" + re.sub(r"\W+", "", s), 540)
    return E.dump(), None


def switch_near(root, label):
    """The switch on the same row as a label."""
    lab = find_text(root, label)
    if lab is None: return None, None
    sw = [n for n in nodes(root) if n["checkable"]]
    if not sw: return lab, None
    sw.sort(key=lambda n: abs(n["c"][1] - lab["c"][1]))
    best = sw[0]
    return lab, (best if abs(best["c"][1] - lab["c"][1]) < 140 else None)


def sliders(root):
    return sorted([n for n in nodes(root) if n["cls"] == "SeekBar"], key=lambda n: n["b"][1])


def slide(n, frac):
    x1, y1, x2, y2 = n["b"]
    inset = 30  # the thumb's half width: the track starts and ends this far inside the node
    x = int(x1 + inset + (x2 - x1 - 2 * inset) * frac)
    tap(x, (y1 + y2) // 2, 2.0)


def title(): return E.title(E.dump()) if E.ours() else "EXITED"


def crashed(tag):
    c = E.check_crash("t2-" + tag)
    a = E.check_anr("t2-" + tag)
    if c or a or not E.alive(): check(f"no crash at {tag}", False); return True
    return False


# ---------------------------------------------------------------- settings
def settings_controls(theme):
    tag = f"settings-{theme}"
    note(f"===== SETTINGS CONTROLS ({theme}) =====")
    start("settings", theme, clear=True)
    p0 = prefs(); snap(tag + "-open", 540)
    root = E.dump()
    # 배경 효과
    lab, sw = switch_near(root, "배경 효과")
    if check(f"{tag}: effects switch found and on", sw is not None and sw["checked"], found=sw is not None):
        tap(*sw["c"]); r = E.dump(); _, sw2 = switch_near(r, "배경 효과")
        check(f"{tag}: effects switch turns off", sw2 is not None and not sw2["checked"] and prefs().get("fx") == "false" and not has_text(r, "은은하게", True), pref=prefs().get("fx"))
        tap(*sw2["c"]) if sw2 else None
        r = E.dump()
        check(f"{tag}: effects back on shows level chips", prefs().get("fx") == "true" and has_text(r, "은은하게", True), pref=prefs().get("fx"))
    # 효과 강도 chips
    for i, s in enumerate(["은은하게", "가득", "보통"]):
        c = find_click(E.dump(), s)
        if not check(f"{tag}: chip {s} found", c is not None): continue
        tap(*c["c"])
        want = {"은은하게": "0", "보통": "1", "가득": "2"}[s]
        check(f"{tag}: chip {s} stores fxLevel={want}", prefs().get("fxLevel") == want, got=prefs().get("fxLevel"))
    # Row tap (the whole row toggles too, not only the switch)
    for label, key in [("움직임 줄이기", "reduce"), ("진동", "haptics")]:
        root = E.dump(); lab, sw = switch_near(root, label)
        if not check(f"{tag}: switch {label} found", sw is not None): continue
        before = sw["checked"]
        tap(*sw["c"]); r = E.dump(); _, sw2 = switch_near(r, label)
        moving = key == "reduce" and before  # motion is on now: the screen never goes quiet, so the tree may be unreadable
        check(f"{tag}: switch {label} flips", (moving or (sw2 is not None and sw2["checked"] != before)) and prefs().get(key) == str(not before).lower(), pref=prefs().get(key), before=before)
        # tap on the row's title flips it back
        tap(lab["c"][0], lab["c"][1]); r = E.dump(); _, sw3 = switch_near(r, label)
        check(f"{tag}: row {label} tap flips back", sw3 is not None and sw3["checked"] == before and prefs().get(key) == str(before).lower(), pref=prefs().get(key))
    # 글자 크기 slider -> max
    root = E.dump(); sl = sliders(root)
    check(f"{tag}: text size slider found", len(sl) >= 1, n=len(sl))
    if sl:
        slide(sl[0], 1.0); r = E.dump()
        check(f"{tag}: text size max -> 130%", lv(r, "글자 크기", "130%") and prefs().get("textScale") in ("1.3",), got=[t for t in texts(r) if "글자 크기" in t], pref=prefs().get("textScale"))
        slide(sliders(E.dump())[0], 0.0); r = E.dump()
        check(f"{tag}: text size min -> 85%", lv(r, "글자 크기", "85%") and prefs().get("textScale") == "0.85", got=[t for t in texts(r) if "글자 크기" in t], pref=prefs().get("textScale"))
        slide(sliders(E.dump())[0], (1.05 - 0.85) / (1.3 - 0.85)); r = E.dump()
        check(f"{tag}: text size 105% reads 105", lv(r, "글자 크기", "105%"), got=[t for t in texts(r) if "글자 크기" in t], pref=prefs().get("textScale"))
        slide(sliders(E.dump())[0], 0.31); r = E.dump()
        check(f"{tag}: text size back to 100%", lv(r, "글자 크기", "100%"), got=[t for t in texts(r) if "글자 크기" in t], pref=prefs().get("textScale"))
    snap(tag + "-appearance")
    # 토론 sliders
    root, lab = scroll_to("기본 라운드", exact=False, click=False)
    sl = [n for n in sliders(root) if lab and n["b"][1] > lab["b"][1]]
    if check(f"{tag}: rounds slider found", lab is not None and len(sl) >= 1):
        slide(sl[0], 1.0); r = E.dump()
        check(f"{tag}: rounds max -> 5", lv(r, "기본 라운드", "5라운드") and prefs().get("rounds") == "5", pref=prefs().get("rounds"))
        slide(sl[0], 0.0); r = E.dump()
        check(f"{tag}: rounds min -> 1", lv(r, "기본 라운드", "1라운드") and prefs().get("rounds") == "1", pref=prefs().get("rounds"))
        slide(sl[0], 0.5); r = E.dump()
        check(f"{tag}: rounds mid -> 3", lv(r, "기본 라운드", "3라운드") and prefs().get("rounds") == "3", pref=prefs().get("rounds"))
    root, lab = scroll_to("응답 대기", exact=False, click=False)
    if lab and lab["c"][1] > 1500: E.sh("input swipe 540 1600 540 1000 500"); time.sleep(2.5); root = E.dump(); lab = find_text(root, "응답 대기")
    sl = [n for n in sliders(root) if lab and n["b"][1] > lab["b"][1]]
    if check(f"{tag}: wait slider found", lab is not None and len(sl) >= 1):
        slide(sl[0], 1.0); r = E.dump()
        check(f"{tag}: wait max -> 120초", lv(r, "응답 대기", "120초") and prefs().get("wait") == "120", got=[t for t in texts(r) if "응답 대기" in t], pref=prefs().get("wait"))
        slide(sl[0], 0.0); r = E.dump()
        check(f"{tag}: wait min -> 15초", lv(r, "응답 대기", "15초") and prefs().get("wait") == "15", got=[t for t in texts(r) if "응답 대기" in t], pref=prefs().get("wait"))
        slide(sl[0], 1.0)
    snap(tag + "-debate")
    if crashed(tag): return
    # relaunch: everything must still be there
    exp = prefs()
    start("settings", None, still=True)
    p1 = prefs()
    same_keys = [k for k in ("fx", "fxLevel", "haptics", "textScale", "rounds", "wait") if exp.get(k) != p1.get(k)]
    check(f"{tag}: prefs survive force-stop", not same_keys, changed=same_keys, before={k: exp.get(k) for k in ("fx", "fxLevel", "haptics", "textScale", "rounds", "wait")})
    r = E.dump()
    _, sw = switch_near(r, "진동")
    check(f"{tag}: haptics switch shows stored value after relaunch", sw is not None and str(sw["checked"]).lower() == p1.get("haptics", "true"))
    root, lab = scroll_to("응답 대기", exact=False, click=False)
    check(f"{tag}: relaunch shows rounds/wait", has_text(root, f"응답 대기 · {p1.get('wait')}초"), got=[t for t in texts(root) if "응답" in t or "라운드" in t])
    # reduce motion persists when the launch does not force it
    start("settings", theme, clear=True)
    lab, sw = switch_near(E.dump(), "움직임 줄이기")
    if sw is not None:
        # launched with still=true so it is on; turn it off, relaunch without the extra and expect off
        if sw["checked"]: tap(*sw["c"])
        start("settings", None, still=False, wait=15)
        lab, sw = switch_near(E.dump(), "움직임 줄이기")
        snap(f"{tag}-motion-on", 540)
        check(f"{tag}: reduce-motion off survives relaunch", (sw is None or not sw["checked"]) and prefs().get("reduce") == "false", pref=prefs().get("reduce"))
        E.sh(f"am force-stop {PKG}"); start("settings", None, still=True)  # still=true stores "on"
        start("settings", None, still=False, wait=12)
        lab, sw = switch_near(E.dump(), "움직임 줄이기")
        check(f"{tag}: reduce-motion on survives relaunch", sw is not None and sw["checked"] and prefs().get("reduce") == "true", pref=prefs().get("reduce"))
    crashed(tag + "-end")


# ---------------------------------------------------------------- back paths
def back_paths():
    note("===== BACK PATHS =====")
    paths = [
        ("settings", ["테마"], "테마"), ("settings", ["테마 스튜디오"], "테마 스튜디오"), ("settings", ["도구"], "도구"),
        ("settings", ["사용량과 월 한도"], "사용량"), ("settings", ["ASTRA 두뇌"], "AI"),
        ("agents", ["Gemini"], "Gemini"), ("agents", ["피클"], "피클"), ("history", ["프로젝트"], "프로젝트"),
        ("voice", ["AI 연결하기"], "AI"), ("projects", ["새 프로젝트"], None),
    ]
    for route, taps, want in paths:
        start(route, "graphite")
        t0 = title()
        ok = True
        for s in taps:
            root, c = scroll_to(s, exact=False)
            if c is None: ok = check(f"back {route}->{s}: control found", False); break
            tap(*c["c"], 4)
        if not ok: continue
        t1 = title(); snap(f"back-{route}-{taps[0]}")
        if want: check(f"back {route}->{taps[0]}: opens {want}", want in t1 or t1.startswith(want), got=t1)
        else: check(f"back {route}->{taps[0]}: dialog opens", E.has_dialog(E.dump()), got=t1)
        E.back(4)
        t2 = title()
        check(f"back {route}->{taps[0]}: Back returns to {t0}", t2 == t0, got=t2)
        crashed(f"back-{route}")
    # tab bar: settings tab -> AI tab -> Back lands on home, not settings
    start("home", "graphite", wait=16)
    for s in ["설정", "AI"]:
        c = find_click(E.dump(), s)
        if c: tap(*c["c"], 4)
    t_ai = title(); E.back(4); t_b = title()
    check("tabs 설정→AI then Back: home", t_ai == "AI" and t_b not in ("설정", "AI", "EXITED"), ai=t_ai, after_back=t_b)
    # deep path: home -> 설정 -> 테마 -> Back -> 설정 -> Back -> home
    c = find_click(E.dump(), "설정")
    if c:
        tap(*c["c"], 4); root, r = scroll_to("테마")
        if r:
            tap(*r["c"], 4); a = title(); E.back(4); b = title(); E.back(4); d = title()
            check("home→설정→테마, Back, Back", a == "테마" and b == "설정" and d not in ("설정", "테마", "EXITED"), path=[a, b, d])


# ---------------------------------------------------------------- themes
def themes_all():
    note("===== ALL 14 THEMES =====")
    start("themes", "graphite", clear=True)
    for tid, name in THEMES:
        start("themes", None)  # keep whatever theme the last pick left, like a user would
        root, c = scroll_to(name + " 테마")
        if not check(f"theme {tid}: tile '{name}' found", c is not None): continue
        tap(*c["c"], 4)
        if crashed(f"theme-{tid}"): start("themes", "graphite"); continue
        got = prefs().get("theme")
        check(f"theme {tid}: picking the tile stores it", got == tid, got=got)
        snap(f"theme-{tid}-grid", 540)
        # renders: home and settings in that theme, the app alive, text present, picture not blank
        start("home", None, wait=16)
        im = snap(f"theme-{tid}-home", 540)
        r = E.dump(); tx = texts(r)
        var = None
        if im is not None:
            from PIL import ImageStat
            var = round(ImageStat.Stat(im.convert("L")).stddev[0], 1)
        check(f"theme {tid}: home renders", E.alive() and E.ours() and len(tx) >= 5 and (var is None or var > 6), texts=len(tx), stddev=var)
        start("settings", None)
        r = E.dump()
        check(f"theme {tid}: settings shows '{name} 테마' after relaunch", has_text(r, f"{name} 테마"), got=[t for t in texts(r) if "테마" in t][:3])
        snap(f"theme-{tid}-settings", 540)
        crashed(f"theme-{tid}-render")
    # studio card on the themes screen
    start("themes", "graphite")
    root, c = scroll_to("스튜디오 테마", exact=False)
    if check("themes: studio card found", c is not None):
        tap(*c["c"], 4)
        check("themes: studio card opens studio and picks it", title() == "테마 스튜디오" and prefs().get("theme") == "studio", got=title(), theme=prefs().get("theme"))
        E.back(4); check("themes: Back from studio returns to 테마", title() == "테마", got=title())


# ---------------------------------------------------------------- studio
def studio():
    note("===== STUDIO =====")
    start("studio", "white", clear=True)
    check("studio: opening does not switch theme", prefs().get("theme") == "white", got=prefs().get("theme"))
    E.back(3); start("studio", None)
    c = find_click(E.dump(), "크리스마스")
    if check("studio: base chip 크리스마스 found", c is not None):
        tap(*c["c"], 3); p = prefs()
        check("studio: base pick stores stBase and switches to studio", p.get("stBase") == "christmas" and p.get("theme") == "studio", p={k: p.get(k) for k in ("stBase", "theme")})
    # swatches: unlabelled 44dp circles under 강조색
    root = E.dump(); lab = find_text(root, "강조색")
    sw = [c for c in E.clickables(root) if c["label"] == "강조색" and c["b"][1] > lab["b"][1] and c["w"] < 160]
    if check("studio: accent swatches found", len(sw) >= 5, n=len(sw)):
        a0 = prefs().get("stAccent"); tap(*sw[2]["c"], 3); a1 = prefs().get("stAccent")
        check("studio: swatch tap changes stAccent", a1 is not None and a1 != a0, before=a0, after=a1)
        check("studio: swatch is at least 44dp (48dp on the design branch)", min(sw[2]["w"], sw[2]["h"]) >= 120, size=(sw[2]["w"], sw[2]["h"]))
    root, lab = scroll_to("모서리", exact=False, click=False)
    sl = [n for n in sliders(root) if lab and n["b"][1] > lab["b"][1]]
    if check("studio: radius slider found", len(sl) >= 1):
        slide(sl[0], 1.0); r = E.dump()
        check("studio: radius max -> 32", prefs().get("stRadius") == "32" and lv(r, "모서리", "32dp"), pref=prefs().get("stRadius"))
        slide(sl[0], 0.0)
        check("studio: radius min -> 0", prefs().get("stRadius") == "0", pref=prefs().get("stRadius"))
        slide(sl[0], 0.5)
    for label, key in [("눈", "Snow"), ("프리즘", "Prism"), ("없음", "None"), ("별", "Stars")]:
        root, c = scroll_to(label)
        if not check(f"studio: effect chip {label} found", c is not None): continue
        tap(*c["c"], 3)
        check(f"studio: effect {label} stores {key}", prefs().get("stFx") == key, got=prefs().get("stFx"))
    snap("studio-after", 540)
    exp = prefs()
    start("studio", None)
    p = prefs()
    check("studio: values survive relaunch", all(exp.get(k) == p.get(k) for k in ("stBase", "stAccent", "stRadius", "stFx", "theme")),
          before={k: exp.get(k) for k in ("stBase", "stAccent", "stRadius", "stFx", "theme")}, after={k: p.get(k) for k in ("stBase", "stAccent", "stRadius", "stFx", "theme")})
    r = E.dump()
    check("studio: radius label shows stored value after relaunch", scroll_to(f"{p.get('stRadius')}dp", True, 3, click=False)[1] is not None)
    snap("studio-relaunch", 540)
    # graphite base: the studio becomes a glass theme
    start("studio", None); c = find_click(E.dump(), "그래파이트")
    if c: tap(*c["c"], 3); start("home", None, wait=16); snap("studio-graphite-home", 540); check("studio graphite base: home alive", E.alive() and E.ours())
    crashed("studio")


# ---------------------------------------------------------------- usage / tools / memory
def usage_tools_memory():
    note("===== USAGE / TOOLS / MEMORY =====")
    for theme in ["graphite", "white"]:
        start("usage", theme, clear=True)
        root = E.dump(); lab, sw = switch_near(root, "시작 전 비용 확인")
        if check(f"usage-{theme}: cost-confirm switch found on", sw is not None and sw["checked"]):
            tap(*sw["c"]); check(f"usage-{theme}: cost-confirm off stored", prefs().get("confirmPaid") == "false", pref=prefs().get("confirmPaid"))
        sl = sliders(E.dump())
        if check(f"usage-{theme}: cap slider found", len(sl) >= 1):
            slide(sl[0], 1.0); r = E.dump()
            check(f"usage-{theme}: cap max -> 300,000원", prefs().get("cap") == "300000" and lv(r, "월 한도", "300,000원"), pref=prefs().get("cap"))
            slide(sl[0], 0.0); r = E.dump()
            check(f"usage-{theme}: cap min -> 5,000원", prefs().get("cap") == "5000" and lv(r, "월 한도", "5,000원"), pref=prefs().get("cap"), got=[t for t in texts(r) if "한도" in t])
        snap(f"usage-{theme}")
        start("usage", None)
        r = E.dump(); _, sw = switch_near(r, "시작 전 비용 확인")
        check(f"usage-{theme}: relaunch keeps cap and cost-confirm", lv(r, "월 한도", "5,000원") and sw is not None and not sw["checked"], got=[t for t in texts(r) if "한도" in t])
        start("settings", None)
        root, c = scroll_to("사용량과 월 한도", exact=False)
        check(f"usage-{theme}: settings row shows the cap", c is not None and "5,000원" in c["label"], got=c and c["label"])
        crashed(f"usage-{theme}")
    # tools
    for theme in ["graphite", "christmas"]:
        start("tools", theme, clear=True)
        want = {}
        for tool, name, pick in [("search", "웹 검색", "끄기"), ("image", "이미지 만들기", "허용"), ("files", "파일 만들기", "끄기"), ("run", "게임·웹 미리보기", "끄기"),
                                 ("search", "웹 검색", "매번 묻기")]:
            root, lab = scroll_to(name, exact=True, click=False)
            if lab is None: check(f"tools-{theme}: card {name} found", False); continue
            chips = [c for c in E.clickables(root) if c["label"] == pick and c["c"][1] > lab["c"][1]]
            chips.sort(key=lambda c: c["c"][1])
            if not check(f"tools-{theme}: {name} chip {pick} found", bool(chips)): continue
            tap(*chips[0]["c"], 2.5)
            v = {"허용": "allow", "매번 묻기": "ask", "끄기": "off"}[pick]; want[tool] = v
            got = prefs().get("tool_" + tool)
            check(f"tools-{theme}: {name} -> {pick} stored", got == v, got=got)
            r = E.dump(); lab2 = find_text(r, name, True)
            tag_ok = lab2 is not None and any(n["text"] == pick.replace("끄기", "꺼짐") and abs(n["c"][1] - lab2["c"][1]) < 60 for n in nodes(r))
            check(f"tools-{theme}: {name} status tag shows {pick.replace('끄기', '꺼짐')}", tag_ok)
        snap(f"tools-{theme}", 540)
        start("tools", None)
        p = prefs()
        check(f"tools-{theme}: choices survive relaunch", all(p.get("tool_" + k) == v for k, v in want.items()), want=want, got={k: p.get("tool_" + k) for k in want})
        crashed(f"tools-{theme}")
    # memory switch
    start("memory", "graphite", clear=True)
    lab, sw = switch_near(E.dump(), "기억 쓰기")
    if check("memory: switch found on", sw is not None and sw["checked"]):
        tap(*sw["c"]); check("memory: off stored", prefs().get("memoryOn") == "false", pref=prefs().get("memoryOn"))
        start("memory", None); _, sw = switch_near(E.dump(), "기억 쓰기")
        check("memory: off survives relaunch", sw is not None and not sw["checked"])
    # add field: typing makes the + key act; signed out the add fails with a message, not a crash
    root = E.dump(); f = next((n for n in nodes(root) if n["cls"] == "EditText"), None)
    if check("memory: add field found", f is not None):
        tap(*f["c"], 1.5); E.sh("input text 'short'"); time.sleep(1.5); E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(1.5)
        c = find_click(E.dump(), "추가")
        if check("memory: + key found", c is not None):
            tap(*c["c"], 5); r = E.dump(); snap("memory-add-signed-out")
            check("memory: add while signed out shows an error, text kept", E.alive() and has_text(r, "short", True) and has_text(r, "문제가 생겼어요"), texts=texts(r)[:14])
    crashed("memory")


# ---------------------------------------------------------------- AI connections
def agents():
    note("===== AI CONNECTIONS =====")
    names = ["GPT", "Gemini", "Claude", "Grok", "DeepSeek", "피클", "클로드 듀엣", "닷", "그록봇", "클릭", "뮤즈"]
    start("agents", "graphite", clear=True)
    r = E.dump(); check("agents: summary 00 / 11", has_text(r, "/ 11"), got=[t for t in texts(r) if "/" in t])
    for nm in names:
        start("agents", "graphite")
        root, c = scroll_to(nm, exact=False)
        c2 = None
        if root is not None:
            cands = [x for x in E.clickables(root) if x["label"].startswith(nm + " ") or x["label"] == nm]
            c2 = cands[0] if cands else None
        if not check(f"agents: card {nm} found", c2 is not None): continue
        tap(*c2["c"], 4); t = title()
        check(f"agents: {nm} opens its page", t == nm, got=t)
        r = E.dump()
        check(f"agents: {nm} page has 3 tabs", all(has_text(r, s, True) for s in ["API 키", "초대 링크", "초대 프롬프트"]))
        E.back(4); check(f"agents: Back from {nm} returns to AI", title() == "AI", got=title())
        crashed(f"agent-{nm}")

    def open_agent(nm):
        start("agents", "graphite")
        root, _ = scroll_to(nm, exact=False)
        cands = [x for x in E.clickables(root) if x["label"].startswith(nm + " ") or x["label"] == nm]
        if cands: tap(*cands[0]["c"], 4)
        return title() == nm

    def type_key(k):
        f = next((n for n in nodes(E.dump()) if n["cls"] == "EditText"), None)
        if f is None: return False
        tap(*f["c"], 1.5); E.sh(f"input text '{k}'"); time.sleep(1.5); E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(1.5)
        return True

    def verify_btn():
        root, c = scroll_to("키 확인 (무료)")
        return c

    # Claude: wrong prefix is caught on the phone
    if open_agent("Claude"):
        c = verify_btn(); check("claude: verify disabled with empty key", c is not None and not c["enabled"])
        type_key("abc123")
        c = verify_btn()
        if check("claude: verify enabled after typing", c is not None and c["enabled"]):
            tap(*c["c"], 4); r = E.dump(); snap("claude-wrong-prefix", 540)
            check("claude: wrong prefix message", has_text(r, "sk-ant-"), got=[t for t in texts(r) if "키" in t][:5])
    # Gemini: both AIza… and AQ.… go to Google (no prefix error), and a bad key gets a plain answer
    for k in ["AIzaSyFAKEFAKEFAKEFAKEFAKEFAKEFAKEFAKE00", "AQ.FAKEFAKEFAKEFAKEFAKEFAKEFAKEFAKE"]:
        if not open_agent("Gemini"): check(f"gemini {k[:4]}: page opens", False); continue
        r = E.dump(); check(f"gemini {k[:4]}: hint mentions AIza and AQ.", has_text(r, "AQ.") and has_text(r, "AIza"), got=[t for t in texts(r) if "AI" in t or "AQ" in t][:5])
        type_key(k); c = verify_btn()
        if check(f"gemini {k[:4]}: verify enabled", c is not None and c["enabled"]):
            tap(*c["c"], 1)
            for _ in range(10):
                time.sleep(2); r = E.dump()
                if not has_text(r, "확인 중") and (has_text(r, "키가") or has_text(r, "HTTP") or has_text(r, "연결")): break
            snap(f"gemini-{k[:4]}-result", 540)
            tx = texts(r)
            check(f"gemini {k[:4]}: not rejected by a prefix rule", not any("시작해요" in t for t in tx), got=tx[-8:])
            check(f"gemini {k[:4]}: bad key gets a plain message", any("키가 맞지 않" in t or "연결 안 됨" in t for t in tx), got=[t for t in tx if "키" in t or "HTTP" in t][:5])
        crashed(f"gemini-{k[:4]}")
    # custom agent (피클): provider chips, Gemini picked, AQ. key accepted by the phone
    if open_agent("피클"):
        root, c = scroll_to("Google Gemini")
        if check("pickle: provider chip Google Gemini found", c is not None):
            tap(*c["c"], 2.5); r = E.dump()
            check("pickle: section title follows the provider", has_text(r, "Google Gemini API 키"), got=[t for t in texts(r) if "API 키" in t])
            root, c = scroll_to("OpenAI"); tap(*c["c"], 2) if c else None
            check("pickle: switching provider updates the hint", has_text(E.dump(), "OpenAI API 키"))
    # invite tabs while signed out: a clear error, no crash, no half-made room
    if open_agent("Grok"):
        c = find_click(E.dump(), "초대 링크")
        if check("grok: invite tab found", c is not None):
            tap(*c["c"], 3); root, b = scroll_to("초대 링크 만들기")
            if check("grok: make-link button", b is not None):
                tap(*b["c"], 6); r = E.dump(); snap("grok-invite-signed-out", 540)
                check("grok: make-link signed out -> error, stays on page", E.alive() and title() == "Grok" and has_text(r, "초대 링크 만들기"), texts=texts(r)[-8:])
        c = find_click(E.dump(), "초대 프롬프트")
        if c:
            tap(*c["c"], 3); root, b = scroll_to("초대 프롬프트 만들기")
            if check("grok: make-prompt button", b is not None):
                tap(*b["c"], 6); r = E.dump(); snap("grok-prompt-signed-out", 540)
                check("grok: make-prompt signed out -> error", E.alive() and has_text(r, "초대 프롬프트 만들기"), texts=texts(r)[-8:])
        c = find_click(E.dump(), "API 키")
        if c: tap(*c["c"], 3); check("grok: back to API tab", has_text(E.dump(), "xAI API 키"))
        E.back(4); check("grok: Back returns to AI", title() == "AI", got=title())
    # key console link leaves the app and Back comes back
    if open_agent("GPT"):
        root, c = scroll_to("키 발급 페이지 열기", exact=False)
        if c:
            tap(*c["c"], 6); left = not E.ours(); E.back(4)
            if not E.ours(): E.back(4)
            check("gpt: console link opens browser and Back returns", left and E.ours() and title() == "GPT", got=title())
    crashed("agents")


# ---------------------------------------------------------------- history / projects / voice
def library():
    note("===== HISTORY / PROJECTS / VOICE =====")
    start("history", "graphite", clear=True)
    time.sleep(3)
    for s in ["토론", "대화", "작업", "즐겨찾기", "전체"]:
        c = find_click(E.dump(), s)
        if not check(f"history: chip {s} found", c is not None): continue
        tap(*c["c"], 3)
        if crashed(f"history-{s}"): start("history", "graphite")
    f = next((n for n in nodes(E.dump()) if n["cls"] == "EditText"), None)
    if check("history: search field", f is not None):
        tap(*f["c"], 1.5); E.sh("input text 'zz'"); time.sleep(4); E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(2)
        r = E.dump(); snap("history-search", 540)
        check("history: search signed out -> message, no crash", E.alive() and len(texts(r)) > 3, texts=texts(r)[:12])
    start("projects", "graphite")
    c = find_click(E.dump(), "새 프로젝트")
    if check("projects: + key", c is not None):
        tap(*c["c"], 3); r = E.dump(); snap("projects-dialog", 540)
        mk = find_click(r, "만들기")
        if mk is None and E.has_dialog(r): mk = dict(enabled=False)  # a disabled button is not listed as clickable
        check("projects: dialog with 만들기 disabled while empty", E.has_dialog(r) and mk is not None and not mk["enabled"])
        f = next((n for n in nodes(r) if n["cls"] == "EditText"), None)
        if f:
            tap(*f["c"], 1.5); E.sh("input text 'p1'"); time.sleep(1.5); E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(1.5)
            mk = find_click(E.dump(), "만들기"); check("projects: 만들기 enabled after a name", mk is not None and mk["enabled"])
            # colour dots
            dots = [x for x in E.clickables(E.dump()) if not x["label"] and x["w"] < 200]
            check("projects: 7 colour dots, 48dp tall and 34dp+ wide", len(dots) == 7 and all(d["h"] >= 128 and d["w"] >= 93 for d in dots), sizes=[(d["w"], d["h"]) for d in dots][:7])
            mk = find_click(E.dump(), "만들기")
            if mk:  # signed out: saving fails, the typed name must still be there when the dialog opens again
                tap(*mk["c"], 6); r = E.dump()
                check("projects: failed save shows an error", has_text(r, "문제가 생겼어요"), texts=texts(r)[:8])
                c = find_click(r, "새 프로젝트")
                if c: tap(*c["c"], 3); check("projects: typed name kept after a failed save", has_text(E.dump(), "p1", True))
        cancel = find_click(E.dump(), "취소")
        if cancel: tap(*cancel["c"], 2.5)
        check("projects: 취소 closes the dialog", not E.has_dialog(E.dump()))
    start("voice", "graphite", clear=True)
    r = E.dump(); snap("voice-empty", 540)
    check("voice: no AI -> empty state with 연결 button", has_text(r, "AI 연결하기"))
    crashed("library")


# ---------------------------------------------------------------- onboarding / login / otp
def auth():
    note("===== ONBOARDING / LOGIN / OTP =====")
    start(None, None, still=True, clear=True, wait=18)
    r = E.dump(); check("first run opens onboarding", has_text(r, "다음", True), texts=texts(r)[:8])
    p = prefs(); check("first run theme is white", p.get("theme") == "white", theme=p.get("theme"))
    snap("onb-1", 540)
    for i in range(2):
        c = find_click(E.dump(), "다음")
        if c: tap(*c["c"], 3)
        if i == 0:
            snap("onb-2", 540); E.back(3); check("onboarding: hardware Back goes to page 1", E.ours() and has_text(E.dump(), "여러 AI가 한 방에서"))
            c = find_click(E.dump(), "다음")
            if c: tap(*c["c"], 3)
    r = E.dump(); check("onboarding page 3 has the theme grid", has_text(r, "테마를 골라 주세요"))
    root, c = scroll_to("미드나잇 테마")
    if c: tap(*c["c"], 3); check("onboarding theme pick stored", prefs().get("theme") == "midnight", got=prefs().get("theme"))
    snap("onb-3", 540)
    c = find_click(E.dump(), "이전")
    if c: tap(*c["c"], 3); check("onboarding 이전 goes to page 2", has_text(E.dump(), "시작 전에 알아둘 것"))
    c = find_click(E.dump(), "다음")
    if c: tap(*c["c"], 3)
    c = find_click(E.dump(), "시작하기")
    if check("onboarding 시작하기 found", c is not None):
        tap(*c["c"], 5); r = E.dump()
        check("onboarding ends on login and remembers it", has_text(r, "로그인 메일 받기") and prefs().get("onboarded") == "true", pref=prefs().get("onboarded"))
    start(None, None, still=True, wait=15)
    r = E.dump(); check("relaunch skips onboarding", has_text(r, "로그인 메일 받기"), texts=texts(r)[:8])
    check("relaunch keeps the onboarding theme", prefs().get("theme") == "midnight", got=prefs().get("theme"))
    # login field validation (the mail button is never pressed)
    f = next((n for n in nodes(r) if n["cls"] == "EditText"), None)
    if check("login: email field", f is not None):
        tap(*f["c"], 1.5); E.sh("input text 'abc'"); time.sleep(1.5); E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(1.5)
        b = find_click(E.dump(), "로그인 메일 받기"); check("login: button disabled for 'abc'", b is not None and not b["enabled"])
        f = next((n for n in nodes(E.dump()) if n["cls"] == "EditText"), None)
        tap(*f["c"], 1.5); [(E.sh(f"input text '{ch}'"), time.sleep(0.5)) for ch in "@example.com"]; E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(1.5)
        b = find_click(E.dump(), "로그인 메일 받기"); check("login: button enabled for abc@example.com", b is not None and b["enabled"])
        snap("login-valid", 540)
    E.back(4); check("login: Back leaves the app (root screen)", not E.ours())
    # an expired mail link that opens the closed app: the login screen has to say so (no mail is sent)
    E.sh(f"am force-stop {PKG}"); time.sleep(1)
    E.sh(f"am start -a android.intent.action.VIEW -d 'avo://login#error=access_denied&error_description=Email+link+is+invalid+or+has+expired' {PKG}"); time.sleep(15)
    r = E.dump(); snap("login-expired-link", 540)
    check("login: expired mail link is explained", has_text(r, "로그인 링크가 만료됐어요"), texts=texts(r)[-8:])
    # OTP: digits only, 6 digits -> verify -> wrong-code message; no mail sent
    start("otp", "graphite")
    r = E.dump(); f = next((n for n in nodes(r) if n["cls"] == "EditText"), None)
    if check("otp: code field", f is not None):
        tap(*f["c"], 1.5); E.sh("input text '12ab34'"); time.sleep(2)
        r = E.dump(); digits = [n["text"] for n in nodes(r) if re.fullmatch(r"\d", n["text"] or "")]
        check("otp: letters are dropped", digits == ["1", "2", "3", "4"], got=digits)
        E.sh("input text '56'"); time.sleep(8); E.sh("input keyevent KEYCODE_ESCAPE"); time.sleep(2)
        r = E.dump(); snap("otp-wrong", 540)
        check("otp: wrong code -> message with tries left, boxes cleared, no crash", E.alive() and any("코드가 맞지 않거나" in t or "HTTP" in t or "연결 안 됨" in t or "요청이 많아요" in t for t in texts(r))
              and not [n for n in nodes(r) if re.fullmatch(r"\d", n["text"] or "")], texts=texts(r)[-8:])
    crashed("auth")


if __name__ == "__main__":
    which = sys.argv[1:] or ["all"]
    E.run(["logcat", "-c"]); E.run(["logcat", "-b", "crash", "-c"])
    steps = [("auth", auth), ("settings", lambda: (settings_controls("graphite"), settings_controls("white"))), ("usage", usage_tools_memory),
             ("studio", studio), ("agents", agents), ("library", library), ("back", back_paths), ("themes", themes_all)]
    for name, fn in steps:
        if "all" in which or name in which:
            try: fn()
            except SystemExit: raise
            except Exception as e:
                import traceback; note(f"{name} failed: {e}\n{traceback.format_exc()[-1500:]}"); check(f"{name}: script ran", False, err=str(e)[:200])
    E.finish()
    open(O + "/summary.txt", "w").write(f"FAILS {len(FAILS)}\n" + "\n".join(FAILS) + "\n")
    note(f"DONE, {len(FAILS)} failed checks: {FAILS}")
