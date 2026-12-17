package app.avo.ui.screens

import android.content.Intent
import androidx.compose.animation.*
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
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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
                val txt = "${Agents.get(p.agent)?.name}가 답하지 못했어요. 앱에서 선택해 주세요."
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
    var topic by remember { mutableStateOf(initialTopic) }
    val ready = remember { Agents.ALL.filter { Agents.isReady(it.key) } }
    var team by remember { mutableStateOf(ready.take(3).map { it.key }) }
    var rounds by remember { mutableIntStateOf(Prefs.defaultRounds) }
    var project by remember { mutableStateOf(projectId) }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var confirm by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf(Prefs.tool("search") == "allow") }
    LaunchedEffect(Unit) { runCatching { projects = Supa.projects() } }

    fun create() {
        busy = true
        scope.launch {
            try {
                val c = Supa.newConversation(Conversation(kind = "debate", title = topic.trim().take(48), topic = topic.trim(), rounds = rounds, team = team, project_id = project))
                Runs.debate(c, web).start()
                nav.replace(Route.Debate(c.id))
            } catch (e: Exception) { err = errText(e) }
            busy = false
        }
    }
    fun precheck() {
        val est = DebateRun.estimateKrw(team, rounds) * (if (web) 1.6 else 1.0)
        if (est <= 0.0 || !Prefs.confirmPaid) { create(); return }
        busy = true
        scope.launch {
            val spent = runCatching { Supa.usageThisMonth().sumOf { it.cost_krw } }.getOrDefault(0.0)
            busy = false
            confirm = est to spent
        }
    }

    Screen("새 토론", onBack = { nav.back() }, bottom = {
        Column(Modifier.padding(18.dp)) {
            if (err != null) Text(err!!, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            Btn("토론 시작", ::precheck, Modifier.fillMaxWidth(), kind = Kind.Accent, enabled = topic.isNotBlank() && team.size >= 2, busy = busy)
            if (team.size < 2) Text("AI를 두 개 이상 골라 주세요", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
    }) {
        SectionLabel("주제")
        Field(topic, { topic = it }, "예: 주 4일제를 도입해야 할까?", singleLine = false, minLines = 3)
        SectionLabel("참여 AI · ${team.size}명")
        if (ready.isEmpty()) Empty("연결된 AI가 없어요", "먼저 AI를 연결해 주세요.", "AI 연결하기") { nav.go(Route.Agents) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ready.forEach { a ->
                val on = a.key in team
                Chip(a.name, on, { team = if (on) team - a.key else team + a.key }, leading = { AgentFace(a.key, 20.dp) })
            }
            Chip("+ 연결", false, { nav.go(Route.Agents) })
        }
        SectionLabel("라운드 · $rounds")
        Slider(rounds.toFloat(), { rounds = it.toInt() }, valueRange = 1f..5f, steps = 3,
            colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2))
        Text("AI마다 라운드당 한 번씩 말하고, 마지막에 ASTRA가 결론을 써요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        if (projects.isNotEmpty()) {
            SectionLabel("프로젝트")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("없음", project == null, { project = null })
                projects.forEach { p -> Chip(p.name, project == p.id, { project = p.id }) }
            }
        }
        if (Prefs.tool("search") != "off") {
            SectionLabel("도구")
            Row2("웹 검색", "Gemini·Claude·GPT가 최신 자료를 찾아 출처와 함께 말해요. 답이 조금 느려지고 비용이 늘어요.", trailing = {
                Switch(web, { web = it }, colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.accentInk))
            })
        }
        val est = DebateRun.estimateKrw(team, rounds) * (if (web) 1.6 else 1.0)
        Card(Modifier.fillMaxWidth().padding(top = 22.dp), tint = t.wash) {
            Text("예상 비용", color = t.muted, style = MaterialTheme.typography.labelSmall)
            Text(if (est > 0) "약 ${"%,.0f".format(est)}원" else "API 호출 없음 (초대 AI만)", color = t.ink, style = MaterialTheme.typography.titleMedium)
            Text("실제 비용은 각 회사 요금과 답 길이에 따라 달라요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(20.dp))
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
    var run by remember { mutableStateOf(Runs.existing(id)) }
    var history by remember { mutableStateOf<List<Message>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf(View.Timeline) }
    var note by remember { mutableStateOf("") }
    var askStop by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Message?>(null) }
    LaunchedEffect(id) {
        runCatching {
            conv = Supa.conversation(id)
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

    Screen(c?.title ?: "토론", onBack = { nav.back() }, scroll = false, actions = {
        if (running) IconButton({ askStop = true }) { Icon(Icons.Rounded.StopCircle, "중단", tint = t.err) }
    }, bottom = {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            when {
                phase is Phase.Done || (c?.status == "done" && run == null) ->
                    Btn("ASTRA 결론 보기", { nav.replace(Route.Result(id)) }, Modifier.fillMaxWidth(), kind = Kind.Accent)
                running -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(note, { note = it }, "끼어들기: 모든 AI가 다음 차례부터 봐요", Modifier.weight(1f))
                    IconButton({ if (note.isNotBlank()) { run?.interject(note.trim()); note = "" } }) { Icon(Icons.AutoMirrored.Rounded.Send, "보내기", tint = t.accent) }
                }
                c != null && c.status != "done" -> Btn("이어서 진행 (유료 호출)", {
                    val r = Runs.debate(c); run = r; r.start(resume = true)
                }, Modifier.fillMaxWidth(), kind = Kind.Quiet)
            }
        }
    }) {
        PhaseBar(phase, spent)
        if (phase is Phase.Waiting && run != null) PasteCard(run!!, phase)
        if (err != null) ErrorNote(err!!)
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { View.entries.forEach { v -> Chip(v.label, v == view, { view = v }) } }
        val done = msgs.filter { it.status == "done" || it.status == "waiting" }
        when (view) {
            View.Timeline -> LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(done, key = { it.id }) { m -> Bubble(m) { menuFor = m } }
                item { Spacer(Modifier.height(12.dp)) }
            }
            View.ByAgent -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val groups = done.filter { it.author != "user" }.groupBy { it.author }
                groups.forEach { (who, ms) ->
                    item(key = "h$who") { Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { AgentFace(who, 28.dp); Text("  ${Agents.get(who)?.name ?: if (who == "astra") "ASTRA" else who}", color = t.ink, style = MaterialTheme.typography.titleSmall) } }
                    items(ms, key = { it.id }) { m -> Bubble(m, showHead = false) { menuFor = m } }
                }
            }
            View.Stance -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("A" to "찬성", "B" to "반대", "N" to "중립", null to "입장 표시 없음").forEach { (k, label) ->
                    val ms = done.filter { it.author != "user" && it.author != "astra" && it.stance == k }
                    if (ms.isNotEmpty()) {
                        item(key = "s$label") { Text("$label · ${ms.size}", color = stanceColor(k), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                        items(ms, key = { it.id }) { m -> Bubble(m) { menuFor = m } }
                    }
                }
            }
        }
    }

    if (phase is Phase.Stalled) StallDialog(phase) { run?.answerStall(it) }
    if (askStop) Confirm("토론을 멈출까요?", "지금까지 나온 말은 저장돼요. 결론은 쓰지 않아요.", "멈추기", { askStop = false; run?.stop() }, { askStop = false }, danger = true)
    menuFor?.let { m -> MessageMenu(m) { menuFor = null } }
}

@Composable
private fun PhaseBar(p: Phase, spent: Double) {
    val t = avo
    val (txt, think) = when (p) {
        is Phase.Speaking -> "${p.round}라운드 · ${Agents.get(p.agent)?.name}가 생각하는 중" to true
        is Phase.Waiting -> "${p.round}라운드 · ${Agents.get(p.agent)?.name} 초대 답 기다리는 중 (${p.secondsLeft}초)" to true
        is Phase.Stalled -> "${Agents.get(p.agent)?.name}가 답하지 못했어요" to false
        Phase.Concluding -> "ASTRA가 결론을 쓰는 중" to true
        Phase.Done -> "토론이 끝났어요" to false
        is Phase.Failed -> "멈췄어요: ${p.error}" to false
        Phase.Idle -> return
    }
    Card(Modifier.fillMaxWidth().padding(top = 4.dp), pad = 12.dp, tint = if (p is Phase.Failed) t.err.copy(alpha = 0.12f) else t.paper2) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Orb(30.dp, thinking = think)
            Text(txt, color = if (p is Phase.Failed) t.err else t.ink, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(start = 8.dp))
            if (spent > 0) Text("${"%,.0f".format(spent)}원", color = t.muted, style = MaterialTheme.typography.labelSmall)
        }
        if (think) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = t.accent, trackColor = t.rule)
    }
}

@Composable
private fun PasteCard(run: DebateRun, p: Phase.Waiting) {
    val t = avo
    val clip = LocalClipboardManager.current
    var text by remember(p.agent, p.round) { mutableStateOf("") }
    var copied by remember(p.agent, p.round) { mutableStateOf(false) }
    val name = Agents.get(p.agent)?.name ?: p.agent
    Card(Modifier.fillMaxWidth().padding(top = 8.dp), tint = t.accent.copy(alpha = 0.08f)) {
        Text("$name 차례예요", color = t.ink, style = MaterialTheme.typography.titleSmall)
        Text("$name 앱에 아래 내용을 붙여 넣고, 나온 답을 여기에 붙여 주세요. ${name}가 직접 보내면 자동으로 들어와요.",
            color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        Btn(if (copied) "복사했어요" else "질문 복사", { clip.setText(AnnotatedString(run.handoffText(p.agent, p.round))); copied = true },
            Modifier.fillMaxWidth(), kind = Kind.Quiet, icon = Icons.Rounded.ContentCopy)
        Field(text, { text = it }, "${name}의 답 붙여 넣기", Modifier.padding(top = 10.dp), singleLine = false, minLines = 3)
        Btn("답 넣기", { run.pasteAnswer(p.agent, text.trim()); text = "" }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Accent, enabled = text.isNotBlank())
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine && showHead) { AgentFace(m.author, 32.dp); Spacer(Modifier.width(8.dp)) }
        val bshape = if (mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp) else RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp)
        Column(Modifier.widthIn(max = 320.dp).let { if (mine) it.buttonMaterial(t, bshape, false) else it.cardMaterial(t, bshape, 8.dp) }.clip(bshape)
            .let { if (m.author == "astra") it.border(1.dp, t.accent.copy(alpha = 0.6f), bshape) else it }
            .combinedClickable(onClick = {}, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (showHead && !mine) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = Agents.get(m.author)?.brand ?: t.accent, style = MaterialTheme.typography.labelMedium)
                m.round?.let { Text("  R$it", color = t.muted, style = MaterialTheme.typography.labelSmall) }
                m.stance?.let { s -> Text("  ${mapOf("A" to "찬성", "B" to "반대", "N" to "중립")[s]}", color = stanceColor(s), style = MaterialTheme.typography.labelSmall) }
            }
            if (m.status == "waiting") Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), color = t.accent, strokeWidth = 2.dp)
                Text("  초대한 AI의 답을 기다려요", color = t.muted, style = MaterialTheme.typography.bodySmall)
            } else Text(m.content, color = if (mine) t.buttonInk(false) else t.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = if (showHead && !mine) 4.dp else 0.dp))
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
private fun StallDialog(p: Phase.Stalled, onChoice: (StallChoice) -> Unit) {
    val t = avo
    AlertDialog(onDismissRequest = {}, containerColor = t.paper2, shape = t.cardShape(),
        title = { Text("${Agents.get(p.agent)?.name}가 답하지 못했어요", color = t.ink) },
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

@Composable
private fun MessageMenu(m: Message, onClose: () -> Unit) {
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
                    scope.launch { saved = runCatching { Supa.addMemory(Memory(content = m.content.take(400), source = m.conversation_id, status = "pending")); "저장했어요" }.getOrElse { errText(it) } }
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
    LaunchedEffect(id) { runCatching { conv = Supa.conversation(id) }.onFailure { err = errText(it) } }
    val c = conv
    val k = c?.conclusion
    fun list(key: String) = (k?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
    val summary = k?.str("summary")
    val conf = k?.int("confidence")
    Screen("ASTRA 결론", onBack = { nav.back() }, actions = {
        if (c != null) IconButton({ scope.launch { runCatching { Supa.patchConversation(id, mapOf("favorite" to !c.favorite)); conv = c.copy(favorite = !c.favorite) } } }) {
            Icon(if (c.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "즐겨찾기", tint = t.accent)
        }
    }) {
        if (err != null) ErrorNote(err!!)
        if (c == null) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.accent, trackColor = t.rule); return@Screen }
        Text(c.topic ?: c.title, color = t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        Card(Modifier.fillMaxWidth().padding(top = 14.dp), tint = t.wash2) {
            Row(verticalAlignment = Alignment.CenterVertically) { Orb(40.dp); Text("  결론", color = t.accent, style = MaterialTheme.typography.labelLarge) }
            Text(summary ?: if (c.status == "stopped") "중단된 토론이라 결론이 없어요." else "결론이 아직 없어요.", color = t.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
            if (conf != null) {
                Text("확신도 $conf%", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 12.dp))
                LinearProgressIndicator({ conf / 100f }, Modifier.fillMaxWidth().padding(top = 4.dp), color = t.accent, trackColor = t.rule)
            }
        }
        listOf("agree" to "합의한 점", "disagree" to "남은 쟁점", "next" to "다음 할 일").forEach { (key, label) ->
            val items = list(key)
            if (items.isNotEmpty()) {
                SectionLabel(label)
                items.forEach { s -> Row(Modifier.padding(bottom = 8.dp)) {
                    Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(when (key) { "agree" -> t.ok; "disagree" -> t.err; else -> t.accent }))
                    Text(s, color = t.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
                } }
            }
        }
        k?.str("brain")?.let { Text("ASTRA 두뇌: ${Agents.get(it)?.name ?: it}", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(18.dp))
        Btn("토론 다시 보기", { nav.go(Route.Debate(id)) }, Modifier.fillMaxWidth(), kind = Kind.Quiet)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("기억에 저장", {
                scope.launch { savedNote = runCatching { Supa.addMemory(Memory(content = "${c.title}: ${summary ?: ""}".take(500), source = id, project_id = c.project_id, kind = "project", status = "saved")); "기억에 저장했어요" }.getOrElse { errText(it) } }
            }, Modifier.weight(1f), kind = Kind.Quiet, enabled = summary != null)
            Btn("공유", {
                val text = buildString {
                    appendLine("[a:vo] ${c.topic ?: c.title}"); appendLine(); appendLine(summary ?: "")
                    list("agree").forEach { appendLine("✓ $it") }; list("disagree").forEach { appendLine("△ $it") }; list("next").forEach { appendLine("→ $it") }
                }
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "결론 공유"))
            }, Modifier.weight(1f), kind = Kind.Quiet)
        }
        savedNote?.let { Text(it, color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
        Btn("이 주제로 이어서 토론", { nav.go(Route.NewDebate(c.project_id, (c.topic ?: c.title) + "\n(이전 결론: ${summary ?: "-"})")) }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = Kind.Accent)
        Spacer(Modifier.height(24.dp))
    }
}
