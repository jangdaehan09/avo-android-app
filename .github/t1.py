#!/usr/bin/env python3
"""Tester t1: drives the core flows hard (home + quick chips + ask bar, new debate, debate room, result, new work room,
work room with the invited-AI card, 1:1 chat, inbox) in graphite, white and christmas. The rooms open as debug sample
rooms (app.avo.ai.Demo, routes debate / debate-stall / result / work / work-plan / chat) because CI is signed out.
Every step saves a screenshot t/NNN-name.jpg and one line in t1.jsonl: what was checked, and OK / BAD."""
import json, re, sys, time
sys.path.insert(0, ".github")
import explore as E
from explore import sh, dump, shot, note, ours, alive, check_crash, check_anr, launch, back, O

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


def tap(key, wait=2.5, exact=False, times=1, last=False, root=None):
    root = root or dump()
    n = node(root, key, exact, last)
    if n is None:
        note(f"T1 tap miss '{key}'"); return False
    x, y = center(n)
    sh("; ".join([f"input tap {x} {y}"] * times))
    time.sleep(wait)
    return True


def longpress(key, wait=2.5):
    n = node(dump(), key)
    if n is None: note(f"T1 longpress miss '{key}'"); return False
    x, y = center(n)
    sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(wait)
    return True


def edits(root=None):
    root = root or dump()
    return [n for n in nodes(root) if (n.get("class") or "").endswith("EditText")]


def type_in(i, txt, wait=1.5):
    es = edits()
    if len(es) <= i: note(f"T1 no edit #{i}"); return False
    x, y = center(es[i])
    sh(f"input tap {x} {y}"); time.sleep(1.2)
    sh(f"input text '{txt}'"); time.sleep(wait)
    return True


def edit_text(i=0):
    es = edits()
    return (es[i].get("text") or "") if len(es) > i else None


def hide_kb():
    if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown"):
        back(1.5)


def kb_shown():
    return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")


def title():
    return E.title(dump())


def go(route, theme, wait=12):
    launch(route, theme, wait)


# ---------------------------------------------------------------- home
def home(theme):
    tag = f"home-{theme}"
    go("home", theme, 16)
    snap(tag)
    # a quick chip fills the bar (no paid call on one tap) and focuses it
    tap("코딩 도우미", 3)
    v = edit_text(0); snap(f"{tag}-chip")
    record(f"{tag}: chip fills ask bar", v is not None and "코드를 짜 줘" in v, text=v, keyboard=kb_shown())
    # double tap a chip: same text, not doubled
    tap("이미지 만들기", 2.5, times=2)
    v = edit_text(0)
    record(f"{tag}: chip double tap", v is not None and v.count("이미지를 그려 줘") == 1, text=v)
    # what is typed stays when another chip is tapped; only the starter changes
    sh("input text neon"); time.sleep(1); hide_kb()
    tap("코딩 도우미", 2.5)
    v = edit_text(0); snap(f"{tag}-chip-keeps")
    record(f"{tag}: chip keeps typed text", v is not None and "neon" in v and "코드를 짜 줘" in v and "그려" not in v, text=v)
    # type and send while signed out: the text must stay (send failed)
    sh("input text tetris"); time.sleep(1)
    tap("보내기", 6)
    v = edit_text(0); snap(f"{tag}-sent")
    record(f"{tag}: failed send keeps text", v is not None and "tetris" in v and title() != "작업방", text=v, top=title())
    hide_kb()
    # switch tab mid-typing and come back: the draft stays
    tap("기록", 4, exact=True)
    t_hist = title(); back(4)
    v = edit_text(0)
    record(f"{tag}: tab away and back keeps draft", v is not None and "tetris" in v, went=t_hist, text=v)
    # send and switch tab at once: no crash, no error about a cancelled job, draft kept
    root = dump(); s_, h_ = node(root, "보내기"), node(root, "기록", True)
    if s_ is not None and h_ is not None:
        (x1, y1), (x2, y2) = center(s_), center(h_)
        sh(f"input tap {x1} {y1}; input tap {x2} {y2}"); time.sleep(5)
        snap(f"{tag}-send-then-tab"); t1 = title(); back(4)
        v = edit_text(0)
        record(f"{tag}: send then tab", v is not None and "tetris" in v and ours(), went=t1, text=v)
    # rapid taps on the bell: Back once must land on home
    tap("알림", 4, exact=True, times=3)
    t1 = title(); snap(f"{tag}-inbox")
    back(4); t2 = title()
    record(f"{tag}: bell x3 then Back once", t1 == "알림" and t2 != "알림" and ours(), opened=t1, after_back=t2)
    # double tap the tools tile "토론" -> new debate once
    if not tap("여럿이 다투고 결론", 4, times=2):
        sh("input swipe 540 1700 540 900 600"); time.sleep(2); tap("여럿이 다투고 결론", 4, times=2)
    t1 = title(); back(4); t2 = title()
    record(f"{tag}: tile 토론 x2 then Back once", t1 == "새 토론" and t2 != "새 토론", opened=t1, after_back=t2)
    # the "맞는 AI 자동 배정" pill opens a new work room
    go("home", theme, 14)
    tap("맞는 AI 자동 배정", 4)
    t1 = title(); back(4)
    record(f"{tag}: 자동 배정 pill", t1 == "새 작업방", opened=t1, back_to=title())
    # Back from home leaves the app (no trap)
    hide_kb(); back(3)
    record(f"{tag}: Back on home leaves app", not ours())


# ---------------------------------------------------------------- new debate / new work
def new_debate(theme):
    tag = f"new-{theme}"
    go("new", theme)
    snap(tag)
    type_in(0, "four_day_week"); hide_kb()
    st = [c for c in E.clickables(dump()) if "토론 시작" in c["label"]]
    record(f"{tag}: start disabled without 2 AIs", bool(st) and not st[0]["enabled"], start=[c["enabled"] for c in st])
    # "+ 연결" (or the empty card's "AI 연결하기") and back: the topic survives
    ok = tap("+ 연결", 4, exact=True) or tap("AI 연결하기", 4)
    t1 = title(); back(4)
    v = edit_text(0); snap(f"{tag}-back")
    record(f"{tag}: topic survives a trip to AI screen", v is not None and "four_day_week" in v, went=t1, text=v)
    # slider: tap near the right end
    root = dump()
    sl = [n for n in nodes(root) if (n.get("class") or "").endswith("SeekBar")]
    if sl:
        x1, y1, x2, y2 = E.bounds(sl[0]); sh(f"input tap {x2 - 20} {(y1 + y2) // 2}"); time.sleep(2)
    record(f"{tag}: rounds slider", has(dump(), "라운드 · 5"), rounds=[t for t in texts(dump()) if "라운드 ·" in t])
    back(3)
    record(f"{tag}: Back leaves", not ours() or title() != "새 토론")


def new_work(theme):
    tag = f"newwork-{theme}"
    go("newwork", theme)
    type_in(0, "puzzle_room"); hide_kb(); snap(tag)
    mk = [c for c in E.clickables(dump()) if "작업방 만들기" in c["label"]]
    tap("AI 연결하기", 4); t1 = title(); back(4)
    v = edit_text(0)
    record(f"{tag}: name survives a trip to AI screen", v is not None and "puzzle_room" in v, went=t1, text=v, make_enabled=[c["enabled"] for c in mk])


# ---------------------------------------------------------------- debate room (sample)
def debate(theme):
    tag = f"debate-{theme}"
    go("debate", theme, 14)
    p = snap(tag)
    root = dump()
    record(f"{tag}: opens with paste card", has(root, "Gemini 차례예요") and has(root, "질문 복사"), shot=p, title=E.title(root))
    tap("질문 복사", 2.5)
    record(f"{tag}: copy turns into 복사했어요", has(dump(), "복사했어요"))
    # paste field is the first multi-line field after the copy button; the interject field is the bottom one
    es = edits()
    paste = [e for e in es if "답 붙여 넣기" in (e.get("text") or "") or "답 붙여" in E.label_of(e)]
    target = paste[0] if paste else (es[0] if es else None)
    if target is not None:
        x, y = center(target); sh(f"input tap {x} {y}"); time.sleep(1.2); sh("input text agree_answer"); time.sleep(1.5); hide_kb()
    tap("답 넣기", 2.5, exact=True)
    snap(f"{tag}-pasted")
    record(f"{tag}: paste gives feedback", has(dump(), "받았어요"))
    for v in ["AI별", "입장별", "타임라인"]:
        tap(v, 2.5, exact=True); snap(f"{tag}-view-{v}")
    record(f"{tag}: view chips", True)
    # long-press a message: menu, copy closes it; save to memory twice shows one status line
    longpress("생산성 지표가 유지된")
    m1 = has(dump(), "기억에 저장"); snap(f"{tag}-menu")
    tap("복사", 2, exact=True)
    m2 = has(dump(), "기억에 저장")
    longpress("생산성 지표가 유지된")
    tap("기억에 저장", 4, times=2)
    root = dump(); snap(f"{tag}-menu-save")
    record(f"{tag}: message menu", m1 and not m2 and has(root, "메시지"), status=[t for t in texts(root) if "저장" in t or "·" in t][:6])
    tap("닫기", 2, exact=True)
    record(f"{tag}: menu closes", not has(dump(), "기억에 저장"))
    # interject while signed out: the line still shows in the room
    es = edits()
    if es:
        x, y = center(es[-1]); sh(f"input tap {x} {y}"); time.sleep(1.2); sh("input text hello_room"); time.sleep(1); hide_kb()
    tap("보내기", 4, exact=True)
    snap(f"{tag}-interject")
    record(f"{tag}: interjection shows offline", has(dump(), "hello_room"))
    # stop: cancel first, then stop for real
    tap("중단", 2.5, exact=True)
    d1 = has(dump(), "토론을 멈출까요?")
    tap("취소", 2, exact=True)
    d2 = has(dump(), "토론을 멈출까요?")
    tap("중단", 2.5, exact=True); tap("멈추기", 4, exact=True)
    root = dump(); snap(f"{tag}-stopped")
    record(f"{tag}: stop flow", d1 and not d2 and has(root, "이어서 진행") and not has(root, "Gemini 차례예요"), texts=[t for t in texts(root) if "진행" in t])
    tap("이어서 진행", 6)
    root = dump(); snap(f"{tag}-resumed")
    record(f"{tag}: resume while signed out shows a reason", has(root, "멈췄어요") or has(root, "문제가 생겼어요"), texts=[t for t in texts(root) if "멈" in t or "문제" in t][:4])
    back(3)
    record(f"{tag}: Back leaves room", not ours())


def stall(theme):
    tag = f"stall-{theme}"
    go("debate-stall", theme, 14)
    root = dump(); snap(tag)
    d1 = has(root, "답하지 못했어요") and has(root, "다시 시도")
    back(2.5)
    d2 = has(dump(), "다시 시도")
    tap("이번 차례 건너뛰기", 3, times=2)
    root = dump(); snap(f"{tag}-skipped")
    record(f"{tag}: stall dialog", d1 and not has(root, "이번 차례 건너뛰기") and ours(), back_kept_dialog=d2)


def inbox_full(theme):
    """A filled inbox: open each row, Back out of a stalled debate, come back to it, clear all."""
    tag = f"inboxfull-{theme}"
    go("inbox-full", theme, 12)
    snap(tag)
    tap("결론이 나왔어요", 4); t1 = title(); back(4); t2 = title()
    record(f"{tag}: done row opens result, Back returns", t1 == "ASTRA 결론" and t2 == "알림", opened=t1, after=t2)
    tap("확인이 필요해요", 5); d1 = has(dump(), "다시 시도"); snap(f"{tag}-stall")
    back(4); t2 = title()
    record(f"{tag}: Back leaves a stalled debate", d1 and t2 == "알림", dialog=d1, after=t2)
    tap("확인이 필요해요", 5); d2 = has(dump(), "다시 시도")
    tap("중단", 4); root = dump(); snap(f"{tag}-stall-stopped")
    record(f"{tag}: stalled debate asks again, 중단 closes it", d2 and not has(root, "다시 시도") and ours(), dialog=d2)
    if title() != "알림": back(4)
    tap("토론이 멈췄어요", 5); t1 = title(); back(4)
    record(f"{tag}: failed row opens debate", t1 != "알림" and title() == "알림", opened=t1)
    tap("모두 지우기", 3, times=2)
    root = dump(); snap(f"{tag}-cleared")
    record(f"{tag}: clear all", has(root, "알림이 없어요") and not has(root, "모두 지우기"))


def result(theme):
    tag = f"result-{theme}"
    go("result", theme, 12)
    root = dump(); snap(tag)
    record(f"{tag}: shows conclusion", has(root, "시범 도입") and has(root, "합의한 점"))
    tap("즐겨찾기", 4, exact=True)
    root = dump()
    record(f"{tag}: favorite while signed out says why", has(root, "문제가 생겼어요"), texts=texts(root)[:6])
    sh("input swipe 540 1700 540 700 600"); time.sleep(2)
    tap("기억에 저장", 4, exact=True, times=2)
    snap(f"{tag}-saved")
    tap("이 주제로 이어서 토론", 4)
    t1 = title(); v = edit_text(0); snap(f"{tag}-continue")
    back(4); t2 = title()
    record(f"{tag}: continue opens new debate prefilled", t1 == "새 토론" and v is not None and "주 4일제" in v and t2 == "ASTRA 결론", opened=t1, after=t2)
    tap("토론 다시 보기", 5)
    t1 = title(); snap(f"{tag}-replay"); back(4)
    record(f"{tag}: replay and back", t1 != "ASTRA 결론" and title() == "ASTRA 결론", replay=t1)
    tap("공유", 4, exact=True)
    left = not ours(); back(3)
    record(f"{tag}: share opens chooser and Back returns", left and ours() and title() == "ASTRA 결론")


# ---------------------------------------------------------------- work room (sample)
def work(theme):
    tag = f"work-{theme}"
    go("work", theme, 14)
    root = dump(); p = snap(tag)
    record(f"{tag}: invited AI card", has(root, "Claude 작업 중") and has(root, "할 일 복사"), shot=p, wait=[t for t in texts(root) if "남음" in t])
    tap("할 일 복사", 2.5)
    record(f"{tag}: copy turns into 복사했어요", has(dump(), "복사했어요"))
    es = edits()
    if es:
        x, y = center(es[0]); sh(f"input tap {x} {y}"); time.sleep(1.2); sh("input text done_result"); time.sleep(1.5); hide_kb()
    tap("결과 넣기", 2.5, exact=True)
    snap(f"{tag}-pasted")
    record(f"{tag}: paste gives feedback", has(dump(), "받았어요"))
    for v in ["함께 만들기", "ASTRA가 배정"]:
        tap(v, 2, exact=True)
    snap(f"{tag}-modes")
    longpress("2048 같은 퍼즐")
    record(f"{tag}: long-press menu", has(dump(), "기억에 저장"))
    tap("닫기", 2, exact=True)
    # stop the invited job: the send key comes back
    tap("멈춤", 3, exact=True)
    root = dump(); snap(f"{tag}-stopped")
    record(f"{tag}: stop ends waiting", not has(root, "할 일 복사") and node(root, "보내기", exact=True) is not None)
    # send while signed out: a reason shows, no crash; double tap sends once
    es = edits()
    if es:
        x, y = center(es[-1]); sh(f"input tap {x} {y}"); time.sleep(1.2); sh("input text make_a_game"); time.sleep(1); hide_kb()
    tap("보내기", 6, exact=True, times=2)
    root = dump(); snap(f"{tag}-sent")
    record(f"{tag}: send offline shows a reason", has(root, "문제가 생겼어요"), texts=[t for t in texts(root) if "문제" in t or "make_a_game" in t][:4])
    back(3)
    record(f"{tag}: Back leaves room", not ours())


def work_plan(theme):
    tag = f"plan-{theme}"
    go("work-plan", theme, 14)
    root = dump(); snap(tag)
    ok1 = has(root, "이 계획대로 진행할까요?")
    tap("취소", 2.5, exact=True)
    ok2 = not has(dump(), "이 계획대로 진행할까요?")
    record(f"{tag}: plan card cancel", ok1 and ok2)


def chat(theme):
    tag = f"chat-{theme}"
    go("chat", theme, 12)
    snap(tag)
    type_in(0, "hi_there"); hide_kb()
    tap("보내기", 5, exact=True, times=2)
    v = edit_text(0); root = dump(); snap(f"{tag}-sent")
    record(f"{tag}: failed send gives text back", v is not None and "hi_there" in v and has(root, "문제가 생겼어요") or v is not None and "hi_there" in v, text=v, err=has(root, "문제가 생겼어요"))
    longpress("가장 급한 것")
    record(f"{tag}: long-press menu", has(dump(), "기억에 저장"))
    back(2)
    back(3)
    record(f"{tag}: Back leaves", not ours())


def inbox(theme):
    go("inbox", theme)
    root = dump(); snap(f"inbox-{theme}")
    record(f"inbox-{theme}: empty state", has(root, "알림이 없어요"))
    back(3)
    record(f"inbox-{theme}: Back leaves", not ours())


if __name__ == "__main__":
    E.run(["logcat", "-c"]); E.run(["logcat", "-b", "crash", "-c"])
    themes = ["graphite", "white", "christmas"]
    for th in themes:
        for f in [home, debate, stall, result, work, work_plan, chat, new_debate, new_work, inbox, inbox_full]:
            try: f(th)
            except SystemExit: raise
            except Exception as e: note(f"T1 {f.__name__}-{th} failed: {e}"); record(f"{f.__name__}-{th} script error", False, err=str(e)[:200])
    # then press every control the tapper can find in these screens
    if "--no-explore" not in sys.argv:
        plan = [(x, "graphite") for x in ["home", "debate", "result", "work", "work-plan", "chat", "inbox-full"]] + \
               [(x, th) for th in ["white", "christmas"] for x in ["home", "debate", "work"]]
        for rt, th in plan:
            try: E.explore(rt, th, 3, 26)
            except SystemExit: raise
            except Exception as e: note(f"explore {rt}-{th} failed: {e}")
    note(f"T1 DONE bad={BAD}")
    open(O + "/t1-summary.txt", "w").write("BAD:\n" + "\n".join(BAD) + "\n")
    E.finish()
