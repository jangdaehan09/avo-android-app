#!/usr/bin/env python3
"""Tester t1: drives the core flows hard (home + quick chips + ask bar, new debate, debate room, result, new work room,
work room with the invited-AI card, 1:1 chat, inbox) in graphite, white and christmas. The rooms open as debug sample
rooms (app.avo.ai.Demo, routes debate / debate-stall / result / work / work-plan / chat) because CI is signed out.
Every step saves a screenshot t/NNN-name.jpg and one line in t1.jsonl: what was checked, and OK / BAD."""
import json, re, sys, time
sys.path.insert(0, ".github")
import explore as E
from explore import sh, dump, shot, note, ours, alive, check_crash, check_anr, launch, back, O

# the screen is set to 540x1140 at 220 dpi (flows-t1.sh)
E.W, E.H = 540, 1140
E.scroll_down = lambda: (sh("input swipe 270 875 270 475 700"), time.sleep(2.5))


def _title(root):
    best = None
    for n in (root.iter("node") if root is not None else []):
        t = (n.get("text") or "").strip(); y = E.bounds(n)[1]
        if t and 45 <= y <= 350 and (best is None or y < best[0]): best = (y, t)
    return best[1][:30] if best else "?"


E.title = _title
T0 = time.time()
REC = open(O + "/t1.jsonl", "a", buffering=1)
N = [0]
BAD = []


def snap(name):
    N[0] += 1
    shot(f"{O}/t/{N[0]:03d}-{name}.jpg", 540)
    return f"t/{N[0]:03d}-{name}.jpg"


def record(name, ok, **k):
    k.update(step=name, ok=ok)
    if not ok: BAD.append(name)
    crashed = check_crash(name.replace(" ", "_")[:40]); check_anr(name.replace(" ", "_")[:40])
    if crashed or not alive(): k["crash"] = True; k["ok"] = False; BAD.append(name + " CRASH")
    REC.write(json.dumps(k, ensure_ascii=False) + "\n")
    note(f"T1 {'OK ' if k['ok'] else 'BAD'} {name} {json.dumps({x: y for x, y in k.items() if x not in ('step', 'ok')}, ensure_ascii=False)[:300]}")


def nodes(root):
    if root is None: return []
    return [n for n in root.iter("node") if (n.get("package") or E.PKG) == E.PKG]


def texts(root):
    return [E.own_label(n) for n in nodes(root) if E.own_label(n)]


def has(root, s):
    return any(s in t for t in texts(root))


def node(root, key, exact=False, last=False):
    hits = [n for n in nodes(root) if (E.own_label(n) == key if exact else key in E.own_label(n))]
    if not hits: return None
    return hits[-1] if last else hits[0]


def center(n):
    x1, y1, x2, y2 = E.bounds(n)
    return (x1 + x2) // 2, (y1 + y2) // 2


def wait(f, t=20):
    """Polls the screen until f(root) holds: the CI emulator draws slowly, so one early look proves nothing."""
    end = time.time() + t
    while True:
        r = dump()
        try: ok = bool(f(r))
        except Exception: ok = False
        if ok or time.time() > end: return ok
        time.sleep(1)


def tap(key, wait_s=1.5, exact=False, times=1, last=False, t=12):
    got = []
    def f(r):
        n = node(r, key, exact, last)
        if n is not None: got[:] = [center(n)]
        return n is not None
    if not wait(f, t): note(f"T1 tap miss '{key}'"); return False
    x, y = got[0]
    sh("; ".join([f"input tap {x} {y}"] * times)); time.sleep(wait_s)
    return True


def scroll_to(key, n=5):
    for _ in range(n):
        if wait(lambda r: node(r, key) is not None and E.bounds(node(r, key))[3] < 860, 3): return True
        sh("input swipe 270 750 270 450 500"); time.sleep(3)
    return False


def longpress(key):
    if not wait(lambda r: node(r, key) is not None, 10): note(f"T1 longpress miss '{key}'"); return False
    x, y = center(node(dump(), key))
    sh(f"input swipe {x} {y} {x} {y} 1200"); time.sleep(1.5)
    return True


def edits(root=None):
    root = root or dump()
    return [n for n in nodes(root) if (n.get("class") or "").endswith("EditText")]


def etext(root, i=0):
    es = edits(root)
    return (es[i].get("text") or "") if len(es) > abs(i) - (i < 0) else ""


def type_in(i, txt):
    if not wait(lambda r: len(edits(r)) > (i if i >= 0 else 0)): note(f"T1 no edit #{i}"); return False
    x, y = center(edits()[i]); sh(f"input tap {x} {y}"); time.sleep(2)
    sh(f"input text '{txt}'")
    ok = wait(lambda r: any(txt in (e.get("text") or "") for e in edits(r)))
    if not ok: note(f"T1 typed '{txt}' not seen: {[e.get('text') for e in edits()]}")
    return ok


def kb_shown():
    return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")


def hide_kb():
    if kb_shown(): back(2.5)


def title():
    return E.title(dump())


def at(t, s=20):
    return wait(lambda r: E.title(r) == t, s)


def away(s=15):
    """The app is no longer in front."""
    end = time.time() + s
    while time.time() < end:
        if not ours(): return True
        time.sleep(1)
    return False


def go(route, theme, wait=12):
    launch(route, theme, wait)


# ---------------------------------------------------------------- home
HOME = lambda r: has(r, "맞는 AI 자동 배정")


def home(theme):
    tag = f"home-{theme}"
    def fresh():
        go("home", theme, 12); wait(HOME, 40)
    fresh(); snap(tag)
    tap("코딩 도우미")
    ok = wait(lambda r: "코드를 짜 줘" in etext(r)); snap(f"{tag}-chip")
    record(f"{tag}: chip fills ask bar", ok, keyboard=kb_shown(), top=title()); hide_kb()
    tap("이미지 만들기", times=2)
    record(f"{tag}: chip double tap", wait(lambda r: etext(r).count("이미지를 그려 줘") == 1 and "코드" not in etext(r)), text=etext(dump()))
    sh("input text neon"); wait(lambda r: "neon" in etext(r)); hide_kb()
    tap("코딩 도우미")
    ok = wait(lambda r: "neon" in etext(r) and "코드를 짜 줘" in etext(r) and "그려" not in etext(r)); snap(f"{tag}-chip-keeps")
    record(f"{tag}: chip keeps typed text", ok, text=etext(dump())); hide_kb()
    tap("보내기", 4); snap(f"{tag}-sent"); time.sleep(3)
    record(f"{tag}: failed send keeps text", wait(lambda r: "neon" in etext(r) and HOME(r)), text=etext(dump()))
    tap("기록", exact=True); w = at("기록"); back()
    record(f"{tag}: tab away and back keeps draft", w and wait(lambda r: HOME(r) and "neon" in etext(r)))
    r = dump(); s_, h_ = node(r, "보내기"), node(r, "기록", True)
    if s_ is not None and h_ is not None:
        (x1, y1), (x2, y2) = center(s_), center(h_)
        sh(f"input tap {x1} {y1}; input tap {x2} {y2}"); w = at("기록"); snap(f"{tag}-send-then-tab")
        back()
        record(f"{tag}: send then tab", wait(lambda r: HOME(r) and "neon" in etext(r)), reached=w)
    tap("알림", exact=True, times=3); w = at("알림"); snap(f"{tag}-inbox"); time.sleep(2); back()
    record(f"{tag}: bell x3 then Back once", w and wait(HOME))
    scroll_to("여럿이 다투고 결론"); tap("여럿이 다투고 결론", times=2); w = at("새 토론"); time.sleep(2); back()
    record(f"{tag}: tile 토론 x2 then Back once", w and wait(lambda r: has(r, "여럿이 다투고 결론")))
    fresh(); tap("맞는 AI 자동 배정"); w = at("새 작업방"); back()
    record(f"{tag}: 자동 배정 pill", w and wait(HOME))
    for t_, name in [("AI", "AI"), ("설정", "설정")]:
        tap(t_, exact=True, last=True); w = at(name); back()
        record(f"{tag}: tab {name} and back", w and wait(HOME))
    back(); record(f"{tag}: Back on home leaves app", away())


# ---------------------------------------------------------------- new debate / new work
def new_debate(theme):
    tag = f"new-{theme}"
    go("new", theme); at("새 토론"); type_in(0, "four_day_week"); hide_kb(); snap(tag)
    st = [c for c in E.clickables(dump()) if "토론 시작" in c["label"]]
    record(f"{tag}: start disabled without 2 AIs", bool(st) and not st[0]["enabled"])
    tap("AI 연결하기"); w = at("AI"); back()
    record(f"{tag}: topic survives a trip to AI screen", w and wait(lambda r: "four_day_week" in etext(r)), text=etext(dump()))
    scroll_to("AI마다 라운드당")
    sl = [n for n in nodes(dump()) if (n.get("class") or "").endswith("SeekBar")]
    if sl:
        x1, y1, x2, y2 = E.bounds(sl[0]); sh(f"input tap {x2 - 10} {(y1 + y2) // 2}")
        if not wait(lambda r: has(r, "라운드 · 5"), 8):
            note("T1 slider: tap did nothing, dragging"); sh(f"input swipe {(x1 + x2) // 2} {(y1 + y2) // 2} {x2 - 4} {(y1 + y2) // 2} 800")
    record(f"{tag}: rounds slider", wait(lambda r: has(r, "라운드 · 5")), sliders=len(sl), rounds=[t for t in texts(dump()) if "라운드 ·" in t])
    snap(f"{tag}-rounds"); back(); record(f"{tag}: Back leaves", away())


def new_work(theme):
    tag = f"newwork-{theme}"
    go("newwork", theme); at("새 작업방"); type_in(0, "puzzle_room"); hide_kb(); snap(tag)
    tap("AI 연결하기"); w = at("AI"); back()
    record(f"{tag}: name survives a trip to AI screen", w and wait(lambda r: "puzzle_room" in etext(r)), text=etext(dump()))


# ---------------------------------------------------------------- debate room (sample)
def debate(theme):
    tag = f"debate-{theme}"
    go("debate", theme)
    record(f"{tag}: opens with paste card", wait(lambda r: has(r, "Gemini 차례예요") and has(r, "질문 복사"), 40)); snap(tag)
    tap("질문 복사"); record(f"{tag}: copy turns into 복사했어요", wait(lambda r: has(r, "복사했어요")))
    type_in(0, "agree_answer"); snap(f"{tag}-keyboard"); hide_kb()
    tap("답 넣기", exact=True)
    record(f"{tag}: paste gives feedback", wait(lambda r: has(r, "받았어요"))); snap(f"{tag}-pasted")
    for v, want in [("AI별", "GPT"), ("입장별", "1개 발언"), ("타임라인", "제조업")]:
        tap(v, exact=True); ok = wait(lambda r: has(r, want)); snap(f"{tag}-view-{v}"); record(f"{tag}: view {v}", ok)
    longpress("제조업 기준으로도"); m1 = wait(lambda r: has(r, "기억에 저장")); snap(f"{tag}-menu")
    tap("복사", exact=True); m2 = wait(lambda r: not has(r, "기억에 저장"))
    longpress("제조업 기준으로도"); tap("기억에 저장", times=2)
    m3 = wait(lambda r: any("로그인" in t or "저장했어요" in t for t in texts(r))); snap(f"{tag}-menu-save")
    record(f"{tag}: message menu", m1 and m2 and m3, open=m1, copy_closes=m2, save_answers=m3)
    tap("닫기", exact=True); record(f"{tag}: menu closes", wait(lambda r: not has(r, "기억에 저장")))
    type_in(-1, "hello_room"); hide_kb(); tap("보내기", exact=True, times=2)
    record(f"{tag}: interjection shows offline once", wait(lambda r: sum("hello_room" == t for t in texts(r)) == 1 and "hello_room" not in etext(r, -1))); snap(f"{tag}-interject")
    tap("중단", exact=True); d1 = wait(lambda r: has(r, "토론을 멈출까요?")); tap("취소", exact=True); d2 = wait(lambda r: not has(r, "토론을 멈출까요?"))
    tap("중단", exact=True); tap("멈추기", exact=True)
    record(f"{tag}: stop flow", d1 and d2 and wait(lambda r: has(r, "이어서 진행") and not has(r, "Gemini 차례예요"))); snap(f"{tag}-stopped")
    tap("이어서 진행")
    record(f"{tag}: failed resume says why and keeps the messages", wait(lambda r: has(r, "멈췄어요") and has(r, "제조업"))); snap(f"{tag}-resumed")
    back(); record(f"{tag}: Back leaves room", away())


def stall(theme):
    tag = f"stall-{theme}"
    go("debate-stall", theme)
    ok = wait(lambda r: has(r, "답하지 못했어요") and has(r, "다시 시도"), 40); snap(tag)
    tap("이번 차례 건너뛰기", times=2)
    record(f"{tag}: stall dialog, skip x2", ok and wait(lambda r: not has(r, "이번 차례 건너뛰기")) and ours()); snap(f"{tag}-skipped")


def inbox_full(theme):
    """A filled inbox: open each row, Back out of a stalled debate, come back to it, clear all."""
    tag = f"inboxfull-{theme}"
    go("inbox-full", theme); at("알림", 40); snap(tag)
    tap("결론이 나왔어요", times=2); w = at("ASTRA 결론"); time.sleep(2); back()
    record(f"{tag}: done row opens result, Back returns", w and at("알림"))
    tap("확인이 필요해요"); d1 = wait(lambda r: has(r, "다시 시도")); snap(f"{tag}-stall"); back()
    record(f"{tag}: Back leaves a stalled debate", d1 and at("알림"), dialog=d1)
    tap("확인이 필요해요"); d2 = wait(lambda r: has(r, "다시 시도")); tap("중단", exact=True)
    record(f"{tag}: it asks again, 중단 closes it", d2 and wait(lambda r: not has(r, "다시 시도")) and ours(), dialog=d2); snap(f"{tag}-stall-stopped")
    back(); at("알림"); tap("토론이 멈췄어요"); w = wait(lambda r: has(r, "Gemini 차례예요")); back()
    record(f"{tag}: failed row opens debate", w and at("알림"))
    tap("모두 지우기", times=2)
    record(f"{tag}: clear all", wait(lambda r: has(r, "알림이 없어요") and not has(r, "모두 지우기"))); snap(f"{tag}-cleared")


def result(theme):
    tag = f"result-{theme}"
    go("result", theme)
    record(f"{tag}: shows conclusion", wait(lambda r: has(r, "시범 도입") and has(r, "합의한 점"), 40)); snap(tag)
    tap("즐겨찾기", exact=True)
    record(f"{tag}: favorite while signed out says why", wait(lambda r: has(r, "문제가 생겼어요")))
    scroll_to("이 주제로 이어서 토론"); tap("기억에 저장", exact=True, times=2)
    record(f"{tag}: save to memory answers", wait(lambda r: has(r, "로그인"))); snap(f"{tag}-saved")
    scroll_to("이 주제로 이어서 토론"); tap("이 주제로 이어서 토론"); w = at("새 토론"); v = wait(lambda r: "주 4일제" in etext(r)); snap(f"{tag}-continue"); back()
    record(f"{tag}: continue opens new debate prefilled", w and v and at("ASTRA 결론"), opened=w, prefilled=v)
    scroll_to("토론 다시 보기"); tap("토론 다시 보기"); w = wait(lambda r: has(r, "타임라인")); snap(f"{tag}-replay"); back()
    record(f"{tag}: replay and back", w and at("ASTRA 결론"))
    scroll_to("이 주제로 이어서 토론"); tap("공유", exact=True); w = away(); time.sleep(3); back(); time.sleep(2)
    if not ours(): back()
    record(f"{tag}: share opens chooser and Back returns", w and at("ASTRA 결론"))


# ---------------------------------------------------------------- work room (sample)
def work(theme):
    tag = f"work-{theme}"
    go("work", theme)
    record(f"{tag}: invited AI card", wait(lambda r: has(r, "Claude 작업 중") and has(r, "할 일 복사"), 40)); snap(tag)
    tap("할 일 복사"); record(f"{tag}: copy turns into 복사했어요", wait(lambda r: has(r, "복사했어요")))
    type_in(0, "done_result"); snap(f"{tag}-keyboard"); hide_kb(); tap("결과 넣기", exact=True)
    record(f"{tag}: paste gives feedback", wait(lambda r: has(r, "받았어요"))); snap(f"{tag}-pasted")
    tap("함께 만들기", exact=True); a = wait(lambda r: has(r, "함께 만들 것")); snap(f"{tag}-modes")
    tap("ASTRA가 배정", exact=True); record(f"{tag}: mode chips", a and wait(lambda r: has(r, "잘하는 AI에게 맡길게요")))
    longpress("2048 같은 퍼즐"); a = wait(lambda r: has(r, "기억에 저장")); back()
    record(f"{tag}: long-press menu, Back closes it", a and wait(lambda r: not has(r, "기억에 저장")) and ours())
    tap("멈춤", exact=True)
    record(f"{tag}: stop ends waiting", wait(lambda r: not has(r, "할 일 복사") and node(r, "보내기", True) is not None)); snap(f"{tag}-stopped")
    type_in(-1, "make_a_game"); hide_kb(); tap("보내기", exact=True, times=2)
    record(f"{tag}: failed send says why and gives the text back", wait(lambda r: has(r, "문제가 생겼어요") and "make_a_game" in etext(r, -1))); snap(f"{tag}-sent")
    back(); record(f"{tag}: Back leaves room", away())


def work_plan(theme):
    tag = f"plan-{theme}"
    go("work-plan", theme)
    a = wait(lambda r: has(r, "이 계획대로 진행할까요?"), 40); snap(tag); tap("취소", exact=True)
    record(f"{tag}: plan card cancel", a and wait(lambda r: not has(r, "이 계획대로 진행할까요?")))


def chat(theme):
    tag = f"chat-{theme}"
    go("chat", theme); wait(lambda r: has(r, "가장 급한 것"), 40); snap(tag)
    type_in(0, "hi_there"); snap(f"{tag}-keyboard"); hide_kb(); tap("보내기", exact=True, times=2)
    record(f"{tag}: failed send says why and gives text back", wait(lambda r: "hi_there" in etext(r) and has(r, "문제가 생겼어요"))); snap(f"{tag}-sent")
    longpress("가장 급한 것"); a = wait(lambda r: has(r, "기억에 저장")); back()
    record(f"{tag}: long-press menu, Back closes it", a and wait(lambda r: not has(r, "기억에 저장")) and ours())
    back(); record(f"{tag}: Back leaves", away())


def inbox(theme):
    go("inbox", theme)
    record(f"inbox-{theme}: empty state", wait(lambda r: has(r, "알림이 없어요"), 40)); snap(f"inbox-{theme}")
    back(); record(f"inbox-{theme}: Back leaves", away())


if __name__ == "__main__":
    E.run(["logcat", "-c"]); E.run(["logcat", "-b", "crash", "-c"])
    themes = ["graphite", "white", "christmas"]
    for th in themes:
        for f in [home, debate, stall, result, work, work_plan, chat, new_debate, new_work, inbox, inbox_full]:
            try: f(th)
            except SystemExit: raise
            except Exception as e: note(f"T1 {f.__name__}-{th} failed: {e}"); record(f"{f.__name__}-{th} script error", False, err=str(e)[:200])
    open(O + "/t1-summary.txt", "w").write("BAD:\n" + "\n".join(BAD) + "\n")   # in case the press-everything pass runs out of time
    # then press every control the tapper can find in these screens
    if "--no-explore" not in sys.argv:
        plan = [(x, "graphite") for x in ["home", "debate", "work", "work-plan", "result", "chat"]] + [("home", "white"), ("work", "christmas")]
        for rt, th in plan:
            if time.time() - T0 > 105 * 60: note("T1 out of time, skip " + rt); continue
            try: E.explore(rt, th, 3, 20)
            except SystemExit: raise
            except Exception as e: note(f"explore {rt}-{th} failed: {e}")
    note(f"T1 DONE bad={BAD}")
    open(O + "/t1-summary.txt", "w").write("BAD:\n" + "\n".join(BAD) + "\n")
    E.finish()
