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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
fun NewWorkScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    val ready = remember { Agents.ALL.filter { Router.canWork(it.key) } }
    // saveable: a trip to "AI 연결하기" and back keeps the name and picks
    var team by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ArrayList(ready.map { it.key }) as List<String>) }
    var title by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // back from "AI 연결하기": the AI just connected joins the picks, one that was disconnected leaves them
    var known by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ArrayList(ready.map { it.key }) as List<String>) }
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
        Text("단톡방처럼 AI들을 모아 두고, 한 AI에게 직접 시키거나 ASTRA가 잘하는 AI에게 맡기거나 여럿이 함께 만들게 해요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp).rise(0))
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
                val pick = Router.pick(s, team)
                Row2(s.label, pick?.let { "${Agents.get(it.first)?.name} · ${it.second}" } ?: "이 멤버로는 할 수 있는 AI가 없어요", leading = { pick?.let { AgentFace(it.first, 28.dp) } ?: Box(Modifier.size(28.dp)) })
            }
        }
        Spacer(Modifier.height(20.dp))
    }
    }
}

private enum class Mode { Auto, Team, Direct }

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
    var text by remember { mutableStateOf("") }
    var openFile by remember { mutableStateOf<Made?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<Message?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(msgs.size, phase::class) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size) }
    val busy = phase is WorkPhase.Doing || phase is WorkPhase.Waiting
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

    GlassStage {
    Screen(c.title, onBack = { nav.back() }, scroll = false, backdrop = { GlassBackdrop() }, actions = {
        Row(Modifier.padding(end = 8.dp)) { c.team.take(4).forEachIndexed { i, k -> Box(Modifier.offset(x = (-8 * i).dp).rise(1 + i)) { AgentFace(k, 28.dp, ring = busy && ((phase as? WorkPhase.Doing)?.agent ?: (phase as? WorkPhase.Waiting)?.agent) == k) } } }
    }, bottom = {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).rise(4)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassChip("ASTRA가 배정", mode == Mode.Auto, { mode = Mode.Auto })
                GlassChip("함께 만들기", mode == Mode.Team, { mode = Mode.Team })
                c.team.forEach { k -> GlassChip(Agents.get(k)?.name ?: k, mode == Mode.Direct && target == k, { mode = Mode.Direct; target = k }, leading = { AgentFace(k, 18.dp) }) }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassField(text, { text = it }, when (mode) {
                    Mode.Auto -> "무엇을 할까요? 잘하는 AI에게 맡길게요"
                    Mode.Team -> "함께 만들 것: 예) 2048 같은 퍼즐 게임"
                    Mode.Direct -> "${Agents.get(target ?: "")?.name}에게 시키기"
                }, Modifier.weight(1f), singleLine = false)
                Spacer(Modifier.width(8.dp))
                // the send key turns into stop in the same spot: the second half of a double tap must not cancel what was just sent
                if (busy) GlassKey(Icons.Rounded.Stop, "멈춤", { if (android.os.SystemClock.elapsedRealtime() - sentAt > 700) run.stop() }, tint = t.err)
                else GlassKey(Icons.AutoMirrored.Rounded.Send, "보내기", ::send, solid = text.isNotBlank())
            }
        }
    }) {
        LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (msgs.isEmpty()) item { Empty("무엇이든 시켜 보세요", "그림은 Gemini, 코드는 Claude처럼 ASTRA가 잘하는 AI에게 맡겨요. ‘함께 만들기’는 여러 AI가 나눠서 만들어요.") }
            items(msgs.filter { it.status != "waiting" }, key = { it.id }) { m -> WorkBubble(m, { menuFor = m }) { openFile = it } }
            item {
                when (val p = phase) {
                    is WorkPhase.Doing -> GlassCard(Modifier.fillMaxWidth().popIn("doing"), 3, pad = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (p.agent == "astra") Orb(30.dp, thinking = true) else AgentFace(p.agent, 30.dp, ring = true)
                            Text("  ${if (p.agent == "astra") "ASTRA" else Agents.get(p.agent)?.name}: ${p.what}…", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Wave(true, Modifier.width(40.dp).height(18.dp), bars = 8)
                        }
                        GlassProgress(Modifier.padding(top = 10.dp))
                    }
                    is WorkPhase.PlanReady -> GlassCard(Modifier.fillMaxWidth().popIn("plan"), 3, tint = if (t.isGlass) null else t.accent.copy(alpha = 0.1f)) {
                        Text("이 계획대로 진행할까요?", color = t.ink, style = MaterialTheme.typography.titleSmall)
                        Text("AI ${p.plan.map { it.agent }.distinct().size}개가 ${p.plan.size}단계로 만들어요. 예상 약 ${"%,.0f".format(p.estKrw)}원이 각 회사 계정에 청구돼요.",
                            color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassBtn("진행", { run.phase.value = WorkPhase.Idle; run.runPlan(p.plan, p.goal) }, Modifier.weight(1f), kind = Kind.Accent)
                            GlassBtn("취소", { run.phase.value = WorkPhase.Idle }, Modifier.weight(1f), kind = Kind.Quiet)
                        }
                    }
                    is WorkPhase.Waiting -> InviteWorkCard(run, p)
                    is WorkPhase.Failed -> ErrorNote("${p.agent?.let { (Agents.get(it)?.name ?: it) + ": " } ?: ""}${p.error}")
                    WorkPhase.Idle -> {}
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    }
    when (confirm) {
        "image" -> Confirm("이미지를 만들까요?", "이미지 한 장에 약 55원이 그 AI 회사 계정에 청구돼요.", "만들기", { send() }, { confirm = null })
        "search" -> Confirm("웹 검색을 쓸까요?", "AI가 인터넷에서 최신 자료를 찾아 출처와 함께 답해요. 보통 답보다 비용이 조금 더 들어요.", "검색하기", { send() }, { confirm = null })
    }
    openFile?.let { f -> FileSheet(f) { openFile = null } }
    menuFor?.let { m -> MessageMenu(m) { menuFor = null } }
}

/** An invited AI's turn: it answers through its own room link, or the user copies the job over and pastes the result back. */
@Composable
private fun InviteWorkCard(run: WorkRun, p: WorkPhase.Waiting) {
    val t = avo
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var text by remember(p.agent, p.task) { mutableStateOf("") }
    var copied by remember(p.agent, p.task) { mutableStateOf(false) }
    var sent by remember(p.agent, p.task) { mutableStateOf(false) }
    val name = Agents.get(p.agent)?.name ?: p.agent
    val left = if (p.secondsLeft >= 60) "${p.secondsLeft / 60}분 남음" else "${p.secondsLeft}초 남음"
    GlassCard(Modifier.fillMaxWidth().popIn("inv${p.agent}"), 3, tint = if (t.isGlass) null else t.accent.copy(alpha = 0.08f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentFace(p.agent, 30.dp, ring = true)
            Text("  $name 작업 중 · $left", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Wave(true, Modifier.width(40.dp).height(18.dp), bars = 8)
        }
        Text("${name}에게 초대 링크를 다시 열어 달라고 하면 일을 받아 가서 결과를 직접 보내요. 링크를 못 여는 AI라면 아래 내용을 붙여 넣고 나온 답을 여기에 넣어 주세요.",
            color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        GlassBtn(if (copied) "복사했어요" else "할 일 복사", { clip.setText(androidx.compose.ui.text.AnnotatedString(run.handoffText())); copied = true },
            Modifier.fillMaxWidth(), kind = Kind.Quiet, icon = Icons.Rounded.ContentCopy)
        GlassField(text, { text = it }, "${name}의 결과 붙여 넣기", Modifier.padding(top = 10.dp), singleLine = false, minLines = 3)
        GlassBtn("결과 넣기", { run.pasteAnswer(p.agent, text.trim()); text = ""; sent = true }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Accent, enabled = text.isNotBlank())
        // picked up on the next check, a few seconds later: say so, or the tap looks like it did nothing
        if (sent) Text("받았어요. 몇 초 안에 방에 들어가요.", color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun WorkBubble(m: Message, onLong: () -> Unit, onOpen: (Made) -> Unit) {
    val t = avo
    val files = m.attachments.files()
    val step = m.task?.int("step")?.let { s -> "${s}/${m.task?.int("of")}단계 · " } ?: ""
    Column {
        Bubble(m.copy(content = if (m.status == "failed") "작업하지 못했어요: ${m.error?.str("message") ?: ""}" else step + m.content), onLong = onLong)
        files.forEach { f ->
            GlassCard(Modifier.padding(start = 40.dp, top = 6.dp).fillMaxWidth().popIn(f.path), 4, onClick = { onOpen(f) }, pad = 10.dp) {
                if (f.mime.startsWith("image/") && f.mime != "image/svg+xml") {
                    val bmp = remember(f.path) { runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() }
                    if (bmp != null) Image(bmp, f.name, Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(t.cardShape()), contentScale = ContentScale.Fit)
                    else Text("이미지가 이 폰에 없어요 (다른 폰에서 만든 것)", color = t.muted, style = MaterialTheme.typography.bodySmall)
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(if (t.isGlass) Color(0x1EFFFFFF) else t.accent.copy(alpha = 0.14f))
                        .border(1.dp, if (t.isGlass) Color(0x33FFFFFF) else t.accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(if (f.mime == "text/html") Icons.Rounded.SportsEsports else Icons.Rounded.Description, null, tint = if (t.isGlass) t.ink else t.accent, modifier = Modifier.size(19.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(f.name, color = t.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (f.mime == "text/html") "눌러서 실행" else "${f.size / 1024 + 1}KB", color = t.muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
                }
            }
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
