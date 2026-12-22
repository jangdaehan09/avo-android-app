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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
private fun Toggle(title: String, sub: String?, value: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onChange: (Boolean) -> Unit) {
    Row2(title, sub, onClick = { onChange(!value) }, leading = icon?.let { { IconTile(it) } }, trailing = {
        GlassSwitch(value, onChange)
    })
}

/** A slider with its label on the left and its current value on the right, and an optional hint under the label. */
@Composable
private fun SliderRow(label: String, value: String, hint: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, slider: @Composable () -> Unit) {
    val t = avo
    Column(Modifier.fillMaxWidth().padding(top = Ds.s3)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon?.let { IconTile(it); Spacer(Modifier.width(Ds.s3)) }
            Column(Modifier.weight(1f).padding(end = Ds.s3)) {
                Text(label, color = t.ink, style = MaterialTheme.typography.titleSmall)
                if (hint != null) Text(hint, color = t.ink2.copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 1.dp))
            }
            ValueText(value)
        }
        slider()
    }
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
        GlassCard(Modifier.fillMaxWidth(), 3, pad = Ds.s4) {
            Row2("테마", resolveTheme(Prefs.theme.value).name, onClick = { nav.go(Route.Themes) }, leading = { IconTile(Icons.Rounded.Palette) }, trailing = { Chevron() })
            Divider()
            Row2("테마 스튜디오", "내 색과 모서리로 만들기", onClick = { nav.go(Route.Studio) }, leading = { IconTile(Icons.Rounded.Brush) }, trailing = { Chevron() })
            Divider()
            Toggle("배경 효과", "눈, 낙엽, 균열 같은 테마 효과", fx, Icons.Rounded.AutoAwesome) { Prefs.setEffects(it) }
            if (fx) Row(Modifier.padding(start = 48.dp, bottom = Ds.s2), horizontalArrangement = Arrangement.spacedBy(Ds.s2)) {
                listOf("은은하게", "보통", "가득").forEachIndexed { i, s -> GlassChip(s, lvl == i, { Prefs.setEffectLevel(i) }) }
            }
            Divider()
            Toggle("움직임 줄이기", "화면 전환과 효과를 최소로", reduce, Icons.Rounded.Animation) { Prefs.setReduce(it) }
            Divider()
            Toggle("진동", "버튼을 누를 때 살짝", hap, Icons.Rounded.Vibration) { Prefs.setHaptics(it) }
            Divider()
            SliderRow("글자 크기", "${kotlin.math.round(scale * 100).toInt()}%", icon = Icons.Rounded.FormatSize) {
                GlassSlider(scale, { Prefs.setTextScale(kotlin.math.round(it * 20) / 20f) }, 0.85f..1.3f)
            }
        }
        GlassSection("토론", 4)
        GlassCard(Modifier.fillMaxWidth(), 5, pad = Ds.s4) {
            SliderRow("기본 라운드", "${rounds}라운드", icon = Icons.Rounded.Forum) {
                GlassSlider(rounds.toFloat(), { rounds = kotlin.math.round(it).toInt(); Prefs.defaultRounds = rounds }, 1f..5f, steps = 3)
            }
            Divider()
            SliderRow("응답 대기", "${wait}초", "이 시간 안에 답이 없으면 실제 오류를 보여 주고 교체 후보를 제안해요. 바꾸는 건 승인할 때만.", Icons.Rounded.HourglassTop) {
                GlassSlider(wait.toFloat(), { wait = kotlin.math.round(it / 5).toInt() * 5; Prefs.waitSeconds = wait }, 15f..120f)
            }
            Divider()
            Row2("ASTRA 두뇌", Prefs.astraBrain?.let { Agents.get(it)?.name } ?: "자동 (참여 AI 중 API로 연결된 첫 AI)", onClick = { nav.go(Route.Agents) },
                leading = { IconTile(Icons.Rounded.Psychology) }, trailing = { Chevron() })
        }
        GlassSection("도구와 비용", 6)
        GlassCard(Modifier.fillMaxWidth(), 7, pad = Ds.s4) {
            Row2("도구", "웹 검색, 이미지, 파일, 미리보기", onClick = { nav.go(Route.Tools) }, leading = { IconTile(Icons.Rounded.Construction) }, trailing = { Chevron() })
            Divider()
            Row2("사용량과 월 한도", "한도 ${"%,d".format(Prefs.monthlyCapKrw)}원", onClick = { nav.go(Route.Usage) }, leading = { IconTile(Icons.Rounded.DataUsage) }, trailing = { Chevron() })
        }
        GlassSection("계정", 10)
        GlassCard(Modifier.fillMaxWidth(), 11, pad = Ds.s4) {
            Row2("이메일", Secrets.email ?: "로그인하지 않음", leading = { IconTile(Icons.Rounded.AlternateEmail) })
            Divider()
            Row2("로그아웃", onClick = { askOut = true }, leading = { IconTile(Icons.AutoMirrored.Rounded.Logout) })
            Divider()
            Row2("계정 삭제", "토론, 기억, 프로젝트가 모두 지워져요", onClick = { askDel = 1 }, leading = { IconTile(Icons.Rounded.DeleteForever, t.err) }, danger = true)
        }
        if (err != null) Box(Modifier.padding(top = Ds.s3)) { ErrorNote(err!!) }
        Text("a:vo ${BuildConfig.VERSION_NAME} · AI 키는 이 폰에만 저장돼요.", color = t.ink2, style = MaterialTheme.typography.bodySmall.legible(),
            modifier = Modifier.fillMaxWidth().padding(top = Ds.s6).rise(13), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
    GlassCard(Modifier.fillMaxWidth().padding(top = Ds.s1), i, pad = Ds.s4) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(Ds.touch).clip(t.keyShape()).background(if (t.dark) Color.White.copy(alpha = 0.08f) else t.ink.copy(alpha = 0.06f))
                .border(Ds.hair, if (t.dark) Color.White.copy(alpha = 0.22f) else t.ink.copy(alpha = 0.18f), t.keyShape()), contentAlignment = Alignment.Center) {
                Text((name ?: "a").take(1).uppercase(), color = t.ink, style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Light))
            }
            Column(Modifier.weight(1f).padding(start = Ds.s3)) {
                Text(name ?: "a:vo", color = t.ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("${resolveTheme(Prefs.theme.value).name} 테마 · ${BuildConfig.VERSION_NAME}", color = t.ink2, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun ThemesScreen(nav: Navigator) {
    SyncOnLeave()
    GlassStage {
    Screen("테마", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        val t = avo
        Lede("테마마다 배경 사진과 효과, 글꼴, 버튼과 카드 모양이 달라요.")
        // the 15th tile is the user's own theme, which also opens the studio
        ThemeGrid(onStudio = { Prefs.setTheme("studio"); nav.go(Route.Studio) })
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
        // the preview leads, so every change below is seen at once; drawn in the studio theme even before the first change, which is when the app switches to it
        val srev by Prefs.studioRev.collectAsStateWithLifecycle()
        val look = remember(srev, base, accent, radius, effect) { resolveTheme("studio") }
        val scale by Prefs.textScale.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalAvo provides look) { MaterialTheme(typography = avoType(look, scale)) {
            val p = avo
            Box(Modifier.fillMaxWidth().padding(top = Ds.s1).rise(0).clip(RoundedCornerShape(Ds.rCard)).background(p.paper)) {
                Image(painterResource(themeById(base).thumb()), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                GlassCard(Modifier.fillMaxWidth().padding(Ds.s4), 0) {
                    Text("ASTRA 결론", color = p.accent, style = MaterialTheme.typography.titleMedium)
                    Text("이렇게 보여요. 버튼과 카드 모양도 바뀌어요.", color = p.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = Ds.s1, bottom = Ds.s3))
                    Row(horizontalArrangement = Arrangement.spacedBy(Ds.s2)) {
                        GlassBtn("주요 버튼", {}, Modifier.weight(1f), kind = Kind.Accent); GlassBtn("보조 버튼", {}, Modifier.weight(1f), kind = Kind.Quiet)
                    }
                }
            }
        } }
        GlassSection("바탕 테마", 1)
        GlassCard(Modifier.fillMaxWidth(), 2, pad = Ds.s3) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Ds.s2)) {
                THEMES.forEach { th -> GlassChip(th.name, base == th.id, { base = th.id; apply() }) }
            }
        }
        GlassSection("강조색", 3)
        GlassCard(Modifier.fillMaxWidth(), 4, pad = Ds.s4) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Ds.s2), verticalArrangement = Arrangement.spacedBy(Ds.s2)) {
                SWATCHES.forEach { c ->
                    val on = c == accent
                    Box(Modifier.size(Ds.touch).clip(CircleShape).clickable { accent = c; apply() }.semantics { selected = on; contentDescription = "강조색" }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (on) 44.dp else 38.dp).clip(CircleShape).background(Color(c)).border(if (on) 2.dp else Ds.hair, if (on) t.ink else t.rule2, CircleShape), contentAlignment = Alignment.Center) {
                            if (on) Icon(Icons.Rounded.Check, null, tint = if (Color(c).luminance() > 0.5f) Color(0xFF111111) else Color.White, modifier = Modifier.size(Ds.icM))
                        }
                    }
                }
            }
            SliderRow("모서리", "${radius}dp") {
                GlassSlider(radius.toFloat(), { radius = kotlin.math.round(it).toInt(); apply() }, 0f..32f)
            }
        }
        GlassSection("배경 효과", 5)
        GlassCard(Modifier.fillMaxWidth(), 6, pad = Ds.s3) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Ds.s2)) {
                EFFECT_NAMES.forEach { (k, v) -> GlassChip(v, effect == k, { effect = k; apply() }) }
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
        GlassCard(Modifier.fillMaxWidth().padding(top = Ds.s1), 0, pad = Ds.s5) {
            Text("이번 달 · 추정", color = t.ink2, style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.Bottom) {
                Count(total.toInt(), MaterialTheme.typography.displaySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraLight), color = t.ink) { "%,d".format(it) }
                Text(" 원", color = t.ink2, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
            GlassProgress(Modifier.padding(top = 12.dp), frac = (total / cap).toFloat().coerceIn(0f, 1f), color = if (total > cap * 0.8) t.err else null)
            Text("한도 ${"%,d".format(cap)}원 중 ${(total / cap * 100).toInt().coerceIn(0, 999)}% · 실제 청구는 각 회사 콘솔에서 확인하세요", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Ds.s2))
        }
        if (err != null) Box(Modifier.padding(top = Ds.s3)) { ErrorNote(err!!) { rev++ } }
        GlassSection("한도", 1)
        GlassCard(Modifier.fillMaxWidth(), 2, pad = Ds.s4) {
            SliderRow("월 한도", "${"%,d".format(cap)}원", "넘기면 토론과 작업을 멈춰요", Icons.Rounded.Savings) {
                GlassSlider(cap.toFloat(), { cap = kotlin.math.round(it / 5000).toInt() * 5000; Prefs.monthlyCapKrw = cap }, 5000f..300000f)
            }
            Divider()
            Toggle("시작 전 비용 확인", "토론 전에 예상 비용을 묻고 승인받아요", confirm, Icons.Rounded.Verified) { confirm = it; Prefs.confirmPaid = it }
        }
        if (err == null) GlassSection("AI별", 4)
        rows?.takeIf { it.isNotEmpty() }?.let { UsageByAgent(it) }
        if (rows?.isEmpty() == true && err == null) Text("이번 달 사용 기록이 없어요.", color = t.ink2, style = MaterialTheme.typography.bodyMedium.legible(), modifier = Modifier.padding(start = Ds.s1).rise(5))
        Spacer(Modifier.height(24.dp))
    }
    }
}

/** This month's cost per AI, the most expensive first. */
@Composable
fun UsageByAgent(rows: List<Usage>) {
    val byAgent = rows.groupBy { it.agent_key }.toList().sortedByDescending { (_, l) -> l.sumOf { it.cost_krw } }
    GlassCard(Modifier.fillMaxWidth(), 5, pad = Ds.s4) { byAgent.forEachIndexed { i, (k, l) ->
        if (i > 0) Divider()
        Row2(if (k == "astra") "ASTRA 결론" else Agents.get(k)?.name ?: k, "${l.size}회 · 토큰 ${"%,d".format(l.sumOf { it.input_tokens + it.output_tokens })}",
            leading = { AgentFace(k, 36.dp) }, trailing = { ValueText("${"%,.0f".format(l.sumOf { it.cost_krw })}원") })
    } }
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
        Lede("ASTRA와 AI들이 작업방과 토론에서 쓸 수 있는 도구예요. 돈이 드는 도구는 처음엔 매번 물어봐요.", Modifier.rise(0))
        tools.forEachIndexed { i, (id, name, sub) ->
            val cur = remember(rev) { Prefs.tool(id) }
            GlassCard(Modifier.fillMaxWidth().padding(top = Ds.cardGap), 1 + i, pad = Ds.s4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(when (id) { "search" -> Icons.Rounded.TravelExplore; "image" -> Icons.Rounded.Image; "files" -> Icons.Rounded.Description; else -> Icons.Rounded.SportsEsports },
                        if (cur == "off") t.muted else null)
                    Text(name, color = if (cur == "off") t.ink2 else t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = Ds.s3))
                    Tag(when (cur) { "allow" -> "허용"; "ask" -> "매번 묻기"; else -> "꺼짐" }, when (cur) { "allow" -> t.ok; "ask" -> t.warn; else -> t.muted })
                }
                Text(sub, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 48.dp, top = Ds.s1, bottom = Ds.s2))
                Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(Ds.s2)) {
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
