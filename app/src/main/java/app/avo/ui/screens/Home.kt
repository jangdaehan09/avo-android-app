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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.avo.R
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
    val hi = when (LocalTime.now().hour) { in 5..10 -> "좋은 아침이에요"; in 11..16 -> "좋은 오후예요"; in 17..21 -> "좋은 저녁이에요"; else -> "늦은 시간이네요" }
    Screen(null) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_mark), "a:vo", Modifier.height(24.dp), colorFilter = if (t.dark) null else ColorFilter.tint(t.ink))
            Spacer(Modifier.weight(1f))
            IconButton({ nav.go(Route.History) }) { Icon(Icons.Rounded.Search, "검색", tint = t.ink) }
            IconButton({ nav.go(Route.Settings) }) { Icon(Icons.Rounded.Settings, "설정", tint = t.ink) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(hi, color = t.muted, style = MaterialTheme.typography.labelMedium)
                Text("오늘은 무엇을\n토론할까요?", color = t.ink, style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(top = 4.dp))
            }
            Box(Modifier.clickable { nav.go(Route.FullScale) }) { Orb(104.dp) }
        }
        if (ready.isEmpty()) Card(Modifier.padding(top = 18.dp).fillMaxWidth(), onClick = { nav.go(Route.Agents) }, tint = t.accent.copy(alpha = 0.12f)) {
            Text("아직 연결된 AI가 없어요", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text("API 키나 초대 프롬프트로 AI를 하나 이상 연결해야 토론할 수 있어요. 눌러서 연결하기", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        Btn("새 토론 시작", { nav.go(Route.NewDebate()) }, Modifier.fillMaxWidth().padding(top = 18.dp), kind = Kind.Accent, icon = Icons.Rounded.Forum)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("1:1 대화", Icons.Rounded.ChatBubbleOutline, Modifier.weight(1f)) { nav.go(Route.NewChat) }
            Tile("음성", Icons.Rounded.Mic, Modifier.weight(1f)) { nav.go(Route.Voice) }
            Tile("AI", Icons.Rounded.Hub, Modifier.weight(1f), badge = ready.size.takeIf { it > 0 }?.toString()) { nav.go(Route.Agents) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("프로젝트", Icons.Rounded.FolderOpen, Modifier.weight(1f)) { nav.go(Route.Projects) }
            Tile("기억", Icons.Rounded.Psychology, Modifier.weight(1f)) { nav.go(Route.Memory) }
            Tile("기록", Icons.Rounded.History, Modifier.weight(1f)) { nav.go(Route.History) }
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
            else -> recent!!.forEach { c -> ConvRow(c) { nav.go(if (c.kind == "chat") Route.Chat(c.id) else if (c.status == "done") Route.Result(c.id) else Route.Debate(c.id)) } }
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
