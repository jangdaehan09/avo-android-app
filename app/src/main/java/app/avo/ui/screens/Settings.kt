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
private fun SyncOnLeave() = DisposableEffect(Unit) { onDispose { if (Supa.signedIn.value) Runs.scope.launch { runCatching { Supa.pushSettings() } } } }

@Composable
private fun Toggle(title: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) {
    val t = avo
    Row2(title, sub, onClick = { onChange(!value) }, trailing = {
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.accentInk, uncheckedTrackColor = t.wash2, uncheckedBorderColor = t.rule2))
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
    Screen("설정", onBack = { nav.back() }) {
        SectionLabel("모양")
        Card(Modifier.fillMaxWidth()) {
            Row2("테마", resolveTheme(Prefs.theme.value).name, onClick = { nav.go(Route.Themes) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
            Divider()
            Row2("테마 스튜디오", "내 색과 모서리로 만들기", onClick = { nav.go(Route.Studio) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
            Divider()
            Toggle("배경 효과", "눈, 낙엽, 균열 같은 테마 효과", fx) { Prefs.setEffects(it) }
            if (fx) Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("은은하게", "보통", "가득").forEachIndexed { i, s -> Chip(s, lvl == i, { Prefs.setEffectLevel(i) }) }
            }
            Divider()
            Toggle("움직임 줄이기", "화면 전환과 효과를 최소로", reduce) { Prefs.setReduce(it) }
            Divider()
            Toggle("진동", "버튼을 누를 때 살짝", hap) { Prefs.setHaptics(it) }
            Divider()
            Text("글자 크기 · ${(scale * 100).toInt()}%", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
            Slider(scale, { Prefs.setTextScale((it * 20).toInt() / 20f) }, valueRange = 0.85f..1.3f,
                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2))
        }
        SectionLabel("토론")
        Card(Modifier.fillMaxWidth()) {
            Text("기본 라운드 · $rounds", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Slider(rounds.toFloat(), { rounds = it.toInt(); Prefs.defaultRounds = rounds }, valueRange = 1f..5f, steps = 3,
                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2))
            Text("응답 대기 · ${wait}초", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text("이 시간 안에 답이 없으면 실제 오류를 보여 주고 교체 후보를 제안해요. 바꾸는 건 승인할 때만.", color = t.muted, style = MaterialTheme.typography.bodySmall)
            Slider(wait.toFloat(), { wait = (it / 5).toInt() * 5; Prefs.waitSeconds = wait }, valueRange = 15f..120f,
                colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2))
            Divider()
            Row2("ASTRA 두뇌", Prefs.astraBrain?.let { Agents.get(it)?.name } ?: "자동 (참여 AI 중 API로 연결된 첫 AI)", onClick = { nav.go(Route.Agents) })
        }
        SectionLabel("도구")
        Card(Modifier.fillMaxWidth()) {
            Row2("도구", "웹 검색, 이미지, 파일, 미리보기", onClick = { nav.go(Route.Tools) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
        }
        SectionLabel("비용")
        Card(Modifier.fillMaxWidth()) {
            Row2("사용량과 월 한도", "${"%,d".format(Prefs.monthlyCapKrw)}원", onClick = { nav.go(Route.Usage) }, trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = t.muted) })
        }
        SectionLabel("계정")
        Card(Modifier.fillMaxWidth()) {
            Row2("이메일", Secrets.email ?: "-")
            Divider()
            Row2("로그아웃", onClick = { askOut = true })
            Divider()
            Row2("계정 삭제", "토론, 기억, 프로젝트가 모두 지워져요", onClick = { askDel = 1 })
        }
        if (err != null) Box(Modifier.padding(top = 10.dp)) { ErrorNote(err!!) }
        SectionLabel("정보")
        Text("a:vo ${BuildConfig.VERSION_NAME} · AI 키는 이 폰에만 저장돼요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(28.dp))
    }
    if (askOut) Confirm("로그아웃할까요?", "AI 키는 이 폰에 남아요.", "로그아웃", { askOut = false; scope.launch { Supa.signOut(); nav.reset(Route.Login) } }, { askOut = false })
    if (askDel == 1) Confirm("계정을 삭제할까요?", "모든 토론, 기억, 프로젝트와 이 폰의 AI 키가 지워져요. 되돌릴 수 없어요.", "계속", { askDel = 2 }, { askDel = 0 }, danger = true)
    if (askDel == 2) Confirm("정말 삭제할까요?", "마지막 확인이에요.", "영구 삭제", {
        askDel = 0
        scope.launch { runCatching { Supa.deleteAccount() }.onSuccess { nav.reset(Route.Login) }.onFailure { err = errText(it) } }
    }, { askDel = 0 }, danger = true)
}

@Composable
fun ThemesScreen(nav: Navigator) {
    SyncOnLeave()
    Screen("테마", onBack = { nav.back() }) {
        val t = avo
        Text("테마마다 배경 효과, 글꼴, 버튼과 카드 모양이 달라요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        ThemeGrid()
        SectionLabel("나만의")
        val cur by Prefs.theme.collectAsStateWithLifecycle()
        Card(Modifier.fillMaxWidth(), onClick = { Prefs.setTheme("studio"); nav.go(Route.Studio) }, tint = if (cur == "studio") t.accent.copy(alpha = 0.12f) else null) {
            Text("스튜디오 테마", color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text("바탕 테마를 고르고 색, 모서리, 효과를 바꿔요.", color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(24.dp))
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
    LaunchedEffect(Unit) { Prefs.setTheme("studio") }
    fun apply() { Prefs.studioBase = base; Prefs.studioAccent = accent; Prefs.studioRadius = radius; Prefs.studioEffect = effect; Prefs.bumpStudio() }
    Screen("테마 스튜디오", onBack = { nav.back() }) {
        val t = avo
        SectionLabel("바탕")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            THEMES.forEach { th -> Chip(th.name, base == th.id, { base = th.id; apply() }) }
        }
        SectionLabel("강조색")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SWATCHES.forEach { c -> Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c)).border(if (c == accent) 3.dp else 1.dp, if (c == accent) t.ink else t.rule2, CircleShape).clickable { accent = c; apply() }) }
        }
        SectionLabel("모서리 · ${radius}")
        Slider(radius.toFloat(), { radius = it.toInt(); apply() }, valueRange = 0f..32f,
            colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2))
        SectionLabel("배경 효과")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            mapOf("None" to "없음", "Sheen" to "광택", "Dust" to "먼지", "Stars" to "별", "Snow" to "눈", "Petals" to "꽃잎", "Leaves" to "낙엽",
                "Green" to "풀과 반딧불", "Grid" to "그리드", "Glints" to "반짝임", "Cracks" to "균열", "Sun" to "햇살", "Eyes" to "눈빛").forEach { (k, v) ->
                Chip(v, effect == k, { effect = k; apply() })
            }
        }
        SectionLabel("미리보기")
        Card(Modifier.fillMaxWidth()) {
            Text("ASTRA 결론", color = t.accent, style = MaterialTheme.typography.labelLarge)
            Text("이렇게 보여요. 버튼과 카드 모양도 바뀌어요.", color = t.ink, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("강조", {}, kind = Kind.Accent); Btn("기본", {}); Btn("조용히", {}, kind = Kind.Quiet) }
        }
        Spacer(Modifier.height(24.dp))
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
    LaunchedEffect(Unit) { runCatching { rows = Supa.usageThisMonth() }.onFailure { err = errText(it); rows = emptyList() } }
    Screen("사용량", onBack = { nav.back() }) {
        val total = rows?.sumOf { it.cost_krw } ?: 0.0
        Card(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text("이번 달 (추정)", color = t.muted, style = MaterialTheme.typography.labelSmall)
            Text("${"%,.0f".format(total)}원", color = t.ink, style = MaterialTheme.typography.displaySmall)
            LinearProgressIndicator({ (total / cap).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 10.dp),
                color = if (total > cap * 0.8) t.err else t.accent, trackColor = t.rule)
            Text("한도 ${"%,d".format(cap)}원 · 실제 청구는 각 회사 콘솔에서 확인하세요", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        if (err != null) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err!!) }
        SectionLabel("월 한도 · ${"%,d".format(cap)}원")
        Slider(cap.toFloat(), { cap = (it / 5000).toInt() * 5000; Prefs.monthlyCapKrw = cap }, valueRange = 5000f..300000f,
            colors = SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2))
        Toggle("시작 전 비용 확인", "토론 전에 예상 비용을 묻고 승인받아요", confirm) { confirm = it; Prefs.confirmPaid = it }
        SectionLabel("AI별")
        rows?.groupBy { it.agent_key }?.toList()?.sortedByDescending { (_, l) -> l.sumOf { it.cost_krw } }?.forEach { (k, l) ->
            Row2(if (k == "astra") "ASTRA 결론" else Agents.get(k)?.name ?: k, "${l.size}회 · 토큰 ${"%,d".format(l.sumOf { it.input_tokens + it.output_tokens })}",
                leading = { AgentFace(k, 30.dp) }, trailing = { Text("${"%,.0f".format(l.sumOf { it.cost_krw })}원", color = t.ink) })
        }
        if (rows?.isEmpty() == true) Text("이번 달 사용 기록이 없어요.", color = t.muted)
        Spacer(Modifier.height(24.dp))
    }
}

/** The Full Scale show, the same page as the prototype, run inside a WebView. It enters right away and closes itself after its exit animation. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FullScaleScreen(nav: Navigator) {
    val theme = Prefs.theme.collectAsStateWithLifecycle().value
    var web by remember { mutableStateOf<WebView?>(null) }
    BackHandler { web?.evaluateJavascript("try{exitFS()}catch(e){AvoHost.exit()}", null) }
    AndroidView(factory = { ctx ->
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            setBackgroundColor(android.graphics.Color.BLACK)
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                    android.util.Log.d("AvoFS", "${m.messageLevel()} ${m.sourceId()}:${m.lineNumber()} ${m.message()}"); return true
                }
            }
            addJavascriptInterface(object {
                @JavascriptInterface fun exit() { post { nav.back() } }
            }, "AvoHost")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript("""
                        (function(){
                          var h=document.getElementById('home'); if(h) h.setAttribute('data-theme','$theme');
                          var ex=window.exitFS;
                          window.exitFS=function(){ ex(); setTimeout(function(){ AvoHost.exit(); }, 2150); };
                          var b=document.getElementById('exitBtn'); if(b) b.onclick=window.exitFS;
                          setTimeout(function(){ try{ enter(); }catch(e){} }, 500);
                        })();
                    """.trimIndent(), null)
                }
            }
            loadUrl("file:///android_asset/fs/index.html")
            web = this
        }
    }, modifier = Modifier.fillMaxSize().systemBarsPadding(), onRelease = { it.destroy() })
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
    Screen("도구", onBack = { nav.back() }) {
        Text("ASTRA와 AI들이 작업방과 토론에서 쓸 수 있는 도구예요. 돈이 드는 도구는 처음엔 매번 물어봐요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        tools.forEach { (id, name, sub) ->
            val cur = remember(rev) { Prefs.tool(id) }
            Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text(name, color = if (cur == "off") t.muted else t.ink, style = MaterialTheme.typography.titleSmall)
                Text(sub, color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("allow" to "허용", "ask" to "매번 묻기", "off" to "끄기").forEach { (k, l) ->
                        if (!(k == "ask" && (id == "files" || id == "run"))) Chip(l, cur == k, { Prefs.setTool(id, k) })
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
