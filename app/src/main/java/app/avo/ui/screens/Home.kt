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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.avo.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import java.time.LocalTime

@Composable
fun HomeScreen(nav: Navigator) {
    val t = avo
    var recent by remember { mutableStateOf<List<Conversation>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val ready = remember(nav.stack.size) { Agents.ALL.filter { Agents.isReady(it.key) } }
    LaunchedEffect(reload) {
        err = null
        runCatching { Supa.conversations(limit = 6) }.onSuccess { recent = it }
            .onFailure { e -> err = (e as? HttpError)?.let { "${it.short()} · ${it.detail()}" } ?: e.message; recent = recent ?: emptyList() }
    }
    val notifAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        // Asked once, so a finished or stuck debate can tell you while the app is closed.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !Prefs.askedNotif && Supa.signedIn.value) { Prefs.askedNotif = true; notifAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
    }
    val hi = when (LocalTime.now().hour) { in 5..10 -> "좋은 아침이에요"; in 11..16 -> "좋은 오후예요"; in 17..21 -> "좋은 저녁이에요"; else -> "늦은 시간이네요" }
    Screen(null) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_mark), "a:vo", Modifier.height(24.dp), colorFilter = if (t.dark) null else ColorFilter.tint(t.ink))
            Spacer(Modifier.weight(1f))
            IconButton({ nav.go(Route.Voice) }) { Icon(Icons.Rounded.Mic, "음성", tint = t.ink) }
            IconButton({ nav.go(Route.History) }) { Icon(Icons.Rounded.Search, "검색", tint = t.ink) }
            val unread by Prefs.unread.collectAsStateWithLifecycle()
            IconButton({ nav.go(Route.Inbox) }) {
                BadgedBox(badge = { if (unread > 0) Badge(containerColor = t.accent, contentColor = t.accentInk) { Text("$unread") } }) {
                    Icon(Icons.Rounded.NotificationsNone, "알림", tint = t.ink)
                }
            }
            IconButton({ nav.go(Route.Settings) }) { Icon(t.settingsIcon(), "설정", tint = t.ink, modifier = if (t.id == "cyber") Modifier.spin() else Modifier) }
        }
        val say = @Composable { center: Boolean ->
            Column(horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start) {
                Text(hi, color = t.muted, style = MaterialTheme.typography.labelMedium)
                Text("오늘은 무엇을\n토론할까요?", color = t.ink, style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(top = 4.dp),
                    textAlign = if (center) androidx.compose.ui.text.style.TextAlign.Center else null)
            }
        }
        when (t.hero) {
            HeroLayout.Center -> Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clickable { nav.go(Route.FullScale) }, contentAlignment = Alignment.Center) {
                    if (t.id == "cyber") HudRing(t, 214.dp)
                    Orb(184.dp)
                }
                Spacer(Modifier.height(10.dp)); say(true)
            }
            HeroLayout.Beside -> Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable { nav.go(Route.FullScale) }) { Orb(96.dp) }
                Spacer(Modifier.width(14.dp)); Box(Modifier.weight(1f)) { say(false) }
            }
            HeroLayout.TextLeft -> Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) { say(false) }
                Box(Modifier.clickable { nav.go(Route.FullScale) }) { Orb(112.dp) }
            }
        }
        if (ready.isEmpty()) Card(Modifier.padding(top = 18.dp).fillMaxWidth(), onClick = { nav.go(Route.Agents) }, tint = t.accent.copy(alpha = 0.12f)) {
            Text("아직 연결된 AI가 없어요", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text("API 키나 초대 프롬프트로 AI를 하나 이상 연결해야 토론할 수 있어요. 눌러서 연결하기", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        val acts = listOf(
            Triple("작업방", Icons.Rounded.Groups) { nav.go(Route.NewWork) },
            Triple("1:1 대화", Icons.Rounded.ChatBubbleOutline) { nav.go(Route.NewChat) },
            Triple("AI", Icons.Rounded.Hub) { nav.go(Route.Agents) },
            Triple("프로젝트", Icons.Rounded.FolderOpen) { nav.go(Route.Projects) },
            Triple("기억", Icons.Rounded.Psychology) { nav.go(Route.Memory) },
            Triple("기록", Icons.Rounded.History) { nav.go(Route.History) },
        )
        when (t.actions) {
            ActionLayout.Tiles -> {
                Btn("새 토론 시작", { nav.go(Route.NewDebate()) }, Modifier.fillMaxWidth().padding(top = 18.dp), kind = Kind.Accent, icon = Icons.Rounded.Forum)
                acts.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (l, i, go) -> Tile(l, i, Modifier.weight(1f), badge = if (l == "AI") ready.size.takeIf { it > 0 }?.toString() else null, onClick = go) }
                    }
                }
            }
            ActionLayout.List -> Card(Modifier.fillMaxWidth().padding(top = 18.dp), pad = 0.dp) {
                Row(Modifier.fillMaxWidth().clickable { nav.go(Route.NewDebate()) }.background(t.accent).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Forum, null, tint = t.accentInk); Text("  새 토론 시작", color = t.accentInk, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.ChevronRight, null, tint = t.accentInk)
                }
                acts.forEach { (l, i, go) ->
                    Divider()
                    Row(Modifier.fillMaxWidth().clickable(onClick = go).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(i, null, tint = t.accent, modifier = Modifier.size(20.dp)); Text("  $l", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
                    }
                }
            }
            ActionLayout.WideFirst -> {
                Card(Modifier.fillMaxWidth().padding(top = 18.dp).height(96.dp), onClick = { nav.go(Route.NewDebate()) }, tint = t.accent) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Forum, null, tint = t.accentInk, modifier = Modifier.size(28.dp))
                        Column(Modifier.padding(start = 14.dp)) { Text("새 토론 시작", color = t.accentInk, style = MaterialTheme.typography.titleMedium)
                            Text("주제를 던지면 ASTRA가 진행해요", color = t.accentInk.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall) }
                    }
                }
                acts.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (l, i, go) -> Tile(l, i, Modifier.weight(1f), badge = if (l == "AI") ready.size.takeIf { it > 0 }?.toString() else null, onClick = go) }
                    }
                }
            }
        }
        if (ready.isNotEmpty()) {
            SectionLabel("연결된 AI")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ready.forEach { a -> Column(Modifier.clickable { nav.go(Route.Agent(a.key)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    AgentFace(a.key, 48.dp, ring = true); Text(a.name, color = t.ink2, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                } }
            }
        }
        SectionLabel("최근")
        when {
            err != null && recent.isNullOrEmpty() -> ErrorNote(err!!) { reload++ }
            recent == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.accent, trackColor = t.rule)
            recent!!.isEmpty() -> Empty("아직 토론이 없어요", "첫 주제를 던져 보세요. ASTRA가 진행할게요.")
            else -> recent!!.forEach { c -> ConvRow(c) { nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.kind == "work") Route.Work(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id)) } }
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun Tile(label: String, icon: ImageVector, modifier: Modifier, badge: String? = null, onClick: () -> Unit) {
    val t = avo
    Card(modifier.height(86.dp), onClick = onClick, pad = 12.dp) {
        Row { Icon(icon, null, tint = t.accent, modifier = Modifier.size(22.dp)); Spacer(Modifier.weight(1f))
            if (badge != null) Text(badge, color = t.accentInk, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clip(CircleShape).background(t.accent).padding(horizontal = 7.dp, vertical = 2.dp)) }
        Spacer(Modifier.weight(1f))
        Text(label, color = t.ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun ConvRow(c: Conversation, onClick: () -> Unit) {
    val t = avo
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onClick, pad = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(18.dp * minOf(c.team.size, 4) + 18.dp)) {
                c.team.take(4).forEachIndexed { i, k -> Box(Modifier.padding(start = 18.dp * i)) { AgentFace(k, 32.dp) } }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, color = t.ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val st = when (c.status) { "running" -> "진행 중"; "stopped" -> "중단됨"; "done" -> if (c.kind == "chat") "대화" else "결론 남"; else -> c.status }
                Text("$st · ${ago(c.updated_at)}", color = t.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (c.favorite) Icon(Icons.Rounded.Star, "즐겨찾기", tint = t.accent, modifier = Modifier.size(18.dp))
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
