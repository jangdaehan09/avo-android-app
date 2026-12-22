package app.avo.ui.screens

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.ai.*
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

object WorkRuns {
    private val runs = mutableMapOf<String, WorkRun>()
    /** One run per room; a new one when the room's members changed (e.g. the quick room got newly connected AIs), unless it is mid-job. */
    fun get(c: Conversation): WorkRun {
        Demo.work(c, Runs.scope)?.let { return it }
        runs[c.id]?.let { r ->
            val p = r.phase.value
            if (r.active) return r
            // mid-job: keep it. Otherwise keep it unless the members changed or it failed (a failed load would never list the messages)
            if (p !is WorkPhase.Idle && p !is WorkPhase.Failed) return r
            if (r.conv.team == c.team && p !is WorkPhase.Failed) return r
        }
        return WorkRun(c, Runs.scope).also { runs[c.id] = it; it.load() }
    }
}

@Composable
fun NewWorkScreen(nav: Navigator, demoReady: List<String>? = null) {
    val t = avo
    val scope = rememberCoroutineScope()
    // demoReady: debug demo only, so the screen can be shown with AIs connected on a signed-out phone
    val ready = remember { Agents.ALL.filter { if (demoReady != null) it.key in demoReady else Router.canWork(it.key) } }
    var team by remember { mutableStateOf(ready.map { it.key }) }
    var title by rememberDraft()
    val ready = remember { Agents.ALL.filter { Router.canWork(it.key) } }
    // saveable: a trip to "AI 연결하기" and back keeps the name and picks
    var team by rememberSaveable { mutableStateOf(ArrayList(ready.map { it.key }) as List<String>) }
    // back from "AI 연결하기": the AI just connected joins the picks, one that was disconnected leaves them
    var known by rememberSaveable { mutableStateOf(ArrayList(ready.map { it.key }) as List<String>) }
    LaunchedEffect(Unit) { val now = ready.map { it.key }; team = ArrayList(team.filter { it in now } + (now - known.toSet())); known = ArrayList(now) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    GlassStage {
    Screen("새 작업방", onBack = { nav.back() }, backdrop = { GlassBackdrop() }, bottom = {
        Column(Modifier.padding(18.dp).rise(10)) {
            err?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall) }
            GlassBtn("작업방 만들기", {
                // busy: a double tap must not make two rooms
                if (!busy) { busy = true; err = null
                scope.launch {
                    runCatching { Supa.newConversation(Conversation(kind = "work", title = title.trim().ifBlank { "작업방" }, team = team, rounds = 1, status = "done")) }
                        .onSuccess { nav.replace(Route.Work(it.id)) }.onFailure { err = errText(it) }
                    busy = false
                } }
            }, Modifier.fillMaxWidth(), kind = Kind.Accent, enabled = team.isNotEmpty(), busy = busy)
        }
    }) {
        Text("AI들을 한 방에 모아 일을 맡겨요. 직접 시켜도, ASTRA에게 배정을 맡겨도, 여럿이 함께 만들어도 돼요.", color = t.ink, style = MaterialTheme.typography.bodyMedium.prose.onPhoto(), modifier = Modifier.padding(vertical = 6.dp).rise(0))
        GlassSection("이름", 1)
        GlassField(title, { title = it }, "예: 우리 카페 브랜딩, 퍼즐 게임 만들기", Modifier.rise(2))
        GlassSection("멤버 · ${team.size}", 3)
        if (ready.isEmpty()) Empty("연결한 AI가 없어요", "API 키나 초대 링크로 AI를 연결하면 작업을 맡길 수 있어요.", "AI 연결하기") { nav.go(Route.Agents) }
        FlowRow(Modifier.rise(4), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ready.forEach { a -> val on = a.key in team; GlassChip(a.name + if (Router.isInvite(a.key)) " · 초대" else "", on, { team = if (on) team - a.key else team + a.key }, leading = { AgentFace(a.key, 20.dp) }) }
        }
        GlassSection("누가 무엇을 잘하나요", 5)
        GlassCard(Modifier.fillMaxWidth(), 6, pad = 14.dp) {
            Skill.entries.filter { it != Skill.General }.forEachIndexed { i, s ->
                if (i > 0) Divider()
                val pick = if (demoReady != null) DemoData.pick(s, team) else Router.pick(s, team)
                Row2(s.label, pick?.let { "${Agents.get(it.first)?.name} · ${it.second}" } ?: "이 멤버로는 할 수 있는 AI가 없어요", leading = { pick?.let { AgentFace(it.first, 28.dp) } ?: Box(Modifier.size(28.dp)) })
            }
        }
        Spacer(Modifier.height(20.dp))
    }
    }
}

internal enum class Mode { Auto, Team, Direct }

@Composable
fun WorkScreen(nav: Navigator, id: String, draft: String = "") {
    val t = avo
    var conv by remember { mutableStateOf<Conversation?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, reload) { runCatching { conv = Demo.conv(id) ?: Supa.conversation(id) ?: error("작업방을 찾지 못했어요. 지워졌거나 다른 계정의 방이에요.") }.onFailure { err = errText(it) } }
    val c = conv
    if (c == null) { GlassStage { Screen("작업방", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) { err?.let { ErrorNote(it) { err = null; reload++ } } ?: GlassProgress(Modifier.padding(top = 12.dp)) } }; return }
    val run = remember(c.id) { WorkRuns.get(c) }
    val msgs by run.messages.collectAsStateWithLifecycle()
    val phase by run.phase.collectAsStateWithLifecycle()
    var mode by remember { mutableStateOf(Mode.Auto) }
    var target by remember { mutableStateOf(c.team.firstOrNull()) }
    var text by rememberDraft()
    var openFile by remember { mutableStateOf<Made?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<Message?>(null) }
    var sentDraft by androidx.compose.runtime.saveable.rememberSaveable(id) { mutableStateOf(false) }

    // collected directly: the same line failing twice in a row (a double tap) must come back both times
    LaunchedEffect(run) { run.unsent.collect { u -> if (u != null) { if (text.isBlank()) text = u; run.unsent.value = null } } }
    var sentAt by remember { mutableLongStateOf(0L) }
    val ctx = LocalContext.current

    fun send() {
        val q = text.trim(); if (q.isBlank()) return
        // still on the last job (e.g. an invited AI working for minutes): keep the request in the box instead of losing it
        if (run.active) { android.widget.Toast.makeText(ctx, "앞의 일이 끝나면 보낼 수 있어요. 적은 내용은 그대로 둘게요.", android.widget.Toast.LENGTH_LONG).show(); return }
        // "@이름 ..." talks to that AI directly, whatever mode is selected
        val at = Regex("^@(\\S+)\\s+(.*)", RegexOption.DOT_MATCHES_ALL).find(q)
        val mentioned = at?.let { m -> c.team.firstOrNull { k -> Agents.get(k)?.name?.replace(" ", "") == m.groupValues[1] || k == m.groupValues[1] } }
        val skill = Router.classify(q)
        val needs = when {
            skill == Skill.Image && Prefs.tool("image") == "ask" -> "image"
            (skill == Skill.Research || WorkRun.wantsWeb(q)) && Prefs.tool("search") == "ask" -> "search"
            else -> null
        }
        if (needs != null && confirm == null) { confirm = needs; return }
        text = ""; confirm = null; sentAt = android.os.SystemClock.elapsedRealtime()
        when {
            mentioned != null -> run.direct(mentioned, at!!.groupValues[2])
            mode == Mode.Direct && target != null -> run.direct(target!!, q)
            mode == Mode.Team -> run.team(q)
            else -> run.auto(q)
        }
    }

    // a request typed on the home ask bar arrives here and goes straight to ASTRA's pick
    LaunchedEffect(draft) { if (draft.isNotBlank() && !sentDraft) { sentDraft = true; text = draft; mode = Mode.Auto; send() } }

    WorkRoom(
        title = c.title, team = c.team, msgs = msgs, phase = phase, mode = mode, target = target,
        onMode = { m, k -> mode = m; if (k != null) target = k }, text = text, onText = { text = it }, onSend = ::send, onStop = { if (android.os.SystemClock.elapsedRealtime() - sentAt > 700) run.stop() },
        onBack = { nav.back() }, onOpen = { openFile = it }, onMenu = { menuFor = it },
        onRunPlan = { p -> run.phase.value = WorkPhase.Idle; run.runPlan(p.plan, p.goal) }, onCancelPlan = { run.phase.value = WorkPhase.Idle },
        invite = { p -> InviteWorkCard(p, { run.handoffText() }) { run.pasteAnswer(p.agent, it) } },
    )
    when (confirm) {
        "image" -> Confirm("이미지를 만들까요?", "이미지 한 장에 약 55원이 그 AI 회사 계정에 청구돼요.", "만들기", { send() }, { confirm = null })
        "search" -> Confirm("웹 검색을 쓸까요?", "AI가 인터넷에서 최신 자료를 찾아 출처와 함께 답해요. 보통 답보다 비용이 조금 더 들어요.", "검색하기", { send() }, { confirm = null })
    }
    openFile?.let { f -> FileSheet(f) { openFile = null } }
    menuFor?.let { m -> MessageMenu(m) { menuFor = null } }
}

/** The work room itself, with no data loading: the real screen and the debug demo both draw it. */
@Composable
internal fun WorkRoom(
    title: String, team: List<String>, msgs: List<Message>, phase: WorkPhase, mode: Mode, target: String?,
    onMode: (Mode, String?) -> Unit, text: String, onText: (String) -> Unit, onSend: () -> Unit, onStop: () -> Unit,
    onBack: () -> Unit, onOpen: (Made) -> Unit, onMenu: (Message) -> Unit,
    onRunPlan: (WorkPhase.PlanReady) -> Unit, onCancelPlan: () -> Unit, invite: @Composable (WorkPhase.Waiting) -> Unit,
) {
    val t = avo
    // while the plan card asks for a yes, ASTRA's message with the same steps would say everything twice
    val shown = msgs.filterIndexed { i, m -> m.status != "waiting" && !(phase is WorkPhase.PlanReady && i == msgs.lastIndex && m.task?.str("mode") == "plan") }
    val days = remember(shown) { shown.map { dayOf(it.created_at) } }
    // a day line before the first message of each day; the item after the last message is the typing bubble, plan or invite card
    val dayAt = days.mapIndexed { i, d -> d != null && d != days.take(i).lastOrNull { it != null } }
    val tail = shown.size + dayAt.count { it }
    // idle: the newest answer from its first line; otherwise what needs the user (plan, invite card) or shows progress
    val last = if (shown.isEmpty()) -1 else if (phase is WorkPhase.Idle || phase is WorkPhase.Doing) tail - 1 else tail
    val list = rememberRoomList(last, phase::class, mine = shown.lastOrNull()?.author == "user", card = phase is WorkPhase.Waiting)
    val busy = phase is WorkPhase.Doing || phase is WorkPhase.Waiting
    GlassStage {
    Screen(title, onBack = onBack, scroll = false, backdrop = { GlassBackdrop() }, actions = {
        Row(Modifier.padding(start = 8.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy((-8).dp)) { team.take(4).forEachIndexed { i, k -> Box(Modifier.rise(1 + i)) { AgentFace(k, 28.dp, ring = busy && ((phase as? WorkPhase.Doing)?.agent ?: (phase as? WorkPhase.Waiting)?.agent) == k) } } }
    }, bottom = {
        Column(Modifier.padding(vertical = 8.dp).rise(4)) {
            // the chips scroll under the screen edge instead of being cut at the margin
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip("ASTRA가 배정", mode == Mode.Auto, { onMode(Mode.Auto, null) })
                GlassChip("함께 만들기", mode == Mode.Team, { onMode(Mode.Team, null) })
                team.forEach { k -> GlassChip(Agents.get(k)?.name ?: k, mode == Mode.Direct && target == k, { onMode(Mode.Direct, k) }, leading = { AgentFace(k, 18.dp) }) }
            }
            Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassField(text, onText, when (mode) {
                    Mode.Auto -> "무엇을 맡길까요?"
                    Mode.Team -> "함께 만들 것: 예) 퍼즐 게임"
                    Mode.Direct -> "${Agents.get(target ?: "")?.name}에게 시키기"
                }, Modifier.weight(1f), singleLine = false)
                Spacer(Modifier.width(8.dp))
                if (busy) GlassKey(Icons.Rounded.Stop, "멈춤", onStop, tint = t.err)
                else GlassKey(Icons.AutoMirrored.Rounded.Send, "보내기", onSend, solid = text.isNotBlank())
            }
        }
    }) {
        Box(Modifier.fillMaxSize()) { LazyColumn(Modifier.fillMaxSize().scrollFade(top = 8.dp, bottom = 16.dp), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (msgs.isEmpty()) item { Empty("무엇이든 시켜 보세요", "그림은 Gemini, 코드는 Claude처럼 ASTRA가 잘하는 AI에게 맡겨요. ‘함께 만들기’는 여러 AI가 나눠서 만들어요.") }
            shown.forEachIndexed { i, m ->
                if (dayAt[i]) item(key = "day${m.id}") { DayDivider(days[i]!!) }
                item(key = m.id) { WorkBubble(m, { onMenu(m) }, onOpen) }
            }
            // the newest line stays in view: the typing bubble, the plan or the invite card
            item {
                when (val p = phase) {
                    is WorkPhase.Doing -> TypingBubble(p.agent, "${if (p.agent == "astra") "ASTRA" else Agents.get(p.agent)?.name ?: p.agent} · ${p.what}")
                    is WorkPhase.PlanReady -> PlanCard(p, { onRunPlan(p) }, onCancelPlan)
                    is WorkPhase.Waiting -> invite(p)
                    is WorkPhase.Failed -> ErrorNote("${p.agent?.let { (Agents.get(it)?.name ?: it) + ": " } ?: ""}${p.error}")
                    WorkPhase.Idle -> {}
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        JumpToLatest(list, last) }
    }
    }
}

/** An invited AI's turn: it answers through its own room link, or the user copies the job over and pastes the result back. */
@Composable
internal fun InviteWorkCard(p: WorkPhase.Waiting, handoff: () -> String, onPaste: (String) -> Unit) {
    val t = avo
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var text by rememberDraft("", p.agent, p.task)
    var copied by rememberSaveable(p.agent, p.task) { mutableStateOf(false) }
    var sent by rememberSaveable(p.agent, p.task) { mutableStateOf(false) }
    val name = Agents.get(p.agent)?.name ?: p.agent
    GlassCard(Modifier.fillMaxWidth().popIn("inv${p.agent}"), 3, tint = if (t.isGlass) RoomSmoke else t.accent.copy(alpha = 0.06f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentFace(p.agent, 36.dp, ring = true)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("초대 AI · 작업 중", color = t.muted, style = MaterialTheme.typography.labelSmall)
                Text(p.task.ifBlank { "$name 작업 중" }, color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Tag("%d:%02d".format(p.secondsLeft / 60, p.secondsLeft % 60), t.ink2, Modifier.padding(start = 8.dp))
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TypingDots(t.readable(Agents.get(p.agent)?.brand ?: t.accent))
            Text("${josa(name, "이", "가")} 초대 링크로 결과를 보내면 바로 들어와요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 10.dp))
        }
        Text("링크를 못 여는 AI라면 할 일을 복사해 붙여 넣고, 받은 결과를 여기에 넣어 주세요.",
            color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
        GlassBtn(if (copied) "복사했어요" else "할 일 복사", { clip.setText(androidx.compose.ui.text.AnnotatedString(handoff())); copied = true },
            Modifier.fillMaxWidth(), kind = Kind.Quiet, icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy)
        GlassField(text, { text = it }, "${name}의 결과 붙여 넣기", Modifier.padding(top = 10.dp), singleLine = false, minLines = 2)
        GlassBtn("결과 넣기", { onPaste(text.trim()); text = ""; sent = true }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Accent, enabled = text.isNotBlank())
        // picked up on the next check, a few seconds later: say so, or the tap looks like it did nothing
        if (sent) Text("받았어요. 몇 초 안에 방에 들어가요.", color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    }
}

/** ASTRA's plan for a team job: each step with the AI that does it, the cost, and go / cancel. */
@Composable
private fun PlanCard(p: WorkPhase.PlanReady, onGo: () -> Unit, onCancel: () -> Unit) {
    val t = avo
    GlassCard(Modifier.fillMaxWidth().popIn("plan"), 3, tint = if (t.isGlass) RoomSmoke else t.accent.copy(alpha = 0.06f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Orb(32.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("ASTRA의 계획", color = t.muted, style = MaterialTheme.typography.labelSmall)
                Text("이 계획대로 진행할까요?", color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            }
        }
        PlanSteps(p.plan.map { it.agent to it.task }, Modifier.padding(top = 12.dp))
        Text("AI ${p.plan.map { it.agent }.distinct().size}개 · ${p.plan.size}단계 · 예상 약 ${"%,.0f".format(p.estKrw)}원 (각 회사 계정에 청구)",
            color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 14.dp, bottom = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassBtn("취소", onCancel, Modifier.weight(1f), kind = Kind.Quiet)
            GlassBtn("진행", onGo, Modifier.weight(1f), kind = Kind.Accent)
        }
    }
}

@Composable
private fun WorkBubble(m: Message, onLong: () -> Unit, onOpen: (Made) -> Unit) {
    val files = m.attachments.files()
    Column {
        Bubble(if (m.status == "failed") m.copy(content = "작업하지 못했어요: ${m.error?.str("message") ?: ""}") else m, note = true, onLong = onLong)
        files.forEach { f -> FileCard(f, m.author == "user") { onOpen(f) } }
    }
}

private fun sizeText(b: Long) = when { b <= 0 -> ""; b < 1024 -> "${b}B"; b < 1024 * 1024 -> "${(b + 512) / 1024}KB"; else -> "%.1fMB".format(b / 1048576.0) }

/** A file an AI made: an image preview, or a tile with its type, name and size; HTML games and pages get a run key. */
@Composable
private fun FileCard(f: Made, mine: Boolean, onOpen: () -> Unit) {
    val t = avo
    val html = f.mime == "text/html"
    val ext = f.name.substringAfterLast('.', "").uppercase().take(4).ifBlank { if (html) "HTML" else "FILE" }
    GlassCard(Modifier.padding(start = if (mine) 64.dp else 44.dp, top = 8.dp).fillMaxWidth().popIn(f.path + f.name), 4, onClick = onOpen, pad = 10.dp, radius = 18.dp) {
        if (f.mime.startsWith("image/") && f.mime != "image/svg+xml") {
            val bmp = remember(f.path) { runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() }
            if (bmp != null) Image(bmp, f.name, Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
            else Text("이미지가 이 폰에 없어요 (다른 폰에서 만든 것)", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp))
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            val tile = if (html) (Agents.get("gemini")?.brand ?: t.accent) else t.ink2
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(tile.copy(alpha = 0.26f), tile.copy(alpha = 0.10f))))
                .border(1.dp, tile.copy(alpha = 0.35f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (html) Icons.Rounded.SportsEsports else Icons.Rounded.Description, null, tint = t.ink, modifier = Modifier.size(18.dp))
                    Text(ext, color = t.ink2, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFamily = Mono), maxLines = 1)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(f.name, color = t.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(if (html) "게임·웹 페이지" else when { "markdown" in f.mime || f.mime == "text/plain" -> "문서"; "svg" in f.mime -> "그림"; "json" in f.mime || "csv" in f.mime -> "데이터"; f.mime.startsWith("text/") -> "코드"; else -> "파일" }, sizeText(f.size)).filter { it.isNotBlank() }.joinToString(" · "),
                    color = t.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            if (html) Row(Modifier.clip(t.pillShape()).background(t.ink.copy(alpha = 0.1f)).border(1.dp, t.rule2, t.pillShape()).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PlayArrow, null, tint = t.ink, modifier = Modifier.size(16.dp))
                Text("실행", color = t.ink, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 2.dp))
            } else Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
        }
    }
}

/** Opens a made file: HTML runs (games, pages), images show full size, text shows as is. Share or save to Downloads. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun FileSheet(f: Made, onClose: () -> Unit) {
    val t = avo
    val ctx = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    val file = File(f.path)
    val exists = file.exists()
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        GlassStage {
        Column(Modifier.fillMaxSize().background(t.paper).let { if (t.isGlass) it.background(Brush.verticalGradient(listOf(Color(0xFF1A1C20), t.paper))) else it }.systemBarsPadding().popIn("sheet")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassKey(Icons.Rounded.Close, "닫기", onClose)
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(f.name, color = t.ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when { f.mime == "text/html" -> "게임·웹 미리보기"; f.mime.startsWith("image/") -> "이미지"; else -> f.mime }, color = t.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                if (exists) GlassKey(Icons.Rounded.Share, "공유", {
                    // a file outside the shared folders (or no app to take it) must show a note, not crash
                    runCatching {
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), f.name))
                    }.onFailure { note = "공유하지 못했어요: ${it.message}" }
                })
                if (exists && Build.VERSION.SDK_INT >= 29) GlassKey(Icons.Rounded.Download, "저장", {
                    note = runCatching {
                        val cv = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, f.name); put(MediaStore.Downloads.MIME_TYPE, f.mime); put(MediaStore.Downloads.RELATIVE_PATH, "Download/a:vo") }
                        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)!!
                        ctx.contentResolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
                        "다운로드/a:vo 에 저장했어요"
                    }.getOrElse { "저장하지 못했어요: ${it.message}" }
                }, solid = true)
            }
            note?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).popIn(it)) }
            Box(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp).glass(RoundedCornerShape(24.dp), 1, sweep = false).clip(RoundedCornerShape(24.dp))) {
                when {
                    !exists && f.text == null -> Empty("파일이 이 폰에 없어요", "다른 폰에서 만든 이미지는 그 폰에만 있어요.")
                    f.mime == "text/html" && Prefs.tool("run") != "off" -> AndroidView({ c -> WebView(c).apply {
                        settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadDataWithBaseURL("https://avo.local/", f.text ?: file.readText(), "text/html", "utf-8", null)
                    } }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
                    f.mime.startsWith("image/") && f.mime != "image/svg+xml" -> {
                        val bmp = remember(f.path) { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }
                        if (bmp != null) Image(bmp, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    else -> Text(f.text ?: runCatching { file.readText() }.getOrDefault(""), color = t.ink,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp))
                }
            }
        }
        }
    }
}
