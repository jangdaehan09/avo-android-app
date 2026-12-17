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
            convs = Supa.conversations(kind = kind, q = q)
            hits = if (q.length >= 2) Supa.searchMessages(q) else emptyList()
        }.onFailure { err = errText(it); convs = convs ?: emptyList() }
    }
    Screen("기록", onBack = { nav.back() }, tab = Tab.Rooms, nav = nav) {
        Field(q, { q = it }, "제목, 주제, 발언 검색", Modifier.padding(top = 6.dp))
        if (Prefs.recentSearches.isNotEmpty() && q.isBlank()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Prefs.recentSearches.forEach { s -> Chip(s, false, { q = s }) }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("전체", kind == null, { kind = null }); Chip("토론", kind == "debate", { kind = "debate" }); Chip("대화", kind == "chat", { kind = "chat" }); Chip("작업", kind == "work", { kind = "work" })
            Chip("★", favOnly, { favOnly = !favOnly })
        }
        if (err != null) Box(Modifier.padding(top = 10.dp)) { ErrorNote(err!!) { rev++ } }
        val list = convs?.filter { !favOnly || it.favorite }
        SectionLabel("대화 · ${list?.size ?: 0}")
        when {
            list == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.accent, trackColor = t.rule)
            list.isEmpty() -> Empty(if (q.isBlank()) "기록이 없어요" else "‘$q’ 결과가 없어요", "다른 말로 찾아보세요.")
            else -> list.forEach { c ->
                Box { ConvRow(c) {
                    if (q.isNotBlank()) Prefs.recentSearches = (listOf(q) + Prefs.recentSearches).distinct()
                    nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.kind == "work") Route.Work(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id))
                }
                    IconButton({ del = c }, Modifier.align(Alignment.TopEnd)) { Icon(Icons.Rounded.DeleteOutline, "삭제", tint = t.muted, modifier = Modifier.size(18.dp)) }
                }
            }
        }
        if (hits.isNotEmpty()) {
            SectionLabel("발언 · ${hits.size}")
            hits.forEach { m -> Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { nav.go(Route.Debate(m.conversation_id)) /* opens read-only; work rooms open from the list above */ }, pad = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) { AgentFace(m.author, 24.dp); Text("  ${Agents.get(m.author)?.name ?: m.author} · ${ago(m.created_at)}", color = t.muted, style = MaterialTheme.typography.labelSmall) }
                Text(m.content, color = t.ink, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            } }
        }
        Spacer(Modifier.height(24.dp))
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
    LaunchedEffect(rev) { runCatching { list = Supa.projects() }.onFailure { err = errText(it); list = list ?: emptyList() } }
    Screen("프로젝트", onBack = { nav.back() }, actions = { IconButton({ adding = true }) { Icon(Icons.Rounded.Add, "새 프로젝트", tint = t.ink) } }) {
        Text("관련 토론과 기억을 한곳에 묶어요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        if (err != null) ErrorNote(err!!) { rev++ }
        when {
            list == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.accent, trackColor = t.rule)
            list!!.isEmpty() -> Empty("프로젝트가 없어요", "주제별로 토론을 모아 보세요.", "만들기") { adding = true }
            else -> list!!.forEach { p -> Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { nav.go(Route.Project(p.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(hex(p.color)))
                    Text("  ${p.name}", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(ago(p.updated_at), color = t.muted, style = MaterialTheme.typography.labelSmall)
                }
                p.goal?.takeIf { it.isNotBlank() }?.let { Text(it, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
            } }
        }
    }
    if (adding) AlertDialog(onDismissRequest = { adding = false }, containerColor = t.paper2, shape = t.cardShape(),
        title = { Text("새 프로젝트", color = t.ink) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(name, { name = it }, "이름"); Field(goal, { goal = it }, "목표 (선택)", singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PROJECT_COLORS.forEach { c ->
                Box(Modifier.size(26.dp).clip(CircleShape).background(Color(c)).border(if (c == color) 2.dp else 0.dp, t.ink, CircleShape).clickable { color = c }) } }
        } },
        confirmButton = { TextButton({
            adding = false
            scope.launch { runCatching { Supa.newProject(Project(name = name.trim(), goal = goal.trim().ifBlank { null }, color = "#%06X".format(color and 0xFFFFFF))) }.onFailure { err = errText(it) }; name = ""; goal = ""; rev++ }
        }, enabled = name.isNotBlank()) { Text("만들기", color = t.accent) } },
        dismissButton = { TextButton({ adding = false }) { Text("취소", color = t.ink2) } })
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
    LaunchedEffect(id) { runCatching {
        p = Supa.projects().firstOrNull { it.id == id }
        convs = Supa.conversations(projectId = id)
        mems = Supa.memories().filter { it.project_id == id }
    }.onFailure { err = errText(it) } }
    Screen(p?.name ?: "프로젝트", onBack = { nav.back() }, actions = { IconButton({ del = true }) { Icon(Icons.Rounded.DeleteOutline, "삭제", tint = t.muted) } }) {
        if (err != null) ErrorNote(err!!)
        p?.goal?.let { Text(it, color = t.ink2, modifier = Modifier.padding(vertical = 6.dp)) }
        Btn("이 프로젝트에서 토론", { nav.go(Route.NewDebate(id)) }, Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Accent)
        SectionLabel("토론 · ${convs.size}")
        if (convs.isEmpty()) Text("아직 없어요", color = t.muted)
        convs.forEach { c -> ConvRow(c) { nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.kind == "work") Route.Work(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id)) } }
        SectionLabel("프로젝트 기억 · ${mems.size}")
        mems.forEach { m -> Text("· ${m.content}", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp)) }
        Spacer(Modifier.height(24.dp))
    }
    if (del) Confirm("프로젝트를 삭제할까요?", "토론은 지워지지 않고 프로젝트 밖으로 옮겨져요.", "삭제", {
        del = false; scope.launch { runCatching { Supa.deleteProject(id) }.onSuccess { nav.back() }.onFailure { err = errText(it) } }
    }, { del = false }, danger = true)
}

@Composable
fun MemoryScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Memory>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var add by remember { mutableStateOf("") }
    var on by remember { mutableStateOf(Prefs.memoryOn) }
    var wipe by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rev) { runCatching { list = Supa.memories() }.onFailure { err = errText(it); list = list ?: emptyList() } }
    fun act(block: suspend () -> Unit) = scope.launch { runCatching { block() }.onFailure { err = errText(it) }; rev++ }
    Screen("기억", onBack = { nav.back() }) {
        Row2("기억 쓰기", "ASTRA가 토론에서 기억할 점을 제안해요. 승인한 것만 남아요.", trailing = {
            Switch(on, { on = it; Prefs.memoryOn = it }, colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.accentInk))
        })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(add, { add = it }, "직접 추가: 예) 나는 짧은 결론을 좋아해", Modifier.weight(1f))
            IconButton({ if (add.isNotBlank()) { val c = add.trim(); add = ""; act { Supa.addMemory(Memory(content = c.take(500), source = "직접", status = "saved")) } } }) { Icon(Icons.Rounded.Add, "추가", tint = t.accent) }
        }
        if (err != null) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err!!) { rev++ } }
        val l = list
        if (l == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = t.accent, trackColor = t.rule)
        else {
            val pending = l.filter { it.status == "pending" }
            if (pending.isNotEmpty()) {
                SectionLabel("승인 대기 · ${pending.size}")
                pending.forEach { m -> Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), tint = t.accent.copy(alpha = 0.08f)) {
                    Text(m.content, color = t.ink, style = MaterialTheme.typography.bodyMedium)
                    Row { TextButton({ act { Supa.patchMemory(m.id, mapOf("status" to "saved")) } }) { Text("기억하기", color = t.accent) }
                        TextButton({ act { Supa.deleteMemory(m.id) } }) { Text("버리기", color = t.ink2) } }
                } }
            }
            val kept = l.filter { it.status != "pending" }
            SectionLabel("기억 · ${kept.size}")
            if (kept.isEmpty()) Empty("기억이 없어요", "토론 결론이나 메시지를 길게 눌러 저장할 수 있어요.")
            kept.forEach { m -> Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.content, color = if (m.enabled) t.ink else t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(m.enabled, { v -> act { Supa.patchMemory(m.id, mapOf("enabled" to v)) } }, colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.accentInk))
                IconButton({ act { Supa.deleteMemory(m.id) } }) { Icon(Icons.Rounded.Close, "삭제", tint = t.muted) }
            }; Divider() }
            if (kept.isNotEmpty()) Btn("모든 기억 지우기", { wipe = true }, Modifier.fillMaxWidth().padding(top = 18.dp), kind = Kind.Quiet)
        }
        Spacer(Modifier.height(24.dp))
    }
    if (wipe) Confirm("모든 기억을 지울까요?", "되돌릴 수 없어요.", "모두 지우기", { wipe = false; act { Supa.deleteAllMemories() } }, { wipe = false }, danger = true)
}
