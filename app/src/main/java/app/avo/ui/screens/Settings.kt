package app.avo.ui.screens

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.BuildConfig
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.launch

/** Saves settings to the account when leaving a settings screen. */
@Composable
internal fun SyncOnLeave() = DisposableEffect(Unit) { onDispose { if (Supa.signedIn.value) Runs.scope.launch { runCatching { Supa.pushSettings() } } } }

@Composable
private fun Toggle(title: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) {
    val t = avo
    Row2(title, sub, onClick = { onChange(!value) }, trailing = {
        GlassSwitch(value, onChange)
    })
}

@Composable
fun SettingsScreen(nav: Navigator) {
    SyncOnLeave()
    val t = avo
    val scope = rememberCoroutineScope()
    val fx by Prefs.effects.collectAsStateWithLifecycle()
    val lvl by Prefs.effectLevel.collectAsStateWithLifecycle()
    val reduce by Prefs.reduceMotion.collectAsStateWithLifecycle()
    val hap by Prefs.haptics.collectAsStateWithLifecycle()
    val scale by Prefs.textScale.collectAsStateWithLifecycle()
    var rounds by remember { mutableIntStateOf(Prefs.defaultRounds) }
    var wait by remember { mutableIntStateOf(Prefs.waitSeconds) }
    var askOut by remember { mutableStateOf(false) }
    var askDel by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }
    GlassStage {
    Screen("설정", onBack = { nav.back() }, tab = Tab.Settings, nav = nav, backdrop = { GlassBackdrop() }) {
        SettingsHead(1)
        GlassSection("모양", 2)
        GlassCard(Modifier.fillMaxWidth(), 3, pad = 14.dp) {
            Row2("테마", resolveTheme(Prefs.theme.value).name, onClick = { nav.go(Route.Themes) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
            Divider()
            Row2("테마 스튜디오", "내 색과 모서리로 만들기", onClick = { nav.go(Route.Studio) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
            Divider()
            Toggle("배경 효과", "눈, 낙엽, 균열 같은 테마 효과", fx) { Prefs.setEffects(it) }
            if (fx) Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("은은하게", "보통", "가득").forEachIndexed { i, s -> GlassChip(s, lvl == i, { Prefs.setEffectLevel(i) }) }
            }
            Divider()
            Toggle("움직임 줄이기", "화면 전환과 효과를 최소로", reduce) { Prefs.setReduce(it) }
            Divider()
            Toggle("진동", "버튼을 누를 때 살짝", hap) { Prefs.setHaptics(it) }
            Divider()
            Text("글자 크기 · ${kotlin.math.round(scale * 100).toInt()}%", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            Slider(scale, { Prefs.setTextScale(kotlin.math.round(it * 20) / 20f) }, valueRange = 0.85f..1.3f,
                colors = glassSliderColors())
        }
        GlassSection("토론", 4)
        GlassCard(Modifier.fillMaxWidth(), 5, pad = 14.dp) {
            Text("기본 라운드 · $rounds", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Slider(rounds.toFloat(), { rounds = kotlin.math.round(it).toInt(); Prefs.defaultRounds = rounds }, valueRange = 1f..5f, steps = 3,
                colors = glassSliderColors())
            Text("응답 대기 · ${wait}초", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text("이 시간 안에 답이 없으면 실제 오류를 보여 주고 교체 후보를 제안해요. 바꾸는 건 승인할 때만.", color = t.muted, style = MaterialTheme.typography.bodySmall)
            Slider(wait.toFloat(), { wait = kotlin.math.round(it / 5).toInt() * 5; Prefs.waitSeconds = wait }, valueRange = 15f..120f,
                colors = glassSliderColors())
            Divider()
            Row2("ASTRA 두뇌", Prefs.astraBrain?.let { Agents.get(it)?.name } ?: "자동 (참여 AI 중 API로 연결된 첫 AI)", onClick = { nav.go(Route.Agents) })
        }
        GlassSection("도구", 6)
        GlassCard(Modifier.fillMaxWidth(), 7, pad = 14.dp) {
            Row2("도구", "웹 검색, 이미지, 파일, 미리보기", onClick = { nav.go(Route.Tools) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
        }
        GlassSection("비용", 8)
        GlassCard(Modifier.fillMaxWidth(), 9, pad = 14.dp) {
            Row2("사용량과 월 한도", "${"%,d".format(Prefs.monthlyCapKrw)}원", onClick = { nav.go(Route.Usage) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
        }
        GlassSection("계정", 10)
        GlassCard(Modifier.fillMaxWidth(), 11, pad = 14.dp) {
            Row2("이메일", Secrets.email ?: "-")
            Divider()
            Row2("로그아웃", onClick = { askOut = true })
            Divider()
            Row2("계정 삭제", "토론, 기억, 프로젝트가 모두 지워져요", onClick = { askDel = 1 })
        }
        if (err != null) Box(Modifier.padding(top = 10.dp)) { ErrorNote(err!!) }
        GlassSection("정보", 12)
        Text("a:vo ${BuildConfig.VERSION_NAME} · AI 키는 이 폰에만 저장돼요.", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.rise(13))
        Spacer(Modifier.height(28.dp))
    }
    }
    if (askOut) Confirm("로그아웃할까요?", "AI 키는 이 폰에 남아요.", "로그아웃", { askOut = false; scope.launch { runCatching { Supa.pushSettings() }; Supa.signOut(); nav.reset(Route.Login) } }, { askOut = false })
    if (askDel == 1) Confirm("계정을 삭제할까요?", "모든 토론, 기억, 프로젝트와 이 폰의 AI 키가 지워져요. 되돌릴 수 없어요.", "계속", { askDel = 2 }, { askDel = 0 }, danger = true)
    if (askDel == 2) Confirm("정말 삭제할까요?", "마지막 확인이에요.", "영구 삭제", {
        askDel = 0
        scope.launch { runCatching { Supa.deleteAccount() }.onSuccess { nav.reset(Route.Login) }.onFailure { err = errText(it) } }
    }, { askDel = 0 }, danger = true)
}

/** Account line at the top of settings: a glass initial disc, the email and the current theme. */
@Composable
private fun SettingsHead(i: Int) {
    val t = avo
    val name = Secrets.email?.substringBefore('@')
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).rise(i), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).glass(CircleShape, i), contentAlignment = Alignment.Center) {
            Text((name ?: "a").take(1).uppercase(), color = t.ink, style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Light))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(name ?: "a:vo", color = t.ink, style = MaterialTheme.typography.titleMedium)
            Text("${resolveTheme(Prefs.theme.value).name} 테마 · ${BuildConfig.VERSION_NAME}", color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ThemesScreen(nav: Navigator) {
    SyncOnLeave()
    GlassStage {
    Screen("테마", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        val t = avo
        Text("테마마다 배경 효과, 글꼴, 버튼과 카드 모양이 달라요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        ThemeGrid()
        GlassSection("나만의", 10)
        val cur by Prefs.theme.collectAsStateWithLifecycle()
        GlassCard(Modifier.fillMaxWidth(), 11, onClick = { Prefs.setTheme("studio"); nav.go(Route.Studio) }, tint = if (cur == "studio") t.accent.copy(alpha = 0.12f) else null) {
            Text("스튜디오 테마", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text("바탕 테마를 고르고 색, 모서리, 효과를 바꿔요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

private val SWATCHES = listOf(0xFFDE8F57, 0xFFE9CA80, 0xFF4F8DF7, 0xFF10A37F, 0xFFE76FA4, 0xFF9A7BF0, 0xFFD94F4F, 0xFF20B8CD, 0xFF7FB23A, 0xFFF2F2F2)

@Composable
fun StudioScreen(nav: Navigator) {
    SyncOnLeave()
    var base by remember { mutableStateOf(Prefs.studioBase) }
    var accent by remember { mutableLongStateOf(Prefs.studioAccent) }
    var radius by remember { mutableIntStateOf(Prefs.studioRadius) }
    var effect by remember { mutableStateOf(Prefs.studioEffect) }
    // opening the studio just to look must not change the theme; the first real change switches to the studio theme
    fun apply() { Prefs.studioBase = base; Prefs.studioAccent = accent; Prefs.studioRadius = radius; Prefs.studioEffect = effect; Prefs.bumpStudio(); if (Prefs.theme.value != "studio") Prefs.setTheme("studio") }
    GlassStage {
    Screen("테마 스튜디오", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        val t = avo
        GlassSection("바탕", 0)
        FlowRow(Modifier.rise(1), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            THEMES.forEach { th -> GlassChip(th.name, base == th.id, { base = th.id; apply() }) }
        }
        GlassSection("강조색", 2)
        FlowRow(Modifier.rise(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SWATCHES.forEach { c -> Box(Modifier.size(44.dp).clip(CircleShape).background(Color(c)).border(if (c == accent) 3.dp else 1.dp, if (c == accent) t.ink else t.rule2, CircleShape).clickable { accent = c; apply() }) }
        }
        GlassSection("모서리 · ${radius}", 4)
        Slider(modifier = Modifier.rise(5), value = radius.toFloat(), onValueChange = { radius = kotlin.math.round(it).toInt(); apply() }, valueRange = 0f..32f,
            colors = glassSliderColors())
        GlassSection("배경 효과", 6)
        FlowRow(Modifier.rise(7), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            mapOf("None" to "없음", "Sheen" to "액체 크롬", "Dust" to "먼지", "Stars" to "별", "Snow" to "눈", "Petals" to "꽃잎", "Leaves" to "낙엽",
                "Green" to "풀과 반딧불", "Grid" to "그리드", "Glints" to "반짝임", "Cracks" to "균열", "Sun" to "햇살", "Eyes" to "눈빛", "Prism" to "프리즘", "Pixel" to "픽셀").forEach { (k, v) ->
                GlassChip(v, effect == k, { effect = k; apply() })
            }
        }
        GlassSection("미리보기", 8)
        // drawn in the studio theme even before the first change, which is when the app switches to it
        val srev by Prefs.studioRev.collectAsStateWithLifecycle()
        val look = remember(srev, base, accent, radius, effect) { resolveTheme("studio") }
        CompositionLocalProvider(LocalAvo provides look) {
        val p = avo
        GlassCard(Modifier.fillMaxWidth(), 9) {
            Text("ASTRA 결론", color = p.accent, style = MaterialTheme.typography.labelLarge)
            Text("이렇게 보여요. 버튼과 카드 모양도 바뀌어요.", color = p.ink, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { GlassBtn("강조", {}, kind = Kind.Accent); GlassBtn("기본", {}); GlassBtn("조용히", {}, kind = Kind.Quiet) }
        }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
fun UsageScreen(nav: Navigator) {
    SyncOnLeave()
    val t = avo
    var rows by remember { mutableStateOf<List<Usage>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var cap by remember { mutableIntStateOf(Prefs.monthlyCapKrw) }
    var confirm by remember { mutableStateOf(Prefs.confirmPaid) }
    var rev by remember { mutableIntStateOf(0) }
    LaunchedEffect(rev) { runCatching { rows = Supa.usageThisMonth(); err = null }.onFailure { err = errText(it); rows = emptyList() } }
    GlassStage {
    Screen("사용량", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        val total = rows?.sumOf { it.cost_krw } ?: 0.0
        GlassCard(Modifier.fillMaxWidth().padding(top = 6.dp), 0, pad = 20.dp) {
            Text("이번 달 (추정)", color = t.muted, style = MaterialTheme.typography.labelSmall)
            Row(verticalAlignment = Alignment.Bottom) {
                Count(total.toInt(), MaterialTheme.typography.displaySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraLight), color = t.ink) { "%,d".format(it) }
                Text(" 원", color = t.ink2, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
            GlassProgress(Modifier.padding(top = 12.dp), frac = (total / cap).toFloat().coerceIn(0f, 1f), color = if (total > cap * 0.8) t.err else null)
            Text("한도 ${"%,d".format(cap)}원 · 실제 청구는 각 회사 콘솔에서 확인하세요", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        if (err != null) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err!!) { rev++ } }
        GlassSection("월 한도 · ${"%,d".format(cap)}원", 1)
        Slider(modifier = Modifier.rise(2), value = cap.toFloat(), onValueChange = { cap = kotlin.math.round(it / 5000).toInt() * 5000; Prefs.monthlyCapKrw = cap }, valueRange = 5000f..300000f,
            colors = glassSliderColors())
        GlassCard(Modifier.fillMaxWidth(), 3, pad = 14.dp) {
            Toggle("시작 전 비용 확인", "토론 전에 예상 비용을 묻고 승인받아요", confirm) { confirm = it; Prefs.confirmPaid = it }
        }
        GlassSection("AI별", 4)
        val byAgent = rows?.groupBy { it.agent_key }?.toList()?.sortedByDescending { (_, l) -> l.sumOf { it.cost_krw } }.orEmpty()
        if (byAgent.isNotEmpty()) GlassCard(Modifier.fillMaxWidth(), 5, pad = 14.dp) { byAgent.forEachIndexed { i, (k, l) ->
            if (i > 0) Divider()
            Row2(if (k == "astra") "ASTRA 결론" else Agents.get(k)?.name ?: k, "${l.size}회 · 토큰 ${"%,d".format(l.sumOf { it.input_tokens + it.output_tokens })}",
                leading = { AgentFace(k, 30.dp) }, trailing = { Text("${"%,.0f".format(l.sumOf { it.cost_krw })}원", color = t.ink) })
        } }
        if (rows?.isEmpty() == true && err == null) Text("이번 달 사용 기록이 없어요.", color = t.muted, modifier = Modifier.rise(5))
        Spacer(Modifier.height(24.dp))
    }
    }
}

/** What ASTRA and the AIs may use while working. "매번 묻기" shows a confirmation before each use. */
@Composable
fun ToolsScreen(nav: Navigator) {
    SyncOnLeave()
    val t = avo
    val rev by Prefs.toolRev.collectAsStateWithLifecycle()
    val connected = Agents.ALL.filter { Secrets.apiKey(it.key) != null }
    fun who(ok: (Provider?) -> Boolean) = connected.filter { ok(Agents.providerFor(it.key)) }.joinToString(", ") { it.name }.ifBlank { "연결된 AI 없음" }
    val tools = listOf(
        Triple("search", "웹 검색", "최신 자료를 찾아 출처와 함께 답해요 · " + who { app.avo.ai.Providers.canSearch(it) }),
        Triple("image", "이미지 만들기", "그림, 로고, 포스터를 만들어요 (장당 약 55원) · " + who { it == Provider.GEMINI || it == Provider.OPENAI || it == Provider.XAI }),
        Triple("files", "파일 만들기", "코드, 문서, 게임을 파일로 받아요 · 추가 비용 없음"),
        Triple("run", "게임·웹 미리보기", "만든 HTML을 앱 안에서 바로 실행해요 · 이 폰에서만 실행"),
    )
    GlassStage {
    Screen("도구", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        Text("ASTRA와 AI들이 작업방과 토론에서 쓸 수 있는 도구예요. 돈이 드는 도구는 처음엔 매번 물어봐요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp).rise(0))
        tools.forEachIndexed { i, (id, name, sub) ->
            val cur = remember(rev) { Prefs.tool(id) }
            GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), 1 + i) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(when (id) { "search" -> Icons.Rounded.TravelExplore; "image" -> Icons.Rounded.Image; "files" -> Icons.Rounded.Description; else -> Icons.Rounded.SportsEsports }, null,
                        tint = if (cur == "off") t.muted else t.ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(name, color = if (cur == "off") t.muted else t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Tag(when (cur) { "allow" -> "허용"; "ask" -> "매번 묻기"; else -> "꺼짐" }, when (cur) { "allow" -> t.ok; "ask" -> t.warn; else -> t.muted })
                }
                Text(sub, color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("allow" to "허용", "ask" to "매번 묻기", "off" to "끄기").forEach { (k, l) ->
                        if (!(k == "ask" && (id == "files" || id == "run"))) GlassChip(l, cur == k, { Prefs.setTool(id, k) })
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}
