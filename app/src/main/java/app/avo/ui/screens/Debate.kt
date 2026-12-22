package app.avo.ui.screens

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.ai.*
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** Debates keep running when you leave the screen; they live here until the app process ends. */
object Runs {
    // a failed network call in a background job must not crash the whole app
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, e -> android.util.Log.w("avo", "background job failed", e) })
    private val debates = mutableMapOf<String, DebateRun>()
    fun debate(c: Conversation, search: Boolean = false) = debates.getOrPut(c.id) { DebateRun(c, scope, search).also { watch(it) } }
    private val active = mutableSetOf<String>()

    /** Foreground service while any debate runs; a notification when one finishes. */
    private fun watch(r: DebateRun) = scope.launch {
        val ctx = app.avo.AvoApp.app
        r.phase.collect { p ->
            val running = p !is Phase.Idle && p !is Phase.Done && p !is Phase.Failed
            if (running && active.add(r.conv.id)) app.avo.DebateService.start(ctx, r.conv.title)
            if (!running && active.remove(r.conv.id)) {
                if (active.isEmpty()) app.avo.DebateService.stop(ctx)
                when (p) {
                    Phase.Done -> { app.avo.DebateService.notifyDone(ctx, "결론이 나왔어요", r.conv.title); Prefs.pushNoti(Prefs.Noti(System.currentTimeMillis(), "결론이 나왔어요", r.conv.title, r.conv.id, "done")) }
                    is Phase.Failed -> { app.avo.DebateService.notifyDone(ctx, "토론이 멈췄어요", "${r.conv.title}: ${p.error}"); Prefs.pushNoti(Prefs.Noti(System.currentTimeMillis(), "토론이 멈췄어요", "${r.conv.title}: ${p.error}", r.conv.id, "failed")) }
                    else -> {}
                }
            }
            if (p is Phase.Stalled) {
                val txt = "${josa(Agents.get(p.agent)?.name ?: p.agent, "이", "가")} 답하지 못했어요. 앱에서 선택해 주세요."
                app.avo.DebateService.notifyDone(ctx, "확인이 필요해요", txt)
                Prefs.pushNoti(Prefs.Noti(System.currentTimeMillis(), "확인이 필요해요", "${r.conv.title}: $txt", r.conv.id, "stalled"))
            }
        }
    }
    fun existing(id: String) = debates[id]
}

fun errText(e: Throwable) = (e as? HttpError)?.let { "${it.short()} · ${it.detail()}" } ?: (e.message ?: e.javaClass.simpleName)

@Composable
fun NewDebateScreen(nav: Navigator, projectId: String?, initialTopic: String, demoReady: List<String>? = null) {
    val t = avo
    val scope = rememberCoroutineScope()
    var topic by rememberDraft(initialTopic)
    // demoReady: debug demo only, so the screen can be shown with AIs connected on a signed-out phone
    val ready = remember { Agents.ALL.filter { if (demoReady != null) it.key in demoReady else Agents.isReady(it.key) } }
    var team by rememberSaveable { mutableStateOf(ArrayList(ready.take(3).map { it.key }) as List<String>) }
    var rounds by rememberSaveable { mutableIntStateOf(Prefs.defaultRounds) }
    var project by rememberSaveable { mutableStateOf(projectId) }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var confirm by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf(Prefs.tool("search") == "allow") }
    LaunchedEffect(Unit) { runCatching { projects = Supa.projects() } }
    // back from the AI screen: an AI just connected fills up the picks (to three), one that was disconnected leaves them
    var known by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ArrayList(ready.map { it.key }) as List<String>) }
    LaunchedEffect(Unit) {
        val now = ready.map { it.key }; val kept = team.filter { it in now }
        team = ArrayList(kept + (now - known.toSet()).take((3 - kept.size).coerceAtLeast(0))); known = ArrayList(now)
    }

    fun create() {
        // a double tap on "시작" (here or in the cost check) must not open two debates
        if (busy) return
        busy = true
        scope.launch {
            try {
                val c = Supa.newConversation(Conversation(kind = "debate", title = topic.trim().lineSequence().first().take(48), topic = topic.trim(), rounds = rounds, team = team, project_id = project))
                Runs.debate(c, web).start()
                nav.replace(Route.Debate(c.id))
            } catch (e: Exception) { err = errText(e) }
            busy = false
        }
    }
    fun precheck() {
        if (busy) return
        val est = DebateRun.estimateKrw(team, rounds) * (if (web) 1.6 else 1.0)
        if (est <= 0.0 || !Prefs.confirmPaid) { create(); return }
        busy = true
        scope.launch {
            val spent = runCatching { Supa.usageThisMonth().sumOf { it.cost_krw } }.getOrDefault(0.0)
            busy = false
            confirm = est to spent
        }
    }

    GlassStage {
    Screen("새 토론", onBack = { nav.back() }, backdrop = { GlassBackdrop() }, bottom = {
        Column(Modifier.padding(18.dp).rise(12)) {
            if (err != null) Text(err!!, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            GlassBtn("토론 시작", ::precheck, Modifier.fillMaxWidth(), kind = Kind.Accent, enabled = topic.isNotBlank() && team.size >= 2, busy = busy)
            if (team.size < 2) Text("AI를 두 개 이상 골라 주세요", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
    }) {
        GlassSection("주제", 0)
        GlassField(topic, { topic = it }, "예: 주 4일제를 도입해야 할까?", Modifier.rise(1), singleLine = false, minLines = 3)
        GlassSection("참여 AI · ${team.size}명", 2)
        if (ready.isEmpty()) Empty("연결된 AI가 없어요", "먼저 AI를 연결해 주세요.", "AI 연결하기") { nav.go(Route.Agents) }
        FlowRow(Modifier.rise(3), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ready.forEach { a ->
                val on = a.key in team
                GlassChip(a.name + if (Agents.connectionOf(a.key) == Connection.INVITE) " · 초대" else "", on, { team = if (on) team - a.key else team + a.key }, leading = { AgentFace(a.key, 20.dp) })
            }
            GlassChip("+ 연결", false, { nav.go(Route.Agents) })
        }
        GlassSection("라운드 · $rounds", 4)
        GlassCard(Modifier.fillMaxWidth(), 5, pad = 14.dp) {
            RoundDots(rounds, team.size)
            GlassSlider(rounds.toFloat(), { rounds = (it + 0.5f).toInt() }, 1f..5f, steps = 3)
            Text("AI마다 라운드당 한 번씩 말하고, 마지막에 ASTRA가 결론을 써요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        if (projects.isNotEmpty()) {
            GlassSection("프로젝트", 6)
            FlowRow(Modifier.rise(7), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip("없음", project == null, { project = null })
                projects.forEach { p -> GlassChip(p.name, project == p.id, { project = p.id }) }
            }
        }
        if (Prefs.tool("search") != "off") {
            GlassSection("도구", 8)
            GlassCard(Modifier.fillMaxWidth(), 9, pad = 14.dp) { Row2("웹 검색", "Gemini·Claude·GPT가 최신 자료를 찾아 출처와 함께 말해요. 답이 조금 느려지고 비용이 늘어요.", trailing = {
                GlassSwitch(web, { web = it })
            }) }
        }
        val est = DebateRun.estimateKrw(team, rounds) * (if (web) 1.6 else 1.0)
        GlassCard(Modifier.fillMaxWidth().padding(top = 22.dp), 10, tint = if (t.isGlass) null else t.wash) {
            Text("예상 비용", color = t.muted, style = MaterialTheme.typography.labelSmall)
            if (est > 0) Row(verticalAlignment = Alignment.Bottom) {
                Text("약 ", color = t.ink2, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
                Count(est.toInt(), MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light), color = t.ink) { "%,d".format(it) }
                Text(" 원", color = t.ink2, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            } else Text("API 호출 없음 (초대 AI만)", color = t.ink, style = MaterialTheme.typography.titleMedium)
            Text("실제 비용은 각 회사 요금과 답 길이에 따라 달라요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(20.dp))
    }
    }
    confirm?.let { (est, spent) ->
        val cap = Prefs.monthlyCapKrw
        if (spent + est > cap) Confirm("월 한도를 넘어요", "이번 달 ${"%,.0f".format(spent)}원을 썼고, 이 토론은 약 ${"%,.0f".format(est)}원이에요. 한도는 ${"%,d".format(cap)}원이에요. 설정에서 한도를 올리거나 라운드를 줄여 주세요.",
            "설정 열기", { confirm = null; nav.go(Route.Usage) }, { confirm = null })
        else Confirm("유료 호출을 시작할까요?", "예상 약 ${"%,.0f".format(est)}원이 각 AI 회사 계정에 청구돼요. (이번 달 ${"%,.0f".format(spent)}원 / 한도 ${"%,d".format(cap)}원)",
            "시작", { confirm = null; create() }, { confirm = null })
    }
}

private enum class View(val label: String) { Timeline("타임라인"), ByAgent("AI별"), Stance("입장별") }

@Composable
fun DebateScreen(nav: Navigator, id: String) {
    val scope = rememberCoroutineScope()
    var conv by remember { mutableStateOf<Conversation?>(null) }
    var run by remember { mutableStateOf(Runs.existing(id) ?: Demo.debate(id, Runs.scope)) }
    var history by remember { mutableStateOf<List<Message>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var askStop by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Message?>(null) }
    var askResume by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, reload) {
        runCatching {
            conv = Demo.conv(id) ?: Supa.conversation(id) ?: error("토론을 찾지 못했어요. 지워졌거나 다른 계정의 토론이에요.")
            if (run == null) history = Supa.messages(id)
        }.onFailure { err = errText(it) }
    }
    val live = run?.messages?.collectAsStateWithLifecycle()?.value
    val msgs = live ?: history
    val phase = run?.phase?.collectAsStateWithLifecycle()?.value ?: Phase.Idle
    val spent = run?.spentKrw?.collectAsStateWithLifecycle()?.value ?: 0.0
    val c = conv
    val running = phase !is Phase.Idle && phase !is Phase.Done && phase !is Phase.Failed
    /** Starts from what is on screen, so a failed reload (offline) doesn't empty the room. */
    fun resume(c: Conversation) { val r = Runs.debate(c); if (r.messages.value.isEmpty()) r.messages.value = msgs; run = r; r.start(resume = true) }
    val footer = when {
        phase is Phase.Done || (c?.status == "done" && run == null) -> DebateFooter.Result
        running -> DebateFooter.Interject
        c != null && c.status != "done" -> DebateFooter.Resume
        else -> DebateFooter.None
    }
    DebateRoom(
        title = c?.title ?: "토론", topic = c?.topic, team = c?.team.orEmpty(), rounds = c?.rounds ?: 0, msgs = msgs, phase = phase, spent = spent, footer = footer,
        onBack = { nav.back() }, onStop = { askStop = true }, onResult = { nav.swap(Route.Result(id)) },
        onInterject = { run?.interject(it) },
        onResume = {
            // a paid call, so it asks first like "토론 시작" does (unless the user turned the check off)
            c?.let { cc -> if (Prefs.confirmPaid && DebateRun.estimateKrw(cc.team, cc.rounds) > 0.0) askResume = true
                else resume(cc) }
        },
        onMenu = { menuFor = it }, err = err, onRetry = { err = null; reload++ }, loading = c == null && run == null && err == null,
        paste = run?.let { r -> @Composable { p: Phase.Waiting, typed: String, onType: (String) -> Unit -> PasteCard(p, typed, onType, { r.handoffText(p.agent, p.round) }) { r.pasteAnswer(p.agent, it) } } },
    )

    if (phase is Phase.Stalled) StallDialog(phase, onBack = { nav.back() }) { run?.answerStall(it) }
    if (askStop) Confirm("토론을 멈출까요?", "지금까지 나온 말은 저장돼요. 결론은 쓰지 않아요.", "멈추기", { askStop = false; run?.stop() }, { askStop = false }, danger = true)
    menuFor?.let { m -> MessageMenu(m) { menuFor = null } }
    if (askResume) c?.let { cc ->
        Confirm("이어서 진행할까요?", "남은 라운드를 이어서 해요. 예상 약 ${"%,.0f".format(DebateRun.estimateKrw(cc.team, cc.rounds))}원까지 각 AI 회사 계정에 청구될 수 있어요.",
            "진행", { askResume = false; resume(cc) }, { askResume = false })
    }
}

internal enum class DebateFooter { Result, Interject, Resume, None }

/** The debate room itself, with no data loading: the real screen and the debug demo both draw it. */
@Composable
internal fun DebateRoom(
    title: String, topic: String?, team: List<String>, msgs: List<Message>, phase: Phase, spent: Double, footer: DebateFooter,
    onBack: () -> Unit, onStop: () -> Unit, onResult: () -> Unit, onInterject: (String) -> Unit, onResume: () -> Unit,
    onMenu: (Message) -> Unit, err: String? = null, onRetry: () -> Unit = {},
    paste: (@Composable (Phase.Waiting, String, (String) -> Unit) -> Unit)? = null, startView: Int = 0, rounds: Int = 0, loading: Boolean = false,
) {
    val t = avo
    var view by remember { mutableStateOf(View.entries[startView]) }
    var note by rememberDraft()
    // an answer half typed into the invite card: kept here, so scrolling, switching views or another screen does not lose it
    val turn = phase as? Phase.Waiting
    var typed by rememberDraft("", turn?.agent, turn?.round)
    // an invited AI's empty turn is shown by its paste card, not by a second "waiting" bubble
    val done = msgs.filter { it.status == "done" || (it.status == "waiting" && !(phase is Phase.Waiting && paste != null && it.author == phase.agent)) }
    // the newest line's place: the timeline also holds the topic, one divider per round, and the paste card after the last line
    val last = (if (topic.isNullOrBlank()) 0 else 1) + done.size + done.mapNotNull { it.round }.fold(listOf<Int>()) { a, r -> if (a.lastOrNull() == r) a else a + r }.size - 1 + (if (phase is Phase.Waiting && paste != null) 1 else 0)
    val list = rememberRoomList(if (done.isEmpty() && phase !is Phase.Waiting) -1 else last, phase::class, mine = done.lastOrNull()?.author == "user", card = phase is Phase.Waiting)
    val running = phase !is Phase.Idle && phase !is Phase.Done && phase !is Phase.Failed

    GlassStage {
    Screen(title, onBack = onBack, scroll = false, backdrop = { GlassBackdrop() }, actions = {
        if (running) GlassKey(Icons.Rounded.Stop, "중단", onStop, tint = t.err)
    }, bottom = {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            when (footer) {
                DebateFooter.Result -> GlassBtn("ASTRA 결론 보기", onResult, Modifier.fillMaxWidth(), kind = Kind.Accent)
                DebateFooter.Interject -> Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassField(note, { note = it }, "끼어들기 · 다음 차례부터 반영", Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    GlassKey(Icons.AutoMirrored.Rounded.Send, "보내기", { if (note.isNotBlank()) { onInterject(note.trim()); note = "" } }, solid = note.isNotBlank())
                }
                DebateFooter.Resume -> GlassBtn("이어서 진행 (유료 호출)", onResume, Modifier.fillMaxWidth(), kind = Kind.Quiet)
                DebateFooter.None -> {}
            }
        }
    }) {
        val lastRound = msgs.maxOfOrNull { it.round ?: 0 } ?: 0
        PhaseBar(phase, spent, rounds, lastRound)
        if (loading) GlassProgress(Modifier.padding(top = 12.dp))
        if (err != null) ErrorNote(err) { onRetry() }
        Row(Modifier.padding(vertical = 8.dp).rise(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) { View.entries.forEach { v -> GlassChip(v.label, v == view, { view = v }) } }
        // an invited AI's turn: its copy-and-paste card sits in the conversation, where the eye already is
        val pasteItem: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit) = {
            if (phase is Phase.Waiting && paste != null) item(key = "paste") { paste(phase, typed) { typed = it } }
        }
        when (view) {
            View.Timeline -> Box(Modifier.fillMaxSize()) { LazyColumn(Modifier.fillMaxSize().scrollFade(top = 8.dp, bottom = 16.dp), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!topic.isNullOrBlank()) item(key = "topic") { TopicCard(topic, team) }
                var seen: Int? = null
                done.forEach { m ->
                    val r = m.round
                    if (r != null && r != seen) { seen = r; item(key = "r$r-${m.id}") { RoundDivider(r, rounds.takeIf { it > 0 }) } }
                    item(key = m.id) { Bubble(m, showRound = false) { onMenu(m) } }
                }
                when (phase) {
                    is Phase.Speaking -> item(key = "typing") { TypingBubble(phase.agent, "${josa(Agents.get(phase.agent)?.name ?: phase.agent, "이", "가")} 생각하는 중") }
                    Phase.Concluding -> item(key = "typing") { TypingBubble("astra", "ASTRA가 결론을 쓰는 중") }
                    else -> {}
                }
                pasteItem()
                item { Spacer(Modifier.height(12.dp)) }
            }; JumpToLatest(list, last) }
            View.ByAgent -> LazyColumn(Modifier.fillMaxSize().scrollFade(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pasteItem()
                val groups = done.filter { it.author != "user" }.groupBy { it.author }
                groups.forEach { (who, ms) ->
                    item(key = "h$who") { Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoomLabel("${speakerName(who)} · ${ms.size}", color = t.readable(speakerColor(who)), leading = { if (who == "astra") Orb(22.dp) else AgentFace(who, 22.dp) })
                    } }
                    items(ms, key = { it.id }) { m -> Bubble(m, showHead = false) { onMenu(m) } }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
            View.Stance -> LazyColumn(Modifier.fillMaxSize().scrollFade(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pasteItem()
                val talk = done.filter { it.author != "user" && it.author != "astra" }
                if (talk.any { it.stance != null }) item(key = "balance") { StanceBalance(talk) }
                listOf("A" to "찬성", "B" to "반대", "N" to "중립", null to "입장 표시 없음").forEach { (k, label) ->
                    val ms = talk.filter { it.stance == k }
                    if (ms.isNotEmpty()) {
                        item(key = "s$label") { RoomLabel("$label · ${ms.size}개 발언", Modifier.padding(top = 10.dp), color = t.readable(stanceColor(k)),
                            leading = { Box(Modifier.padding(start = 4.dp).size(8.dp).clip(CircleShape).background(stanceColor(k))) }) }
                        items(ms, key = { it.id }) { m -> Bubble(m) { onMenu(m) } }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
    }
}

/** The question on the table, and who is at it: the first thing in the timeline. */
@Composable
private fun TopicCard(topic: String, team: List<String>) {
    val t = avo
    GlassCard(Modifier.fillMaxWidth(), 3, pad = 16.dp, tint = if (t.isGlass) RoomSmoke else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("주제", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) { team.take(6).forEach { k -> AgentFace(k, 24.dp) } }
        }
        Text(topic, color = t.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
    }
}

/** How the room leans: one bar split into for, against and neutral, with counts. */
@Composable
private fun StanceBalance(talk: List<Message>) {
    val t = avo
    val a = talk.count { it.stance == "A" }; val b = talk.count { it.stance == "B" }; val n = talk.count { it.stance == "N" }
    val total = (a + b + n).coerceAtLeast(1)
    GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp), 3, pad = 14.dp) {
        Text("입장 분포", color = t.muted, style = MaterialTheme.typography.labelSmall)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(8.dp).clip(RoundedCornerShape(50)).background(t.rule), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(a to "A", n to "N", b to "B").forEach { (c, k) -> if (c > 0) Box(Modifier.weight(c.toFloat() / total).fillMaxHeight().background(stanceColor(k))) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("찬성" to (a to "A"), "중립" to (n to "N"), "반대" to (b to "B")).forEach { (label, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(stanceColor(v.second)))
                    Text(" $label ${v.first}", color = t.ink2, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun PhaseBar(p: Phase, spent: Double, rounds: Int, lastRound: Int) {
    val t = avo
    val txt = when (p) {
        is Phase.Speaking -> "${josa(Agents.get(p.agent)?.name ?: p.agent, "이", "가")} 생각하는 중"
        is Phase.Waiting -> "${Agents.get(p.agent)?.name ?: p.agent}의 답을 기다리는 중"
        is Phase.Stalled -> "${josa(Agents.get(p.agent)?.name ?: p.agent, "이", "가")} 답하지 못했어요"
        Phase.Concluding -> "ASTRA가 결론을 쓰는 중"
        Phase.Done -> "토론이 끝났어요"
        is Phase.Failed -> "멈췄어요: ${p.error}"
        Phase.Idle -> return
    }
    val think = p is Phase.Speaking || p is Phase.Waiting || p == Phase.Concluding
    val round = when (p) { is Phase.Speaking -> p.round; is Phase.Waiting -> p.round; is Phase.Stalled -> p.round; Phase.Done, Phase.Concluding -> rounds; else -> lastRound }
    val who = when (p) { is Phase.Speaking -> p.agent; is Phase.Waiting -> p.agent; is Phase.Stalled -> p.agent; else -> null }
    GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp), 1, pad = 12.dp, tint = if (p is Phase.Failed) t.err.copy(alpha = 0.12f) else if (t.isGlass) null else t.paper2.copy(alpha = 0.5f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(who, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.7f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.7f)) }, label = "who") { w ->
                    if (w != null) AgentFace(w, 36.dp, ring = true) else Orb(36.dp, thinking = think)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(when { p is Phase.Failed -> "멈춤"; p == Phase.Done -> if (rounds > 0) "${rounds}라운드 완료" else "완료"; p == Phase.Concluding -> "마무리"; rounds > 0 && round > 0 -> "${rounds}라운드 중 ${round}라운드"; round > 0 -> "${round}라운드"; else -> "확인 필요" },
                    color = t.muted, style = MaterialTheme.typography.labelSmall)
                AnimatedContent(txt, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 }) }, label = "phase") { s ->
                    Text(s, color = if (p is Phase.Failed) t.err else t.ink, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            if (p is Phase.Waiting) Tag("%d:%02d".format(p.secondsLeft / 60, p.secondsLeft % 60), t.ink2, Modifier.padding(start = 8.dp))
            if (spent > 0) Tag("${"%,.0f".format(spent)}원", t.ink2, Modifier.padding(start = 8.dp))
        }
        if (rounds > 0) RoundPips(rounds, round, active = think && p != Phase.Concluding, done = p == Phase.Done || p == Phase.Concluding, Modifier.padding(top = 12.dp))
        if (p == Phase.Concluding) GlassProgress(Modifier.padding(top = 8.dp))
    }
}

/** One segment per round: finished ones lit, the current one breathing, the rest dim. */
@Composable
private fun RoundPips(rounds: Int, current: Int, active: Boolean, done: Boolean, modifier: Modifier = Modifier) {
    val t = avo
    val reduce = Prefs.reduceMotion.collectAsStateWithLifecycle().value
    val tr = rememberInfiniteTransition(label = "pip")
    val breath by tr.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "b")
    val lit = if (t.isGlass) Silver.hi else t.accent
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(rounds) { i ->
            val n = i + 1
            val a = when { done || n < current -> 0.9f; n == current && active -> if (reduce) 0.7f else breath; n == current -> 0.7f; else -> 0f }
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(50)).background(t.ink.copy(alpha = 0.13f)).background(lit.copy(alpha = a)))
        }
    }
}

@Composable
internal fun PasteCard(p: Phase.Waiting, text: String, onText: (String) -> Unit, handoff: () -> String, onPaste: (String) -> Unit) {
    val t = avo
    val clip = LocalClipboardManager.current
    var copied by rememberSaveable(p.agent, p.round) { mutableStateOf(false) }
    var sent by rememberSaveable(p.agent, p.round) { mutableStateOf(false) }
    val name = Agents.get(p.agent)?.name ?: p.agent
    GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp).popIn("paste${p.agent}${p.round}"), 2, tint = if (t.isGlass) RoomSmoke else t.accent.copy(alpha = 0.06f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentFace(p.agent, 36.dp, ring = true)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("${p.round}라운드 · 초대 AI", color = t.muted, style = MaterialTheme.typography.labelSmall)
                Text("$name 차례예요", color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            }
        }
        Text("${josa(name, "이", "가")} 직접 보내면 자동으로 들어와요. 아니면 질문을 복사해 $name 앱에 붙여 넣고, 받은 답을 아래에 붙여 주세요.",
            color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp, bottom = 12.dp))
        GlassBtn(if (copied) "복사했어요" else "질문 복사", { clip.setText(AnnotatedString(handoff())); copied = true },
            Modifier.fillMaxWidth(), kind = Kind.Quiet, icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy)
        GlassField(text, onText, "${name}의 답 붙여 넣기", Modifier.padding(top = 10.dp), singleLine = false, minLines = 2)
        GlassBtn("답 넣기", { onPaste(text.trim()); onText(""); sent = true }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Accent, enabled = text.isNotBlank())
        // the waiting turn picks the answer up on its next check (a few seconds): say so, or the tap looks like it did nothing
        if (sent) Text("받았어요. 몇 초 안에 토론에 들어가요.", color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun stanceColor(k: String?) = when (k) { "A" -> avo.ok; "B" -> avo.err; "N" -> avo.warn; else -> avo.muted }

@Composable
private fun StallDialog(p: Phase.Stalled, onBack: () -> Unit, onChoice: (StallChoice) -> Unit) {
    val t = avo
    // Back leaves the room (the debate keeps waiting and asks again when you return); a tap outside does nothing
    AlertDialog(onDismissRequest = onBack, properties = androidx.compose.ui.window.DialogProperties(dismissOnClickOutside = false), containerColor = t.paper2, shape = t.cardShape(),
        title = { Text("${josa(Agents.get(p.agent)?.name ?: p.agent, "이", "가")} 답하지 못했어요", color = t.ink) },
        text = {
            Column {
                Text("실제 오류", color = t.muted, style = MaterialTheme.typography.labelSmall)
                Text(p.error, color = t.err, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                if (p.suggestions.isNotEmpty()) {
                    Text("다른 AI로 바꿀까요? 누르면 승인한 걸로 보고 바꿔요.", color = t.ink2, style = MaterialTheme.typography.bodySmall)
                    p.suggestions.take(4).forEach { k -> Row2(Agents.get(k)?.name ?: k, Agents.get(k)?.role, onClick = { onChoice(StallChoice.Swap(k)) }, leading = { AgentFace(k, 28.dp) }) }
                }
            }
        },
        confirmButton = { TextButton({ onChoice(StallChoice.Retry) }) { Text("다시 시도", color = t.accent) } },
        dismissButton = {
            Row { TextButton({ onChoice(StallChoice.Skip) }) { Text("이번 차례 건너뛰기", color = t.ink2) }
                TextButton({ onChoice(StallChoice.Stop) }) { Text("중단", color = t.err) } }
        })
}

/** Long-press menu on any message (debate, 1:1 chat, work room): copy it, or keep it in memory. */
@Composable
fun MessageMenu(m: Message, onClose: () -> Unit) {
    val t = avo
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onClose, containerColor = t.paper2, shape = t.cardShape(),
        title = { Text("메시지", color = t.ink) },
        text = {
            Column {
                Row2("복사", onClick = { clip.setText(AnnotatedString(m.content)); onClose() })
                Row2("기억에 저장", "승인 대기로 들어가요", onClick = {
                    // once per message: repeated taps must not file the same memory again
                    if (saved != "저장했어요" && saved != "저장하는 중…") { saved = "저장하는 중…"; scope.launch { saved = runCatching { Supa.addMemory(Memory(content = m.content.take(400), source = m.conversation_id, status = "pending")); "저장했어요" }.getOrElse { errText(it) } } }
                })
                saved?.let { Text(it, color = t.muted, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClose) { Text("닫기", color = t.ink2) } })
}

@Composable
fun ResultScreen(nav: Navigator, id: String, demo: Conversation? = null) {
    val t = avo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // demo: debug demo only, a made-up conclusion instead of one loaded from the server
    var conv by remember { mutableStateOf(demo) }
    var err by remember { mutableStateOf<String?>(null) }
    var savedNote by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, reload) { if (demo == null) runCatching { conv = Demo.conv(id) ?: Supa.conversation(id) ?: error("토론을 찾지 못했어요. 지워졌거나 다른 계정의 토론이에요.") }.onFailure { err = errText(it) } }
    val c = conv
    val k = c?.conclusion
    fun list(key: String) = (k?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
    val summary = k?.str("summary")
    val conf = k?.int("confidence")
    GlassStage {
    Screen("ASTRA 결론", onBack = { nav.back() }, backdrop = { GlassBackdrop() }, actions = {
        if (c != null) {
            val pop by animateFloatAsState(if (c.favorite) 1f else 0f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "fav")
            GlassKey(if (c.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "즐겨찾기",
                { scope.launch { runCatching { Supa.patchConversation(id, mapOf("favorite" to !c.favorite)); conv = c.copy(favorite = !c.favorite) }.onFailure { err = errText(it) } } },
                Modifier.graphicsLayer { val k = 1f + 0.12f * pop * (1f - pop) * 4f; scaleX = k; scaleY = k }, tint = if (c.favorite) t.warn else t.ink)
        }
    }) {
        if (err != null) ErrorNote(err!!) { err = null; reload++ }
        if (c == null) { if (err == null) GlassProgress(Modifier.padding(top = 12.dp)); return@Screen }
        Text(c.topic ?: c.title, color = t.ink2, style = MaterialTheme.typography.bodyMedium.onPhoto(), modifier = Modifier.padding(top = 4.dp).rise(0))
        GlassCard(Modifier.fillMaxWidth().padding(top = 14.dp), 1, pad = 20.dp, tint = if (t.isGlass) RoomSmoke else t.wash2) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Orb(44.dp)
                Column(Modifier.padding(start = 10.dp)) {
                    Text("ASTRA · 결론", color = if (t.isGlass) t.ink2 else t.accent, style = MaterialTheme.typography.labelLarge)
                    Text("the verdict.", color = t.muted, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SerifItalic, fontStyle = FontStyle.Italic))
                }
            }
            Text(summary ?: if (c.status == "stopped") "중단된 토론이라 결론이 없어요." else "결론이 아직 없어요.", color = t.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
            if (conf != null) {
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
                    Text("확신도", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f).padding(bottom = 4.dp))
                    Count(conf, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraLight), color = t.ink) { "$it%" }
                }
                GlassProgress(Modifier.padding(top = 6.dp), frac = conf / 100f)
            }
        }
        listOf("agree" to "합의한 점", "disagree" to "남은 쟁점", "next" to "다음 할 일").forEachIndexed { gi, (key, label) ->
            val items = list(key)
            if (items.isNotEmpty()) {
                GlassSection(label, 2 + gi * 2)
                val dot = when (key) { "agree" -> t.ok; "disagree" -> t.err; else -> if (t.isGlass) Silver.hi else t.accent }
                GlassCard(Modifier.fillMaxWidth(), 3 + gi * 2, pad = 14.dp) {
                    items.forEachIndexed { n, s -> Row(Modifier.padding(top = if (n > 0) 10.dp else 0.dp)) {
                        Box(Modifier.padding(top = 7.dp).size(7.dp).clip(CircleShape).background(dot))
                        Text(s, color = t.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
                    } }
                }
            }
        }
        k?.str("brain")?.let { Text("ASTRA 두뇌: ${Agents.get(it)?.name ?: it}", color = t.ink2, style = MaterialTheme.typography.bodySmall.onPhoto(), modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.rise(9)) {
        GlassBtn("토론 다시 보기", { if (nav.stack.getOrNull(nav.stack.lastIndex - 1) == Route.Debate(id)) nav.back() else nav.go(Route.Debate(id)) }, Modifier.fillMaxWidth(), kind = Kind.Quiet)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassBtn("기억에 저장", {
                if (savedNote != "기억에 저장했어요" && savedNote != "저장하는 중…") scope.launch { savedNote = "저장하는 중…"; savedNote = runCatching { Supa.addMemory(Memory(content = "${c.title}: ${summary ?: ""}".take(500), source = id, project_id = c.project_id, kind = "project", status = "saved")); "기억에 저장했어요" }.getOrElse { errText(it) } }
            }, Modifier.weight(1f), kind = Kind.Quiet, enabled = summary != null)
            GlassBtn("공유", {
                val text = buildString {
                    appendLine("[a:vo] ${c.topic ?: c.title}"); appendLine(); appendLine(summary ?: "")
                    list("agree").forEach { appendLine("✓ $it") }; list("disagree").forEach { appendLine("△ $it") }; list("next").forEach { appendLine("→ $it") }
                }
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "결론 공유"))
            }, Modifier.weight(1f), kind = Kind.Quiet)
        }
        savedNote?.let { Text(it, color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
        GlassBtn("이 주제로 이어서 토론", { nav.go(Route.NewDebate(c.project_id, (c.topic ?: c.title) + "\n(이전 결론: ${summary ?: "-"})")) }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = Kind.Accent)
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

/** One pip per round and a tiny head per AI under it: how long the debate will be at a glance. */
@Composable
private fun RoundDots(rounds: Int, people: Int) {
    val t = avo
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { i ->
            val on by animateFloatAsState(if (i < rounds) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "pip")
            Box(Modifier.weight(1f).height(8.dp).graphicsLayer { scaleY = 0.7f + 0.3f * on }.clip(RoundedCornerShape(50))
                .background(if (t.isGlass) Silver.hi.copy(alpha = 0.12f + 0.78f * on) else lerp(t.rule2, t.accent, on)))
        }
        Text("  ${rounds * people.coerceAtLeast(1) + 1}번 발언", color = t.muted, style = MaterialTheme.typography.labelSmall)
    }
}
