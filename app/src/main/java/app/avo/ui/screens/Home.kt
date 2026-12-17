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
    val hi = when (LocalTime.now().hour) { in 5..10 -> "좋은 아침이에요"; in 11..16 -> "좋은 오후예요"; in 17..21 -> "좋은 저녁이에요"; else -> "늦은 시간이네요" }
    val name = Secrets.email?.substringBefore('@')?.take(12)

    /** The ask bar hands the request to a quick work room, where ASTRA picks the AI that fits. */
    fun ask(q: String) = scope.launch {
        runCatching {
            val room = Supa.conversations(kind = "work", limit = 30).firstOrNull { it.title == "빠른 질문" }
                ?: Supa.newConversation(Conversation(kind = "work", title = "빠른 질문", team = Agents.ALL.map { it.key }.filter { Secrets.apiKey(it) != null }, rounds = 1, status = "done"))
            nav.go(Route.Work(room.id, q))
        }.onFailure { err = errText(it) }
    }

    if (t.id == "graphite") { DashHome(nav, { q -> ask(q) }, ready, recent, err, unread) { reload++ }; return }

    Screen(null, tab = Tab.Home, nav = nav, bottom = {
        AskBar("ASTRA에게 무엇이든 물어보세요", ::ask, { nav.go(Route.Voice) }, Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp))
    }) {
        // greeting row
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).buttonMaterial(t, CircleShape, false).clip(CircleShape), contentAlignment = Alignment.Center) {
                Text((name ?: "a").take(1).uppercase(), color = t.buttonInk(false), style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (name != null) "$hi, $name" else hi, color = t.ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("오늘은 어떤 일을 맡길까요?", color = t.muted, style = MaterialTheme.typography.bodySmall)
            }
            GlassIcon(Icons.Rounded.NotificationsNone, "알림", { nav.go(Route.Inbox) }, badge = unread)
        }

        // hero: ASTRA core in its HUD; where it sits depends on the theme
        val heroShape = RoundedCornerShape(32.dp)
        val status = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (ready.isNotEmpty()) t.ok else t.warn))
                Text("  ASTRA · ${if (ready.isNotEmpty()) "대기 중" else "AI 연결 필요"}", color = t.ink2, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp))
            }
        }
        val start = @Composable {
            Row(Modifier.themePrimary(t).buttonMaterial(t, RoundedCornerShape(50), false).clip(RoundedCornerShape(50)).themePrimaryInner(t).clickable { nav.go(Route.NewDebate()) }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("토론 시작", color = t.buttonInk(false), style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = t.buttonInk(false), modifier = Modifier.padding(start = 6.dp).size(16.dp))
            }
        }
        val headline = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp, lineHeight = 36.sp)
        val hero = Modifier.fillMaxWidth().padding(top = 20.dp).themeCard(t).cardMaterial(t, heroShape, 20.dp).clip(heroShape)
            .background(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.16f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(820f, 300f), radius = 700f))
            .clickable { nav.go(Route.FullScale) }
        when (t.hero) {
            HeroLayout.Center -> Column(hero.padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                status(); Orb(220.dp)
                Text("여러 AI를 한 팀으로", color = t.ink, style = headline.copy(fontSize = 26.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(14.dp)); start()
            }
            HeroLayout.Beside -> Row(hero.height(200.dp).padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.offset(x = (-34).dp)) { Orb(210.dp) }
                Column(Modifier.offset(x = (-34).dp)) { status(); Text("여러 AI를\n한 팀으로", color = t.ink, style = headline.copy(fontSize = 26.sp, lineHeight = 32.sp), modifier = Modifier.padding(vertical = 10.dp)); start() }
            }
            HeroLayout.TextLeft -> Box(hero.height(236.dp)) {
                Box(Modifier.align(Alignment.CenterEnd).offset(x = 58.dp)) { Orb(240.dp) }
                Column(Modifier.fillMaxHeight().padding(22.dp).fillMaxWidth(0.6f)) {
                    status(); Text("여러 AI를\n한 팀으로", color = t.ink, style = headline, modifier = Modifier.padding(top = 14.dp))
                    Spacer(Modifier.weight(1f)); start()
                }
            }
        }
        if (ready.isEmpty()) Card(Modifier.fillMaxWidth().padding(top = 14.dp), onClick = { nav.go(Route.Agents) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Link, null, tint = t.accent)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("AI를 연결해 주세요", color = t.ink, style = MaterialTheme.typography.titleSmall)
                    Text("API 키 또는 초대 링크·프롬프트로 연결해요", color = t.muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
            }
        }

        // tools
        SectionLabel("도구", more = "모두 보기", onMore = { nav.go(Route.Tools) })
        val tools = listOf(
            Triple("작업방", "AI들에게 일 맡기기", Icons.Rounded.Groups) to { nav.go(Route.NewWork) },
            Triple("토론", "여럿이 다투고 결론", Icons.Rounded.Forum) to { nav.go(Route.NewDebate()) },
            Triple("1:1 대화", "한 AI와 깊게", Icons.Rounded.ChatBubbleOutline) to { nav.go(Route.NewChat) },
            Triple("음성", "말로 묻고 듣기", Icons.Rounded.GraphicEq) to { nav.go(Route.Voice) },
        )
        when (t.actions) {
            ActionLayout.List -> Card(Modifier.fillMaxWidth(), pad = 6.dp) {
                tools.forEachIndexed { i, (m, go) -> if (i > 0) Divider(); ToolRow(m.first, m.second, m.third, go) }
            }
            else -> tools.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { (m, go) -> Tile(m.first, m.third, Modifier.weight(1f), sub = m.second, onClick = go) }
                }
            }
        }

        // explore: quick asks
        SectionLabel("탐색")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("이미지 만들어줘", "간단한 게임 만들어줘", "오늘 뉴스 정리", "코드 리뷰해줘", "기획서 초안").forEach { q ->
                Chip(q, false, { nav.go(Route.NewWork) })
            }
        }
        Card(Modifier.fillMaxWidth().padding(top = 14.dp), onClick = { nav.go(Route.Projects) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(Icons.Rounded.FolderOpen)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("프로젝트와 기억", color = t.ink, style = MaterialTheme.typography.titleSmall)
                    Text("토론과 결론을 주제별로 모아 두세요", color = t.muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
            }
            Divider()
            Row(Modifier.fillMaxWidth().clickable { nav.go(Route.Memory) }.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconDisc(Icons.Rounded.Psychology)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("기억", color = t.ink, style = MaterialTheme.typography.titleSmall)
                    Text("ASTRA가 기억할 나에 대한 것들", color = t.muted, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
            }
        }

        if (ready.isNotEmpty()) {
            SectionLabel("연결된 AI", more = "관리", onMore = { nav.go(Route.Agents) })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ready.forEach { a -> Column(Modifier.clickable { nav.go(Route.Agent(a.key)) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    AgentFace(a.key, 54.dp, ring = true); Text(a.name, color = t.ink2, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                } }
            }
        }

        SectionLabel("최근", more = "전체", onMore = { nav.go(Route.History) })
        when {
            err != null && recent.isNullOrEmpty() -> ErrorNote(err!!) { reload++ }
            recent == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.accent, trackColor = t.rule)
            recent!!.isEmpty() -> Text("아직 기록이 없어요. 위에서 첫 일을 맡겨 보세요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
            else -> recent!!.forEach { c -> ConvRow(c) { nav.go(convRoute(c)) } }
        }
        Spacer(Modifier.height(20.dp))
    }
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
