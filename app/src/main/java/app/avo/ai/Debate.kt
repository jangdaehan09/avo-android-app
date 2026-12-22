package app.avo.ai

import app.avo.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*

/** What the room is doing right now; the screen reads this. */
sealed interface Phase {
    data object Idle : Phase
    data class Speaking(val agent: String, val round: Int) : Phase
    data class Waiting(val agent: String, val round: Int, val secondsLeft: Int) : Phase      // invite agent, answering from outside
    /** An AI failed or timed out. Nothing is swapped until the user picks. */
    data class Stalled(val agent: String, val round: Int, val error: String, val suggestions: List<String>) : Phase
    data object Concluding : Phase
    data object Done : Phase
    data class Failed(val error: String) : Phase
}

sealed interface StallChoice { data object Retry : StallChoice; data object Skip : StallChoice; data class Swap(val to: String) : StallChoice; data object Stop : StallChoice }

/**
 * Runs one debate: every AI speaks once per round in order, then ASTRA writes the conclusion with the AI the user chose as its brain.
 * Messages are saved as they arrive, so leaving the screen loses nothing.
 */
class DebateRun(val conv: Conversation, private val scope: CoroutineScope, var search: Boolean = false) {
    val messages = MutableStateFlow<List<Message>>(emptyList())
    val phase = MutableStateFlow<Phase>(Phase.Idle)
    val team = MutableStateFlow(conv.team)
    val spentKrw = MutableStateFlow(0.0)
    private var job: Job? = null
    private var choice: CompletableDeferred<StallChoice>? = null
    private val userNotes = mutableListOf<String>()
    /** Answers pasted by hand, kept until the waiting turn has saved them (so a failed upload is not lost). */
    private val pasted = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun start(resume: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                if (resume) messages.value = Supa.messages(conv.id)
                run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpError) {
                phase.value = Phase.Failed("${e.short()} · ${e.detail()}")
            } catch (e: Exception) {
                phase.value = Phase.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Text to paste into an invited AI's own app when it can't call the room itself. */
    fun handoffText(agent: String, round: Int): String {
        val name = Agents.get(agent)?.name ?: agent
        // The pasted copy has no chat roles, so label every line; the AI's own earlier answers are marked "(너)".
        val body = messages.value.filter { it.status == "done" }.takeLast(24).joinToString("\n") { m ->
            val who = when (m.author) { "user" -> "사용자"; "astra" -> "ASTRA"; agent -> "$name(너)"; else -> Agents.get(m.author)?.name ?: m.author }
            val tag = listOfNotNull(m.round?.let { "R$it" }, m.stance?.let { mapOf("A" to "찬성", "B" to "반대", "N" to "중립")[it] }).joinToString(" ")
            "[$who${if (tag.isEmpty()) "" else " $tag"}] ${m.content}"
        }
        return "[a:vo 토론 · ${josa(name, "으로", "로")} 참여 중]\n" + prompt(agent, round).first().text + "\n\n--- 지금까지 ---\n" + body.ifBlank { "(아직 발언 없음)" } +
            "\n\n총 ${conv.rounds}라운드 중 ${round}라운드째, 네 차례야. 링크에 접속하지 말고 ${josa(name, "으로서", "로서")} 답만 써 줘.\n첫 줄: [찬성] [반대] [중립] 중 하나 / 둘째 줄부터: 답"
    }

    /** The user pastes the invited AI's answer; the waiting turn picks it up on its next check. */
    fun pasteAnswer(agent: String, text: String) {
        if (text.isBlank()) return
        pasted[agent] = text   // the waiting loop saves it on its next check, retrying if the network drops
    }

    /** Once per stall: a second tap (or a choice with no stall pending) must not leave the dialog stuck on screen. */
    fun answerStall(c: StallChoice) {
        val d = choice
        if (d == null || d.isCompleted) { if (phase.value is Phase.Stalled) phase.value = Phase.Idle; return }
        d.complete(c)
    }

    /** The user's own line, which every AI sees from the next turn on. */
    fun interject(text: String) = scope.launch {
        userNotes += text
        runCatching { Supa.addMessage(Message(conversation_id = conv.id, author = "user", content = text)) }
            .onSuccess { m -> messages.value = messages.value + m }
            // offline: keep it in the room anyway, so it shows and the next AI still reads it (the prompt is built from these messages)
            .onFailure { messages.value = messages.value + Message(id = "local-${java.util.UUID.randomUUID()}", conversation_id = conv.id, author = "user", content = text) }
    }

    fun stop() = scope.launch {
        job?.cancel(); choice?.complete(StallChoice.Stop)
        messages.value.filter { it.status == "waiting" || it.status == "thinking" }.forEach { runCatching { Supa.deleteMessage(it.id) } }
        messages.value = messages.value.filter { it.status == "done" || it.status == "error" }
        runCatching { Supa.patchConversation(conv.id, mapOf("status" to "stopped")) }
        // Idle, not Done: a stopped debate has no conclusion, so no "결론이 나왔어요" notice and no result button
        phase.value = Phase.Idle
    }

    private var memo: List<String> = emptyList()

    private suspend fun run() {
        if (Prefs.memoryOn) memo = runCatching { Supa.memories() }.getOrDefault(emptyList())
            .filter { it.status == "saved" && it.enabled && (it.project_id == null || it.project_id == conv.project_id) }.map { it.content }.take(12)
        val done = messages.value.filter { it.status == "done" && it.author != "user" && it.author != "astra" }
        for (round in 1..conv.rounds) {
            var i = 0
            while (i < team.value.size) {
                val agent = team.value[i]
                if (done.any { it.author == agent && it.round == round }) { i++; continue }
                when (val r = turn(agent, round)) {
                    is StallChoice.Retry -> continue
                    is StallChoice.Swap -> { team.value = team.value.toMutableList().also { it[i] = r.to }; Supa.patchConversation(conv.id, mapOf("team" to team.value)); continue }
                    is StallChoice.Stop -> { stop(); return }
                    else -> i++
                }
            }
        }
        conclude()
    }

    /** Returns null when the turn finished; otherwise the user's choice after a failure. */
    private suspend fun turn(agent: String, round: Int): StallChoice? {
        val conn = Agents.connectionOf(agent)
        return try {
            if (conn == Connection.INVITE) waitForInvite(agent, round) else callApi(agent, round)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = if (e is HttpError) "${e.short()} · ${e.detail()}" else (e.message ?: "알 수 없는 오류")
            val others = Agents.ALL.map { it.key }.filter { it !in team.value && Agents.isReady(it) }
            phase.value = Phase.Stalled(agent, round, msg, others)
            val d = CompletableDeferred<StallChoice>(); choice = d
            d.await()
        }
    }

    private fun prompt(agent: String, round: Int): List<Turn> {
        val def = Agents.get(agent)
        val names = team.value.joinToString(", ") { Agents.get(it)?.name ?: it }
        val sys = """
            너는 a:vo 토론방의 ${josa(def?.name ?: agent, "이야", "야")}. 역할: ${def?.role ?: "토론 참여"}.
            참가자: $names. 사회자는 ASTRA. 총 ${conv.rounds}라운드 중 ${round}라운드째.
            주제: ${conv.topic ?: conv.title}
            규칙: 한국어로 4~6문장, 앞사람 말을 짚고 네 입장을 분명히. 근거 없는 수치는 만들지 마. 모르면 모른다고 해.
            첫 줄에는 [찬성] [반대] [중립] 중 하나만, 둘째 줄부터 답.
        """.trimIndent() + (if (memo.isNotEmpty()) "\n\n사용자가 기억해 달라고 한 것:\n" + memo.joinToString("\n") { "- $it" } else "")
        val turns = mutableListOf(Turn("system", sys))
        messages.value.filter { it.status == "done" }.takeLast(24).forEach { m ->
            val who = when (m.author) { "user" -> "사용자"; "astra" -> "ASTRA"; else -> Agents.get(m.author)?.name ?: m.author }
            turns += if (m.author == agent) Turn("assistant", m.content) else Turn("user", "$who: ${m.content}")
        }
        turns += Turn("user", "${round}라운드 네 차례야.")
        return turns
    }

    private fun stanceOf(t: String): Pair<String?, String> = parseStance(t)

    private suspend fun callApi(agent: String, round: Int) {
        val p = Agents.providerFor(agent) ?: error("${Agents.get(agent)?.name ?: agent}: 연결된 API 키가 없어요")
        val key = Secrets.apiKey(agent) ?: error("${Agents.get(agent)?.name ?: agent}: 연결된 API 키가 없어요")
        phase.value = Phase.Speaking(agent, round)
        val web = search && Prefs.tool("search") != "off" && Providers.canSearch(p)
        val r = Providers.chat(p, key, Agents.modelFor(agent)!!, prompt(agent, round), timeoutSec = Prefs.waitSeconds.toLong().coerceAtLeast(if (web) 45 else 15), search = web)
        val (stance, text) = stanceOf(r.text)
        val task = if (r.sources.isEmpty()) null else buildJsonObject { put("sources", JsonArray(r.sources.map { (t, u) -> buildJsonObject { put("t", t); put("u", u) } })) }
        val m = Supa.addMessage(Message(conversation_id = conv.id, author = agent, round = round, stance = stance, content = text, task = task))
        messages.value = messages.value + m
        val cost = Providers.costKrw(p, r.inTok, r.outTok, Agents.modelFor(agent))
        spentKrw.value += cost
        Supa.logUsage(Usage(conversation_id = conv.id, agent_key = agent, input_tokens = r.inTok, output_tokens = r.outTok, cost_krw = cost))
    }

    /** An invited AI answers through the room function; we leave a waiting turn and watch for it. */
    private suspend fun waitForInvite(agent: String, round: Int) {
        Supa.room(agent)?.let { if (it.conversation_id != conv.id) Supa.patchRoom(it.id, mapOf("conversation_id" to conv.id)) }
        // Reuse a waiting turn left from before (resume): the room function answers the oldest waiting turn, so a second one would never be filled.
        val slot = messages.value.firstOrNull { it.author == agent && it.round == round && it.status == "waiting" }
            ?: Supa.addMessage(Message(conversation_id = conv.id, author = agent, round = round, status = "waiting")).also { messages.value = messages.value + it }
        pasted.remove(agent)   // an answer pasted for an earlier turn must not fill this one
        val limit = 600   // people copy and paste by hand, so invite turns get ten minutes
        var left = limit
        var ok = false
        try {
            while (left > 0) {
                phase.value = Phase.Waiting(agent, round, left)
                delay(3000); left -= 3
                pasted[agent]?.let { text ->
                    val (stance, content) = stanceOf(text)
                    val saved = runCatching { Supa.patchMessage(slot.id, mapOf("content" to content.take(6000), "stance" to stance, "status" to "done")) }.isSuccess
                    if (saved) {
                        pasted.remove(agent)
                        messages.value = messages.value.map { if (it.id == slot.id) it.copy(content = content.take(6000), stance = stance, status = "done") else it }
                        ok = true; return
                    }
                }
                // one dropped poll must not end a ten-minute wait
                val now = runCatching { Supa.message(slot.id) }.getOrNull()
                if (now != null && now.status == "done") {
                    messages.value = messages.value.map { if (it.id == slot.id) now else it }
                    ok = true; return
                }
            }
            throw HttpError(408, "{\"message\":\"${limit}초 동안 초대한 AI가 답하지 않았어요\"}", "invite")
        } finally {
            if (!ok) withContext(NonCancellable) {
                // a leftover waiting turn would swallow the invited AI's next answer
                runCatching { Supa.deleteMessage(slot.id) }
                messages.value = messages.value.filter { it.id != slot.id }
            }
        }
    }

    private suspend fun conclude() {
        phase.value = Phase.Concluding
        fun usable(k: String) = Secrets.apiKey(k) != null && Agents.providerFor(k) != null
        val brain = Prefs.astraBrain?.takeIf { usable(it) } ?: team.value.firstOrNull { usable(it) }
            ?: Agents.ALL.map { it.key }.firstOrNull { usable(it) }
        if (brain == null) {
            Supa.patchConversation(conv.id, mapOf("status" to "done"))
            phase.value = Phase.Failed("ASTRA 결론을 쓸 AI가 없어요. API로 연결한 AI가 하나 필요해요.")
            return
        }
        val p = Agents.providerFor(brain)!!
        val transcript = messages.value.filter { it.status == "done" }.joinToString("\n") { m ->
            val who = when (m.author) { "user" -> "사용자"; else -> Agents.get(m.author)?.name ?: m.author }
            "[$who${m.round?.let { " R$it" } ?: ""}] ${m.content}"
        }
        val sys = """
            너는 ASTRA, a:vo의 사회자야. 아래 토론을 읽고 JSON 하나만 답해. 다른 글은 쓰지 마.
            {"summary":"한두 문장 결론","agree":["합의한 점"],"disagree":["남은 쟁점"],"next":["다음 할 일"],"confidence":0~100 정수}
            토론에 없는 내용은 만들지 마.
        """.trimIndent()
        val r = Providers.chat(p, Secrets.apiKey(brain)!!, Agents.modelFor(brain)!!,
            listOf(Turn("system", sys), Turn("user", "주제: ${conv.topic ?: conv.title}\n\n$transcript")), maxTokens = 900, timeoutSec = 90)
        val cost = Providers.costKrw(p, r.inTok, r.outTok, Agents.modelFor(brain)); spentKrw.value += cost
        Supa.logUsage(Usage(conversation_id = conv.id, agent_key = "astra", input_tokens = r.inTok, output_tokens = r.outTok, cost_krw = cost))
        val raw = r.text.substringAfter('{', "").substringBeforeLast('}', "")
        val obj = runCatching { Net.json.parseToJsonElement("{$raw}").jsonObject }.getOrNull()
            ?: buildJsonObject { put("summary", r.text.take(600)) }
        val full = JsonObject(obj + ("brain" to JsonPrimitive(brain)))
        Supa.patchConversation(conv.id, mapOf("status" to "done", "conclusion" to full))
        val m = Supa.addMessage(Message(conversation_id = conv.id, author = "astra", content = obj.str("summary") ?: r.text.take(600)))
        messages.value = messages.value + m
        phase.value = Phase.Done
    }

    companion object {
        /** Rough up-front estimate for the paid-call confirmation: ~700 input and ~250 output tokens per turn, growing with history. */
        fun estimateKrw(team: List<String>, rounds: Int): Double {
            var total = 0.0
            for (r in 1..rounds) team.forEachIndexed { i, a ->
                val p = Agents.providerFor(a) ?: return@forEachIndexed
                if (Secrets.apiKey(a) == null) return@forEachIndexed
                total += Providers.costKrw(p, 700 + ((r - 1) * team.size + i) * 220, 260, Agents.modelFor(a))
            }
            val brainKey = (Prefs.astraBrain?.let { listOf(it) }.orEmpty() + team).firstOrNull { Secrets.apiKey(it) != null && Agents.providerFor(it) != null }
            val brain = brainKey?.let { Agents.providerFor(it) }
            if (brain != null) total += Providers.costKrw(brain, 600 + rounds * team.size * 240, 500, Agents.modelFor(brainKey))
            return total
        }
    }
}

/** One-to-one chat with a single AI, saved like a debate with kind = chat. */
class ChatRun(val conv: Conversation, private val scope: CoroutineScope) {
    val messages = MutableStateFlow<List<Message>>(emptyList())
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    /** A line that could not even be saved (offline): handed back to the input box so the user doesn't retype it. */
    val unsent = MutableStateFlow<String?>(null)
    private var job: Job? = null
    private var loading: Job? = null

    fun load() { loading = scope.launch { runCatching { messages.value = Supa.messages(conv.id) }.onFailure { error.value = it.message } } }

    fun send(text: String) {
        if (busy.value) return
        val agent = conv.team.first()
        job = scope.launch {
            busy.value = true; error.value = null
            var saved = false
            try {
                loading?.join()   // a history load landing after this line would drop it, or list it twice (a crash)
                val mine = Supa.addMessage(Message(conversation_id = conv.id, author = "user", content = text))
                saved = true
                messages.value = messages.value + mine
                val p = Agents.providerFor(agent) ?: error("이 AI는 API 키로 연결해야 대화할 수 있어요")
                val key = Secrets.apiKey(agent) ?: error("이 AI는 API 키로 연결해야 대화할 수 있어요")
                val turns = listOf(Turn("system", "너는 ${Agents.get(agent)?.name}. 한국어로 간결하게 답해.")) +
                    messages.value.filter { it.status == "done" }.takeLast(30).map { Turn(if (it.author == "user") "user" else "assistant", it.content) }
                val r = Providers.chat(p, key, Agents.modelFor(agent)!!, turns, maxTokens = 1200, timeoutSec = 90)
                val m = Supa.addMessage(Message(conversation_id = conv.id, author = agent, content = r.text))
                messages.value = messages.value + m
                Supa.logUsage(Usage(conversation_id = conv.id, agent_key = agent, input_tokens = r.inTok, output_tokens = r.outTok, cost_krw = Providers.costKrw(p, r.inTok, r.outTok, Agents.modelFor(agent))))
                Supa.patchConversation(conv.id, mapOf("status" to "done"))
            } catch (e: CancellationException) { if (!saved) unsent.value = text; throw e
            } catch (e: HttpError) { error.value = "${e.short()} · ${e.detail()}"; if (!saved) unsent.value = text
            } catch (e: Exception) { error.value = e.message ?: "오류"; if (!saved) unsent.value = text }
            finally { busy.value = false }
        }
    }
    fun stop() { job?.cancel(); busy.value = false }
}

/**
 * Reads the stance tag on an AI's first line. Models write it many ways: [찬성], ［찬성］, 【찬성】, (찬성), **[찬성]**, "입장: [찬성]", "[찬성] 저는…".
 * Returns A/B/N (or null) and the text without the tag.
 */
fun parseStance(t: String): Pair<String?, String> {
    val s = t.trimStart().replace("［", "[").replace("］", "]")
    val first = s.substringBefore('\n')
    val m = STANCE.find(first) ?: run {
        // the word alone on the first line: "찬성", "**반대**", "입장: 중립"
        val bare = first.trim().trim('*', '#', '_', ' ').removePrefix("입장").trim().trimStart(':', '：').trim().trim('*', ' ')
        val c = when (bare) { "찬성" -> "A"; "반대" -> "B"; "중립" -> "N"; else -> return null to s }
        return c to s.drop(first.length).trim()
    }
    val code = when (m.groupValues[1]) { "찬성" -> "A"; "반대" -> "B"; else -> "N" }
    val rest = (first.substring(m.range.last + 1).trimStart('*', ' ', ':', '-', '.', '\t') + s.drop(first.length)).trim()
    return code to rest
}
private val STANCE = Regex("""^[\s*#>_]*(?:입장\s*[:：]?\s*)?[\[【(（〔<]\s*(찬성|반대|중립)\s*[\]】)）〕>]""")

/** Korean particle that fits the word's last syllable: josa("피클", "이야", "야") -> "피클이야", josa("뮤즈", "이야", "야") -> "뮤즈야". */
fun josa(word: String, withBatchim: String, without: String): String {
    val c = word.lastOrNull { it.isLetterOrDigit() }
    val rieul = c != null && c in '가'..'힣' && (c - '가') % 28 == 8   // 피클 → 피클로, not 피클으로
    return word + if (hasBatchim(word) && !(rieul && withBatchim.startsWith("으로"))) withBatchim else without
}
fun hasBatchim(word: String): Boolean {
    val c = word.lastOrNull { it.isLetterOrDigit() } ?: return false
    if (c in '가'..'힣') return (c - '가') % 28 != 0
    return c.lowercaseChar() in "lmnr" || c.isDigit() && c in "0136789"
}
