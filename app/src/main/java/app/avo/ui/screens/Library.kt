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
    var q by remember { mutableStateOf("") }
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
        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()).rise(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip("전체", kind == null, { kind = null }); GlassChip("토론", kind == "debate", { kind = "debate" }); GlassChip("대화", kind == "chat", { kind = "chat" }); GlassChip("작업", kind == "work", { kind = "work" })
            GlassChip("★", favOnly, { favOnly = !favOnly })
        }
        if (err != null) Box(Modifier.padding(top = 10.dp)) { ErrorNote(err!!) { rev++ } }
        val list = convs?.filter { !favOnly || it.favorite }
        GlassSection("대화 · ${list?.size ?: 0}", 3)
        when {
            list == null -> GlassProgress(Modifier.padding(top = 8.dp))
            list.isEmpty() && err != null -> {} // loading failed: the note above says so; "nothing here" would be wrong
            list.isEmpty() -> Empty(if (q.isBlank()) "기록이 없어요" else "‘$q’ 결과가 없어요", "다른 말로 찾아보세요.")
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
    var name by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("") }
    var color by remember { mutableLongStateOf(PROJECT_COLORS[0]) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rev) { runCatching { list = Supa.projects(); err = null }.onFailure { err = errText(it); list = list ?: emptyList() } }
    GlassStage {
    Screen("프로젝트", onBack = { nav.back() }, backdrop = { GlassBackdrop() }, actions = { GlassKey(Icons.Rounded.Add, "새 프로젝트", { adding = true }) }) {
        Text("관련 토론과 기억을 한곳에 묶어요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp).rise(0))
        if (err != null) ErrorNote(err!!) { rev++ }
        when {
            list == null -> GlassProgress(Modifier.padding(top = 8.dp))
            list!!.isEmpty() && err != null -> {}
            list!!.isEmpty() -> Empty("프로젝트가 없어요", "주제별로 토론을 모아 보세요.", "만들기") { adding = true }
            else -> list!!.forEachIndexed { i, p -> GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), 1 + i, onClick = { nav.go(Route.Project(p.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(hex(p.color).copy(alpha = 0.22f)).border(1.dp, hex(p.color).copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(hex(p.color)))
                    }
                    Text("  ${p.name}", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(ago(p.updated_at), color = t.muted, style = MaterialTheme.typography.labelSmall)
                }
                p.goal?.takeIf { it.isNotBlank() }?.let { Text(it, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            } }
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

/** A room in the list: overlapping faces, title, status tag and time, with a delete key. */
@Composable
private fun GlassConvRow(c: Conversation, i: Int, onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    val t = avo
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), i, onClick = onClick, pad = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(16.dp * minOf(c.team.size, 4).coerceAtLeast(1) + 18.dp)) {
                c.team.take(4).forEachIndexed { k, a -> Box(Modifier.padding(start = 16.dp * k)) { AgentFace(a, 32.dp) } }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, color = t.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (st, col) = when { c.kind == "work" -> "작업방" to t.ink2; c.kind == "chat" -> "대화" to t.ink2; c.status == "running" -> "진행 중" to t.warn
                        c.status == "stopped" -> "중단됨" to t.muted; c.status == "done" -> "결론 남" to t.ok; else -> c.status to t.muted }
                    Tag(st, col)
                    Text("  ${ago(c.updated_at)}", color = t.muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (c.favorite) Icon(Icons.Rounded.Star, "즐겨찾기", tint = t.warn, modifier = Modifier.size(16.dp))
            if (onDelete != null) IconButton(onDelete, Modifier.size(48.dp)) { Icon(Icons.Rounded.DeleteOutline, "삭제", tint = t.muted, modifier = Modifier.size(18.dp)) }
            else Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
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
        p?.goal?.let { Text(it, color = t.ink2, modifier = Modifier.padding(vertical = 6.dp).rise(0)) }
        GlassBtn("이 프로젝트에서 토론", { nav.go(Route.NewDebate(id)) }, Modifier.fillMaxWidth().padding(top = 8.dp).rise(1), kind = Kind.Accent)
        GlassSection("토론 · ${convs.size}", 2)
        if (convs.isEmpty()) Text("아직 없어요", color = t.muted, modifier = Modifier.rise(3))
        convs.forEachIndexed { i, c -> GlassConvRow(c, 3 + i) { nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.kind == "work") Route.Work(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id)) } }
        GlassSection("프로젝트 기억 · ${mems.size}", 10)
        if (mems.isNotEmpty()) GlassCard(Modifier.fillMaxWidth(), 11, pad = 14.dp) {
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
    var add by remember { mutableStateOf("") }
    var on by remember { mutableStateOf(Prefs.memoryOn) }
    var wipe by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rev) { runCatching { list = Supa.memories() }.onFailure { err = errText(it); list = list ?: emptyList() } }
    fun act(block: suspend () -> Unit) = scope.launch { err = null; runCatching { block() }.onFailure { err = errText(it) }; rev++ }
    GlassStage {
    Screen("기억", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp), 0, pad = 14.dp) {
            Row2("기억 쓰기", "ASTRA가 토론에서 기억할 점을 제안해요. 승인한 것만 남아요.", leading = {
                Box(Modifier.size(38.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(if (t.dark) Color(0x1EFFFFFF) else t.wash2), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Psychology, null, tint = t.ink, modifier = Modifier.size(20.dp)) }
            }, trailing = { GlassSwitch(on, { on = it; Prefs.memoryOn = it }) })
        }
        Row(Modifier.padding(top = 12.dp).rise(1), verticalAlignment = Alignment.CenterVertically) {
            GlassField(add, { add = it }, "직접 추가: 예) 나는 짧은 결론을 좋아해", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            GlassKey(Icons.Rounded.Add, "추가", { if (add.isNotBlank()) { val c = add.trim(); add = ""; act { try { Supa.addMemory(Memory(content = c.take(500), source = "직접", status = "saved")) } catch (e: Exception) { if (add.isBlank()) add = c; throw e } } } }, solid = add.isNotBlank())
        }
        if (err != null) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err!!) { err = null; rev++ } }
        val l = list
        if (l == null) GlassProgress(Modifier.padding(top = 14.dp))
        else {
            val pending = l.filter { it.status == "pending" }
            if (pending.isNotEmpty()) {
                GlassSection("승인 대기 · ${pending.size}", 2)
                pending.forEachIndexed { i, m -> GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp).popIn(m.id), 3 + i, tint = if (t.isGlass) null else t.accent.copy(alpha = 0.08f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Tag("제안", t.warn); Text(if (m.source == "직접") "  직접 추가" else "  토론에서", color = t.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    Text(m.content, color = t.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("기억하기", true, { act { Supa.patchMemory(m.id, mapOf("status" to "saved")) } })
                        GlassChip("버리기", false, { act { Supa.deleteMemory(m.id) } })
                    }
                } }
            }
            val kept = l.filter { it.status != "pending" }
            GlassSection("기억 · ${kept.size}", 8)
            if (kept.isEmpty() && err != null) Unit
            else if (kept.isEmpty()) Empty("기억이 없어요", "토론 결론이나 메시지를 길게 눌러 저장할 수 있어요.")
            else GlassCard(Modifier.fillMaxWidth(), 9, pad = 14.dp) {
                kept.forEachIndexed { i, m ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(m.content, color = if (m.enabled) t.ink else t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        GlassSwitch(m.enabled, { v -> act { Supa.patchMemory(m.id, mapOf("enabled" to v)) } })
                        IconButton({ act { Supa.deleteMemory(m.id) } }) { Icon(Icons.Rounded.Close, "삭제", tint = t.muted, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
            if (kept.isNotEmpty()) GlassBtn("모든 기억 지우기", { wipe = true }, Modifier.fillMaxWidth().padding(top = 18.dp).rise(10), kind = Kind.Danger)
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    if (wipe) Confirm("모든 기억을 지울까요?", "되돌릴 수 없어요.", "모두 지우기", { wipe = false; act { Supa.deleteAllMemories() } }, { wipe = false }, danger = true)
}
