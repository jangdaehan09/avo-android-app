package app.avo.ui.screens

import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
fun NewDebateScreen(nav: Navigator, projectId: String?, initialTopic: String) {
    val t = avo
    val scope = rememberCoroutineScope()
    // saveable: a trip to "+ 연결" (AI screen) and back must not wipe the typed topic and picks
    var topic by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialTopic) }
    val ready = remember { Agents.ALL.filter { Agents.isReady(it.key) } }
    var team by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ArrayList(ready.take(3).map { it.key }) as List<String>) }
    var rounds by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(Prefs.defaultRounds) }
    var project by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(projectId) }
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
                GlassChip(a.name, on, { team = if (on) team - a.key else team + a.key }, leading = { AgentFace(a.key, 20.dp) })
            }
            GlassChip("+ 연결", false, { nav.go(Route.Agents) })
        }
        GlassSection("라운드 · $rounds", 4)
        GlassCard(Modifier.fillMaxWidth(), 5, pad = 14.dp) {
            RoundDots(rounds, team.size)
            Slider(rounds.toFloat(), { rounds = (it + 0.5f).toInt() }, valueRange = 1f..5f, steps = 3, colors = glassSliderColors())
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
    val t = avo
    val scope = rememberCoroutineScope()
    var conv by remember { mutableStateOf<Conversation?>(null) }
    var run by remember { mutableStateOf(Runs.existing(id) ?: Demo.debate(id, Runs.scope)) }
    var history by remember { mutableStateOf<List<Message>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf(View.Timeline) }
    var note by remember { mutableStateOf("") }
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
    val list = rememberLazyListState()
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty() && view == View.Timeline) list.animateScrollToItem(msgs.size - 1) }
    val c = conv
    val running = phase !is Phase.Idle && phase !is Phase.Done && phase !is Phase.Failed
    /** Starts from what is on screen, so a failed reload (offline) doesn't empty the room. */
    fun resume(c: Conversation) { val r = Runs.debate(c); if (r.messages.value.isEmpty()) r.messages.value = msgs; run = r; r.start(resume = true) }

    GlassStage {
    Screen(c?.title ?: "토론", onBack = { nav.back() }, scroll = false, backdrop = { GlassBackdrop() }, actions = {
        if (running) GlassKey(Icons.Rounded.Stop, "중단", { askStop = true }, tint = t.err)
    }, bottom = {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            when {
                phase is Phase.Done || (c?.status == "done" && run == null) ->
                    GlassBtn("ASTRA 결론 보기", { nav.swap(Route.Result(id)) }, Modifier.fillMaxWidth(), kind = Kind.Accent)
                running -> Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassField(note, { note = it }, "끼어들기: 모든 AI가 다음 차례부터 봐요", Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    GlassKey(Icons.AutoMirrored.Rounded.Send, "보내기", { if (note.isNotBlank()) { run?.interject(note.trim()); note = "" } }, solid = note.isNotBlank())
                }
                c != null && c.status != "done" -> GlassBtn("이어서 진행 (유료 호출)", {
                    // a paid call, so it asks first like "토론 시작" does (unless the user turned the check off)
                    if (Prefs.confirmPaid && DebateRun.estimateKrw(c.team, c.rounds) > 0.0) askResume = true
                    else resume(c)
                }, Modifier.fillMaxWidth(), kind = Kind.Quiet)
            }
        }
    }) {
        PhaseBar(phase, spent)
        if (phase is Phase.Waiting && run != null) PasteCard(run!!, phase)
        if (err != null) ErrorNote(err!!) { err = null; reload++ }
        if (c == null && run == null && err == null) GlassProgress(Modifier.padding(top = 12.dp))
        Row(Modifier.padding(vertical = 8.dp).rise(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) { View.entries.forEach { v -> GlassChip(v.label, v == view, { view = v }) } }
        val done = msgs.filter { it.status == "done" || it.status == "waiting" }
        when (view) {
            View.Timeline -> LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(done, key = { it.id }) { m -> Bubble(m) { menuFor = m } }
                item { Spacer(Modifier.height(12.dp)) }
            }
            View.ByAgent -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val groups = done.filter { it.author != "user" }.groupBy { it.author }
                groups.forEach { (who, ms) ->
                    item(key = "h$who") { Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AgentFace(who, 28.dp); Text("  ${Agents.get(who)?.name ?: if (who == "astra") "ASTRA" else who}", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Tag("${ms.size}", t.muted) } }
                    items(ms, key = { it.id }) { m -> Bubble(m, showHead = false) { menuFor = m } }
                }
            }
            View.Stance -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("A" to "찬성", "B" to "반대", "N" to "중립", null to "입장 표시 없음").forEach { (k, label) ->
                    val ms = done.filter { it.author != "user" && it.author != "astra" && it.stance == k }
                    if (ms.isNotEmpty()) {
                        item(key = "s$label") { Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Tag(label, stanceColor(k)); Text("  ${ms.size}개 발언", color = t.muted, style = MaterialTheme.typography.labelMedium) } }
                        items(ms, key = { it.id }) { m -> Bubble(m) { menuFor = m } }
                    }
                }
            }
        }
    }
    }

    if (phase is Phase.Stalled) StallDialog(phase, onBack = { nav.back() }) { run?.answerStall(it) }
    if (askStop) Confirm("토론을 멈출까요?", "지금까지 나온 말은 저장돼요. 결론은 쓰지 않아요.", "멈추기", { askStop = false; run?.stop() }, { askStop = false }, danger = true)
    menuFor?.let { m -> MessageMenu(m) { menuFor = null } }
    if (askResume) c?.let { cc ->
        Confirm("이어서 진행할까요?", "남은 라운드를 이어서 해요. 예상 약 ${"%,.0f".format(DebateRun.estimateKrw(cc.team, cc.rounds))}원까지 각 AI 회사 계정에 청구될 수 있어요.",
            "진행", { askResume = false; resume(cc) }, { askResume = false })
    }
}

@Composable
private fun PhaseBar(p: Phase, spent: Double) {
    val t = avo
    val (txt, think) = when (p) {
        is Phase.Speaking -> "${p.round}라운드 · ${josa(Agents.get(p.agent)?.name ?: p.agent, "이", "가")} 생각하는 중" to true
        is Phase.Waiting -> "${p.round}라운드 · ${Agents.get(p.agent)?.name} 초대 답 기다리는 중 (${p.secondsLeft}초)" to true
        is Phase.Stalled -> "${josa(Agents.get(p.agent)?.name ?: p.agent, "이", "가")} 답하지 못했어요" to false
        Phase.Concluding -> "ASTRA가 결론을 쓰는 중" to true
        Phase.Done -> "토론이 끝났어요" to false
        is Phase.Failed -> "멈췄어요: ${p.error}" to false
        Phase.Idle -> return
    }
    GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp), 1, pad = 12.dp, tint = if (p is Phase.Failed) t.err.copy(alpha = 0.12f) else if (t.isGlass) null else t.paper2) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Orb(34.dp, thinking = think)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                val round = when (p) { is Phase.Speaking -> p.round; is Phase.Waiting -> p.round; else -> null }
                Text(when { p is Phase.Failed -> "멈춤"; p == Phase.Done -> "끝"; p == Phase.Concluding -> "결론"; round != null -> "${round}라운드"; else -> "확인 필요" }.uppercase(),
                    color = t.muted, style = MaterialTheme.typography.labelSmall)
                AnimatedContent(txt, transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 }) }, label = "phase") { s ->
                    Text(s, color = if (p is Phase.Failed) t.err else t.ink, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
            if (think) Wave(true, Modifier.padding(start = 8.dp).width(46.dp).height(22.dp), bars = 9)
            if (spent > 0) Text("${"%,.0f".format(spent)}원", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
        }
        if (think) GlassProgress(Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun PasteCard(run: DebateRun, p: Phase.Waiting) {
    val t = avo
    val clip = LocalClipboardManager.current
    var text by remember(p.agent, p.round) { mutableStateOf("") }
    var copied by remember(p.agent, p.round) { mutableStateOf(false) }
    var sent by remember(p.agent, p.round) { mutableStateOf(false) }
    val name = Agents.get(p.agent)?.name ?: p.agent
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp).popIn("paste${p.agent}${p.round}"), 2, tint = if (t.isGlass) null else t.accent.copy(alpha = 0.08f)) {
        Row(verticalAlignment = Alignment.CenterVertically) { AgentFace(p.agent, 30.dp, ring = true); Text("  $name 차례예요", color = t.ink, style = MaterialTheme.typography.titleSmall) }
        Text("$name 앱에 아래 내용을 붙여 넣고, 나온 답을 여기에 붙여 주세요. ${josa(name, "이", "가")} 직접 보내면 자동으로 들어와요.",
            color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        GlassBtn(if (copied) "복사했어요" else "질문 복사", { clip.setText(AnnotatedString(run.handoffText(p.agent, p.round))); copied = true },
            Modifier.fillMaxWidth(), kind = Kind.Quiet, icon = Icons.Rounded.ContentCopy)
        GlassField(text, { text = it }, "${name}의 답 붙여 넣기", Modifier.padding(top = 10.dp), singleLine = false, minLines = 3)
        GlassBtn("답 넣기", { run.pasteAnswer(p.agent, text.trim()); text = ""; sent = true }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Accent, enabled = text.isNotBlank())
        // the waiting turn picks the answer up on its next check (a few seconds): say so, or the tap looks like it did nothing
        if (sent) Text("받았어요. 몇 초 안에 토론에 들어가요.", color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun stanceColor(k: String?) = when (k) { "A" -> avo.ok; "B" -> avo.err; "N" -> avo.warn; else -> avo.muted }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bubble(m: Message, showHead: Boolean = true, onLong: () -> Unit = {}) {
    val t = avo
    val mine = m.author == "user"
    val name = when (m.author) { "user" -> "나"; "astra" -> "ASTRA"; else -> Agents.get(m.author)?.name ?: m.author }
    val glassy = t.isGlass
    val astra = m.author == "astra"
    Row(Modifier.fillMaxWidth().popIn(m.id), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine && showHead) { AgentFace(m.author, 32.dp, ring = astra); Spacer(Modifier.width(8.dp)) }
        val bshape = if (mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp) else RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp)
        val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val press by pressScale(src, 0.97f)
        Column(Modifier.widthIn(max = 320.dp).graphicsLayer { scaleX = press; scaleY = press }
            .let { when {
                mine && glassy -> it.clip(bshape).background(Silver.pill)
                mine -> it.buttonMaterial(t, bshape, false)
                else -> it.glass(bshape, m.id.hashCode() and 7, sweep = astra, live = astra, tint = if (astra && glassy) Color(0x0CFFFFFF) else null)
            } }.clip(bshape)
            .let { if (astra) it.border(1.dp, if (glassy) Silver.hi.copy(alpha = 0.45f) else t.accent.copy(alpha = 0.6f), bshape) else it }
            .combinedClickable(src, null, onClick = {}, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (showHead && !mine) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = if (astra && glassy) t.ink else Agents.get(m.author)?.brand ?: t.accent, style = MaterialTheme.typography.labelMedium)
                m.round?.let { Text("  R$it", color = t.muted, style = MaterialTheme.typography.labelSmall) }
                m.stance?.let { s -> mapOf("A" to "찬성", "B" to "반대", "N" to "중립")[s]?.let { Spacer(Modifier.width(8.dp)); Tag(it, stanceColor(s)) } }
            }
            if (m.status == "waiting") Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Wave(true, Modifier.width(30.dp).height(14.dp), bars = 6)
                Text("  초대한 AI의 답을 기다려요", color = t.muted, style = MaterialTheme.typography.bodySmall)
            } else Text(m.content, color = if (mine) (if (glassy) Silver.ink else t.buttonInk(false)) else t.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = if (showHead && !mine) 4.dp else 0.dp))
            val src = (m.task?.get("sources") as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e -> (e as? kotlinx.serialization.json.JsonObject)?.let { o -> (o.str("t") ?: "") to (o.str("u") ?: return@let null) } }
            if (src.isNotEmpty()) {
                val uri = androidx.compose.ui.platform.LocalUriHandler.current
                Text("출처", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                src.forEachIndexed { i, (title, u) ->
                    Text("${i + 1}. ${title.ifBlank { u }.take(60)}", color = t.accent, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.clickable { runCatching { uri.openUri(u) } }.padding(vertical = 2.dp))
                }
            }
        }
    }
}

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
fun ResultScreen(nav: Navigator, id: String) {
    val t = avo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var conv by remember { mutableStateOf<Conversation?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var savedNote by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, reload) { runCatching { conv = Demo.conv(id) ?: Supa.conversation(id) ?: error("토론을 찾지 못했어요. 지워졌거나 다른 계정의 토론이에요.") }.onFailure { err = errText(it) } }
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
        Text(c.topic ?: c.title, color = t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp).rise(0))
        GlassCard(Modifier.fillMaxWidth().padding(top = 14.dp), 1, pad = 20.dp, tint = if (t.isGlass) null else t.wash2) {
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
        k?.str("brain")?.let { Text("ASTRA 두뇌: ${Agents.get(it)?.name ?: it}", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp)) }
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
