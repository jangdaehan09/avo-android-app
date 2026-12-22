#!/usr/bin/env python3
"""Button tester: opens screens on the emulator, presses every clickable it can find (scrolling down the page),
and records what each press did: opened another screen, opened a dialog, changed something on the page,
left the app, crashed, or did nothing visible. For every press that moved somewhere it also presses Back and
checks that Back returns to where we were. Never confirms a destructive dialog and never sends a sign-in mail.

Output (in flows/): steps.txt (human log), explore.jsonl (one record per press), t/*.jpg (small after-shots),
s/*.jpg (screens reached), crash/ANR evidence.
"""
import json, os, re, subprocess, sys, time, xml.etree.ElementTree as ET

O = "flows"; PKG = "app.avo.debug"; ACT = PKG + "/app.avo.MainActivity"
os.makedirs(O + "/t", exist_ok=True); os.makedirs(O + "/s", exist_ok=True)
LOG = open(O + "/steps.txt", "a", buffering=1)
REC = open(O + "/explore.jsonl", "a", buffering=1)
try:
    from PIL import Image, ImageChops, ImageStat
except Exception:
    Image = None

W, H = 1080, 2280
# never press these: they send mail, or confirm something that cannot be undone
NEVER = ["메일 다시 받기", "로그인 메일 받기", "영구 삭제"]
N = [0]
CRASH = [0]


def note(s):
    LOG.write(f"[{time.strftime('%H:%M:%S')}] {s}\n")


def run(args, t=40, binary=False):
    try:
        r = subprocess.run(["adb"] + args, capture_output=True, timeout=t)
        return r.stdout if binary else r.stdout.decode("utf-8", "replace")
    except Exception as e:
        note(f"adb {' '.join(args)[:80]} failed: {e}")
        return b"" if binary else ""


def sh(cmd, t=40):
    return run(["shell", cmd], t)


def device_ok():
    return "device" in run(["get-state"], 10)


def focus():
    m = re.search(r"mCurrentFocus=(.*)", sh("dumpsys window | grep mCurrentFocus", 20))
    return (m.group(1).strip() if m else "")


def alive():
    return sh(f"pidof {PKG}", 10).strip() != ""


def ours():
    return PKG in focus()


def check_crash(tag):
    c = run(["logcat", "-d", "-b", "crash"], 30)
    n = len(c.splitlines())
    if n != CRASH[0]:
        CRASH[0] = n
        open(f"{O}/crash-{tag}.txt", "w").write(c)
        note(f"!!! NEW CRASH LINES after {tag}")
        return True
    return False


def check_anr(tag):
    w = sh("dumpsys window | grep -E \"Application Not Responding|isn't responding\"", 20)
    if w.strip():
        note(f"!!! ANR DIALOG at {tag}: {w.strip()[:200]}")
        open(f"{O}/anr-{tag}.txt", "w").write(sh("dumpsys activity anr", 30) + run(["logcat", "-d"], 30)[-20000:])
        sh("input keyevent KEYCODE_ENTER"); time.sleep(3)
        return True
    return False


def dump():
    for i in range(3):
        out = sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", 45)   # a failed dump must not hand back the previous screen
        xml = sh("cat /sdcard/ui.xml", 20)
        if "<hierarchy" in xml:
            try:
                return ET.fromstring(xml[xml.index("<hierarchy"):])
            except Exception as e:
                note(f"dump parse failed: {e}")
        note(f"dump failed ({i + 1}): {out.strip()[:160]}")
        if not device_ok():
            note("!!! EMULATOR GONE"); finish(); sys.exit(1)
        time.sleep(3)
    return None


def bounds(n):
    m = re.findall(r"\d+", n.get("bounds") or "")
    return tuple(map(int, m)) if len(m) == 4 else (0, 0, 0, 0)


def own_label(n):
    return ((n.get("text") or "").strip() or (n.get("content-desc") or "").strip())


def label_of(n):
    l = own_label(n)
    if l: return l
    parts = []
    for d in n.iter("node"):
        s = own_label(d)
        if s and s not in parts: parts.append(s)
        if len(" ".join(parts)) > 40: break
    return " ".join(parts)[:60]


def clickables(root):
    out = []
    if root is None: return out
    for n in root.iter("node"):
        if n.get("package") and n.get("package") != PKG: continue
        if n.get("clickable") != "true" and n.get("checkable") != "true" and n.get("long-clickable") != "true": continue
        x1, y1, x2, y2 = bounds(n)
        if x2 - x1 < 4 or y2 - y1 < 4: continue
        if y2 < 60 or y1 > H - 10: continue
        out.append(dict(label=label_of(n), own=own_label(n), cls=(n.get("class") or "").split(".")[-1],
                        enabled=n.get("enabled") == "true", checked=n.get("checked"), b=(x1, y1, x2, y2),
                        c=((x1 + x2) // 2, (y1 + y2) // 2), w=x2 - x1, h=y2 - y1))
    return out


TIME = re.compile(r"^[\d\s:.,%원·/-]*$|전$|초\)$")


def sig(root):
    s = set()
    if root is None: return s
    for n in root.iter("node"):
        if n.get("package") and n.get("package") != PKG: continue
        l = own_label(n)
        if l and not TIME.search(l): s.add(l[:40])
    return s


def same(a, b, k=0.6):
    if not a and not b: return True
    j = len(a & b) / max(1, len(a | b))
    return j >= k


def title(root):
    """The screen's title: the top-most larger text under the status bar."""
    best = None
    if root is None: return "?"
    for n in root.iter("node"):
        t = (n.get("text") or "").strip()
        if not t: continue
        x1, y1, x2, y2 = bounds(n)
        if y1 < 90 or y1 > 700: continue
        if best is None or y1 < best[0]: best = (y1, t)
    return best[1][:30] if best else "?"


def has_dialog(root):
    # Compose dialogs live in their own window; the dump then has only the dialog's nodes, small and centred
    if root is None: return False
    nodes = [bounds(n) for n in root.iter("node")]
    if not nodes: return False
    top = nodes[0]
    return (top[2] - top[0]) < W - 20 and (top[3] - top[1]) < H - 300


def shot(path, small=360):
    raw = run(["exec-out", "screencap", "-p"], 30, binary=True)
    if not raw or Image is None:
        if raw: open(path.rsplit(".", 1)[0] + ".png", "wb").write(raw)
        return None
    import io
    try:
        im = Image.open(io.BytesIO(raw)).convert("RGB")
    except Exception:
        return None
    th = im.resize((small, int(im.height * small / im.width)))
    th.save(path, quality=70)
    return th


def diff(a, b):
    if a is None or b is None: return -1
    try:
        g1 = a.convert("L").crop((0, 20, a.width, a.height)); g2 = b.convert("L").crop((0, 20, b.width, b.height))
        return round(ImageStat.Stat(ImageChops.difference(g1, g2)).mean[0], 2)
    except Exception:
        return -1


def launch(route, theme, wait=13):
    sh(f"am force-stop {PKG}")
    extra = f"--es route {route} " if route else ""
    sh(f"am start -n {ACT} {extra}--es theme {theme} --ez still true")
    time.sleep(wait)
    for i in range(4):
        if ours(): break
        sh("input keyevent KEYCODE_BACK"); time.sleep(2)
        sh(f"am start -n {ACT} {extra}--es theme {theme} --ez still true"); time.sleep(6)
    note(f"launch route={route} theme={theme} focus={focus()[:80]}")


def scroll_down():
    sh(f"input swipe 540 1750 540 950 700"); time.sleep(2.5)


def back(wait=3.5):
    sh("input keyevent KEYCODE_BACK"); time.sleep(wait)


def rec(**k):
    REC.write(json.dumps(k, ensure_ascii=False) + "\n")


def goto(route, theme, page):
    launch(route, theme)
    for _ in range(page): scroll_down()


def find(root, key, near=None):
    cs = clickables(root)
    if key:
        hits = [c for c in cs if c["label"] == key]
        if hits:
            if near: hits.sort(key=lambda c: abs(c["c"][1] - near[1]) + abs(c["c"][0] - near[0]))
            return hits[0]
    if near:
        cs = [c for c in cs if not c["label"]]
        cs.sort(key=lambda c: abs(c["c"][1] - near[1]) + abs(c["c"][0] - near[0]))
        if cs and abs(cs[0]["c"][1] - near[1]) + abs(cs[0]["c"][0] - near[0]) < 60: return cs[0]
    return None


def explore(route, theme, pages=4, max_taps=34):
    tag = f"{route}-{theme}"
    note(f"===== EXPLORE {tag} =====")
    launch(route, theme)
    root = dump()
    if root is None: note(f"no dump for {tag}"); return
    home_sig = sig(root)
    N[0] += 1; shot(f"{O}/s/{N[0]:03d}-{tag}.jpg", 540)
    rec(kind="screen", route=route, theme=theme, title=title(root), clickables=[(c["label"], c["b"], c["enabled"]) for c in clickables(root)])
    seen = set(); taps = 0
    for page in range(pages):
        if page > 0:
            goto(route, theme, page)
        root = dump(); psig = sig(root)
        if page > 0:
            new = [c for c in clickables(root) if (c["label"] or f"@{c['c']}") not in seen]
            if not new: note(f"{tag}: page {page} adds nothing, stop"); break
            N[0] += 1; shot(f"{O}/s/{N[0]:03d}-{tag}-p{page}.jpg", 540)
        base = shot(f"{O}/t/base.jpg")
        time.sleep(1.0)
        base2 = shot(f"{O}/t/base.jpg")
        noise = max(diff(base, base2), 0) if base else 0
        todo = [c for c in clickables(root) if (c["label"] or f"@{c['c']}") not in seen]
        for c0 in todo:
            key = c0["label"] or f"@{c0['c']}"
            seen.add(key)
            if taps >= max_taps: break
            r = dict(kind="tap", route=route, theme=theme, page=page, label=c0["label"], cls=c0["cls"], b=c0["b"], size=(c0["w"], c0["h"]), enabled=c0["enabled"])
            small = min(c0["w"], c0["h"]) < 105  # 48dp at 2.75x
            if small: r["small_target"] = True
            if any(x in c0["label"] for x in NEVER):
                r["result"] = "SKIPPED (sends mail / irreversible)"; rec(**r); note(f"{tag} skip '{c0['label']}'"); continue
            if not c0["enabled"]:
                r["result"] = "DISABLED"; rec(**r); note(f"{tag} '{key}' disabled"); continue
            # make sure we are on the right page of the right screen
            cur = dump()
            if not ours() or not same(sig(cur), psig, 0.5):
                goto(route, theme, page); cur = dump()
            c = find(cur, c0["label"], c0["c"])
            if c is None:
                goto(route, theme, page); c = find(dump(), c0["label"], c0["c"])
            if c is None:
                r["result"] = "NOT FOUND AGAIN"; rec(**r); note(f"{tag} MISS '{key}'"); continue
            before = shot(f"{O}/t/before.jpg")
            sh(f"input tap {c['c'][0]} {c['c'][1]}"); taps += 1
            time.sleep(3.5)
            N[0] += 1; n = N[0]
            after = shot(f"{O}/t/{n:03d}-{tag}.jpg")
            r["shot"] = f"t/{n:03d}-{tag}.jpg"
            crashed = check_crash(f"{n:03d}"); check_anr(f"{n:03d}")
            if not alive() or crashed:
                r["result"] = "CRASH"; r["focus"] = focus(); rec(**r); note(f"!!! {tag} '{key}' -> CRASH"); launch(route, theme); continue
            f = focus()
            if PKG not in f:
                r["result"] = "LEFT APP"; r["focus"] = f[:100]
                back(3)
                if PKG not in focus(): back(3)
                r["back"] = "returned" if ours() and same(sig(dump()), psig, 0.5) else ("in app, other screen" if ours() else "still outside")
                rec(**r); note(f"{tag} '{key}' -> LEFT APP ({f[:60]}), back {r['back']}"); continue
            aroot = dump(); asig = sig(aroot)
            d = diff(before, after)
            r["diff"] = d; r["noise"] = noise
            if has_dialog(aroot):
                r["result"] = "DIALOG"; r["dialog"] = sorted(asig)[:12]
                back(3)
                r["back"] = "dismissed" if same(sig(dump()), psig, 0.5) else "NOT dismissed"
                if r["back"] != "dismissed":
                    back(3)
            elif not same(asig, psig, 0.45):
                r["result"] = "NAV"; r["to"] = title(aroot)
                shot(f"{O}/s/{n:03d}-{tag}-to.jpg", 540)
                back(4)
                if not alive() or not ours():
                    r["back"] = "EXITED APP"
                else:
                    broot = dump(); bs = sig(broot)
                    r["back"] = "returned" if same(bs, psig, 0.5) or same(bs, home_sig, 0.5) else f"WRONG: {title(broot)}"
            elif asig != psig:
                r["result"] = "CHANGED PAGE TEXT"; r["added"] = sorted(asig - psig)[:8]; r["removed"] = sorted(psig - asig)[:8]
            elif d > noise + 1.5:
                r["result"] = "VISUAL CHANGE"
            else:
                r["result"] = "NO VISIBLE EFFECT"
            rec(**r)
            note(f"{tag} p{page} tap '{key}' -> {r['result']} {r.get('to', '')} {('back=' + r['back']) if 'back' in r else ''} diff={d}")
        if taps >= max_taps: break


def scripted():
    """Flows that need a sequence: onboarding back, tab-bar back stack, typing, rotation, back mashing."""
    note("===== SCRIPTED =====")
    # 1 · first run with a clean app: onboarding, then hardware Back on page 2
    sh(f"pm clear {PKG}"); sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    sh(f"am start -n {ACT} --ez still true --es theme graphite"); time.sleep(18)
    root = dump(); note(f"first run title={title(root)} sig={sorted(sig(root))[:6]}")
    shot(f"{O}/s/onb-1.jpg", 540)
    c = find(root, "다음")
    if c:
        sh(f"input tap {c['c'][0]} {c['c'][1]}"); time.sleep(4)
        p2 = sig(dump()); shot(f"{O}/s/onb-2.jpg", 540)
        back(4)
        r = "EXITED APP" if not ours() else ("stayed on page 2" if same(sig(dump()), p2, 0.7) else "went to page 1")
        rec(kind="flow", name="onboarding page 2 + hardware Back", result=r); note(f"onboarding back -> {r}")
    # 2 · bottom tabs then Back, Back, Back
    launch("home", "graphite", 18)
    path = []
    for tab in ["기록", "AI", "설정", "기록", "AI"]:
        c = find(dump(), tab)
        if not c: path.append(f"MISS {tab}"); continue
        sh(f"input tap {c['c'][0]} {c['c'][1]}"); time.sleep(4); path.append(title(dump()))
    backs = []
    for i in range(6):
        back(3.5)
        backs.append(title(dump()) if ours() else "EXITED")
        if backs[-1] == "EXITED": break
    rec(kind="flow", name="tabs 기록→AI→설정→기록→AI then Back x6", path=path, backs=backs)
    note(f"tabs path={path} backs={backs}")
    # 3 · new debate: type a topic, check the start button state
    launch("new", "graphite")
    c = find(dump(), "예: 주 4일제를 도입해야 할까?")
    if c:
        sh(f"input tap {c['c'][0]} {c['c'][1]}"); time.sleep(2); sh("input text test"); time.sleep(2); sh("input keyevent KEYCODE_ESCAPE"); time.sleep(2)
        st = [x for x in clickables(dump()) if "토론 시작" in x["label"]]
        rec(kind="flow", name="new debate typed topic, no AIs", start_enabled=[x["enabled"] for x in st])
        shot(f"{O}/s/new-typed.jpg", 540)
    # 4 · home ask bar: type and send while signed out
    launch("home", "graphite", 18)
    root = dump()
    c = find(root, "ASTRA에게 무엇이든 물어보세요")
    edits = [x for x in clickables(root) if x["cls"] == "EditText"]
    tgt = c or (edits[0] if edits else None)
    if tgt:
        sh(f"input tap {tgt['c'][0]} {tgt['c'][1]}"); time.sleep(2); sh("input text hello"); time.sleep(2)
        sh("input keyevent KEYCODE_ENTER"); time.sleep(6)
        a = dump(); rec(kind="flow", name="home ask bar send (signed out)", title=title(a), texts=sorted(sig(a))[:15])
        shot(f"{O}/s/ask-sent.jpg", 540)
    # 5 · studio opened and left without touching anything: does the theme change?
    launch("settings", "white")
    t0 = sorted(sig(dump()))
    c = find(dump(), "테마 스튜디오 내 색과 모서리로 만들기") or next((x for x in clickables(dump()) if "테마 스튜디오" in x["label"]), None)
    if c:
        sh(f"input tap {c['c'][0]} {c['c'][1]}"); time.sleep(4); back(4)
        after = dump(); theme_line = [s for s in sig(after) if "테마 ·" in s or s.endswith("테마")]
        rec(kind="flow", name="open studio and leave untouched (white theme)", settings_theme_after=theme_line)
        shot(f"{O}/s/studio-left.jpg", 540)
    # 6 · rotation on two screens
    for r in ["home", "settings"]:
        launch(r, "graphite", 15)
        sh("settings put system user_rotation 1"); time.sleep(10); shot(f"{O}/s/rot-{r}-land.jpg", 540)
        rec(kind="flow", name=f"rotate {r}", alive=alive(), title=title(dump()))
        sh("settings put system user_rotation 0"); time.sleep(8)
    # 7 · rapid taps and back mashing
    launch("home", "graphite", 18)
    c = find(dump(), "알림")
    if c:
        for _ in range(6): sh(f"input tap {c['c'][0]} {c['c'][1]}")
        time.sleep(5); depth = 0
        for i in range(8):
            back(2)
            if not ours(): break
            depth += 1
        rec(kind="flow", name="bell tapped 6x fast, then Back until exit", backs_inside_app=depth)
        note(f"rapid bell: {depth} backs before leaving app")
    check_crash("scripted")


def finish():
    open(f"{O}/crash.txt", "w").write(run(["logcat", "-d", "-b", "crash"], 30))
    lg = run(["logcat", "-d"], 60)
    open(f"{O}/log.txt", "w").write("\n".join(l for l in lg.splitlines() if re.search(r"AndroidRuntime|FATAL|ANR in|avo", l))[-200000:])


if __name__ == "__main__":
    which = sys.argv[1:] or ["all"]
    run(["logcat", "-c"]); run(["logcat", "-b", "crash", "-c"])
    if "all" in which or "scripted" in which:
        try: scripted()
        except Exception as e: note(f"scripted failed: {e}")
    plan = [("home", "graphite"), ("settings", "graphite"), ("agents", "graphite"), ("agent", "graphite"), ("new", "graphite"),
            ("newwork", "graphite"), ("newchat", "graphite"), ("voice", "graphite"), ("history", "graphite"), ("projects", "graphite"),
            ("memory", "graphite"), ("themes", "graphite"), ("studio", "graphite"), ("usage", "graphite"), ("tools", "graphite"),
            ("inbox", "graphite"), ("login", "graphite"), ("otp", "graphite"), ("onboarding", "graphite"),
            ("home", "white"), ("settings", "white"), ("agent", "white"), ("new", "white"), ("history", "white"),
            ("home", "christmas"), ("settings", "christmas"), ("tools", "christmas")]
    if "all" in which or "explore" in which:
        for route, theme in plan:
            try: explore(route, theme)
            except SystemExit: raise
            except Exception as e: note(f"explore {route}-{theme} failed: {e}")
    finish()
