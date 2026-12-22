#!/usr/bin/env python3
"""Robustness / stress run (tester t3). Reuses the helpers in explore.py.

Phases (each logs to flows/steps.txt and one JSON record per check to flows/explore.jsonl):
  A  every route x all 14 themes: opens, no crash/ANR, screenshot in t/
  B  big text (font_scale 1.3) on a small screen (wm density 520): every route + home in all themes,
     text-node overlap / off-screen check from uiautomator, screenshots in s/
  C  process death: open a screen, change something (tab, scroll, typed text), Home, am kill, reopen
     from the task; also plain resume from background with live effects
  D  frame timing + memory with live theme effects (christmas, cyber, autumn, fracture, graphite)
  E  back-button spam (during transitions too)
  F  monkey, several seeds, network off (so nothing can ever send a sign-in mail)
Seeds come from $SEEDS (space separated).
"""
import os, re, sys, time, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import explore as E

O = E.O; PKG = E.PKG; ACT = E.ACT
THEMES = "graphite white stone midnight christmas halloween summer spring autumn nature cyber retro luxury fracture".split()
ROUTES = "home onboarding login otp new agents agent history projects memory voice settings themes studio usage newchat inbox newwork tools".split()
note, sh, run, rec, dump, shot = E.note, E.sh, E.run, E.rec, E.dump, E.shot
T0 = time.time()
PIDS = open(f"{O}/pids.txt", "a", buffering=1)


def pid():
    p = sh(f"pidof {PKG}", 10).strip()
    if p: PIDS.write(f"{int(time.time())} {p}\n")
    return p


def start(route, theme, still=True, wait=6, more=""):
    sh(f"am force-stop {PKG}")
    extra = f"--es route {route} " if route else ""
    sh(f"am start -n {ACT} {extra}--es theme {theme} --ez still {'true' if still else 'false'} {more}")
    time.sleep(wait)
    pid()


def problems(tag):
    c = E.check_crash(tag); a = E.check_anr(tag)
    return ("CRASH" if c else "") + ("ANR" if a else "") + ("" if E.alive() else "DEAD")


def text_nodes(root):
    out = []
    if root is None: return out
    for n in root.iter("node"):
        if n.get("package") and n.get("package") != PKG: continue
        t = (n.get("text") or "").strip()
        if not t: continue
        b = E.bounds(n)
        if b[2] - b[0] < 2 or b[3] - b[1] < 2: continue
        out.append((t[:40], b))
    return out


def layout_issues(root, W, H):
    """Text nodes that overlap each other or run off the screen's sides."""
    tn = text_nodes(root); iss = []
    for t, b in tn:
        if b[0] < -2 or b[2] > W + 2: iss.append(f"OFFSCREEN '{t}' {b}")
    for i in range(len(tn)):
        for j in range(i + 1, len(tn)):
            (t1, a), (t2, b) = tn[i], tn[j]
            ix = min(a[2], b[2]) - max(a[0], b[0]); iy = min(a[3], b[3]) - max(a[1], b[1])
            if ix <= 4 or iy <= 4: continue
            # one inside the other = a field's text and its label/hint, ignore exact containment
            if (a[0] >= b[0] and a[2] <= b[2] and a[1] >= b[1] and a[3] <= b[3]) or (b[0] >= a[0] and b[2] <= a[2] and b[1] >= a[1] and b[3] <= a[3]):
                continue
            small = min((a[2] - a[0]) * (a[3] - a[1]), (b[2] - b[0]) * (b[3] - b[1]))
            if ix * iy > 0.15 * small: iss.append(f"OVERLAP '{t1}' {a} x '{t2}' {b}")
    return iss


# ---------------------------------------------------------------- A
def phase_a():
    note("===== A: every route x every theme =====")
    for th in THEMES:
        for r in ROUTES:
            tag = f"A-{r}-{th}"
            start(r, th, True, 5 if r != "home" else 8)
            p = problems(tag); f = E.focus()
            if PKG not in f and not p: p = "NOT OURS"
            shot(f"{O}/t/{tag}.jpg", 300)
            rec(kind="A", route=r, theme=th, result=p or "ok", focus=f[:80])
            if p: note(f"!!! {tag}: {p} focus={f[:80]}")
        note(f"A theme {th} done ({int(time.time() - T0)}s)")


# ---------------------------------------------------------------- B
def phase_b():
    note("===== B: font_scale 1.3 + small screen =====")
    sh("settings put system font_scale 1.3"); sh("wm density 520"); time.sleep(4)
    W = 1080; H = 2280
    def one(r, th, tag):
        start(r, th, True, 8)
        p = problems(tag)
        root = dump(); iss = layout_issues(root, W, H)
        shot(f"{O}/s/{tag}.jpg", 540)
        rec(kind="B", route=r, theme=th, result=p or "ok", issues=iss[:30])
        note(f"{tag}: {p or 'ok'} issues={len(iss)} {iss[:4]}")
        # the lower half of long screens
        if r in ("settings", "agent", "new", "newwork", "studio", "themes", "usage", "tools", "agents", "memory"):
            E.scroll_down(); E.scroll_down()
            root = dump(); iss2 = layout_issues(root, W, H)
            shot(f"{O}/s/{tag}-p2.jpg", 540)
            rec(kind="B", route=r, theme=th, page=2, issues=iss2[:30])
            if iss2: note(f"{tag} p2 issues={len(iss2)} {iss2[:4]}")
    for r in ROUTES: one(r, "graphite", f"B-{r}-graphite")
    for r in ("settings", "agent", "new", "login", "onboarding"): one(r, "white", f"B-{r}-white")
    for th in THEMES[1:]: one("home", th, f"B-home-{th}")
    sh("settings put system font_scale 1.0"); sh("wm density reset"); time.sleep(4)


# ---------------------------------------------------------------- C
def reopen(wait=12):
    # no extras: matches the task's root intent, so the task is brought back (restored from saved state if the process died)
    sh(f"am start -n {ACT}"); time.sleep(wait); pid()


def kill_bg():
    sh("input keyevent KEYCODE_HOME"); time.sleep(4)
    before = sh(f"pidof {PKG}", 10).strip()
    for _ in range(4):   # "am kill" leaves an app alone while it still counts as visible, which takes a while here
        sh(f"am kill {PKG}"); time.sleep(4)
        after = sh(f"pidof {PKG}", 10).strip()
        if after != before: break
    return before, after


def texts(root):
    return sorted(E.sig(root))


def death_case(name, route, theme, prep):
    tag = f"C-{name}"
    start(route, theme, True, 12)
    info = prep() or {}
    root = dump(); want = E.sig(root); t1 = E.title(root)
    shot(f"{O}/s/{tag}-1before.jpg", 540)
    b, a = kill_bg()
    reopen()
    p = problems(tag)
    root2 = dump(); got = E.sig(root2); t2 = E.title(root2)
    shot(f"{O}/s/{tag}-2after.jpg", 540)
    keep = info.get("expect")
    if keep:
        typed = field_text(root); note(f"{tag}: asked for '{keep[:20]}', field shows '{typed[:20]}' ({len(typed)} chars)")
        keep = typed or keep
    ok = (keep or E.same(want, got, 0.6)) and (keep is None or (field_text(root2) == keep))
    rec(kind="C", name=name, pid_before=b, pid_after_kill=a, title_before=t1, title_after=t2, expect=(keep or "")[:40],
        result=p or ("restored" if ok else "LOST"), missing=sorted(want - got)[:10])
    note(f"{tag}: killed {b}->{a or 'none'} title {t1} -> {t2} expect={(keep or "")[:20]} -> {p or ('restored' if ok else 'LOST')}")


def field_text(root):
    for n in (root.iter("node") if root is not None else []):
        if (n.get("class") or "").endswith("EditText"): return n.get("text") or ""
    return ""


def tap_label(label, contains=False):
    root = dump()
    for c in E.clickables(root):
        if (c["label"] == label) or (contains and label in c["label"]):
            sh(f"input tap {c['c'][0]} {c['c'][1]}"); time.sleep(4); return True
    note(f"tap_label miss '{label}'")
    return False


def secret_case():
    start("agent", "graphite", True, 12)
    shot(f"{O}/s/C-secret-0.jpg", 540)
    typed = type_into_first_field("sk-stresssecret"); root = dump()
    eds = lambda r: [(n.get("text") or "", n.get("password")) for n in r.iter("node") if (n.get("class") or "").endswith("EditText")] if r is not None else []
    e1 = eds(root); shot(f"{O}/s/C-secret-1before.jpg", 540)
    b, a = kill_bg(); reopen(); root = dump(); e2 = eds(root); shot(f"{O}/s/C-secret-2after.jpg", 540)
    p = problems("C-secret")
    leaked = any(len(x[0]) >= 10 and (set(x[0]) <= set("•*") or "stresssecret" in x[0]) for x in e2)
    ok = typed and len(e1) > 0 and e1[0][0] != "" and not leaked
    rec(kind="C", name="api key not in saved state", before=e1, after=e2, pid_before=b, pid_after_kill=a, result=p or ("not saved" if ok else "CHECK"))
    note(f"C-secret: killed {b}->{a or 'none'} field before={e1} after={e2} -> {p or ('not saved' if ok else 'CHECK')}")


def type_into_first_field(txt, times=1):
    eds = []
    for _ in range(4):   # the page may still be settling
        root = dump()
        eds = [n for n in root.iter("node") if (n.get("class") or "").endswith("EditText")] if root is not None else []
        if eds: break
        time.sleep(3)
    if not eds: note("no EditText"); return False
    b = E.bounds(eds[0]); sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}"); time.sleep(6)
    # short pieces: at 1-2 frames a second the emulator drops keys that come in one burst. No Back afterwards:
    # if the keyboard is not up yet, Back leaves the screen
    step = 3 if times == 1 else len(txt)
    for _ in range(times):
        for i in range(0, len(txt), step): sh(f"input text {txt[i:i + step]}", 90); time.sleep(1.5)
    time.sleep(4)
    return True


def phase_c():
    note("===== C: process death and restore =====")
    death_case("settings-tab", "home", "graphite", lambda: (tap_label("설정"), {"expect": None})[1])
    death_case("history-tab", "home", "white", lambda: (tap_label("기록"), {"expect": None})[1])
    death_case("settings-scrolled", "settings", "midnight", lambda: (E.scroll_down(), E.scroll_down(), {})[2])
    death_case("new-topic-typed", "new", "graphite", lambda: (type_into_first_field("stresstopic"), {"expect": "stresstopic"})[1])
    death_case("newwork-typed", "newwork", "graphite", lambda: (type_into_first_field("stresswork"), {"expect": "stresswork"})[1])
    death_case("home-ask-typed", "home", "graphite", lambda: (type_into_first_field("stressask"), {"expect": "stressask"})[1])
    death_case("login-email-typed", "login", "graphite", lambda: (type_into_first_field("a@b.invalid"), {"expect": "a@b.invalid"})[1])
    # a long paste: over the saved-state cap it may be lost when the process dies, but nothing may crash
    death_case("new-topic-8k", "new", "graphite", lambda: (type_into_first_field("x" * 2000, 4), {"expect": "xxxxxxxx"})[1])
    # secrets: a half-typed API key must NOT come back after process death (it would mean it was written to saved state)
    secret_case()
    death_case("studio", "studio", "white", lambda: {})
    death_case("themes-scrolled", "themes", "christmas", lambda: (E.scroll_down(), {})[1])
    death_case("agent", "agent", "cyber", lambda: (E.scroll_down(), {})[1])
    # a config change (font size changed in system settings while the app is in the background) recreates the activity
    start("home", "graphite", True, 12); tap_label("설정"); E.scroll_down()
    w = E.sig(dump()); sh("input keyevent KEYCODE_HOME"); time.sleep(3)
    sh("settings put system font_scale 1.15"); time.sleep(3); reopen(10)
    g = E.sig(dump()); p = problems("C-fontchange")
    rec(kind="C", name="font size changed in background", result=p or ("kept" if E.same(w, g, 0.5) else "LOST"), title_after=E.title(dump()))
    note(f"C-fontchange -> {p or ('kept' if E.same(w, g, 0.5) else 'LOST')}")
    sh("settings put system font_scale 1.0"); time.sleep(3)
    # plain resume (no kill) with live effects, several times
    for th in ("christmas", "fracture", "cyber", "autumn"):
        start("home", th, False, 15)
        for i in range(3):
            sh("input keyevent KEYCODE_HOME"); time.sleep(5); reopen(6)
        p = problems(f"C-resume-{th}"); shot(f"{O}/t/C-resume-{th}.jpg", 300)
        rec(kind="C", name=f"resume x3 live {th}", result=p or "ok", focus=E.focus()[:80])
        note(f"C-resume-{th}: {p or 'ok'}")


# ---------------------------------------------------------------- D
def gfx_parse(s):
    d = {}
    for k, rx in [("frames", r"Total frames rendered: (\d+)"), ("janky", r"Janky frames: (\d+) \(([\d.]+)%\)"),
                  ("p50", r"50th percentile: (\d+)ms"), ("p90", r"90th percentile: (\d+)ms"), ("p95", r"95th percentile: (\d+)ms"),
                  ("p99", r"99th percentile: (\d+)ms"), ("slow_ui", r"Number Slow UI thread: (\d+)"),
                  ("slow_draw", r"Number Slow issue draw commands: (\d+)"), ("deadline", r"Number Frame deadline missed: (\d+)")]:
        m = re.search(rx, s)
        if m: d[k] = float(m.group(2)) if k == "janky" else int(m.group(1))
    return d


def pss():
    s = sh(f"dumpsys meminfo {PKG}", 60)
    m = re.search(r"TOTAL PSS:\s+(\d+)", s) or re.search(r"TOTAL\s+(\d+)", s)
    j = re.search(r"Java Heap:\s+(\d+)", s); n = re.search(r"Native Heap:\s+(\d+)", s); g = re.search(r"Graphics:\s+(\d+)", s)
    v = re.search(r"Views:\s+(\d+)", s)
    return dict(pss=int(m.group(1)) if m else -1, java=int(j.group(1)) if j else -1, native=int(n.group(1)) if n else -1,
                gfx=int(g.group(1)) if g else -1)


def measure(th, tag, dur):
    start("home", th, False, 15, f"--ei fxwarm {os.environ.get('FX_WARM', '240')}")   # the snow / leaves have been falling for 4 minutes
    sh(f"dumpsys gfxinfo {PKG} reset", 30)
    mem = []; t = 0; early = {}
    while t < dur:
        time.sleep(30); t += 30
        mem.append(pss())
        if t == 60:   # the first minute apart from the rest: does it get slower as things pile up?
            early = gfx_parse(sh(f"dumpsys gfxinfo {PKG}", 60)); sh(f"dumpsys gfxinfo {PKG} reset", 30)
        if not E.alive(): break
    g = sh(f"dumpsys gfxinfo {PKG}", 60)
    open(f"{O}/gfx-{th}-{tag}.txt", "w").write(g)
    gp = gfx_parse(g); p = problems(f"D-{th}-{tag}")
    # CPU time of the app over 20 s, by thread: less noisy than frame times on a software-rendered emulator
    cpu = cpu_secs(20)
    shot(f"{O}/t/D-{th}-{tag}.jpg", 540)
    rec(kind="D", theme=th, apk=tag, secs=t, first_minute=early, gfx=gp, cpu20s=cpu, mem=mem, result=p or "ok")
    note(f"D {th} [{tag}]: first min {early} | later {gp} cpu20s={cpu} pss={[m['pss'] for m in mem]} java={[m['java'] for m in mem]} {p}")


def cpu_secs(secs):
    def read():
        d = {}
        p = pid().split(" ")[0]
        for l in sh(f"cat /proc/{p}/task/*/stat", 20).splitlines():
            m = re.match(r"\d+ \((.*)\) \S (.*)", l)
            if m: f = m.group(2).split(); d[m.group(1)] = d.get(m.group(1), 0) + int(f[10]) + int(f[11])
        return d
    a = read(); time.sleep(secs); b = read()
    d = {k: (b[k] - a.get(k, 0)) / 100 for k in b}
    top = sorted(d.items(), key=lambda x: -x[1])[:4]
    return dict(total=round(sum(d.values()), 2), top=[(k, round(v, 2)) for k, v in top])


def install(apk):
    run(["uninstall", PKG], 90); r = run(["install", "-r", "-g", apk], 300); note(f"install {apk}: {r.strip()[-40:]}"); time.sleep(15)


def phase_d():
    note("===== D: frame timing + memory, live effects =====")
    import glob
    dur = int(os.environ.get("FX_SECS", "150"))
    before = glob.glob("apk-before/*.apk"); after = glob.glob("apk/*.apk")
    ths = os.environ.get("FX_THEMES", "christmas cyber autumn fracture graphite").split()
    # before, after, before, after: so drift of the shared CI machine shows up instead of looking like a change
    plan = [("before1", before), ("after1", after), ("before2", before), ("after2", after)] if before else [("after1", None)]
    for tag, apk in plan:
        if apk: install(apk[0])
        for th in ths: measure(th, tag, dur)
    # memory across many screen changes in one process (leak check): open/close settings & agents 15x
    start("home", "graphite", True, 12); m0 = pss()
    for i in range(15):
        for lab in ("설정", "AI", "기록"):
            tap_label(lab)
        E.back(3)   # any tab -> Home; a second Back would leave the app
    sh(f"am send-trim-memory {PKG} RUNNING_LOW"); time.sleep(5); m1 = pss()
    rec(kind="D", name="45 tab switches", before=m0, after=m1, result=problems("D-tabs") or "ok")
    note(f"D tabs leak check: {m0} -> {m1}")


# ---------------------------------------------------------------- E
def phase_e():
    note("===== E: back spam =====")
    for th in ("graphite", "christmas"):
        start("home", th, th != "graphite", 12)
        for lab in ("설정", "AI", "기록", "설정"):
            tap_label(lab)
        # 25 Backs as fast as adb can send them
        sh("for i in $(seq 25); do input keyevent KEYCODE_BACK; done", 120); time.sleep(4)
        p = problems(f"E-{th}")
        rec(kind="E", name=f"25 fast backs {th}", result=p or "ok", focus=E.focus()[:80])
        note(f"E {th}: {p or 'ok'} focus={E.focus()[:60]}")
    # tap a destination and Back at once, 20 times (Back during the transition)
    start("settings", "graphite", True, 10)
    root = dump(); cs = [c for c in E.clickables(root) if c["label"] and c["cls"] != "EditText"][:6]
    for i in range(20):
        c = cs[i % len(cs)] if cs else None
        if c: sh(f"input tap {c['c'][0]} {c['c'][1]}; input keyevent KEYCODE_BACK")
        time.sleep(0.4)
    time.sleep(4); p = problems("E-transition")
    rec(kind="E", name="tap+Back during transition x20", result=p or "ok", focus=E.focus()[:80])
    note(f"E transition: {p or 'ok'}")


# ---------------------------------------------------------------- F
def phase_f():
    note("===== F: monkey =====")
    sh("svc wifi disable"); sh("svc data disable"); time.sleep(3)
    seeds = os.environ.get("SEEDS", "11 22").split()
    n = os.environ.get("MONKEY_N", "2000")
    for s in seeds:
        for th in ("graphite", "christmas"):
            start("home", th, th == "graphite", 12)
            out = sh(f"monkey -p {PKG} -s {s} --throttle 300 --pct-syskeys 5 --pct-appswitch 2 --pct-anyevent 0 --ignore-security-exceptions -v {n}", 1800)
            open(f"{O}/monkey-{s}-{th}.txt", "w").write(out)
            bad = re.findall(r"// (CRASH|NOT RESPONDING).*", out)
            p = problems(f"F-{s}-{th}")
            shot(f"{O}/t/F-{s}-{th}.jpg", 300)
            fin = "finished" if "Monkey finished" in out else "ABORTED"
            rec(kind="F", seed=s, theme=th, events=n, monkey=fin, bad=bad[:5], result=p or ("ok" if not bad else "BAD"))
            note(f"F seed {s} {th}: {fin} {bad[:3]} {p}")
    sh("svc wifi enable"); sh("svc data enable")


if __name__ == "__main__":
    which = (sys.argv[1:] or ["ABCDEF"])[0]
    run(["logcat", "-G", "16M"]); run(["logcat", "-c"]); run(["logcat", "-b", "crash", "-c"])
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    for ph, fn in [("C", phase_c), ("B", phase_b), ("D", phase_d), ("E", phase_e), ("F", phase_f), ("A", phase_a)]:
        if ph not in which: continue
        t = time.time()
        try: fn()
        except SystemExit: raise
        except Exception as e: note(f"phase {ph} failed: {e!r}")
        note(f"phase {ph} took {int(time.time() - t)}s")
        sh("settings put system font_scale 1.0"); sh("wm density reset")
    E.finish()
