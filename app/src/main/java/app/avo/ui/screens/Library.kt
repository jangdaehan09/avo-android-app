package app.avo.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    var q by rememberDraft()
    var kind by remember { mutableStateOf<String?>(null) }
    var favOnly by remember { mutableStateOf(false) }
    var convs by remember { mutableStateOf<List<Conversation>?>(null) }
    var hits by remember { mutableStateOf<List<Message>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var del by remember { mutableStateOf<Conversation?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(q, kind, rev) {
        delay(if (q.isBlank()) 0 else 350)
        err = null
        runCatching {
            val s = q.trim()
            convs = Supa.conversations(kind = kind, q = s)
            hits = if (s.length >= 2) Supa.searchMessages(s) else emptyList()
        }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it // typing on cancels the last search; that is not an error to show
            err = errText(it); convs = convs ?: emptyList() }
    }
    GlassStage {
    // projects had no way in once any room existed (home shows recent rooms instead of its link), so they live here too
    Screen("기록", onBack = { nav.back() }, tab = Tab.Rooms, nav = nav, backdrop = { GlassBackdrop() }, actions = { GlassKey(Icons.Rounded.FolderOpen, "프로젝트", { nav.go(Route.Projects) }) }) {
        GlassField(q, { q = it }, "제목, 주제, 발언 검색", Modifier.padding(top = 6.dp).rise(0))
        if (Prefs.recentSearches.isNotEmpty() && q.isBlank()) FlowRow(Modifier.padding(top = 8.dp).rise(1), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Prefs.recentSearches.forEach { s -> GlassChip(s, false, { q = s }) }
        }
        Row(Modifier.padding(top = Ds.s2).horizontalScroll(rememberScrollState()).rise(2), horizontalArrangement = Arrangement.spacedBy(Ds.s2)) {
            GlassChip("전체", kind == null, { kind = null }); GlassChip("토론", kind == "debate", { kind = "debate" }); GlassChip("대화", kind == "chat", { kind = "chat" }); GlassChip("작업", kind == "work", { kind = "work" })
            GlassChip("즐겨찾기", favOnly, { favOnly = !favOnly }, leading = { Icon(if (favOnly) Icons.Rounded.Star else Icons.Rounded.StarOutline, null, tint = if (favOnly) (if (t.isGlass) Silver.ink else t.buttonInk(false)) else t.warn, modifier = Modifier.size(Ds.icS)) })
        }
        if (err != null) Box(Modifier.padding(top = 10.dp)) { ErrorNote(err!!) { rev++ } }
        val list = convs?.filter { !favOnly || it.favorite }
        if (err == null || !list.isNullOrEmpty()) GlassSection("대화 · ${list?.size ?: 0}", 3)
        when {
            list == null -> GlassProgress(Modifier.padding(top = 8.dp))
            // after a failed load "nothing here" would be untrue: the error note above says what happened
            list.isEmpty() -> if (err == null) Empty(if (q.isBlank()) "기록이 없어요" else "‘$q’ 결과가 없어요", "다른 말로 찾아보세요.")
            else -> list.forEachIndexed { i, c ->
                GlassConvRow(c, 4 + i, onDelete = { del = c }) {
                    if (q.isNotBlank()) Prefs.recentSearches = (listOf(q) + Prefs.recentSearches).distinct()
                    nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.kind == "work") Route.Work(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id))
                }
            }
        }
        if (hits.isNotEmpty()) {
            GlassSection("발언 · ${hits.size}", 12)
            hits.forEachIndexed { i, m -> GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), 13 + i, onClick = {
                // a hit can be in a work room or a 1:1 chat too: open the room the way its own row would
                val c = convs?.firstOrNull { it.id == m.conversation_id }
                if (c != null) nav.go(convRoute(c))
                else scope.launch { runCatching { Supa.conversation(m.conversation_id) }.onSuccess { it?.let { cv -> nav.go(convRoute(cv)) } ?: nav.go(Route.Debate(m.conversation_id)) }.onFailure { err = errText(it) } }
            }, pad = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) { AgentFace(m.author, 24.dp); Text("  ${Agents.get(m.author)?.name ?: m.author} · ${ago(m.created_at)}", color = t.muted, style = MaterialTheme.typography.labelSmall) }
                Text(m.content, color = t.ink, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            } }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    del?.let { c -> Confirm("삭제할까요?", "‘${c.title}’과 모든 발언을 지워요. 되돌릴 수 없어요.", "삭제", {
        del = null; scope.launch { runCatching { Supa.deleteConversation(c.id) }.onFailure { err = errText(it) }; rev++ }
    }, { del = null }, danger = true) }
}

private val PROJECT_COLORS = listOf(0xFFC98A3A, 0xFF4F8DF7, 0xFF10A37F, 0xFFE76FA4, 0xFF9A7BF0, 0xFFD94F4F, 0xFF6B7A8F)

@Composable
fun ProjectsScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Project>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var name by rememberDraft()
    var goal by rememberDraft()
    var color by remember { mutableLongStateOf(PROJECT_COLORS[0]) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rev) { runCatching { list = Supa.projects(); err = null }.onFailure { err = errText(it); list = list ?: emptyList() } }
    GlassStage {
    Screen("프로젝트", onBack = { nav.back() }, backdrop = { GlassBackdrop() }, actions = { GlassKey(Icons.Rounded.Add, "새 프로젝트", { adding = true }) }) {
        Lede("관련 토론과 기억을 한곳에 묶어요.", Modifier.rise(0))
        if (err != null) ErrorNote(err!!) { rev++ }
        when {
            list == null -> GlassProgress(Modifier.padding(top = 8.dp))
            list!!.isEmpty() -> if (err == null) Empty("프로젝트가 없어요", "주제별로 토론을 모아 보세요.", "만들기") { adding = true }
            else -> list!!.forEachIndexed { i, p -> ProjectCard(p, 1 + i) { nav.go(Route.Project(p.id)) } }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    if (adding) AlertDialog(onDismissRequest = { adding = false }, containerColor = if (t.isGlass) Color(0xFF1B1D21) else t.paper2, shape = t.cardShape(),
        title = { Text("새 프로젝트", color = t.ink) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassField(name, { name = it }, "이름"); GlassField(goal, { goal = it }, "목표 (선택)", singleLine = false)
            Row { PROJECT_COLORS.forEach { c ->
                val sel by androidx.compose.animation.core.animateFloatAsState(if (c == color) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 600f), label = "sw")
                Box(Modifier.weight(1f).height(48.dp).clip(CircleShape).clickable { color = c }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(26.dp).graphicsLayer { scaleX = 1f + 0.15f * sel; scaleY = scaleX }.clip(CircleShape).background(Color(c)).border(if (c == color) 2.dp else 0.dp, t.ink, CircleShape)) } } }
        } },
        confirmButton = { TextButton({
            adding = false
            // what was typed stays for another try when saving fails
            scope.launch { runCatching { Supa.newProject(Project(name = name.trim(), goal = goal.trim().ifBlank { null }, color = "#%06X".format(color and 0xFFFFFF))) }.onSuccess { name = ""; goal = ""; err = null; rev++ }.onFailure { err = errText(it) } }
        }, enabled = name.isNotBlank()) { Text("만들기", color = if (name.isNotBlank()) t.accent else t.muted) } },
        dismissButton = { TextButton({ adding = false }) { Text("취소", color = t.ink2) } })
}

@Composable
private fun ProjectCard(p: Project, i: Int, onClick: () -> Unit) {
    val t = avo
    GlassCard(Modifier.fillMaxWidth().padding(bottom = Ds.s3), i, onClick = onClick, pad = Ds.s4) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Folder, hex(p.color))
            Text(p.name, color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = Ds.s3), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ago(p.updated_at), color = t.ink2, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(Ds.s1)); Chevron()
        }
        p.goal?.takeIf { it.isNotBlank() }?.let { Text(it, color = t.ink2, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 48.dp, top = Ds.s1)) }
    }
}

@Composable
private fun MemoryRow(m: Memory, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val t = avo
    Row(Modifier.fillMaxWidth().heightIn(min = Ds.row).padding(vertical = Ds.s1), verticalAlignment = Alignment.CenterVertically) {
        Text(m.content, color = if (m.enabled) t.ink else t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
        GlassSwitch(m.enabled, onToggle)
        IconButton(onDelete, Modifier.size(Ds.touch)) { Icon(Icons.Rounded.Close, "삭제", tint = t.muted, modifier = Modifier.size(Ds.icM)) }
    }
}

/** A room in the list: overlapping faces, title, status tag and time, with a delete key. */
@Composable
private fun GlassConvRow(c: Conversation, i: Int, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    val t = avo
    GlassCard(Modifier.fillMaxWidth().padding(bottom = Ds.s3), i, onClick = onClick, pad = Ds.s4) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // up to three faces, each cut out of the next by a rim of the card's colour, then how many more
            val shown = if (c.team.size > 3) 2 else 3
            val rim = if (t.isGlass) Color(0xFF17181B) else t.paper2
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp), verticalAlignment = Alignment.CenterVertically) {
                c.team.take(shown).forEach { a -> Box(Modifier.clip(CircleShape).background(rim).padding(1.5.dp)) { AgentFace(a, 32.dp) } }
                if (c.team.size > shown) Box(Modifier.size(35.dp).clip(CircleShape).background(rim).padding(1.5.dp).clip(CircleShape).background(if (t.dark) Color(0x24FFFFFF) else t.wash2), contentAlignment = Alignment.Center) {
                    Text("+${c.team.size - shown}", color = t.ink, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, color = t.ink, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (st, col) = when { c.kind == "work" -> "작업방" to t.ink2; c.kind == "chat" -> "대화" to t.ink2; c.status == "running" -> "진행 중" to t.warn
                        c.status == "stopped" -> "중단됨" to t.muted; c.status == "done" -> "결론 남" to t.ok; else -> c.status to t.muted }
                    Tag(st, col)
                    Text("  ${ago(c.updated_at)}", color = t.ink2, style = MaterialTheme.typography.labelSmall)
                    if (c.favorite) Icon(Icons.Rounded.Star, "즐겨찾기", tint = t.warn, modifier = Modifier.padding(start = 6.dp).size(14.dp))
                }
            }
            if (onDelete != null) IconButton(onDelete, Modifier.size(Ds.touch)) { Icon(Icons.Rounded.DeleteOutline, "삭제", tint = t.muted, modifier = Modifier.size(Ds.icM)) }
            else Chevron()
        }
    }
}

fun hex(s: String): Color = runCatching { Color(android.graphics.Color.parseColor(s)) }.getOrDefault(Color.Gray)

@Composable
fun ProjectScreen(nav: Navigator, id: String) {
    val t = avo
    val scope = rememberCoroutineScope()
    var p by remember { mutableStateOf<Project?>(null) }
    var convs by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var mems by remember { mutableStateOf<List<Memory>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var del by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, reload) { runCatching {
        p = Supa.projects().firstOrNull { it.id == id }
        convs = Supa.conversations(projectId = id)
        mems = Supa.memories().filter { it.project_id == id }
    }.onFailure { err = errText(it) } }
    GlassStage {
    Screen(p?.name ?: "프로젝트", onBack = { nav.back() }, backdrop = { GlassBackdrop() }, actions = { GlassKey(Icons.Rounded.DeleteOutline, "삭제", { del = true }, tint = t.muted) }) {
        if (err != null) ErrorNote(err!!) { err = null; reload++ }
        p?.goal?.let { Lede(it, Modifier.rise(0)) }
        GlassBtn("이 프로젝트에서 토론", { nav.go(Route.NewDebate(id)) }, Modifier.fillMaxWidth().padding(top = 8.dp).rise(1), kind = Kind.Accent)
        GlassSection("토론 · ${convs.size}", 2)
        if (convs.isEmpty()) Text("아직 없어요", color = t.ink2, style = MaterialTheme.typography.bodyMedium.legible(), modifier = Modifier.padding(start = Ds.s1).rise(3))
        convs.forEachIndexed { i, c -> GlassConvRow(c, 3 + i) { nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.kind == "work") Route.Work(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id)) } }
        GlassSection("프로젝트 기억 · ${mems.size}", 10)
        if (mems.isNotEmpty()) GlassCard(Modifier.fillMaxWidth(), 11, pad = Ds.s4) {
            mems.forEachIndexed { i, m -> if (i > 0) Divider(); Text(m.content, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp)) }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    if (del) Confirm("프로젝트를 삭제할까요?", "토론은 지워지지 않고 프로젝트 밖으로 옮겨져요.", "삭제", {
        del = false; scope.launch { runCatching { Supa.deleteProject(id) }.onSuccess { nav.back() }.onFailure { err = errText(it) } }
    }, { del = false }, danger = true)
}

@Composable
fun MemoryScreen(nav: Navigator) {
    SyncOnLeave() // the memory switch is part of the synced settings
    val t = avo
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Memory>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var add by rememberDraft()
    var on by remember { mutableStateOf(Prefs.memoryOn) }
    var wipe by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rev) { runCatching { list = Supa.memories() }.onFailure { err = errText(it); list = list ?: emptyList() } }
    fun act(block: suspend () -> Unit) = scope.launch { err = null; runCatching { block() }.onFailure { err = errText(it) }; rev++ }
    GlassStage {
    Screen("기억", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        GlassCard(Modifier.fillMaxWidth().padding(top = Ds.s1), 0, pad = Ds.s4) {
            Row2("기억 쓰기", "ASTRA가 토론에서 기억할 점을 제안해요. 승인한 것만 남아요.", onClick = { on = !on; Prefs.memoryOn = on }, leading = { IconTile(Icons.Rounded.Psychology) },
                trailing = { GlassSwitch(on, { on = it; Prefs.memoryOn = it }) })
        }
        Row(Modifier.padding(top = Ds.s3).rise(1), verticalAlignment = Alignment.CenterVertically) {
            GlassField(add, { add = it }, "직접 추가: 예) 나는 짧은 결론을 좋아해", Modifier.weight(1f))
            Spacer(Modifier.width(Ds.s2))
            GlassKey(Icons.Rounded.Add, "추가", { if (add.isNotBlank()) { val c = add.trim(); add = ""; act { try { Supa.addMemory(Memory(content = c.take(500), source = "직접", status = "saved")) } catch (e: Exception) { if (add.isBlank()) add = c; throw e } } } }, solid = add.isNotBlank())
        }
        if (err != null) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err!!) { err = null; rev++ } }
        val l = list
        if (l == null) GlassProgress(Modifier.padding(top = 14.dp))
        else {
            val pending = l.filter { it.status == "pending" }
            if (pending.isNotEmpty()) {
                GlassSection("승인 대기 · ${pending.size}", 2)
                pending.forEachIndexed { i, m -> GlassCard(Modifier.fillMaxWidth().padding(bottom = Ds.s3).popIn(m.id), 3 + i, pad = Ds.s4, tint = if (t.isGlass) null else t.accent.copy(alpha = 0.08f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Tag("제안", t.warn); Text(if (m.source == "직접") "  직접 추가" else "  토론에서", color = t.ink2, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    Text(m.content, color = t.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("기억하기", true, { act { Supa.patchMemory(m.id, mapOf("status" to "saved")) } })
                        GlassChip("버리기", false, { act { Supa.deleteMemory(m.id) } })
                    }
                } }
            }
            val kept = l.filter { it.status != "pending" }
            if (err == null || kept.isNotEmpty()) GlassSection("기억 · ${kept.size}", 8)
            if (kept.isEmpty()) { if (err == null) Empty("기억이 없어요", "토론 결론이나 메시지를 길게 눌러 저장할 수 있어요.") }
            else GlassCard(Modifier.fillMaxWidth(), 9, pad = Ds.s4) {
                kept.forEachIndexed { i, m ->
                    if (i > 0) Divider()
                    MemoryRow(m, { v -> act { Supa.patchMemory(m.id, mapOf("enabled" to v)) } }) { act { Supa.deleteMemory(m.id) } }
                }
            }
            if (kept.isNotEmpty()) GlassBtn("모든 기억 지우기", { wipe = true }, Modifier.fillMaxWidth().padding(top = 18.dp).rise(10), kind = Kind.Danger)
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    if (wipe) Confirm("모든 기억을 지울까요?", "되돌릴 수 없어요.", "모두 지우기", { wipe = false; act { Supa.deleteAllMemories() } }, { wipe = false }, danger = true)
}

/** Debug builds only (route "kit"): the filled lists a signed-out emulator can never reach, with sample rows, for design screenshots. */
@Composable
fun KitDemo() {
    val ago = java.time.OffsetDateTime.now()
    fun at(min: Long) = ago.minusMinutes(min).toString()
    val convs = listOf(
        Conversation(kind = "debate", title = "주 4일제, 우리 팀에 지금 도입해도 될까?", status = "done", team = listOf("gpt", "claude", "gemini", "grok"), favorite = true, updated_at = at(12)),
        Conversation(kind = "debate", title = "전기차와 하이브리드", status = "running", team = listOf("claude", "deepseek"), updated_at = at(95)),
        Conversation(kind = "work", title = "동아리 홍보 포스터와 소개 글 만들기", team = listOf("gemini", "gpt", "claude"), updated_at = at(1500)),
        Conversation(kind = "chat", title = "여행 짐 목록", team = listOf("gpt"), updated_at = at(4400)))
    var on by remember { mutableStateOf(true) }
    GlassStage { Screen("기록", onBack = {}, backdrop = { GlassBackdrop() }, actions = { GlassKey(Icons.Rounded.FolderOpen, "프로젝트", {}) }) {
        GlassSection("대화 · 4", 1)
        convs.forEachIndexed { i, c -> GlassConvRow(c, 2 + i, onDelete = {}) {} }
        GlassSection("프로젝트 · 2", 3)
        ProjectCard(Project(name = "졸업 전시", color = "#4F8DF7", goal = "3월까지 주제와 예산, 전시 동선을 정하고 역할을 나눈다.", updated_at = at(40)), 3) {}
        ProjectCard(Project(name = "부업 아이디어", color = "#10A37F", updated_at = at(9000)), 4) {}
        GlassSection("기억 · 3", 5)
        GlassCard(Modifier.fillMaxWidth(), 6, pad = Ds.s4) {
            listOf("나는 짧은 결론을 좋아해", "예산은 월 5만 원을 넘기지 않는다. 넘을 것 같으면 먼저 물어본다.", "발표는 금요일 오후").forEachIndexed { i, s ->
                if (i > 0) Divider(); MemoryRow(Memory(content = s, status = "saved", enabled = if (i == 0) on else i == 1), { on = it }) {} }
        }
        GlassSection("AI별", 7)
        UsageByAgent(listOf(Usage(agent_key = "gpt", input_tokens = 48210, output_tokens = 9120, cost_krw = 1840.0), Usage(agent_key = "claude", input_tokens = 30500, output_tokens = 7800, cost_krw = 1212.0), Usage(agent_key = "astra", input_tokens = 9000, output_tokens = 2100, cost_krw = 310.0)))
        GlassSection("버튼과 상태", 8)
        Row(horizontalArrangement = Arrangement.spacedBy(Ds.s2)) { GlassBtn("주요", {}, Modifier.weight(1f), kind = Kind.Accent); GlassBtn("보조", {}, Modifier.weight(1f), kind = Kind.Quiet); GlassBtn("삭제", {}, Modifier.weight(1f), kind = Kind.Danger) }
        Row(Modifier.padding(top = Ds.s2), horizontalArrangement = Arrangement.spacedBy(Ds.s2)) { GlassBtn("꺼짐", {}, Modifier.weight(1f), kind = Kind.Accent, enabled = false); GlassBtn("확인 중", {}, Modifier.weight(1f), kind = Kind.Quiet, busy = true) }
        Row(Modifier.padding(vertical = Ds.s2), horizontalArrangement = Arrangement.spacedBy(Ds.s2)) { GlassChip("선택됨", true, {}); GlassChip("선택 안 됨", false, {}); GlassKey(Icons.Rounded.Add, "추가", {}, solid = true); GlassKey(Icons.Rounded.Close, "닫기", {}) }
        GlassField("", {}, "입력칸", error = "키가 맞지 않거나 권한이 없어요 (401)")
        Box(Modifier.padding(top = Ds.s3)) { ErrorNote("HTTP 401 · 다시 로그인해 주세요") {} }
        Spacer(Modifier.height(24.dp))
    } }
}
