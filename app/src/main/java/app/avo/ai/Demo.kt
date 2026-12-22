package app.avo.ai

import app.avo.BuildConfig
import app.avo.data.Conversation
import app.avo.data.Message
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Debug builds only: rooms filled with local sample data, so the CI emulator (signed out, no keys) can open the debate room,
 * the result, the work room and a 1:1 chat in their waiting / stalled / plan states and press every control.
 * Nothing here is saved; ids start with "t1-" (not "demo-", which RoomDemo.kt uses) and never exist on the server. Release builds always get null.
 */
object Demo {
    private fun on(id: String) = BuildConfig.DEBUG && id.startsWith("t1-")
    private const val TOPIC = "주 4일제를 도입해야 할까?"

    fun conv(id: String): Conversation? = if (!on(id)) null else when (id) {
        "t1-work", "t1-plan" -> Conversation(id = id, kind = "work", title = "퍼즐 게임 만들기", team = listOf("claude", "gemini", "gpt"), rounds = 1, status = "done", updated_at = null)
        "t1-chat" -> Conversation(id = id, kind = "chat", title = "Claude와 대화", team = listOf("claude"), rounds = 1)
        "t1-done" -> Conversation(id = id, kind = "debate", title = TOPIC, topic = TOPIC, team = listOf("gpt", "claude", "gemini"), rounds = 2, status = "done",
            conclusion = buildJsonObject {
                put("summary", "생산성이 유지되는 직군부터 시범 도입하고, 6개월 뒤 지표로 확대 여부를 정하자.")
                put("agree", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive("번아웃 감소 효과는 분명해요"), JsonPrimitive("직군마다 효과가 달라요"))))
                put("disagree", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive("고객 응대 공백을 어떻게 메울지"))))
                put("next", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive("시범 부서 2곳 고르기"), JsonPrimitive("성과 지표 정하기"))))
                put("confidence", 72); put("brain", "claude")
            })
        else -> Conversation(id = id, kind = "debate", title = TOPIC, topic = TOPIC, team = listOf("gpt", "claude", "gemini"), rounds = 2, status = "running")
    }

    private fun m(conv: String, n: Int, author: String, text: String, round: Int? = null, stance: String? = null, status: String = "done") =
        Message(id = "$conv-m$n", conversation_id = conv, author = author, content = text, round = round, stance = stance, status = status)

    private fun debateMsgs(id: String) = listOf(
        m(id, 1, "gpt", "생산성 지표가 유지된 해외 사례가 여럿 있어요. 다만 업종을 가려야 해요.", 1, "A"),
        m(id, 2, "claude", "앞 의견에 동의하지만, 고객 응대 직군은 공백이 생겨요. 교대제가 먼저예요.", 1, "N"),
        m(id, 3, "user", "제조업 기준으로도 말해 줘"),
        m(id, 4, "gemini", "", 1, status = "waiting"),
    )

    private val debates = mutableMapOf<String, DebateRun>()
    fun debate(id: String, scope: CoroutineScope): DebateRun? {
        if (!on(id) || id == "t1-done") return null
        val c = conv(id) ?: return null
        return debates.getOrPut(id) {
            DebateRun(c, scope).also { r ->
                r.messages.value = debateMsgs(id)
                r.phase.value = if (id == "t1-stall") Phase.Stalled("claude", 2, "429 · 요청이 너무 많아요 (데모)", listOf("gpt", "gemini"))
                    else Phase.Waiting("gemini", 1, 540)
            }
        }
    }

    /** A filled inbox: one of each kind, pointing at the sample rooms. */
    fun seedInbox() {
        if (!BuildConfig.DEBUG) return
        val now = System.currentTimeMillis()
        listOf(Triple("결론이 나왔어요", TOPIC, "t1-done" to "done"), Triple("확인이 필요해요", "$TOPIC: Claude가 답하지 못했어요. 앱에서 선택해 주세요.", "t1-stall" to "stalled"),
            Triple("토론이 멈췄어요", "$TOPIC: 429 · 요청이 너무 많아요 (데모)", "t1-debate" to "failed"))
            .forEachIndexed { i, (a, b, c) -> app.avo.data.Prefs.pushNoti(app.avo.data.Prefs.Noti(now - i * 60_000L, a, b, c.first, c.second)) }
    }

    private val works = mutableMapOf<String, WorkRun>()
    fun work(c: Conversation, scope: CoroutineScope): WorkRun? {
        if (!on(c.id)) return null
        return works.getOrPut(c.id) {
            WorkRun(c, scope).also { r ->
                r.messages.value = listOf(
                    m(c.id, 1, "user", "2048 같은 퍼즐 게임 만들어 줘"),
                    m(c.id, 2, "astra", "Claude에게 맡길게요. 코드와 게임은 Claude가 꼼꼼해요."),
                    m(c.id, 3, "claude", "", status = "waiting"),
                )
                r.phase.value = if (c.id == "t1-plan") WorkPhase.PlanReady(listOf(PlanStep("gemini", "규칙과 화면 구성 정리"), PlanStep("claude", "index.html 하나로 완성")), "퍼즐 게임", 42.0)
                    else WorkPhase.Waiting("claude", "2048 같은 퍼즐 게임 만들어 줘", 1740)
            }
        }
    }

    fun chat(c: Conversation, scope: CoroutineScope): ChatRun? {
        if (!on(c.id)) return null
        return ChatRun(c, scope).also { r ->
            r.messages.value = listOf(m(c.id, 1, "user", "오늘 할 일 세 개만 골라 줘"), m(c.id, 2, "claude", "가장 급한 것, 가장 오래 미룬 것, 10분이면 끝나는 것 하나씩 골라 보세요."))
        }
    }
}
