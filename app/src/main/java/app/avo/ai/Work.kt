package app.avo.ai

import app.avo.AvoApp
import app.avo.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import java.io.File

/** What kind of job a request is, so ASTRA can hand it to the AI that does it best. */
enum class Skill(val label: String) { Image("이미지"), Code("코드·게임·앱"), Research("조사"), Writing("글"), Data("계산·분석"), General("일반") }

object Router {
    fun classify(text: String): Skill {
        val s = text.lowercase()
        // English words must stand alone: "app" is not in "happy", "draw" not in "drawer"
        fun has(vararg w: String) = w.any { k -> if (k.all { it.code < 128 }) Regex("(?<![a-z])${Regex.escape(k)}(?![a-z])").containsMatchIn(s) else s.contains(k) }
        return when {
            has("그려", "그림", "이미지", "사진", "로고", "일러스트", "포스터", "썸네일", "캐릭터 디자인", "draw", "image", "picture", "logo") -> Skill.Image
            has("게임", "코드", "앱", "웹사이트", "홈페이지", "html", "프로그램", "스크립트", "함수", "버그", "game", "code", "app", "website", "python", "kotlin", "javascript") -> Skill.Code
            has("최신", "뉴스", "조사", "찾아", "검색", "트렌드", "요즘", "research", "latest") -> Skill.Research
            has("계산", "분석", "통계", "수학", "엑셀", "표로", "데이터", "확률", "math", "data") -> Skill.Data
            has("글", "써줘", "작성", "기획서", "보고서", "소설", "시나리오", "번역", "요약", "이메일", "write", "essay") -> Skill.Writing
            else -> Skill.General
        }
    }

    /** Who is best at each job, in order. Only AIs connected by API key can do work. */
    private val prefs = mapOf(
        Skill.Image to listOf("gemini", "gpt", "grok"),
        Skill.Code to listOf("claude", "gpt", "deepseek", "gemini", "grok"),
        Skill.Research to listOf("gemini", "grok", "gpt", "claude"),
        Skill.Writing to listOf("claude", "gpt", "gemini"),
        Skill.Data to listOf("deepseek", "gpt", "claude", "gemini"),
        Skill.General to listOf("gpt", "claude", "gemini", "grok", "deepseek"),
    )
    private val why = mapOf(
        Skill.Image to "이미지는 Gemini(Nano Banana)가 잘 그려요",
        Skill.Code to "코드와 게임은 Claude가 꼼꼼해요",
        Skill.Research to "조사는 Gemini가 폭넓게 찾아요",
        Skill.Writing to "글은 Claude가 자연스럽게 써요",
        Skill.Data to "계산과 분석은 DeepSeek이 정확한 편이에요",
        Skill.General to "일반 질문이라 가장 무난한 AI로 골랐어요",
    )

    fun canImage(agent: String): Boolean = Agents.providerFor(agent)?.let { it == Provider.GEMINI || it == Provider.OPENAI || it == Provider.XAI } == true

    fun pick(skill: Skill, members: List<String>): Pair<String, String>? {
        var ok = members.filter { Secrets.apiKey(it) != null && (skill != Skill.Image || canImage(it)) }
        if (skill == Skill.Research && Prefs.tool("search") != "off") ok = ok.filter { Providers.canSearch(Agents.providerFor(it)) }.ifEmpty { ok }
        if (ok.isEmpty()) return null
        val order = prefs[skill]!!
        // custom agents (피클, 뮤즈…) rank like the company model they run on
        fun rank(a: String): Float {
            order.indexOf(a).takeIf { it >= 0 }?.let { return it.toFloat() }
            val i = order.indexOfFirst { Agents.get(it)?.provider == Agents.providerFor(a) }
            return if (i >= 0) i + 0.5f else 99f
        }
        val best = ok.minBy { rank(it) }
        val reason = if (best == order.first()) why[skill]!! else "${skill.label} 작업이라 지금 방에 있는 AI 중 ${Agents.get(best)?.name}에게 맡겼어요"
        return best to reason
    }
}

/** A file an AI produced. Text stays in the database too; images live only on the phone. */
data class Made(val name: String, val mime: String, val path: String, val size: Long, val text: String?)

fun JsonArray.files(): List<Made> = mapNotNull { e -> (e as? JsonObject)?.let { o ->
    Made(o.str("name") ?: return@let null, o.str("mime") ?: "text/plain", o.str("local") ?: "", (o["size"] as? JsonPrimitive)?.longOrNull ?: 0, o.str("text"))
} }

sealed interface WorkPhase {
    data object Idle : WorkPhase
    data class Doing(val agent: String, val what: String) : WorkPhase
    data class PlanReady(val plan: List<PlanStep>, val goal: String, val estKrw: Double) : WorkPhase
    data class Failed(val agent: String?, val error: String) : WorkPhase
}
data class PlanStep(val agent: String, val task: String)

/**
 * A work room: a group chat where you either tell one AI to do something, let ASTRA hand it to the best AI,
 * or have several AIs build one thing together (plan → each part → put together). Files and images come back as attachments.
 */
class WorkRun(val conv: Conversation, private val scope: CoroutineScope) {
    val messages = MutableStateFlow<List<Message>>(emptyList())
    val phase = MutableStateFlow<WorkPhase>(WorkPhase.Idle)
    private var job: Job? = null
    private val dir: File get() = File(AvoApp.app.filesDir, "work/${conv.id}").apply { mkdirs() }

    fun load() = scope.launch { runCatching { messages.value = Supa.messages(conv.id) }.onFailure { phase.value = WorkPhase.Failed(null, errText(it)) } }
    fun stop() { job?.cancel(); phase.value = WorkPhase.Idle }

    private fun errText(e: Throwable) = (e as? HttpError)?.let { "${it.short()} · ${it.detail()}" } ?: (e.message ?: e.javaClass.simpleName)

    private suspend fun post(m: Message): Message = Supa.addMessage(m).also { messages.value = messages.value + it }
    private suspend fun astra(text: String, task: JsonObject? = null) = post(Message(conversation_id = conv.id, author = "astra", content = text, task = task))

    /** One AI, chosen by you. */
    fun direct(agent: String, text: String) = launch {
        post(Message(conversation_id = conv.id, author = "user", content = text, task = buildJsonObject { put("mode", "direct"); put("to", agent) }))
        doTask(agent, text, Router.classify(text), context = recent())
    }

    /** ASTRA picks who does it. */
    fun auto(text: String) = launch {
        post(Message(conversation_id = conv.id, author = "user", content = text, task = buildJsonObject { put("mode", "auto") }))
        val skill = Router.classify(text)
        val (agent, why) = Router.pick(skill, conv.team) ?: run {
            astra(if (skill == Skill.Image) "이 방에는 이미지를 만들 수 있는 AI가 없어요. Gemini나 GPT를 API 키로 연결해 방에 넣어 주세요." else "이 방에 API로 연결된 AI가 없어요.")
            return@launch
        }
        astra("${Agents.get(agent)?.name}에게 맡길게요. $why.", buildJsonObject { put("mode", "auto"); put("to", agent); put("skill", skill.name) })
        doTask(agent, text, skill, context = recent())
    }

    /** Several AIs together: ASTRA writes a plan first and waits for your OK (it costs money). */
    fun team(text: String) = launch {
        post(Message(conversation_id = conv.id, author = "user", content = text, task = buildJsonObject { put("mode", "team") }))
        val workers = conv.team.filter { Secrets.apiKey(it) != null && Agents.providerFor(it) != null }
        if (workers.isEmpty()) { astra("API로 연결된 AI가 이 방에 없어서 계획을 세울 수 없어요."); return@launch }
        val brain = Prefs.astraBrain?.takeIf { Secrets.apiKey(it) != null && Agents.providerFor(it) != null } ?: workers.firstOrNull()
            ?: run { astra("API로 연결된 AI가 이 방에 없어서 계획을 세울 수 없어요."); return@launch }
        phase.value = WorkPhase.Doing("astra", "역할을 나누는 중")
        val p = Agents.providerFor(brain)!!
        val roster = workers.joinToString("\n") { a -> "- $a (${Agents.get(a)?.name}, ${Agents.providerFor(a)?.label}${if (Router.canImage(a)) ", 이미지 가능" else ""})" }
        val sys = """
            너는 ASTRA, 여러 AI가 함께 만드는 작업의 반장이야. 아래 목표를 2~5단계로 나눠서 각 단계를 가장 잘하는 AI에게 맡겨.
            이미지는 이미지 가능한 AI에게, 코드와 게임은 코딩을 잘하는 AI에게. 마지막 단계는 앞의 결과를 하나로 합쳐 완성 파일을 만드는 일이어야 해.
            JSON만 답해: {"steps":[{"agent":"키","task":"이 단계에서 할 일 한두 문장"}]}
            쓸 수 있는 AI(키):
            $roster
        """.trimIndent()
        try {
            val r = Providers.chat(p, Secrets.apiKey(brain)!!, Agents.modelFor(brain)!!, listOf(Turn("system", sys), Turn("user", text)), maxTokens = 700)
            Supa.logUsage(Usage(conversation_id = conv.id, agent_key = "astra", input_tokens = r.inTok, output_tokens = r.outTok, cost_krw = Providers.costKrw(p, r.inTok, r.outTok, Agents.modelFor(brain))))
            val raw = "{" + r.text.substringAfter('{').substringBeforeLast('}') + "}"
            val steps = Net.json.parseToJsonElement(raw).jsonObject["steps"]!!.jsonArray.mapNotNull { e ->
                val o = e.jsonObject; val a = o.str("agent") ?: return@mapNotNull null
                PlanStep(if (a in workers) a else workers.first(), o.str("task") ?: return@mapNotNull null)
            }.take(6)
            if (steps.isEmpty()) throw IllegalStateException("계획이 비어 있어요")
            val est = steps.sumOf { s -> if (Router.classify(s.task) == Skill.Image && Router.canImage(s.agent)) 60.0 else Agents.providerFor(s.agent)?.let { Providers.costKrw(it, 2500, 2500, Agents.modelFor(s.agent)) } ?: 0.0 }
            astra("이렇게 나눠 볼게요.\n" + steps.mapIndexed { i, s -> "${i + 1}. ${Agents.get(s.agent)?.name}: ${s.task}" }.joinToString("\n"),
                buildJsonObject { put("mode", "plan"); put("steps", JsonArray(steps.map { s -> buildJsonObject { put("agent", s.agent); put("task", s.task) } })) })
            phase.value = WorkPhase.PlanReady(steps, text, est)
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) { phase.value = WorkPhase.Failed(brain, errText(e)) }
    }

    /** Runs an approved plan step by step; every step sees what the earlier ones made. */
    fun runPlan(plan: List<PlanStep>, goal: String) = launch {
        val made = mutableListOf<Pair<String, String>>()  // who → what they produced (text, trimmed)
        plan.forEachIndexed { i, s ->
            val last = i == plan.lastIndex
            val ctx = buildString {
                appendLine("전체 목표: $goal"); appendLine("전체 계획:"); plan.forEachIndexed { j, x -> appendLine("${j + 1}. ${Agents.get(x.agent)?.name}: ${x.task}") }
                if (made.isNotEmpty()) { appendLine("\n앞 단계 결과:"); made.forEach { (who, out) -> appendLine("[$who]\n$out\n") } }
                appendLine("\n지금은 ${i + 1}단계, 네 차례: ${s.task}")
                if (last) appendLine("마지막 단계야. 앞 결과를 합쳐 바로 쓸 수 있는 완성본을 파일로 내.")
            }
            val out = doTask(s.agent, s.task, Router.classify(s.task), context = ctx, step = i + 1, of = plan.size) ?: return@launch
            made += (Agents.get(s.agent)?.name ?: s.agent) to out.take(6000)
        }
        astra("다 만들었어요. 파일은 각 메시지에서 열거나 공유할 수 있어요.")
    }

    private fun launch(block: suspend CoroutineScope.() -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { phase.value = WorkPhase.Failed(null, errText(e)) }
            if (phase.value is WorkPhase.Doing) phase.value = WorkPhase.Idle
        }
    }

    private fun recent(): String = messages.value.filter { it.status == "done" }.takeLast(12).joinToString("\n") { m ->
        val who = when (m.author) { "user" -> "사용자"; "astra" -> "ASTRA"; else -> Agents.get(m.author)?.name ?: m.author }
        "[$who] ${m.content.take(1500)}" + m.attachments.files().joinToString("") { f -> "\n(파일 ${f.name}${f.text?.let { t -> ":\n" + t.take(4000) } ?: ""})" }
    }

    /** Does one job with one AI. Returns the text it produced (for later steps), or null if it failed. */
    private suspend fun doTask(agent: String, task: String, skill: Skill, context: String, step: Int? = null, of: Int? = null): String? {
        val name = Agents.get(agent)?.name ?: agent
        val p = Agents.providerFor(agent)
        val key = Secrets.apiKey(agent)
        val tag = buildJsonObject { put("skill", skill.name); step?.let { put("step", it) }; of?.let { put("of", it) } }
        if (p == null || key == null) { astra("$name 은(는) API 키로 연결돼 있지 않아 작업을 할 수 없어요. 초대한 AI는 토론에서만 쓸 수 있어요."); return null }
        try {
            if (skill == Skill.Image && Prefs.tool("image") == "off") {
                astra("이미지 도구가 꺼져 있어요. 설정 → 도구에서 켜 주세요."); return null
            }
            if (skill == Skill.Image && Router.canImage(agent)) {
                phase.value = WorkPhase.Doing(agent, "이미지를 그리는 중")
                val model = Secrets.imageModel(agent) ?: when (p) {
                    Provider.GEMINI -> Providers.pickImageModel(p, Providers.verify(p, key))
                    Provider.OPENAI -> Providers.pickImageModel(p, Providers.verify(p, key))
                    else -> Providers.pickImageModel(p, Providers.verify(p, key))
                }?.also { Secrets.setImageModel(agent, it) } ?: throw HttpError(404, "{\"message\":\"이 계정에서 쓸 수 있는 이미지 모델이 없어요\"}", "image")
                val prompt = if (step != null) "$context\n\n이 단계에 맞는 이미지를 만들어 줘." else task
                val (bytes, mime) = Providers.image(p, key, model, prompt)
                val f = File(dir, "image-${System.currentTimeMillis()}.${if (mime.contains("jpeg")) "jpg" else "png"}").apply { writeBytes(bytes) }
                Supa.logUsage(Usage(conversation_id = conv.id, agent_key = agent, cost_krw = 55.0))
                val att = buildJsonArray { add(buildJsonObject { put("name", f.name); put("mime", mime); put("local", f.absolutePath); put("size", bytes.size) }) }
                post(Message(conversation_id = conv.id, author = agent, content = "이미지를 만들었어요 ($model)", attachments = att, task = tag))
                return "(이미지 ${f.name}: $task)"
            }
            phase.value = WorkPhase.Doing(agent, when (skill) { Skill.Code -> "코드를 짜는 중"; Skill.Writing -> "글을 쓰는 중"; Skill.Research -> "찾아보는 중"; else -> "작업하는 중" })
            val sys = """
                너는 a:vo 작업방의 $name. 사용자가 시킨 일을 끝까지 해서 결과물을 내.
                파일을 만들 때는 각 파일을 이렇게 감싸:
                ```file:파일이름.확장자
                (파일 내용 전체)
                ```
                게임이나 웹 화면은 HTML 하나에 CSS와 JS를 모두 넣은 index.html로 만들어. 휴대폰 화면에서 터치로 동작하게.
                설명은 짧게, 결과물은 빠짐없이. 모르는 사실은 지어내지 마.
            """.trimIndent()
            val search = Prefs.tool("search") != "off" && Providers.canSearch(p) && (skill == Skill.Research || skill == Skill.General && wantsWeb(task))
            if (search) phase.value = WorkPhase.Doing(agent, "웹에서 찾아보는 중")
            val r = Providers.chat(p, key, Agents.modelFor(agent)!!, listOf(Turn("system", sys), Turn("user", "$context\n\n요청: $task")),
                maxTokens = if (skill == Skill.Code) 8000 else 3000, timeoutSec = 180, search = search)
            Supa.logUsage(Usage(conversation_id = conv.id, agent_key = agent, input_tokens = r.inTok, output_tokens = r.outTok, cost_krw = Providers.costKrw(p, r.inTok, r.outTok, Agents.modelFor(agent))))
            val (text, files) = extractFiles(r.text)
            val att = JsonArray(files.map { (n, body) ->
                val f = File(dir, safeName(n)).apply { writeText(body) }
                buildJsonObject { put("name", f.name); put("mime", mimeOf(f.name)); put("local", f.absolutePath); put("size", f.length()); if (body.length < 120_000) put("text", body) }
            })
            val tag2 = if (r.sources.isEmpty()) tag else JsonObject(tag + ("sources" to JsonArray(r.sources.map { (t, u) -> buildJsonObject { put("t", t); put("u", u) } })))
            val keepFiles = Prefs.tool("files") != "off"
            post(Message(conversation_id = conv.id, author = agent, content = if (keepFiles) text.ifBlank { "파일 ${files.size}개를 만들었어요." } else r.text,
                attachments = if (keepFiles) att else JsonArray(emptyList()), task = tag2))
            phase.value = WorkPhase.Idle
            return r.text
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            val err = errText(e)
            phase.value = WorkPhase.Failed(agent, err)
            post(Message(conversation_id = conv.id, author = agent, content = "작업하지 못했어요", status = "failed", error = buildJsonObject { put("message", err) }, task = tag))
            return null
        }
    }

    companion object {
        fun wantsWeb(t: String) = listOf("최신", "오늘", "뉴스", "요즘", "가격", "현재", "검색", "찾아").any { t.contains(it) }
        /**
         * Pulls out ```file:name blocks. Reads line by line so code blocks inside a file (```kotlin … ``` in a README) don't end it early;
         * an unclosed last file runs to the end of the reply. Returns the text outside the files and the files.
         */
        fun extractFiles(t: String): Pair<String, List<Pair<String, String>>> {
            val out = StringBuilder(); val files = mutableListOf<Pair<String, String>>()
            var name: String? = null; val body = StringBuilder(); var depth = 0
            fun close() { name?.takeIf { it.isNotEmpty() }?.let { files += it to body.toString().removeSuffix("\n") }; name = null; body.clear(); depth = 0 }
            for (raw in t.split('\n')) {
                val line = raw.removeSuffix("\r"); val f = line.trim()
                if (name == null) {
                    if (f.startsWith("```file:")) { name = f.removePrefix("```file:").trim().trimEnd('`').trim(); continue }
                    out.append(raw).append('\n')
                } else when {
                    f == "```" && depth == 0 -> close()
                    f == "```" -> { depth--; body.append(line).append('\n') }
                    f.startsWith("```") -> { depth++; body.append(line).append('\n') }
                    else -> body.append(line).append('\n')
                }
            }
            close()
            return out.toString().trim() to files
        }
        /** File name safe to write inside the room's folder: no slashes, never "." or "..", never empty. */
        fun safeName(n: String): String {
            val s = n.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^\\w.\\-가-힣]"), "_").trimStart('.')
            return s.ifBlank { "file-${System.currentTimeMillis()}.txt" }.take(80)
        }
        fun mimeOf(n: String) = when (n.substringAfterLast('.').lowercase()) {
            "html", "htm" -> "text/html"; "css" -> "text/css"; "js" -> "text/javascript"; "json" -> "application/json"
            "md" -> "text/markdown"; "csv" -> "text/csv"; "svg" -> "image/svg+xml"; "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"
            else -> "text/plain"
        }
    }
}
