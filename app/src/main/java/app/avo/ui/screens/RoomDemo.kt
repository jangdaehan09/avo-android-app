package app.avo.ui.screens

import androidx.compose.runtime.*
import app.avo.ai.Phase
import app.avo.ai.PlanStep
import app.avo.ai.WorkPhase
import app.avo.data.Conversation
import app.avo.data.Message
import app.avo.ui.Navigator
import app.avo.ui.Route
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * DEBUG BUILDS ONLY. Filled rooms (debate, work, 1:1 chat, conclusion) with made-up messages, so the room screens can be
 * screenshotted and reviewed on a signed-out phone. Opened with the debug "route" extra, e.g. `--es route demo-debate`;
 * AvoRoot only calls this when BuildConfig.DEBUG. Nothing here talks to the server or spends money: every action is a no-op.
 */
@Composable
fun RoomDemo(name: String) {
    val nav = remember { Navigator(Route.Home) }
    val noop: () -> Unit = {}
    when (name) {
        "demo-new" -> NewDebateScreen(nav, null, "주 4일제를 도입해야 할까?", demoReady = listOf("gpt", "gemini", "claude", "grok", "pickle"))
        "demo-newwork" -> NewWorkScreen(nav, demoReady = listOf("gpt", "gemini", "claude", "pickle"))
        "demo-newchat" -> NewChatScreen(nav, demoReady = listOf("gpt", "gemini", "claude", "deepseek"))
        "demo-debate", "demo-debate-wait", "demo-debate-done", "demo-debate-stance" -> {
            val done = name == "demo-debate-done" || name == "demo-debate-stance"
            val phase: Phase = when (name) {
                "demo-debate-wait" -> Phase.Waiting("pickle", 2, 94)
                "demo-debate" -> Phase.Speaking("claude", 2)
                else -> Phase.Done
            }
            val msgs = remember(name) { DemoData.debate(done) + if (name == "demo-debate-wait") listOf(DemoData.msg("w1", "pickle", "", round = 2, status = "waiting")) else emptyList() }
            DebateRoom(
                title = "주 4일제, 도입해야 할까?", topic = "주 4일제를 도입해야 할까?", team = listOf("gpt", "gemini", "claude", "pickle"), msgs = msgs, phase = phase,
                spent = if (done) 412.0 else 238.0, rounds = if (done) 2 else 3, footer = if (done) DebateFooter.Result else DebateFooter.Interject,
                onBack = noop, onStop = noop, onResult = noop, onInterject = {}, onResume = noop, onMenu = {},
                paste = { p, typed, onType -> PasteCard(p, typed, onType, { "" }) {} }, startView = if (name == "demo-debate-stance") 2 else 0,
            )
        }
        "demo-result" -> ResultScreen(nav, "demo", demo = DemoData.conclusion())
        "demo-work", "demo-work-plan", "demo-work-invite" -> {
            var mode by remember { mutableStateOf(Mode.Auto) }
            var target by remember { mutableStateOf<String?>("claude") }
            var text by remember { mutableStateOf("") }
            val phase: WorkPhase = when (name) {
                "demo-work-plan" -> WorkPhase.PlanReady(listOf(PlanStep("gemini", "게임 규칙과 레벨 정하기"), PlanStep("claude", "HTML 게임 코드 짜기"), PlanStep("gpt", "버그 점검하고 다듬기")), "2048 같은 퍼즐 게임", 186.0)
                "demo-work-invite" -> WorkPhase.Waiting("pickle", "로고 아이디어 3개", 412)
                else -> WorkPhase.Doing("claude", "게임 화면 다듬는 중")
            }
            WorkRoom(
                title = if (name == "demo-work-invite") "우리 카페 브랜딩" else "퍼즐 게임 만들기", team = listOf("gemini", "claude", "gpt", "pickle"), msgs = remember { when (name) { "demo-work-plan" -> DemoData.plan(); "demo-work-invite" -> DemoData.assign(); else -> DemoData.work() } }, phase = phase, mode = mode, target = target,
                onMode = { m, k -> mode = m; if (k != null) target = k }, text = text, onText = { text = it }, onSend = { text = "" }, onStop = noop,
                onBack = noop, onOpen = {}, onMenu = {}, onRunPlan = {}, onCancelPlan = noop,
                invite = { p -> InviteWorkCard(p, { "" }) {} },
            )
        }
        "demo-chat", "demo-chat-idle" -> ChatRoom(
            who = "claude", msgs = remember { DemoData.chat() }, busy = name == "demo-chat", ready = true, chatErr = null, err = null,
            onRetry = noop, onBack = noop, onSend = {}, onStop = noop, onMenu = {},
        )
        else -> NewDebateScreen(nav, null, "")
    }
}

internal object DemoData {
    /** Who the "good at" list shows in the demo, where no key is connected and the real Router would find nobody. */
    fun pick(s: app.avo.ai.Skill, team: List<String>): Pair<String, String>? = when (s) {
        app.avo.ai.Skill.Image -> "gemini" to "이미지는 Gemini가 잘 그려요"; app.avo.ai.Skill.Research -> "gemini" to "조사는 Gemini가 폭넓게 찾아요"
        app.avo.ai.Skill.Data -> "gpt" to "계산과 분석을 맡겨요"; else -> "claude" to "꼼꼼하게 써요"
    }.takeIf { it.first in team }

    private var minute = 0
    fun msg(id: String, author: String, content: String, round: Int? = null, stance: String? = null, status: String = "done",
            task: JsonObject? = null, files: JsonArray = JsonArray(emptyList())): Message {
        minute += 1
        return Message(id = id, conversation_id = "demo", author = author, round = round, stance = stance, content = content, status = status,
            created_at = "2026-12-22T%02d:%02d:00Z".format(5 + minute / 60, minute % 60), attachments = files, task = task)
    }
    private fun s(v: String) = JsonPrimitive(v)

    fun debate(done: Boolean): List<Message> {
        minute = 0
        val src = JsonObject(mapOf("sources" to JsonArray(listOf(
            JsonObject(mapOf("t" to s("Iceland 4-day week trial results (Autonomy, 2023)"), "u" to s("https://autonomy.work/iceland"))),
            JsonObject(mapOf("t" to s("UK four-day week pilot: final report"), "u" to s("https://4dayweek.com/uk-pilot-results"))),
        ))))
        val base = listOf(
            msg("d1", "gpt", "도입하는 쪽이 맞다고 봐요. 핵심은 시간이 아니라 성과로 일을 재는 거예요. 회의를 줄이고 집중 시간을 늘리면 4일 안에 같은 일을 끝낼 수 있어요.", 1, "A"),
            msg("d2", "gemini", "실험 자료를 찾아봤어요. 아이슬란드와 영국 시범 사업에서는 생산성이 유지되거나 조금 올랐고, 번아웃은 크게 줄었어요. 다만 참가 기업 대부분이 사무직이었어요.", 1, "N", task = src),
            msg("d3", "claude", "반대 입장에서 짚을게요. 병원, 물류, 매장처럼 사람이 자리에 있어야 하는 일은 하루를 빼면 인력을 더 뽑아야 해요. 작은 회사에는 그 비용이 그대로 부담이에요.", 1, "B"),
            msg("d4", "user", "중소기업 기준으로도 얘기해 줘"),
            msg("d5", "gpt", "중소기업이라면 전면 도입보다 격주 4일제나 팀별 선택제로 시작하는 게 현실적이에요. 성과 지표를 먼저 정해 두면 실패해도 되돌리기 쉬워요.", 2, "A"),
            msg("d6", "gemini", "국내 중소기업 시범 사례를 보면 채용 경쟁력이 가장 큰 효과였어요. 지원자가 평균 2배 늘었다는 보고가 있어요.", 2, "N"),
        )
        if (!done) return base
        return base + listOf(
            msg("d7", "claude", "격주제라면 동의할 수 있어요. 다만 고객 응대 공백을 막을 교대 규칙이 먼저 있어야 해요.", 2, "B"),
            msg("d8", "pickle", "아이디어 하나: 금요일을 ‘딥워크 데이’로 두고, 출근은 자유, 메신저는 끄는 날로 바꿔 보면 어때요?", 2, "A"),
            msg("d9", "astra", "결론: 중소기업은 격주 4일제를 3개월 시범으로 시작하고, 성과 지표와 고객 응대 교대 규칙을 먼저 정해요. 전면 도입은 시범 결과를 보고 정해요."),
        )
    }

    fun conclusion() = Conversation(id = "demo", kind = "debate", title = "주 4일제, 도입해야 할까?", topic = "주 4일제를 도입해야 할까?", status = "done",
        team = listOf("gpt", "gemini", "claude", "pickle"), conclusion = JsonObject(mapOf(
            "summary" to s("중소기업은 격주 4일제를 3개월 시범으로 시작하고, 성과 지표와 고객 응대 교대 규칙을 먼저 정하는 게 좋아요."),
            "confidence" to JsonPrimitive(78),
            "agree" to JsonArray(listOf(s("시간보다 성과로 일을 재야 해요"), s("번아웃이 줄고 채용 경쟁력이 올라요"))),
            "disagree" to JsonArray(listOf(s("현장 인력이 필요한 업종의 추가 인건비"), s("고객 응대 공백을 어떻게 메울지"))),
            "next" to JsonArray(listOf(s("팀별 성과 지표 3개 정하기"), s("3개월 격주 시범 일정 짜기"), s("교대 규칙 초안 쓰기"))),
            "brain" to s("claude"),
        )))

    private fun file(name: String, mime: String, size: Long, text: String) = JsonObject(mapOf("name" to s(name), "mime" to s(mime), "local" to s(""), "size" to JsonPrimitive(size), "text" to s(text)))

    fun work(): List<Message> {
        minute = 0
        return listOf(
            msg("w1", "user", "2048 같은 퍼즐 게임 만들어 줘. 귀여운 과일 테마로"),
            msg("w2", "astra", "이렇게 나눠 볼게요.\n1. Gemini: 게임 규칙과 과일 순서 정하기\n2. Claude: HTML 게임 코드 짜기\n3. GPT: 버그 점검하고 다듬기", task = JsonObject(mapOf("mode" to s("plan"), "steps" to JsonArray(listOf(
                "gemini" to "게임 규칙과 과일 순서 정하기", "claude" to "HTML 게임 코드 짜기", "gpt" to "버그 점검하고 다듬기").map { (a, k) -> JsonObject(mapOf("agent" to s(a), "task" to s(k))) })))),
            msg("w3", "gemini", "규칙을 정했어요.\n• 4×4 판, 같은 과일 두 개가 만나면 한 단계 큰 과일\n• 체리 → 딸기 → 귤 → 사과 → 수박 순서\n• 수박을 만들면 승리", task = JsonObject(mapOf("step" to JsonPrimitive(1), "of" to JsonPrimitive(3))),
                files = JsonArray(listOf(file("rules.md", "text/markdown", 1830, "# 과일 2048")))),
            msg("w4", "claude", "게임을 만들었어요. 방향키나 스와이프로 움직여요.\n```js\nfunction merge(row) {\n  return row.filter(Boolean)\n    .reduce(combine, []);\n}\n```", task = JsonObject(mapOf("step" to JsonPrimitive(2), "of" to JsonPrimitive(3))),
                files = JsonArray(listOf(file("fruit-2048.html", "text/html", 14_200, "<html></html>")))),
        )
    }

    /** A job ASTRA hands to one AI: the assignment note, then (in the demo) an invited AI's waiting card. */
    fun assign(): List<Message> {
        minute = 0
        return listOf(
            msg("i1", "user", "작은 카페에 어울리는 이름 5개 지어 줘"),
            msg("i2", "astra", "Claude에게 맡길게요. 글은 Claude가 자연스럽게 써요.", task = JsonObject(mapOf("mode" to s("auto"), "to" to s("claude")))),
            msg("i3", "claude", "1. 소복소복: 눈 쌓이듯 조용한 동네 카페\n2. 오후 세 시: 쉬어 가는 시간\n3. 온기상점: 손님을 데우는 가게\n4. 느린 필터: 드립 중심이라면\n5. 곁: 짧고 기억하기 쉬워요"),
            msg("i4", "user", "3번 좋다. 로고 아이디어도 3개 줘"),
            msg("i5", "astra", "피클에게 맡길게요. 글·디자인 작업이라 지금 방에 있는 AI 중 피클에게 맡겼어요.", task = JsonObject(mapOf("mode" to s("auto"), "to" to s("pickle")))),
        )
    }

    /** The team job just before it starts: only the request and ASTRA's plan, which the plan card then shows. */
    fun plan(): List<Message> = assign().take(3) + listOf(msg("p1", "user", "2048 같은 퍼즐 게임 만들어 줘. 귀여운 과일 테마로"))

    fun chat(): List<Message> {
        minute = 0
        return listOf(
            msg("c1", "user", "리스트에서 중복을 없애는 가장 짧은 코틀린 코드 알려줘"),
            msg("c2", "claude", "순서를 지키면서 중복을 없애려면 distinct()가 가장 짧아요.\n```kotlin\nval unique = list.distinct()\n```\n특정 값 기준이라면 distinctBy { it.id }를 쓰면 돼요."),
            msg("c3", "user", "Set으로 바꾸는 거랑 차이는?"),
            msg("c4", "claude", "toSet()도 중복은 없애지만 결과가 Set이라 인덱스로 꺼낼 수 없어요. 리스트가 계속 필요하면 distinct(), 포함 여부만 빠르게 볼 거면 toSet()이 좋아요."),
            msg("c5", "user", "고마워! 그럼 정렬까지 한 번에 하려면?"),
        )
    }
}
