package app.avo.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.avo.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.HttpError
import app.avo.data.Prefs
import app.avo.data.Supa
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(nav: Navigator) {
    val t = avo
    var step by remember { mutableIntStateOf(0) }
    // hardware Back steps back through the pages instead of closing the app from page 2 or 3
    androidx.activity.compose.BackHandler(enabled = step > 0) { step-- }
    GlassStage {
    Screen(null, backdrop = { GlassBackdrop() }, bottom = {
        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) GlassBtn("이전", { step-- }, Modifier.weight(1f), kind = Kind.Quiet)
            GlassBtn(if (step < 2) "다음" else "시작하기", {
                if (step < 2) step++ else { Prefs.onboarded = true; nav.reset(if (Supa.signedIn.value) Route.Home else Route.Login) }
            }, Modifier.weight(2f), kind = Kind.Accent)
        }
    }) {
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i ->
                val w by animateDpAsState(if (i == step) 28.dp else 12.dp, spring(dampingRatio = 0.6f, stiffness = 400f), label = "dot")
                Box(Modifier.height(4.dp).width(w).clip(CircleShape).background(if (i <= step) (if (t.isGlass) Silver.hi else t.accent) else t.rule2))
            }
        }
        AnimatedContent(step, label = "onb") { s ->
            Column {
                when (s) {
                    0 -> {
                        Box(Modifier.fillMaxWidth().padding(top = 36.dp).popIn("o0"), contentAlignment = Alignment.Center) { Orb(170.dp) }
                        Image(painterResource(R.drawable.ic_mark), "a:vo", Modifier.padding(top = 28.dp).height(30.dp).popIn("o1", 120),
                            colorFilter = if (t.dark) null else androidx.compose.ui.graphics.ColorFilter.tint(t.ink))
                        Text("여러 AI가 한 방에서 토론하고,\nASTRA가 결론을 정리해요.", style = MaterialTheme.typography.headlineSmall.legible(), color = t.ink, modifier = Modifier.padding(top = 16.dp).popIn("o2", 220))
                        Text("intelligence, in motion.", color = t.ink2, style = MaterialTheme.typography.titleMedium.copy(fontFamily = SerifItalic, fontStyle = FontStyle.Italic).legible(), modifier = Modifier.popIn("o3", 300))
                        Text("GPT, Claude, Gemini, 그록, 딥시크와 직접 만든 AI까지 한 주제로 묶어 보세요.", color = t.ink2, style = MaterialTheme.typography.bodyLarge.legible(), modifier = Modifier.padding(top = 10.dp).popIn("o4", 380))
                    }
                    1 -> {
                        Text("시작 전에 알아둘 것", style = MaterialTheme.typography.headlineSmall.legible(), color = t.ink, modifier = Modifier.padding(top = 36.dp).popIn("t1"))
                        val icons = listOf(Icons.Rounded.Key, Icons.Rounded.Savings, Icons.Rounded.SwapHoriz, Icons.Rounded.MailOutline)
                        listOf(
                            "API 키는 이 폰에만 암호화해서 저장해요" to "a:vo 서버로 보내지 않아요. 요청은 폰에서 각 회사로 바로 가요.",
                            "돈이 드는 호출은 먼저 물어봐요" to "토론을 시작하기 전에 예상 비용을 보여 주고, 월 한도를 넘기면 멈춰요.",
                            "AI 교체는 내가 승인할 때만" to "AI가 답하지 않으면 실제 오류를 보여 주고, 바꿀 후보를 제안만 해요.",
                            "초대로도 참여시킬 수 있어요" to "키가 없는 AI는 초대 프롬프트를 붙여 넣어 토론방에 들어오게 해요.",
                        ).forEachIndexed { i, (a, b) -> GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp).popIn("c$i", 90L * (i + 1)), seed(i)) {
                            Row { IconTile(icons[i]); Spacer(Modifier.width(Ds.s3))
                                Column { Text(a, color = t.ink, style = MaterialTheme.typography.titleSmall); Text(b, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) } }
                        } }
                    }
                    else -> {
                        Text("테마를 골라 주세요", style = MaterialTheme.typography.headlineSmall.legible(), color = t.ink, modifier = Modifier.padding(top = 36.dp).popIn("t2"))
                        Text("나중에 설정에서 언제든 바꿀 수 있어요.", color = t.ink2, style = MaterialTheme.typography.bodyMedium.legible(), modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                        ThemeGrid()
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

/** Card stagger index for cards that pop in rather than rise with the opening. */
private fun seed(i: Int) = 20 + i

@Composable
fun LoginScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    var email by rememberDraft()
    val linkErr by Supa.linkError.collectAsStateWithLifecycle()
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val valid = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim())
    GlassStage {
    Screen(null, backdrop = { GlassBackdrop() }) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp).rise(0), contentAlignment = Alignment.Center) { Orb(150.dp) }
        Image(painterResource(R.drawable.ic_mark), "a:vo", Modifier.padding(top = 18.dp).height(26.dp).align(Alignment.CenterHorizontally).rise(1),
            colorFilter = if (t.dark) null else androidx.compose.ui.graphics.ColorFilter.tint(t.ink))
        Text("intelligence, in motion.", color = t.ink2, style = MaterialTheme.typography.titleMedium.copy(fontFamily = SerifItalic, fontStyle = FontStyle.Italic).legible(),
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).rise(2))
        GlassCard(Modifier.fillMaxWidth().padding(top = 28.dp), 3, pad = 20.dp) {
        Text("로그인", style = MaterialTheme.typography.titleLarge, color = t.ink)
        Text("이메일로 로그인 링크를 보내 드려요. 비밀번호는 없어요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        GlassField(email, { email = it; err = null }, "you@example.com", keyboard = KeyboardType.Email, error = err)
        GlassBtn("로그인 메일 받기", {
            busy = true
            scope.launch {
                try { Supa.sendCode(email.trim()); nav.go(Route.Otp(email.trim())) }
                catch (e: HttpError) { err = if (e.code == 429) "잠시 후 다시 시도해 주세요 (요청이 많아요)" else "${e.short()} · ${e.detail()}" }
                catch (e: Exception) { err = e.message }
                busy = false
            }
        }, Modifier.fillMaxWidth().padding(top = 14.dp), kind = Kind.Accent, enabled = valid, busy = busy)
        // an expired mail link opens the app here when it was closed meanwhile: say so instead of showing a plain login
        linkErr?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp)) }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
fun OtpScreen(nav: Navigator, email: String) {
    val t = avo
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var wait by remember { mutableIntStateOf(60) }
    var tries by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(wait) { if (wait > 0) { delay(1000); wait-- } }

    fun verify() {
        if (code.length != 6 || busy) return
        busy = true
        scope.launch {
            try {
                Supa.verifyCode(email, code)
                // A returning account brings its settings; a new one saves what was picked during onboarding.
                runCatching { if (Supa.profile()?.onboarded == true) Supa.pullSettings() else Supa.pushSettings() }
                nav.reset(Route.Home)
            } catch (e: HttpError) {
                // only a refused code uses up a try, not a lost connection, a timeout (408) or a rate limit
                val wrong = e.code in 400..499 && e.code != 408 && e.code != 429
                if (wrong) tries++
                err = when {
                    e.code == 429 -> "잠시 후 다시 시도해 주세요 (요청이 많아요)"
                    wrong && tries >= 5 -> "5번 틀렸어요. 새 코드를 받아 주세요."
                    // the server gives one answer ("expired or is invalid") for a wrong and for an old code
                    wrong -> "코드가 맞지 않거나 만료됐어요 (${5 - tries}번 남음)"
                    else -> "${e.short()} · ${e.detail()}"
                }
                code = ""
            } catch (e: Exception) {
                // an odd answer (not JSON, a broken session) must not close the app or leave the spinner on
                err = e.message ?: "확인하지 못했어요. 다시 시도해 주세요."; code = ""
            }
            busy = false
        }
    }
    val linkErr by Supa.linkError.collectAsStateWithLifecycle()
    GlassStage {
    Screen("메일 확인", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        val clock = LocalGlassClock.current
        GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), 0, pad = 18.dp, tint = if (t.isGlass) null else t.accent.copy(alpha = 0.10f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(if (t.isGlass) Color(0x1EFFFFFF) else t.accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MarkEmailUnread, null, tint = if (t.isGlass) t.ink else t.accent, modifier = Modifier.size(20.dp).graphicsLayer {
                        val k = 1f + 0.06f * kotlin.math.sin(clock.value * 2.4f); scaleX = k; scaleY = k })
                }
                Spacer(Modifier.width(12.dp))
                Text("이 폰에서 메일을 열고 ‘Sign in’ 버튼을 누르세요", color = t.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            }
            Text("$email 로 보냈어요. 버튼을 누르면 a:vo가 열리면서 바로 로그인돼요. 메일 안에 6자리 코드가 있다면 아래에 넣어도 돼요.",
                color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
        }
        linkErr?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.height(18.dp))
        BasicTextField(code, { v -> if (tries < 5) { code = v.filter(Char::isDigit).take(6); err = null; if (code.length == 6) verify() } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.focusRequester(focus).rise(1),
            decorationBox = {
                val clock = LocalGlassClock.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(6) { i ->
                        val ch = code.getOrNull(i)?.toString() ?: ""
                        val active = i == code.length
                        val pop by animateFloatAsState(if (ch.isEmpty()) 0.94f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "digit")
                        val box = if (t.isGlass) RoundedCornerShape(16.dp) else t.ctlShape().let { if (t.rCtl > 40) t.shapeFor(14) else it }
                        Box(Modifier.weight(1f).aspectRatio(0.82f).graphicsLayer { scaleX = pop; scaleY = pop }
                            .let { m -> if (t.isGlass) m.glass(box, i, pressed = active, sweep = false) else m.clip(box).background(t.paper2) }
                            .border(if (active) 2.dp else 1.dp, if (err != null) t.err else if (active) (if (t.isGlass) Silver.hi.copy(alpha = 0.4f + 0.4f * blink(clock.value)) else t.accent) else if (t.isGlass) Color.Transparent else t.rule2, box),
                            contentAlignment = Alignment.Center) {
                            Text(ch, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light), color = t.ink, textAlign = TextAlign.Center)
                        }
                    }
                }
            })
        if (err != null) Text(err!!, color = t.err, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 10.dp))
        if (busy) GlassProgress(Modifier.padding(top = 14.dp))
        Spacer(Modifier.height(20.dp))
        GlassBtn(if (wait > 0) "메일 다시 받기 (${wait}초)" else "메일 다시 받기", {
            if (!sending) scope.launch {
                sending = true
                runCatching { Supa.sendCode(email) }.onSuccess { wait = 60; tries = 0; err = null; code = "" }
                    .onFailure { e -> err = (e as? HttpError)?.let { "${it.short()} · ${it.detail()}" } ?: e.message }
                sending = false
            }
        }, Modifier.fillMaxWidth(), kind = Kind.Quiet, enabled = wait == 0)
        Text("메일이 안 오면 스팸함을 확인해 주세요.", color = t.ink2, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 12.dp))
    }
    }
}

private fun blink(t: Float) = 0.5f + 0.5f * kotlin.math.sin(t * 4f)

/** Theme tiles: each tile shows the theme's own photo, corner shape, button colour and font, and names its live effect. */
@Composable
fun ThemeGrid(onStudio: (() -> Unit)? = null, onPick: (String) -> Unit = {}) {
    val cur by Prefs.theme.collectAsStateWithLifecycle()
    // one unbroken three-column grid; with the studio tile the fourteen themes fill it exactly
    val tiles: List<AvoTheme?> = if (onStudio != null) THEMES + listOf(null) else THEMES
    Column(Modifier.padding(top = Ds.s2)) {
        tiles.chunked(3).forEachIndexed { n, row ->
            Row(Modifier.fillMaxWidth().padding(bottom = Ds.s3).rise(n + 1), horizontalArrangement = Arrangement.spacedBy(Ds.s3)) {
                row.forEach { th ->
                    if (th != null) ThemeTile(th, th.id == cur, Modifier.weight(1f)) { Prefs.setTheme(th.id); onPick(th.id) }
                    else StudioTile(cur == "studio", Modifier.weight(1f)) { onStudio?.invoke() }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The user's own theme as a tile: its accent colour over its base photo, or an invitation to make one. */
@Composable
private fun StudioTile(selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = avo
    val rev by Prefs.studioRev.collectAsStateWithLifecycle()
    val look = remember(rev) { resolveTheme("studio") }
    val src = remember { MutableInteractionSource() }
    val s by pressScale(src, 0.94f)
    val sh = RoundedCornerShape(18.dp)
    Column(modifier.aspectRatio(0.72f).graphicsLayer { scaleX = s; scaleY = s }.glass(sh, 3, sweep = false)
        .border(if (selected) 2.dp else Ds.hair, if (selected) look.accent else t.rule2, sh)
        .clickable(src, null, onClick = onClick).semantics { this.selected = selected; contentDescription = "스튜디오 테마" }.padding(10.dp)) {
        Icon(Icons.Rounded.Brush, null, tint = t.ink, modifier = Modifier.size(Ds.icM))
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
            listOf(look.accent, look.pri, look.paper3).forEach { Box(Modifier.size(20.dp).clip(CircleShape).background(it).border(1.dp, t.ink.copy(alpha = 0.35f), CircleShape)) }
        }
        Text("스튜디오", color = t.ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(top = Ds.s2))
        Text(if (selected) "사용 중" else "직접 만들기", color = t.ink2, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
fun ThemeTile(th: AvoTheme, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = avo
    // the tile's corners follow the theme's own corner language, but stay small enough to read as a tile
    val sh = when (th.shape) { Shape.Round -> RoundedCornerShape(th.rCard.coerceIn(4, 18).dp); else -> th.cardShape() }
    val src = remember { MutableInteractionSource() }
    val s by pressScale(src, 0.94f)
    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 400f), label = "pick")
    val fx = EFFECT_NAMES.firstOrNull { it.first == th.effect.name }?.second
    Box(modifier.aspectRatio(0.72f).graphicsLayer { scaleX = s * (1f + 0.03f * lift); scaleY = scaleX }
        .clip(sh).background(th.paper)
        .clickable(src, null, onClick = onClick)
        .semantics { this.selected = selected; contentDescription = "${th.name} 테마" }) {
        Image(painterResource(th.thumb()), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // the bottom third melts into the theme's paper so the name and the button swatch sit on its own colours
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Transparent, 1f to th.paper.copy(alpha = 0.94f))))
        // one label in the corner: the live effect's name, or "in use" with a check on the current theme
        Row(Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(if (selected) th.accent else th.paper.copy(alpha = 0.78f)).padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (selected) Icon(Icons.Rounded.Check, null, tint = th.accentInk, modifier = Modifier.padding(end = 3.dp).size(12.dp))
            Text(if (selected) "사용 중" else fx ?: "", color = if (selected) th.accentInk else th.ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 9.dp, vertical = 9.dp)) {
            Box(Modifier.fillMaxWidth(0.62f).height(10.dp).clip(th.ctlShape()).background(th.pri))
            Text(th.name, color = th.ink, style = MaterialTheme.typography.labelLarge.copy(fontFamily = th.font.family()), maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        }
        // a hairline frame, or the accent ring when picked
        Box(Modifier.matchParentSize().border(if (selected) 2.dp else Ds.hair, if (selected) th.accent else (if (t.dark) Color.White.copy(alpha = 0.22f) else t.ink.copy(alpha = 0.14f)), sh))
    }
}
