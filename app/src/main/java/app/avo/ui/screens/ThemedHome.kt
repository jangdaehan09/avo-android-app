package app.avo.ui.screens

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/*
 * The home for every theme but graphite: the same layout as the graphite dashboard (greeting, hero with the
 * ASTRA character, control card, widget, 2×2 tools, explore), but built from the theme's own materials —
 * snow-capped glass for Christmas, stitched leather-warm glass for autumn, neon HUD glass for cyber, pixel slabs
 * for retro, gold-lined smoke for luxury, glass that cracks and mends for fracture — with the theme's own opening
 * motion. Everything that moves reads the clock only while drawing, so nothing recomposes per frame.
 */

private val LocalTClock = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }
private val LocalTIntro = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }
private val LocalSkin = staticCompositionLocalOf<Skin> { error("no skin") }
private val LocalCardShape = staticCompositionLocalOf<androidx.compose.ui.graphics.Shape> { RoundedCornerShape(22.dp) }

@Composable
private fun rememberTClock(): State<Float> {
    val reduce by Prefs.reduceMotion.collectAsStateWithLifecycle()
    return produceState(0f, reduce) {
        if (reduce) return@produceState
        var start = 0L; var last = 0L
        while (true) withFrameNanos { n ->
            if (start == 0L) start = n
            if (n - last >= 40_000_000L) { last = n; value = (n - start) / 1e9f }
        }
    }
}

/** The opening, in the theme's manner: rise, drift down like snow and leaves, pixel steps, a glitch, a slow fade, a shatter-in. */
@Composable
private fun Modifier.tRise(i: Int): Modifier {
    val intro = LocalTIntro.current
    val m = LocalSkin.current.motion
    return graphicsLayer {
        val raw = ((intro.value - i * 0.04f) / 0.3f).coerceIn(0f, 1f)
        when (m) {
            SkinMotion.Step -> { val x = floor(raw * 4f) / 4f; alpha = x; translationY = (1f - x) * 48f }
            SkinMotion.Glitch -> {
                val jitter = if (raw in 0.05f..0.7f && ((raw * 20f).toInt() % 3 == 0)) 1f else 0f
                alpha = if (jitter > 0f) raw * 0.4f else raw
                translationX = (1f - raw) * (if (i % 2 == 0) 40f else -40f) + jitter * 10f
            }
            SkinMotion.Fall -> {
                val e = 1f + 2.2f * (raw - 1f).let { it * it * it } + 1.2f * (raw - 1f).let { it * it }
                alpha = raw; translationY = -(1f - e) * 50f; rotationZ = (1f - e) * (if (i % 2 == 0) 3f else -3f)
            }
            SkinMotion.Slow -> { val e = raw * raw * (3f - 2f * raw); alpha = e; translationY = (1f - e) * 18f; scaleX = 0.985f + 0.015f * e; scaleY = scaleX }
            SkinMotion.Shatter -> { val e = 1f - (1f - raw).let { it * it * it }; alpha = raw; scaleX = 1.08f - 0.08f * e; scaleY = scaleX; rotationZ = (1f - e) * (if (i % 2 == 0) 1.5f else -1.5f) }
            SkinMotion.Rise -> {
                val e = 1f + 2.2f * (raw - 1f).let { it * it * it } + 1.2f * (raw - 1f).let { it * it }
                alpha = raw; translationY = (1f - e) * 60f; scaleX = 0.94f + 0.06f * e; scaleY = scaleX
            }
        }
    }
}

/** The theme's glass (or slab): fill, rim, the ornament that lives on it, and a light band now and then. */
@Composable
private fun Modifier.tGlass(seed: Int, pressed: Boolean = false, shape: androidx.compose.ui.graphics.Shape? = null): Modifier {
    val s = LocalSkin.current
    val sh = shape ?: LocalCardShape.current
    val clock = LocalTClock.current
    val t = avo
    val accent = t.accent
    return this
        .then(if (s.deco == SkinDeco.Pixel) Modifier.drawBehind { pixelShadow(sh, s.ink) } else Modifier)
        .drawWithContent {
            drawContent()
            val r = (sh as? RoundedCornerShape)?.topStart?.toPx(size, this) ?: 0f
            skinDecoOutside(s, s.time(clock.value), seed, r)
        }
        .clip(sh)
        // the page colour under the glass (same as cards on every other screen), or busy photos show straight through the text
        .background(t.skinBase(s))
        .background(Brush.verticalGradient(s.fill))
        .then(if (pressed) Modifier.background(s.press) else Modifier)
        .drawWithContent {
            val tt = s.time(clock.value)
            if (s.sheen.alpha > 0f) drawRect(Brush.verticalGradient(listOf(s.sheen, Color.Transparent), endY = size.height * 0.3f))
            drawContent()
            skinDecoInside(s, sh, tt, seed, accent)
            skinEdge(s, sh, tt, seed)
            skinSweep(s, tt, seed)
        }
}

@Composable
private fun TGlass(modifier: Modifier, i: Int, onClick: (() -> Unit)? = null, pad: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val retro = LocalSkin.current.motion == SkinMotion.Step
    val s by animateFloatAsState(if (pressed) (if (retro) 1f else 0.95f) else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    // retro presses down into its shadow instead of shrinking
    val push by animateFloatAsState(if (pressed && retro) 1f else 0f, tween(60), label = "push")
    Column(
        modifier.tRise(i).graphicsLayer { scaleX = s; scaleY = s; translationX = push * 8f; translationY = push * 8f }.tGlass(i, pressed)
            .then(if (onClick != null) Modifier.clickable(src, null, onClick = onClick) else Modifier)
            .padding(pad),
        content = content,
    )
}

/** A number that counts up to its value. */
@Composable
private fun TCount(n: Int, style: TextStyle, color: Color, fmt: (Int) -> String = { "$it" }) {
    var target by remember { mutableIntStateOf(0) }
    SideEffect { target = n }
    val v by animateIntAsState(target, tween(900, 250, FastOutSlowInEasing), label = "count")
    Text(fmt(v), color = color, style = style)
}

@Composable
fun ThemedHome(nav: Navigator, ask: (String) -> Unit, ready: List<AgentDef>, recent: List<Conversation>?, err: String?, unread: Int, onRetry: () -> Unit) {
    val t = avo
    val skin = remember(t) { t.skin() }
    val cardShape = remember(t, skin) { t.skinShape(skin) }
    val clock = rememberTClock()
    val all = recent.orEmpty()
    val running = all.count { it.status == "running" }
    val done = all.count { it.status == "done" }
    val today = LocalDate.now()
    val week = (6 downTo 0).map { d -> all.count { c -> c.updated_at?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() }.getOrNull() } == today.minusDays(d.toLong()) } }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(recent != null) { if (recent != null) grow.animateTo(1f, tween(1100, 350, FastOutSlowInEasing)) }
    val intro = remember { Animatable(0f) }
    val introMs = when (skin.motion) { SkinMotion.Slow -> 2600; SkinMotion.Step, SkinMotion.Glitch -> 1300; else -> 1800 }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(introMs, easing = LinearEasing)) }
    val doneFrac by animateFloatAsState(if (all.isEmpty()) 0f else done / all.size.toFloat(), tween(1400, 300, FastOutSlowInEasing), label = "dial")
    val name = Secrets.email?.substringBefore('@')?.take(12)
    val hi = when (java.time.LocalTime.now().hour) { in 5..10 -> "좋은 아침이에요"; in 11..16 -> "좋은 오후예요"; in 17..21 -> "좋은 저녁이에요"; else -> "늦은 시간이네요" }
    var astraOn by remember { mutableStateOf(true) }
    val type = MaterialTheme.typography
    val label = type.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.4.sp)

    CompositionLocalProvider(LocalTClock provides clock, LocalTIntro provides intro.asState(), LocalSkin provides skin, LocalCardShape provides cardShape) {
    Screen(null, tab = Tab.Home, nav = nav, bottom = { TAskPill(ask) { nav.go(Route.Voice) } }, backdrop = {
        // the theme's light pools drifting behind the glass
        if (skin.glow.any { it.alpha > 0f }) Canvas(Modifier.fillMaxSize()) {
            val tt = skin.time(clock.value)
            val w = size.width; val h = size.height
            fun glow(c: Color, x: Float, y: Float, r: Float) = drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r))
            glow(skin.glow[0], w * (0.85f + 0.08f * sin(tt * 0.21f)), h * (0.2f + 0.04f * cos(tt * 0.17f)), w * 0.7f)
            glow(skin.glow[1], w * (0.1f + 0.1f * cos(tt * 0.15f)), h * (0.45f + 0.06f * sin(tt * 0.13f)), w * 0.6f)
            glow(skin.glow[2], w * (0.5f + 0.2f * sin(tt * 0.11f + 2f)), h * 1.02f, w * 0.9f)
        }
    }) {
        // 1 · greeting
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp).tRise(0), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).tGlass(0, shape = if (t.shape == app.avo.ui.theme.Shape.Round) CircleShape else t.skinPill()).clickable(onClickLabel = "설정") { nav.go(Route.Settings) }.semantics { contentDescription = "설정" }, contentAlignment = Alignment.Center) {
                Text((name ?: "a").take(1).uppercase(), color = skin.ink, style = type.titleMedium.copy(fontWeight = FontWeight.Light, fontSize = 17.sp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (name != null) "$hi, $name" else hi, color = skin.ink, style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("오늘은 어떤 일을 맡길까요?", color = skin.faint, style = type.bodySmall)
            }
            Box { TRoundGlyph(Icons.Rounded.NotificationsNone, "알림") { nav.go(Route.Inbox) }
                if (unread > 0) Canvas(Modifier.align(Alignment.TopEnd).size(14.dp)) {
                    val p = (clock.value % 1.6f) / 1.6f
                    drawCircle(t.accent.copy(alpha = 1f - p), 3f + 9f * p); drawCircle(t.accent, 4f)
                } }
        }

        // 2 · ASTRA stage: the chrome orb big and centred on the theme's glow, the theme's rings turning around it,
        // status and the theme's English line under it, then the auto-assign pill and quick-ask chips
        Box(Modifier.fillMaxWidth().height(300.dp).tRise(1), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { stage(skin, t.accent, skin.time(clock.value), running > 0) }
            Box(Modifier.offset(y = (-12).dp)) { Orb(196.dp, thinking = running > 0) }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (running > 0) "ASTRA가 토론을 이끄는 중" else if (ready.isNotEmpty()) "ASTRA 대기 중" else "ASTRA · AI 연결 필요", color = skin.ink, style = type.titleMedium.copy(fontSize = 17.sp))
                Text(skin.tagline, color = skin.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = if (skin.taglineFont != null) TextStyle(fontFamily = skin.taglineFont, fontStyle = if (skin.taglineFont == SerifItalic) FontStyle.Italic else FontStyle.Normal, fontSize = if (skin.taglineFont == SerifItalic) 16.sp else 13.sp)
                    else type.labelLarge.copy(fontSize = 13.sp))
            }
        }
        val pill = t.skinPill()
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).tRise(2), horizontalArrangement = Arrangement.Center) {
            Row(Modifier.heightIn(min = 40.dp).tGlass(30, shape = pill).clickable { nav.go(Route.NewWork) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = if (skin.deco == SkinDeco.Hud) t.accent else skin.ink, modifier = Modifier.size(16.dp))
                Text("  맞는 AI 자동 배정", color = skin.ink, style = type.labelLarge.copy(fontSize = 13.sp))
                Icon(Icons.Rounded.UnfoldMore, null, tint = skin.faint, modifier = Modifier.padding(start = 6.dp).size(15.dp))
            }
        }
        // each chip sits in a 48dp-tall touch band; the visible pill is 36dp, so rows read 12dp apart
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp).tRise(3), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            listOf("무엇이든 묻기", "코딩 도우미", "이미지 만들기", "하루 계획", "기획서 초안", "뉴스 정리").forEachIndexed { i, q ->
                Box(Modifier.clickable(interactionSource = null, indication = null) { HomeAsk.fill(q) }.padding(vertical = 6.dp)) {
                    Text(q, color = skin.ink, style = type.labelMedium, maxLines = 1, modifier = Modifier.tGlass(31 + i, shape = pill).clickable { HomeAsk.fill(q) }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        // 3 · control card: a big thin number in a turning dial, an ON switch, round keys
        TGlass(Modifier.fillMaxWidth().padding(top = 12.dp), 2, onClick = { nav.go(Route.Agents) }, pad = 16.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ASTRA 코어", color = skin.ink, style = type.titleSmall.copy(fontSize = 15.sp))
                    Text("결론 $done · 진행 중 $running", color = skin.ink2, style = type.bodySmall)
                }
                TToggle(astraOn) { astraOn = it }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { tDial(skin, t.accent, doneFrac * grow.value, if (astraOn) skin.time(clock.value) else 0f) }
                    TCount(ready.size, type.displaySmall.copy(fontSize = 38.sp, fontWeight = FontWeight.ExtraLight), skin.ink) { "%02d".format(it) }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("AI ${ready.size}명 연결됨", color = skin.ink2, style = type.bodySmall)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(Icons.Rounded.Groups to { nav.go(Route.NewWork) }, Icons.Rounded.Forum to { nav.go(Route.NewDebate()) },
                            Icons.Rounded.GraphicEq to { nav.go(Route.Voice) }).forEachIndexed { i, (ic, go) ->
                            TRoundKey(ic, i, go)
                        }
                    }
                }
            }
        }

        // 4 · the solid widget: live clock, this week, the latest room
        TSlab(Modifier.fillMaxWidth().padding(top = 12.dp).tRise(3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp)) { TLiveClock() }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    val d = java.time.format.DateTimeFormatter.ofPattern("M월 d일 · E", java.util.Locale.KOREAN)
                    Text(today.format(d), color = skin.ink2, style = type.bodySmall)
                    Row(verticalAlignment = Alignment.Bottom) {
                        TCount(week.sum(), type.headlineSmall.copy(fontSize = 26.sp, fontWeight = FontWeight.Light), skin.ink)
                        Text("  이번 주 활동", color = skin.ink2, style = type.bodySmall, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    Canvas(Modifier.fillMaxWidth().height(22.dp).padding(top = 4.dp)) {
                        val max = (week.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
                        val bw = size.width / 13f
                        val pix = skin.deco == SkinDeco.Pixel || skin.deco == SkinDeco.Hud
                        week.forEachIndexed { i, v ->
                            val st = ((grow.value * 1.6f) - i * 0.1f).coerceIn(0f, 1f)
                            val bh = size.height * (0.15f + 0.85f * v / max) * st
                            val cr = CornerRadius(if (pix) 0f else bw / 2)
                            drawRoundRect(skin.well, Offset(bw * 2 * i, 0f), Size(bw, size.height), cr)
                            drawRoundRect(if (v > 0) t.accent else skin.ink.copy(alpha = 0.25f), Offset(bw * 2 * i, size.height - bh), Size(bw, bh), cr)
                        }
                    }
                }
            }
            val last = all.firstOrNull()
            val pill = t.skinPill()
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).clip(pill).background(skin.well)
                .border(1.dp, skin.wellRim, pill).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (last != null) ago(last.updated_at) else "아직 방이 없어요", color = skin.faint, style = type.labelSmall)
                    Text(last?.title ?: "첫 토론을 열어 보세요", color = skin.ink, style = type.bodyMedium.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TPill(if (last != null) "이어 하기" else "시작", small = true) { if (last != null) nav.go(convRoute(last)) else nav.go(Route.NewDebate()) }
            }
        }

        if (ready.isEmpty()) TGlass(Modifier.fillMaxWidth().padding(top = 12.dp), 4, onClick = { nav.go(Route.Agents) }, pad = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TWell(Icons.Rounded.Link, 0)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("AI를 연결해 주세요", color = skin.ink, style = type.titleSmall)
                    Text("API 키 또는 초대 링크·프롬프트로 연결해요", color = skin.faint, style = type.bodySmall.copy(fontSize = 11.sp))
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = skin.faint)
            }
        }

        // 5 · tools, 2×2
        TSection("도구", "모두 보기", 4) { nav.go(Route.Tools) }
        listOf(
            listOf(Triple("작업방", "AI들에게 일 맡기기", Icons.Rounded.Groups) to { nav.go(Route.NewWork) }, Triple("토론", "여럿이 다투고 결론", Icons.Rounded.Forum) to { nav.go(Route.NewDebate()) }),
            listOf(Triple("1:1 대화", "한 AI와 깊게", Icons.Rounded.ChatBubbleOutline) to { nav.go(Route.NewChat) }, Triple("기억", "ASTRA가 기억할 것", Icons.Rounded.Psychology) to { nav.go(Route.Memory) }),
        ).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, (m, go) ->
                    TGlass(Modifier.weight(1f).height(118.dp), 5 + r * 2 + c, onClick = go, pad = 14.dp) {
                        Column(Modifier.fillMaxSize()) {
                            TWell(m.third, r * 2 + c)
                            Spacer(Modifier.weight(1f))
                            Text(m.first, color = skin.ink, style = type.titleSmall.copy(fontSize = 15.sp))
                            Text(m.second, color = skin.faint, style = type.bodySmall.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 6 · explore: quick-ask chips, then the latest rooms
        TSection("탐색", null, 9) {}
        Spacer(Modifier.height(10.dp))
        val rows = all.take(3).map { c -> Triple(c.title, when { c.kind == "work" -> "작업방"; c.kind == "chat" -> "대화"; c.status == "running" -> "진행 중"; c.status == "done" -> "결론 남"; else -> c.status } + " · " + ago(c.updated_at), { nav.go(convRoute(c)) }) }
            .ifEmpty { listOf(Triple("프로젝트와 기억", "토론과 결론을 주제별로 모아 두세요", { nav.go(Route.Projects) }), Triple("AI 연결하기", "API 키 또는 초대 링크로 연결해요", { nav.go(Route.Agents) })) }
        rows.forEachIndexed { i, (title, sub, go) ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).tRise(11 + i).tGlass(11 + i).clickable(onClick = go).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val lit = sub.startsWith("진행")
                Canvas(Modifier.size(18.dp)) {
                    val tt = skin.time(clock.value)
                    val rr = size.minDimension / 2.6f
                    if (skin.deco == SkinDeco.Pixel || skin.deco == SkinDeco.Hud) drawRect(if (lit) t.accent else skin.ink2, center - Offset(rr * 0.7f, rr * 0.7f), Size(rr * 1.4f, rr * 1.4f))
                    else { drawCircle(Brush.radialGradient(listOf(skin.body[0], skin.body[1], skin.body[2]), center + Offset(-rr * 0.3f, -rr * 0.4f), rr * 1.6f), rr)
                        drawCircle(skin.rimA.copy(alpha = 0.5f), rr, style = Stroke(1f)) }
                    if (lit) { val p = 0.5f + 0.5f * sin(tt * 3f + i); drawCircle(t.accent.copy(alpha = 0.3f + 0.6f * p), rr * 0.35f, center + Offset(rr * 1.9f, 0f)) }
                }
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(title, color = skin.ink, style = type.bodyMedium.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sub, color = skin.faint, style = type.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = skin.faint)
            }
        }
        if (err != null && all.isEmpty()) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err, onRetry) }
        Spacer(Modifier.height(16.dp))
    }
    }
}

@Composable
private fun TSection(title: String, more: String?, i: Int, onMore: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 12.dp).tRise(i), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = s.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        if (more != null) Text(more, color = s.ink2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.clickable(onClick = onMore).padding(horizontal = 8.dp, vertical = 14.dp))
    }
}

/** Icon well on a tool tile; the icon breathes. */
@Composable
private fun TWell(icon: ImageVector, i: Int) {
    val s = LocalSkin.current
    val t = avo
    val clock = LocalTClock.current
    val sh = if (t.shape == app.avo.ui.theme.Shape.Round) RoundedCornerShape(if (s.radius < 10.dp) 4.dp else 12.dp) else t.skinPill()
    Box(Modifier.size(36.dp).clip(sh).background(s.well).border(if (s.deco == SkinDeco.Pixel) 2.dp else 1.dp, s.wellRim, sh), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (s.deco == SkinDeco.Hud) t.accent else s.ink, modifier = Modifier.size(18.dp).graphicsLayer {
            val b = 1f + 0.06f * sin(s.time(clock.value) * 2f + i); scaleX = b; scaleY = b })
    }
}

/** The theme's main button: chrome, candy cane, pumpkin, sea glass, petal, wood, leaf, neon, pixel, gold foil, crystal... with a glint running over it. */
@Composable
private fun TPill(label: String, small: Boolean = false, onClick: () -> Unit) {
    val t = avo
    val s = LocalSkin.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val retro = s.motion == SkinMotion.Step
    val sc by animateFloatAsState(if (pressed && !retro) 0.92f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "pill")
    val push by animateFloatAsState(if (pressed && retro) 1f else 0f, tween(60), label = "push")
    val clock = LocalTClock.current
    val shape = t.skinPill()
    val ink = t.buttonInk(false)
    Row(Modifier.graphicsLayer { scaleX = sc; scaleY = sc; translationX = push * 6f; translationY = push * 6f }
        .themePrimary(t).buttonMaterial(t, shape, false).clip(shape)
        .drawWithContent { drawContent()
            if (retro) return@drawWithContent
            val p = (clock.value % 3.5f) / 3.5f; val x = size.width * (p * 2f - 0.5f)
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (s.dark) 0.35f else 0.5f), Color.Transparent), startX = x - 40f, endX = x + 40f)) }
        .clickable(src, null, onClick = onClick).padding(horizontal = if (small) 14.dp else 18.dp, vertical = if (small) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge.copy(fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.Medium))
        if (!small) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = ink, modifier = Modifier.padding(start = 6.dp).size(16.dp))
    }
}

/** ON/OFF switch; the knob slides on a spring (or jumps, in retro). */
@Composable
private fun TToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val t = avo
    val s = LocalSkin.current
    val x by animateFloatAsState(if (on) 1f else 0f, if (s.motion == SkinMotion.Step) snap<Float>() else spring<Float>(dampingRatio = 0.6f, stiffness = 500f), label = "tog")
    val track = if (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8) RoundedCornerShape(50) else t.skinPill()
    val knob = if (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8) CircleShape else t.skinPill()
    // a 48dp touch band around the 28dp switch
    Box(Modifier.toggleable(on, interactionSource = null, indication = null, role = Role.Switch, onValueChange = onChange).padding(vertical = 10.dp)) {
    Box(Modifier.width(54.dp).height(28.dp).clip(track).background(if (on) t.accent.copy(alpha = if (s.dark) 0.35f else 0.25f) else s.well)
        .border(if (s.deco == SkinDeco.Pixel) 2.dp else 1.dp, s.wellRim, track).padding(3.dp)) {
        Text(if (on) "ON" else "OFF", color = s.ink2, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), modifier = Modifier.align(if (on) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 6.dp))
        Box(Modifier.size(22.dp).offset(x = 26.dp * x).clip(knob).background(Brush.radialGradient(if (on) listOf(lerpWhite(t.accent), t.accent) else listOf(Color.White, Color(0xFFB9BDC3)))))
    }
    }
}

private fun lerpWhite(c: Color) = androidx.compose.ui.graphics.lerp(c, Color.White, 0.45f)

/** Small round key with an icon and a light that runs around its rim. */
@Composable
private fun TRoundKey(icon: ImageVector, i: Int, onClick: () -> Unit) {
    val t = avo
    val s = LocalSkin.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.85f else 1f, spring(dampingRatio = 0.4f, stiffness = 800f), label = "key")
    val clock = LocalTClock.current
    val sh = if (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8) CircleShape else t.skinPill()
    Box(Modifier.size(44.dp).graphicsLayer { scaleX = sc; scaleY = sc }.tGlass(20 + i, pressed, sh)
        .drawWithContent { drawContent()
            if (sh == CircleShape && s.sweep.alpha > 0f) rotate(s.time(clock.value) * (30f + i * 9f)) {
                drawArc(Brush.sweepGradient(listOf(Color.Transparent, s.rimA.copy(alpha = 0.6f)), center), 0f, 90f, false, Offset(1f, 1f), Size(size.width - 2f, size.height - 2f), style = Stroke(1.2f)) } }
        .clickable(src, null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, when (icon) { Icons.Rounded.Groups -> "작업방"; Icons.Rounded.Forum -> "토론"; Icons.Rounded.GraphicEq -> "음성"; else -> null }, tint = if (s.deco == SkinDeco.Hud) t.accent else s.ink, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TRoundGlyph(icon: ImageVector, label: String, onClick: () -> Unit) {
    val t = avo
    val s = LocalSkin.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "g")
    val sh = if (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8) CircleShape else t.skinPill()
    Box(Modifier.size(48.dp).graphicsLayer { scaleX = sc; scaleY = sc }.tGlass(label.length, pressed, sh).clickable(src, null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = s.ink, modifier = Modifier.size(20.dp))
    }
}

/** The opaque widget slab: the theme's solid material with a bright rim and a glint that runs along it. */
@Composable
private fun TSlab(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val s = LocalSkin.current
    val t = avo
    val shape = LocalCardShape.current.let { if (it is RoundedCornerShape && s.radius >= 18.dp) RoundedCornerShape(s.radius + 6.dp) else it }
    val clock = LocalTClock.current
    val rim = if (s.deco == SkinDeco.Pixel) SolidColor(s.ink) else Brush.linearGradient(listOf(s.rimA.copy(alpha = 0.8f), s.rimA.copy(alpha = 0.12f), s.rimB.copy(alpha = 0.08f), s.rimB.copy(alpha = 0.55f)))
    Column(modifier
        .then(if (s.deco == SkinDeco.Pixel) Modifier.drawBehind { pixelShadow(shape, s.ink) } else Modifier)
        .drawWithContent { drawContent(); skinDecoOutside(s, s.time(clock.value), 3, (shape as? RoundedCornerShape)?.topStart?.toPx(size, this) ?: 0f) }
        .clip(shape)
        .background(Brush.verticalGradient(s.solid))
        .border(if (s.deco == SkinDeco.Pixel) 2.dp else 1.5.dp, rim, shape)
        .drawWithContent {
            val tt = s.time(clock.value)
            if (s.sheen.alpha > 0f) drawRect(Brush.verticalGradient(listOf(s.sheen.copy(alpha = s.sheen.alpha * 1.4f), Color.Transparent), endY = size.height * 0.3f))
            drawContent()
            skinDecoInside(s, shape, tt, 3, t.accent)
            if (s.sweep.alpha > 0f) {
                val p = (tt % 6f) / 6f
                val x = size.width * (p * 1.6f - 0.3f)
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(outline, Brush.horizontalGradient(listOf(Color.Transparent, s.rimA.copy(alpha = 0.8f), Color.Transparent), startX = x - 80f, endX = x + 80f), style = Stroke(1.5.dp.toPx()))
            }
        }.padding(16.dp), content = content)
}

/** Dial: a slowly turning tick ring and an arc in the theme's accent that sweeps up to the share that is done. */
private fun DrawScope.tDial(s: Skin, accent: Color, frac: Float, t: Float) {
    val r = size.minDimension / 2f - 6f
    val f = frac.coerceIn(0.02f, 1f)
    val ink = s.ink
    val square = s.deco == SkinDeco.Pixel || s.deco == SkinDeco.Hud
    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.12f), Color.Transparent), radius = r * (0.9f + 0.08f * sin(t * 1.4f))), r)
    drawCircle(ink.copy(alpha = 0.14f), r, style = Stroke(1.2f))
    rotate(t * 6f) {
        for (i in 0 until 60) {
            val a = (i / 60f) * 2 * PI - PI / 2
            val long = i % 5 == 0
            val r1 = r - (if (long) 9f else 5f)
            drawLine(ink.copy(alpha = if (long) 0.55f else 0.2f), center + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()), center + Offset((cos(a) * (r - 2f)).toFloat(), (sin(a) * (r - 2f)).toFloat()), if (square) 2f else 1.2f)
        }
    }
    rotate(-t * 20f) { drawArc(ink.copy(alpha = 0.2f), 0f, 40f, false, Offset(center.x - r + 14f, center.y - r + 14f), Size(2 * r - 28f, 2 * r - 28f), style = Stroke(1f)) }
    drawArc(Brush.sweepGradient(listOf(accent.copy(alpha = 0f), accent, accent), center), -90f, 360f * f, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r),
        style = Stroke(3f, cap = if (square) StrokeCap.Butt else StrokeCap.Round))
    val a = (-90f + 360f * f) * PI / 180
    val tip = center + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat())
    drawCircle(accent.copy(alpha = 0.3f), 8f + 3f * sin(t * 3f), tip)
    drawCircle(accent, 4f, tip)
}

/** A real clock face in the theme's materials, with a sweeping second hand. */
@Composable
private fun TLiveClock() {
    val clock = LocalTClock.current
    val s = LocalSkin.current
    val t = avo
    Canvas(Modifier.fillMaxSize()) {
        clock.value // tick
        val now = java.time.LocalTime.now()
        val r = size.minDimension / 2 - 2f
        val pix = s.deco == SkinDeco.Pixel
        if (pix) { drawRect(s.solid[0], Offset(center.x - r, center.y - r), Size(2 * r, 2 * r)); drawRect(s.ink, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(2f)) }
        else {
            drawCircle(Brush.radialGradient(listOf(androidx.compose.ui.graphics.lerp(s.solid[0], if (s.dark) Color.White else Color.Black, 0.06f), s.solid[1])), r)
            drawCircle(s.rimA.copy(alpha = 0.4f), r, style = Stroke(1.2f))
        }
        for (i in 0 until 60) { val a = i * 6f * PI.toFloat() / 180; val l = if (i % 5 == 0) 7f else 3f
            drawLine(s.ink.copy(alpha = if (i % 5 == 0) 0.7f else 0.2f), center + Offset(cos(a) * (r - 3f), sin(a) * (r - 3f)), center + Offset(cos(a) * (r - 3f - l), sin(a) * (r - 3f - l)), 1f) }
        val cap = if (pix) StrokeCap.Square else StrokeCap.Round
        fun hand(turns: Float, len: Float, w: Float, c: Color) { val a = (turns * 360f - 90f) * PI.toFloat() / 180; drawLine(c, center, center + Offset(cos(a) * len, sin(a) * len), w, cap) }
        // retro ticks once a second; everything else sweeps
        val sec = now.second + (if (s.motion == SkinMotion.Step) 0f else now.nano / 1e9f)
        hand((now.hour % 12 + now.minute / 60f) / 12f, r * 0.5f, 4f, s.ink)
        hand((now.minute + sec / 60f) / 60f, r * 0.72f, 3f, s.ink)
        hand(sec / 60f, r * 0.8f, 1.2f, t.accent)
        drawCircle(t.accent, 3.5f)
    }
}

/** The ask bar in the theme's glass; the send button pops in when you type. */
@Composable
private fun TAskPill(onSend: (String) -> Unit, onMic: () -> Unit) {
    val t = avo
    val s = LocalSkin.current
    // shared with the quick chips and kept after a failed send (HomeAsk in Home.kt)
    var field by HomeAsk.value
    val text = field.text
    val focusTick by HomeAsk.focus
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    // only a chip tapped on this visit focuses the bar; coming back to home must not pop the keyboard
    val seenTick = remember { HomeAsk.focus.intValue }
    LaunchedEffect(focusTick) { if (focusTick != seenTick) runCatching { fr.requestFocus() } }
    val shape = t.skinPill().let { if (it is RoundedCornerShape && t.rCtl >= 8) RoundedCornerShape(28.dp) else it }
    val hasText = text.isNotBlank()
    val pop by animateFloatAsState(if (hasText) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "send")
    val bg = if (s.dark) androidx.compose.ui.graphics.lerp(t.paper, Color.Black, 0.2f).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.78f)
    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp).fillMaxWidth().height(56.dp).tRise(16)) {
        Row(Modifier.fillMaxSize().background(bg, shape).tGlass(16, shape = shape).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Orb(30.dp) }
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (text.isEmpty()) Text("ASTRA에게 무엇이든 물어보세요", color = s.faint, style = MaterialTheme.typography.bodyMedium)
                BasicTextField(field, { field = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = s.ink),
                    cursorBrush = SolidColor(t.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSend(text.trim()) } }), modifier = Modifier.fillMaxWidth().focusRequester(fr))
            }
            Box(Modifier.size(48.dp).clip(CircleShape).clickable { if (hasText) { onSend(text.trim()) } else onMic() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Mic, "음성", tint = s.ink, modifier = Modifier.graphicsLayer { alpha = 1f - pop; scaleX = 1f - 0.4f * pop; scaleY = scaleX })
                Box(Modifier.size(34.dp).graphicsLayer { alpha = pop; scaleX = 0.5f + 0.5f * pop; scaleY = scaleX; rotationZ = (1f - pop) * -90f }
                    .clip(if (t.shape == app.avo.ui.theme.Shape.Round) CircleShape else t.skinPill()).background(t.accent), contentAlignment = Alignment.Center) {
                    if (HomeAsk.sending.value) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = t.accentInk, strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.ArrowUpward, "보내기", tint = t.accentInk, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/**
 * The stage around the orb, in the theme's manner: a glow that breathes, a tick ring and arc segments turning,
 * listening ripples, and the theme's own orbiters — snowflakes, petals, leaves, fireflies of a lantern, stars,
 * gold diamonds, neon HUD brackets, pixel blocks, or ring segments that crack apart and mend.
 */
private fun DrawScope.stage(s: Skin, accent: Color, t: Float, busy: Boolean) {
    val c = Offset(size.width / 2, size.height * 0.46f)
    val pulse = 1f + 0.06f * sin(t * (if (busy) 2.4f else 1.1f))
    val g = size.height * 0.62f * pulse
    val glow = if (s.deco == SkinDeco.Pixel) accent.copy(alpha = 0.12f) else s.glow[0].copy(alpha = (s.glow[0].alpha * 1.4f).coerceAtMost(0.5f))
    drawCircle(Brush.radialGradient(listOf(glow, accent.copy(alpha = 0.06f), Color.Transparent), c, g), g, c)
    val ring = if (s.dark) s.rimA else s.ink
    val r = size.height * 0.4f
    val square = s.deco == SkinDeco.Pixel || s.deco == SkinDeco.Hud
    // arc segments; fracture's split and mend
    rotate(t * 7f, c) {
        for (k in 0 until 4) {
            val gap = if (s.deco == SkinDeco.Crack) 10f * (0.5f + 0.5f * sin(t * 0.8f + k * 1.7f)) else 0f
            drawArc(ring.copy(alpha = 0.4f), k * 90f + 12f + gap, 46f - gap, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r),
                style = Stroke(if (square) 2.5f else 1.2f, cap = if (square) StrokeCap.Butt else StrokeCap.Round))
        }
    }
    rotate(-t * 12f, c) {
        val r1 = r - 16f
        for (i in 0 until 72) { val a = i * 5f * PI.toFloat() / 180; val l = if (i % 6 == 0) 8f else 3f
            drawLine(ring.copy(alpha = if (i % 6 == 0) 0.4f else 0.16f), c + Offset(cos(a) * r1, sin(a) * r1), c + Offset(cos(a) * (r1 - l), sin(a) * (r1 - l)), if (square) 2f else 1f) }
    }
    if (s.deco == SkinDeco.Gold) { drawCircle(Color(0xFFDEB866).copy(alpha = 0.45f), r + 8f, c, style = Stroke(0.8f)); drawCircle(Color(0xFFDEB866).copy(alpha = 0.3f), r + 12f, c, style = Stroke(0.6f)) }
    // listening ripples (retro pulses in hard rings)
    for (k in 0..2) {
        val p0 = ((t / 3f + k / 3f) % 1f); val p = if (s.motion == SkinMotion.Step) floor(p0 * 5f) / 5f else p0
        drawCircle(ring.copy(alpha = 0.12f * (1 - p)), r * (0.55f + 0.5f * p), c, style = Stroke(if (square) 2f else 1.2f))
    }
    // the theme's orbiters
    val n = when (s.deco) { SkinDeco.Snow, SkinDeco.Stars, SkinDeco.Petal, SkinDeco.Stitch, SkinDeco.Leafy -> 6; SkinDeco.Lantern, SkinDeco.Gold, SkinDeco.Hud, SkinDeco.Pixel, SkinDeco.Waves -> 4; else -> 0 }
    for (i in 0 until n) {
        val a = t * (0.35f + (i % 2) * 0.12f) + i * (2f * PI.toFloat() / n)
        val rr = r + 18f + 8f * sin(t * 0.7f + i)
        val o = c + Offset(cos(a) * rr, sin(a) * rr * 0.92f)
        when (s.deco) {
            SkinDeco.Snow -> { drawCircle(Color.White.copy(alpha = 0.85f), 3.2f, o); for (k in 0 until 3) { val b = k * PI.toFloat() / 3 + t; drawLine(Color.White.copy(alpha = 0.7f), o - Offset(cos(b) * 7f, sin(b) * 7f), o + Offset(cos(b) * 7f, sin(b) * 7f), 1.2f) } }
            SkinDeco.Stars -> { val k = 0.5f + 0.5f * sin(t * 2f + i * 1.3f); drawCircle(Color(0xFFFAF1DC).copy(alpha = 0.4f + 0.6f * k), 2f, o)
                drawLine(Color(0xFFFAF1DC).copy(alpha = 0.5f * k), o - Offset(7f * k, 0f), o + Offset(7f * k, 0f), 1f); drawLine(Color(0xFFFAF1DC).copy(alpha = 0.5f * k), o - Offset(0f, 7f * k), o + Offset(0f, 7f * k), 1f) }
            SkinDeco.Petal -> rotate(a * 57f + t * 40f, o) { drawOval(Color(0xFFF7B6C8), Offset(o.x - 9f, o.y - 5f), Size(18f, 10f)); drawOval(Color(0x88FFFFFF), Offset(o.x - 6f, o.y - 3f), Size(7f, 3f)) }
            SkinDeco.Stitch -> rotate(a * 57f + t * 30f, o) { translate(o.x, o.y) { leaf(10f, if (i % 2 == 0) Color(0xFFEA6F2F) else Color(0xFFEFA831)) } }
            SkinDeco.Leafy -> rotate(a * 57f, o) { translate(o.x, o.y) { leaf(9f, if (i % 2 == 0) Color(0xFF6CB26F) else Color(0xFFA0B747)) } }
            SkinDeco.Lantern -> { val f = flicker(t, i); drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC070).copy(alpha = 0.7f * f), Color.Transparent), o, 14f), 14f, o); drawCircle(Color(0xFFFFE08A).copy(alpha = f), 2.5f, o) }
            SkinDeco.Gold -> { val p = androidx.compose.ui.graphics.Path().apply { moveTo(o.x, o.y - 6f); lineTo(o.x + 4f, o.y); lineTo(o.x, o.y + 6f); lineTo(o.x - 4f, o.y); close() }; drawPath(p, Color(0xFFFADB90)) }
            SkinDeco.Hud -> { val f = flicker(t, i); val L = 9f; val col = (if (i % 2 == 0) accent else s.rimB).copy(alpha = 0.8f * f)
                drawLine(col, o + Offset(-L, -L), o + Offset(-L / 3, -L), 1.5f); drawLine(col, o + Offset(-L, -L), o + Offset(-L, -L / 3), 1.5f)
                drawLine(col, o + Offset(L, L), o + Offset(L / 3, L), 1.5f); drawLine(col, o + Offset(L, L), o + Offset(L, L / 3), 1.5f) }
            SkinDeco.Pixel -> { val q = Offset(floor(o.x / 8f) * 8f, floor(o.y / 8f) * 8f); drawRect(if (i % 2 == 0) accent else s.ink, q, Size(8f, 8f)) }
            SkinDeco.Waves -> drawCircle(Color(0xFF46AEC5).copy(alpha = 0.5f), 5f + 2f * sin(t * 2f + i), o, style = Stroke(1.5f))
            else -> {}
        }
    }
    if (s.deco == SkinDeco.Hud) { // HUD brackets framing the stage
        val L = 22f; val m = r + 30f; val col = accent.copy(alpha = 0.6f * flicker(t, 9))
        for ((sx, sy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
            val p = c + Offset(sx * m, sy * m * 0.8f)
            drawLine(col, p, p - Offset(sx * L, 0f), 2f); drawLine(col, p, p - Offset(0f, sy * L), 2f)
        }
    }
}
