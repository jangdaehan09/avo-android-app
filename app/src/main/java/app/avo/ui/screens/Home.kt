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
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.avo.R
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.*
import androidx.compose.foundation.text.input.placeCursorAtEnd
import app.avo.ui.*
import app.avo.ui.theme.*
import java.time.LocalTime

@Composable
fun HomeScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    var recent by remember { mutableStateOf<List<Conversation>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val ready = remember(nav.stack.size) { Agents.ALL.filter { Agents.isReady(it.key) } }
    val unread by Prefs.unread.collectAsStateWithLifecycle()
    val notifAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        // Asked once, so a finished or stuck debate can tell you while the app is closed.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !Prefs.askedNotif && Supa.signedIn.value) { Prefs.askedNotif = true; notifAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    }
    LaunchedEffect(reload) {
        err = null
        runCatching { Supa.conversations(limit = 6) }.onSuccess { recent = it }
            .onFailure { e -> err = errText(e); recent = recent ?: emptyList() }
    }

    /** The ask bar hands the request to a quick work room, where ASTRA picks the AI that fits. */
    var asking by HomeAsk.sending
    DisposableEffect(Unit) { onDispose { HomeAsk.sending.value = false } }   // leaving home cancels a pending send
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun ask(q: String) {
        // one request at a time: a double tap on a chip must not open the room twice or make two rooms
        if (asking) return
        asking = true
        scope.launch {
            runCatching {
                // everyone who can work right now (API key or invite link), so an AI connected after the room was made is in it too
                val team = Agents.ALL.map { it.key }.filter { app.avo.ai.Router.canWork(it) }
                val found = Supa.conversations(kind = "work", limit = 30).firstOrNull { it.title == "빠른 질문" }
                val room = when {
                    found == null -> Supa.newConversation(Conversation(kind = "work", title = "빠른 질문", team = team, rounds = 1, status = "done"))
                    team.isNotEmpty() && found.team.toSet() != team.toSet() -> { Supa.patchConversation(found.id, mapOf("team" to team)); found.copy(team = team) }
                    else -> found
                }
                nav.go(Route.Work(room.id, q))
                HomeAsk.clear()   // sent: the bar is empty when you come back; on failure it keeps what you typed
            }.onFailure {
                // you moved to another tab before it was sent: nothing went wrong, the text is still in the bar
                if (it is kotlinx.coroutines.CancellationException) throw it
                err = errText(it)
                // the error card sits at the bottom of home, out of sight from the ask bar and chips: say it where the user is looking
                android.widget.Toast.makeText(ctx, "보내지 못했어요 · ${errText(it)}", android.widget.Toast.LENGTH_LONG).show()
            }
            asking = false
        }
    }

    if (t.id == "graphite") { DashHome(nav, { q -> ask(q) }, ready, recent, err, unread) { reload++ }; return }
    ThemedHome(nav, { q -> ask(q) }, ready, recent, err, unread) { reload++ }
}

/**
 * The home ask bar's text, shared by both homes (graphite DashHome and ThemedHome). It outlives a failed send, and the
 * quick chips put a starter line in front of what you typed instead of sending two words to a paid AI on a single tap.
 */
object HomeAsk {
    // TextFieldState, not a hoisted value: with value + callback a slow frame could reset the caret while you type ("neon" -> "eonn")
    val state = androidx.compose.foundation.text.input.TextFieldState("")
    private var restored = false
    /** Keeps the typed line across process death. Restored once per process, so a sent question never comes back. */
    @Composable
    fun Keep() {
        var saved by rememberDraft()
        LaunchedEffect(Unit) {
            if (!restored) { restored = true; if (state.text.isEmpty() && saved.isNotEmpty()) put(saved) }
            snapshotFlow { state.text.toString() }.collect { saved = it }
        }
    }
    private fun put(s: String) = state.edit { replace(0, length, s); placeCursorAtEnd() }
    /** Bumped when a chip fills the bar, so the bar takes focus and opens the keyboard. */
    val focus = mutableIntStateOf(0)
    /** A request is on its way: the send key turns into a spinner, so a slow network doesn't look like a dead tap. */
    val sending = mutableStateOf(false)
    private val starters = mapOf(
        "무엇이든 묻기" to "", "코딩 도우미" to "코드를 짜 줘: ", "이미지 만들기" to "이미지를 그려 줘: ",
        "하루 계획" to "오늘 하루 계획을 세워 줘: ", "기획서 초안" to "기획서 초안을 써 줘: ", "뉴스 정리" to "오늘 주요 뉴스를 찾아서 정리해 줘",
    )
    fun fill(chip: String) {
        // keep what is already typed; only an earlier chip's starter is swapped
        val typed = state.text.toString().let { now -> starters.values.filter { it.isNotEmpty() }.firstOrNull { now.startsWith(it.trim()) }?.let { now.removePrefix(it.trim()) } ?: now }.trim()
        val start = starters[chip] ?: chip
        val s = if (typed.isEmpty()) start else if (start.isEmpty() || start.endsWith(" ")) start + typed else "$start $typed"
        put(s)
        focus.intValue++
    }
    fun clear() { put("") }
}

fun convRoute(c: Conversation): Route = when {
    c.kind == "chat" -> Route.Chat(c.id); c.kind == "work" -> Route.Work(c.id); c.status == "done" -> Route.Result(c.id); else -> Route.Debate(c.id)
}

@Composable
fun IconDisc(icon: ImageVector, size: androidx.compose.ui.unit.Dp = 42.dp) {
    val t = avo
    Box(Modifier.size(size).clip(CircleShape).background(Mat.inset(t)).border(1.dp, Mat.rim(t), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = t.ink, modifier = Modifier.size(size * 0.48f))
    }
}

@Composable
private fun ToolRow(title: String, sub: String, icon: ImageVector, go: () -> Unit) {
    val t = avo
    Row(Modifier.fillMaxWidth().clickable(onClick = go).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconDisc(icon)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = t.ink, style = MaterialTheme.typography.titleSmall); Text(sub, color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
    }
}

/** Soft slab tile: icon disc on top, name and a line under it. */
@Composable
fun Tile(label: String, icon: ImageVector, modifier: Modifier, badge: String? = null, sub: String? = null, onClick: () -> Unit) {
    val t = avo
    Card(modifier.height(132.dp), onClick = onClick, pad = 16.dp) {
        Row { IconDisc(icon); Spacer(Modifier.weight(1f))
            if (badge != null) Text(badge, color = t.accentInk, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clip(CircleShape).background(t.accent).padding(horizontal = 7.dp, vertical = 2.dp)) }
        Spacer(Modifier.weight(1f))
        Text(label, color = t.ink, style = MaterialTheme.typography.titleSmall)
        if (sub != null) Text(sub, color = t.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ConvRow(c: Conversation, onClick: () -> Unit) {
    val t = avo
    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = onClick, pad = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(18.dp * minOf(c.team.size, 4) + 20.dp)) {
                c.team.take(4).forEachIndexed { i, k -> Box(Modifier.padding(start = 18.dp * i)) { AgentFace(k, 34.dp) } }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, color = t.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val st = when { c.kind == "work" -> "작업방"; c.kind == "chat" -> "대화"; c.status == "running" -> "진행 중"; c.status == "stopped" -> "중단됨"; c.status == "done" -> "결론 남"; else -> c.status }
                Text("$st · ${ago(c.updated_at)}", color = t.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (c.favorite) Icon(Icons.Rounded.Star, "즐겨찾기", tint = t.accent, modifier = Modifier.size(18.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
        }
    }
}

/** Cyber: a HUD ring with four ticks that slowly turns around the orb. */
@Composable
fun HudRing(t: AvoTheme, size: androidx.compose.ui.unit.Dp) {
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "hud")
    val a by inf.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(24000, easing = androidx.compose.animation.core.LinearEasing)), label = "a")
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        drawCircle(t.rule2, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
        rotate(a) {
            for (i in 0 until 4) drawArc(t.accent, i * 90f - 2f, 4f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(6f))
            drawArc(t.accent.copy(alpha = 0.4f), 20f, 50f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
        }
    }
}

@Composable
fun Modifier.spin(): Modifier {
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
    val a by inf.animateFloat(0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(8000, easing = androidx.compose.animation.core.LinearEasing)), label = "a")
    return this.then(Modifier.graphicsLayer { rotationZ = a })
}

@Composable
fun InboxScreen(nav: Navigator) {
    val t = avo
    val list by Prefs.inbox.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { Prefs.readAll() }
    Screen("알림", onBack = { nav.back() }, actions = { if (list.isNotEmpty()) TextButton({ Prefs.clearInbox() }) { Text("모두 지우기", color = t.ink2) } }) {
        if (list.isEmpty()) Empty("알림이 없어요", "토론이 끝나거나 확인이 필요하면 여기에 쌓여요.")
        list.forEach { n ->
            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = n.conv?.let { id -> { nav.go(if (n.kind == "done") Route.Result(id) else Route.Debate(id)) } }, pad = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(when (n.kind) { "done" -> t.ok; "failed" -> t.err; else -> t.warn }))
                    Text("  ${n.title}", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(ago(java.time.Instant.ofEpochMilli(n.at).atOffset(java.time.ZoneOffset.UTC).toString()), color = t.muted, style = MaterialTheme.typography.labelSmall)
                }
                Text(n.text, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
