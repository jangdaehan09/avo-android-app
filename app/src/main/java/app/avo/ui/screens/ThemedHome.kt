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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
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
        .background(t.homeBase(s))
        .background(Brush.verticalGradient(s.fill))
        .then(if (pressed) Modifier.background(s.press) else Modifier)
        .drawWithContent {
            val tt = s.time(clock.value)
            if (s.sheen.alpha > 0f) drawRect(Brush.verticalGradient(listOf(s.sheen, Color.Transparent), endY = size.height * 0.3f))
            cardMotif(s, accent, tt, seed)
            // cracks run under the text, never through it
            if (s.deco == SkinDeco.Crack) skinDecoInside(s, sh, tt, seed, accent)
            drawContent()
            if (s.deco != SkinDeco.Crack) skinDecoInside(s, sh, tt, seed, accent)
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val fit = homeFit(maxHeight)
    Screen(null, tab = Tab.Home, nav = nav, bottom = { TAskPill(ask) { nav.go(Route.Voice) } }, backdrop = {
        // the theme's light pools drifting behind the glass
        // a quiet pool under the greeting, where the photos are at their busiest (leaves, blossom, the moon)
        if (skin.deco != SkinDeco.Pixel) Canvas(Modifier.fillMaxSize()) {
            val o = Offset(150.dp.toPx(), 74.dp.toPx())
            scale(1f, 0.3f, o) { drawCircle(Brush.radialGradient(listOf(t.paper.copy(alpha = if (skin.dark) 0.72f else 0.78f), t.paper.copy(alpha = if (skin.dark) 0.5f else 0.55f), Color.Transparent), o, 210.dp.toPx()), 210.dp.toPx(), o) }
        }
        if (skin.glow.any { it.alpha > 0f }) Canvas(Modifier.fillMaxSize()) {
            val tt = skin.time(clock.value)
            val w = size.width; val h = size.height
            fun glow(c: Color, x: Float, y: Float, r: Float) = drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r))
            glow(skin.glow[0], w * (0.85f + 0.08f * sin(tt * 0.21f)), h * (0.2f + 0.04f * cos(tt * 0.17f)), w * 0.7f)
            glow(skin.glow[1], w * (0.1f + 0.1f * cos(tt * 0.15f)), h * (0.45f + 0.06f * sin(tt * 0.13f)), w * 0.6f)
            glow(skin.glow[2], w * (0.5f + 0.2f * sin(tt * 0.11f + 2f)), h * 1.02f, w * 0.9f)
        }
    }) {
        // 1 · greeting; a soft halo under the text keeps it readable over moons, leaves and ribbons in the photo
        val halo = skin.halo()
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp).tRise(0), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).tGlass(0, shape = if (t.shape == app.avo.ui.theme.Shape.Round) CircleShape else t.skinPill()).clickable(onClickLabel = "설정") { nav.go(Route.Settings) }.semantics { contentDescription = "설정" }, contentAlignment = Alignment.Center) {
                Text((name ?: "a").take(1).uppercase(), color = skin.ink, style = type.titleMedium.copy(fontWeight = FontWeight.Light, fontSize = 17.sp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (name != null) "$hi, $name" else hi, color = skin.ink, style = type.titleMedium.copy(shadow = halo), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("오늘은 어떤 일을 맡길까요?", color = skin.ink.copy(alpha = 0.86f), style = type.bodySmall.copy(shadow = halo))
            }
            Box { TRoundGlyph(Icons.Rounded.NotificationsNone, "알림") { nav.go(Route.Inbox) }
                if (unread > 0) Canvas(Modifier.align(Alignment.TopEnd).size(14.dp)) {
                    val p = (clock.value % 1.6f) / 1.6f
                    drawCircle(t.accent.copy(alpha = 1f - p), 3f + 9f * p); drawCircle(t.accent, 4f)
                } }
        }

        // 2 · ASTRA stage: the chrome orb dressed in the theme (gold, amber, rose, holographic, a snow cap, pixels...),
        // the theme's own rings and orbiters around it, status and the theme's line under it
        Column(Modifier.fillMaxWidth().tRise(1), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(fit.stage), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { stage(skin, t.accent, skin.time(clock.value), running > 0, fit.orb.toPx() * ORB_R) }
                SkinnedOrb(running > 0, fit.orb)
            }
            // gold veins and falling snow cross this spot, so the two lines get a quiet pool of their own
            Column(if (skin.deco == SkinDeco.Gold || skin.deco == SkinDeco.Snow) Modifier.drawBehind {
                scale(1f, 0.42f) { drawCircle(Brush.radialGradient(listOf(t.paper.copy(alpha = 0.85f), t.paper.copy(alpha = 0.6f), Color.Transparent), center, size.width * 0.72f), size.width * 0.72f) }
            } else Modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (running > 0) "ASTRA가 토론을 이끄는 중" else if (ready.isNotEmpty()) "ASTRA 대기 중" else "ASTRA · AI 연결 필요", color = skin.ink,
                style = type.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, shadow = halo, letterSpacing = if (skin.deco == SkinDeco.Pixel) 0.sp else type.titleMedium.letterSpacing))
            Text(skin.tagline, color = skin.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = (if (skin.taglineFont != null) TextStyle(fontFamily = skin.taglineFont, fontStyle = if (skin.taglineFont == SerifItalic) FontStyle.Italic else FontStyle.Normal, fontSize = if (skin.taglineFont == SerifItalic) 16.sp else 13.sp)
                else type.labelLarge.copy(fontSize = 13.sp)).copy(shadow = halo))
            }
        }
        val pill = t.skinPill()
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).tRise(2), horizontalArrangement = Arrangement.Center) {
            Row(Modifier.heightIn(min = 48.dp).tGlass(30, shape = pill).clickable { nav.go(Route.NewWork) }.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = t.accent, modifier = Modifier.size(16.dp))
                Text("  맞는 AI 자동 배정", color = skin.ink, style = type.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold))
                Icon(Icons.Rounded.UnfoldMore, null, tint = skin.faint, modifier = Modifier.padding(start = 6.dp).size(15.dp))
            }
        }
        // quick asks on one row that scrolls sideways to the screen edge (two rows pushed the control card under the ask bar);
        // each chip sits in a 48dp-tall touch band
        ChipRow(Modifier.padding(top = 4.dp).tRise(3)) {
            listOf("무엇이든 묻기", "코딩 도우미", "이미지 만들기", "하루 계획", "기획서 초안", "뉴스 정리").forEachIndexed { i, q ->
                Box(Modifier.clickable(interactionSource = null, indication = null) { HomeAsk.fill(q) }.padding(vertical = 6.dp)) {
                    Text(q, color = skin.ink, style = type.labelMedium, maxLines = 1, modifier = Modifier.tGlass(31 + i, shape = pill).clickable { HomeAsk.fill(q) }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }

        // 3 · control card, compact so all of it shows above the ask bar: the dial with the AI count on the left,
        // name, numbers, ON switch and the three round keys on the right
        TGlass(Modifier.fillMaxWidth().padding(top = 8.dp), 2, onClick = { nav.go(Route.Agents) }, pad = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { tDial(skin, t.accent, doneFrac * grow.value, if (astraOn) skin.time(clock.value) else 0f) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TCount(ready.size, type.displaySmall.copy(fontSize = 32.sp, fontWeight = FontWeight.ExtraLight, lineHeight = 34.sp), skin.ink) { "%02d".format(it) }
                        Text("AI 연결", color = skin.ink2, style = type.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp))
                    }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("ASTRA 코어", color = skin.ink, style = type.titleSmall.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
                            Text("결론 $done · 진행 중 $running", color = skin.ink2, style = type.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TToggle(astraOn) { astraOn = it }
                    }
                    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                .border(1.dp, skin.wellRim, pill).padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
}

@Composable
private fun TSection(title: String, more: String?, i: Int, onMore: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 12.dp).tRise(i), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = s.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, shadow = s.halo()), modifier = Modifier.weight(1f))
        if (more != null) Text(more, color = s.ink, style = MaterialTheme.typography.labelMedium.copy(shadow = s.halo()), modifier = Modifier.clickable(onClick = onMore).padding(horizontal = 8.dp, vertical = 14.dp))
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
    // a 48dp touch band around the pill
    Box(Modifier.heightIn(min = 48.dp).clickable(src, null, onClick = onClick), contentAlignment = Alignment.Center) {
    Row(Modifier.graphicsLayer { scaleX = sc; scaleY = sc; translationX = push * 6f; translationY = push * 6f }
        .themePrimary(t).buttonMaterial(t, shape, false).clip(shape)
        .drawWithContent { drawContent()
            if (retro) return@drawWithContent
            val p = (clock.value % 3.5f) / 3.5f; val x = size.width * (p * 2f - 0.5f)
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = if (s.dark) 0.35f else 0.5f), Color.Transparent), startX = x - 40f, endX = x + 40f)) }
        .padding(horizontal = if (small) 14.dp else 18.dp, vertical = if (small) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge.copy(fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.Medium))
        if (!small) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = ink, modifier = Modifier.padding(start = 6.dp).size(16.dp))
    }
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
    Box(Modifier.size(48.dp).graphicsLayer { scaleX = sc; scaleY = sc }.tGlass(20 + i, pressed, sh)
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
    HomeAsk.Keep()
    val text = HomeAsk.state.text.toString()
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
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Image(painterResource(s.orbArt()), null, Modifier.size(28.dp)) }
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (text.isEmpty()) Text("ASTRA에게 무엇이든 물어보세요", color = s.ink2, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                BasicTextField(HomeAsk.state, lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine, textStyle = MaterialTheme.typography.bodyMedium.copy(color = s.ink),
                    cursorBrush = SolidColor(t.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    onKeyboardAction = { if (HomeAsk.state.text.isNotBlank()) onSend(HomeAsk.state.text.toString().trim()) }, modifier = Modifier.fillMaxWidth().focusRequester(fr))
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

/** The home's cards sit on a denser layer of the page colour than cards elsewhere: the home photos are the busiest. */
private fun AvoTheme.homeBase(s: Skin): Color =
    if (s.dark) androidx.compose.ui.graphics.lerp(paper2, paper, 0.3f).copy(alpha = 0.8f) else paper2.copy(alpha = 0.74f)

/** A soft halo under text that sits straight on the photo. */
private fun Skin.halo() = Shadow(if (dark) Color.Black.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.95f), Offset(0f, if (dark) 1.5f else 0f), if (dark) 16f else 12f)

/** Lets a row run out to the screen edges, past the page's 20dp side padding. */
private fun Modifier.bleed(x: Dp) = layout { m, c ->
    val px = x.roundToPx()
    val p = m.measure(c.copy(minWidth = (c.minWidth + 2 * px), maxWidth = if (c.hasBoundedWidth) c.maxWidth + 2 * px else c.maxWidth))
    layout(c.maxWidth, p.height) { p.place(-px, 0) }
}

/** Fades content out at the left and right edges. */
private fun Modifier.edgeFade(w: Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val f = (w.toPx() / size.width).coerceIn(0f, 0.3f)
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** One row of chips that scrolls sideways edge to edge, centred when it fits. */
@Composable
private fun ChipRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().bleed(20.dp)) {
        val w = maxWidth
        Row(Modifier.edgeFade(20.dp).horizontalScroll(rememberScrollState()).widthIn(min = w).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** The chrome ball's radius as a share of the orb box (the picture fills 82% of it, the ball 96.5% of the picture). */
private const val ORB_R = 0.395f

/** The first screen of the home, sized to the phone: the stage takes the height left over once the whole control card stands above the ask bar. */
internal data class HomeFit(val stage: Dp, val orb: Dp)
internal fun homeFit(screen: Dp): HomeFit {
    val extra = (screen - 799.dp).coerceIn((-36).dp, 56.dp)
    return HomeFit(232.dp + extra, 184.dp + extra * 0.55f)
}

/** The chrome orb in the theme's dress: its metal tinted (gold, amber, rose, copper, jade...), a rim light in the theme's colour, and an accessory. */
@Composable
private fun SkinnedOrb(thinking: Boolean, orb: Dp) {
    val s = LocalSkin.current
    val t = avo
    val clock = LocalTClock.current
    val step = s.motion == SkinMotion.Step
    Box(Modifier.size(orb).graphicsLayer {
        // it hovers, a little faster while ASTRA is thinking
        val tt = s.time(clock.value) * (if (thinking) 2.4f else 1f)
        translationY = (if (step) floor(sin(tt * 1.2f) * 1.5f) * 2f else sin(tt * 0.9f) * 2.5f) * density
        rotationZ = if (s.deco == SkinDeco.Snow) sin(tt * 0.7f) * 2.2f else 0f
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (s.deco == SkinDeco.Snow) -0.4f else 0.5f)
    }, contentAlignment = Alignment.Center) {
        // the tints blend with the ball only, so they get a layer of their own; the accessories may reach past it
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }, contentAlignment = Alignment.Center) {
        Image(painterResource(s.orbArt()), "ASTRA", Modifier.fillMaxSize(0.82f).graphicsLayer {
            val tt = clock.value
            if (!step) { val k = 1f + 0.012f * sin(tt * (if (thinking) 4f else 1.4f)); scaleX = k; scaleY = k; rotationZ = 7f * sin(tt * 0.17f) }
        })
        Canvas(Modifier.fillMaxSize()) { orbSkin(s, t.accent, s.time(clock.value)) }
        }
        Canvas(Modifier.fillMaxSize()) { orbAccessory(s, s.time(clock.value)) }
    }
}

private fun polar(c: Offset, r: Float, deg: Float): Offset { val a = deg * PI.toFloat() / 180f; return c + Offset(cos(a) * r, sin(a) * r) }

private fun DrawScope.orbSkin(s: Skin, accent: Color, t: Float) {
    val c = center
    val r = size.minDimension * ORB_R
    val ball = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r * 0.985f)) }
    when (s.deco) {
        SkinDeco.Crack -> clipPath(ball) {
            // a band of light that slides over the broken glass
            val x = c.x - r + ((t * 0.16f) % 1f) * r * 4f - r
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent), Offset(x, c.y - r), Offset(x + r * 0.7f, c.y - r * 0.6f)), Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), blendMode = BlendMode.Screen)
        }
        SkinDeco.Hud -> {
            drawCircle(accent.copy(alpha = 0.85f * flicker(t, 2)), r, c, style = Stroke(1.6.dp.toPx()))
            clipPath(ball) {
                val y = c.y - r + ((t * 0.45f) % 1f) * r * 2f
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.45f), Color.Transparent), y - 10f, y + 10f), Offset(c.x - r, y - 10f), Size(2 * r, 20f))
                var yy = c.y - r; while (yy < c.y + r) { drawLine(Color(0x22000000), Offset(c.x - r, yy), Offset(c.x + r, yy), 1f); yy += 3.dp.toPx() }
            }
        }
        SkinDeco.Lantern -> clipPath(ball) {
            // a candle inside: warm light from below that flickers
            val f = flicker(t, 4)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC46B).copy(alpha = 0.55f * f), Color.Transparent), c + Offset(0f, r * 0.75f), r * 1.1f), r, c, blendMode = BlendMode.Screen)
        }
        else -> {}
    }
    // rim light in the theme's colour, slowly travelling around the ball
    if (s.deco != SkinDeco.Pixel) rotate(t * 18f, c) {
        drawArc(Brush.sweepGradient(listOf(Color.Transparent, s.rimA.copy(alpha = 0.75f), Color.Transparent, Color.Transparent, s.rimB.copy(alpha = 0.5f), Color.Transparent), c),
            0f, 360f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(1.4.dp.toPx()), blendMode = BlendMode.Screen)
    }
}

/** What the ball wears: a snow-dusted bauble cap, a maple leaf, a blossom, dew, a gold ring, glints. */
private fun DrawScope.orbAccessory(s: Skin, t: Float) {
    val c = center
    val r = size.minDimension * ORB_R
    when (s.deco) {
        SkinDeco.Snow -> { snowCap(c, r, t); baubleCap(c, r, r * 0.62f) }
        SkinDeco.Stitch -> translate(polar(c, r * 0.96f, 305f).x, polar(c, r * 0.96f, 305f).y) { rotate(-35f + 7f * sin(t * 0.9f), Offset.Zero) { rotate(62f, Offset.Zero) { maple(r * 0.34f, Color(0xFFD8481E), 1f) } } }
        SkinDeco.Petal -> { sakura(polar(c, r * 0.97f, 214f), r * 0.17f, 40f - t * 5f, 1f); sakura(polar(c, r * 0.95f, 234f), r * 0.27f, t * 6f, 1f) }
        SkinDeco.Leafy -> {
            // dew: two drops resting and one that slides down the curve
            for ((deg, sz) in listOf(220f to 0.075f, 320f to 0.055f)) dew(polar(c, r * 0.82f, deg), r * sz)
            val ph = (t % 7f) / 7f
            dew(polar(c, r * 0.9f, 300f + 60f * ph * ph), r * 0.06f)
        }
        SkinDeco.Gold -> {
            // the front half of a tilted gold ring (the back half is drawn behind the ball, on the stage)
            rotate(-16f, c) { drawArc(Brush.horizontalGradient(listOf(Color(0xFF8C6526), Color(0xFFFFE9A8), Color(0xFFC9A04A)), c.x - r * 1.42f, c.x + r * 1.42f), 0f, 180f, false,
                Offset(c.x - r * 1.42f, c.y - r * 0.32f), Size(r * 2.84f, r * 0.64f), style = Stroke(2.2.dp.toPx())) }
            val g = (t % 5f) / 5f
            if (g < 0.16f) { val k = sin(g / 0.16f * PI.toFloat()); val o = c + Offset(r * 0.42f, -r * 0.5f)
                drawLine(Color.White.copy(alpha = k), o - Offset(r * 0.22f * k, 0f), o + Offset(r * 0.22f * k, 0f), 1.5f); drawLine(Color.White.copy(alpha = k), o - Offset(0f, r * 0.3f * k), o + Offset(0f, r * 0.3f * k), 1.5f) }
        }
        SkinDeco.Stars -> { val k = 0.5f + 0.5f * sin(t * 1.7f); val o = c + Offset(r * 0.5f, -r * 0.55f)
            drawLine(Color(0xFFFAF1DC).copy(alpha = k), o - Offset(r * 0.2f * k, 0f), o + Offset(r * 0.2f * k, 0f), 1.3f); drawLine(Color(0xFFFAF1DC).copy(alpha = k), o - Offset(0f, r * 0.28f * k), o + Offset(0f, r * 0.28f * k), 1.3f) }
        SkinDeco.Waves -> { // a sun glint and its little flare
            val o = c + Offset(-r * 0.45f, -r * 0.55f); val k = 0.75f + 0.25f * sin(t * 1.2f)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * k), Color(0x00FFF2C0)), o, r * 0.3f), r * 0.3f, o)
            drawCircle(Color(0xFFFFE283).copy(alpha = 0.35f * k), r * 0.07f, c + Offset(r * 0.5f, r * 0.62f))
        }
        else -> {}
    }
}

/** A drift of snow settled on the top of the ball: lumpy, lit from above, blue in its shade, with a sparkle on the crest. */
private fun DrawScope.snowCap(c: Offset, r: Float, t: Float) {
    val n = 44
    val path = Path()
    for (i in 0..n) {
        val f = i / n.toFloat()
        val deg = 226f + 88f * f
        val th = r * (0.012f + 0.045f * sin(f * PI.toFloat())) * (1f + 0.32f * sin(f * 19f + 1f) + 0.18f * sin(f * 37f))
        val p = polar(c, r + th, deg)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    for (i in n downTo 0) { val p = polar(c, r * (0.985f - 0.10f * sin(i / n.toFloat() * PI.toFloat())) - r * 0.022f * sin(i * 0.62f), 226f + 88f * i / n); path.lineTo(p.x, p.y) }
    path.close()
    translate(0f, 2.5f) { drawPath(path, Color(0x55203048)) }
    drawPath(path, Brush.verticalGradient(listOf(Color.White, Color(0xFFF3F7FC), Color(0xFFB9CDE6)), c.y - r * 1.06f, c.y - r * 0.68f))
    drawPath(path, Color.White.copy(alpha = 0.9f), style = Stroke(1.1f))
    val sp = polar(c, r * 1.03f, 240f + 40f * (0.5f + 0.5f * sin(t * 0.5f))); val k = 0.5f + 0.5f * sin(t * 3f)
    drawLine(Color.White.copy(alpha = k), sp - Offset(6f * k, 0f), sp + Offset(6f * k, 0f), 1.2f); drawLine(Color.White.copy(alpha = k), sp - Offset(0f, 8f * k), sp + Offset(0f, 8f * k), 1.2f)
}

private fun DrawScope.dew(o: Offset, r: Float) {
    drawCircle(Color(0x33000000), r, o + Offset(0f, r * 0.35f))
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), Color(0x99CDE8C0), Color(0x55FFFFFF)), o + Offset(-r * 0.3f, -r * 0.3f), r * 1.2f), r, o)
}

private fun DrawScope.bat(o: Offset, s: Float, flap: Float, col: Color) {
    val f = 0.35f + 0.65f * flap
    val p = Path().apply {
        moveTo(o.x, o.y - s * 0.12f)
        quadraticTo(o.x - s * 0.45f, o.y - s * 0.55f * f, o.x - s, o.y - s * 0.25f * f)
        quadraticTo(o.x - s * 0.75f, o.y + s * 0.02f, o.x - s * 0.5f, o.y + s * 0.12f)
        quadraticTo(o.x - s * 0.25f, o.y + s * 0.02f, o.x, o.y + s * 0.22f)
        quadraticTo(o.x + s * 0.25f, o.y + s * 0.02f, o.x + s * 0.5f, o.y + s * 0.12f)
        quadraticTo(o.x + s * 0.75f, o.y + s * 0.02f, o.x + s, o.y - s * 0.25f * f)
        quadraticTo(o.x + s * 0.45f, o.y - s * 0.55f * f, o.x, o.y - s * 0.12f)
        close()
    }
    drawPath(p, col)
}

/**
 * The stage around the orb, in the theme's manner: a glow that breathes, then the theme's own instrument —
 * a tick ring with tilted orbits for most, a gold deco sunburst and ring for luxury, sun rays for summer,
 * a constellation for midnight, a stepped pixel ring for retro, a carved stone dial for stone, a segmented
 * data ring for cyber, a ring that splits and mends with drifting shards for fracture — and its orbiters
 * (snowflakes, petals, leaves, bats and lanterns, fireflies of light, diamonds).
 */
private fun DrawScope.stage(s: Skin, accent: Color, t: Float, busy: Boolean, orbR: Float) {
    val c = center
    val pulse = 1f + 0.06f * sin(t * (if (busy) 2.4f else 1.1f))
    val g = orbR * 2.2f * pulse
    val glow = if (s.deco == SkinDeco.Pixel) accent.copy(alpha = 0.14f) else s.glow[0].copy(alpha = (s.glow[0].alpha * 1.5f).coerceAtMost(0.55f))
    drawCircle(Brush.radialGradient(listOf(glow, accent.copy(alpha = 0.07f), Color.Transparent), c, g), g, c)
    // the shadow the hovering ball drops on the world below it
    if (s.deco != SkinDeco.Snow) scale(1f, 0.16f, Offset(c.x, c.y + orbR * 1.16f)) {
        val sc = Offset(c.x, c.y + orbR * 1.16f)
        drawCircle(Brush.radialGradient(listOf((if (s.dark) Color.Black else s.ink).copy(alpha = if (s.dark) 0.6f else 0.32f), Color.Transparent), sc, orbR * 0.86f), orbR * 0.86f, sc)
    }
    val ring = if (s.dark) s.rimA else s.ink
    val r1 = orbR * 1.27f   // tick ring
    val r2 = orbR * 1.46f  // outer arcs
    val square = s.deco == SkinDeco.Pixel || s.deco == SkinDeco.Hud
    fun ripples(col: Color, w: Float) {
        for (k in 0..2) {
            val p0 = ((t / 3f + k / 3f) % 1f); val p = if (s.motion == SkinMotion.Step) floor(p0 * 5f) / 5f else p0
            drawCircle(col.copy(alpha = col.alpha * (1 - p)), orbR * (1.03f + 0.5f * p), c, style = Stroke(w))
        }
    }
    fun ticks(col: Color, n: Int = 72, every: Int = 6, w: Float = 1f, speed: Float = -12f) = rotate(t * speed, c) {
        for (i in 0 until n) { val a = i * (360f / n) * PI.toFloat() / 180; val long = i % every == 0; val l = if (long) 8f else 3.5f
            drawLine(col.copy(alpha = col.alpha * (if (long) 1f else 0.4f)), c + Offset(cos(a) * r1, sin(a) * r1), c + Offset(cos(a) * (r1 - l), sin(a) * (r1 - l)), if (long) w * 1.4f else w) }
    }
    fun orbits(col: Color) {
        for ((k, tilt) in listOf(0 to -24f, 1 to 34f)) rotate(tilt, c) {
            val w = orbR * 3.0f; val h = orbR * 0.78f
            drawOval(col.copy(alpha = 0.3f), Offset(c.x - w / 2, c.y - h / 2), Size(w, h), style = Stroke(1.2f))
            val a = t * (if (k == 0) 0.45f else -0.3f)
            val sat = Offset(c.x + (w / 2) * cos(a), c.y + (h / 2) * sin(a))
            drawCircle(accent.copy(alpha = 0.3f), 9f, sat); drawCircle(if (k == 0) accent else ring, 4f, sat)
        }
    }
    fun arcs(col: Color, w: Float, crack: Boolean = false) = rotate(t * 7f, c) {
        for (k in 0 until 4) {
            val gap = if (crack) 12f * (0.5f + 0.5f * sin(t * 0.8f + k * 1.7f)) else 0f
            drawArc(col, k * 90f + 12f + gap, 46f - gap, false, Offset(c.x - r2, c.y - r2), Size(2 * r2, 2 * r2), style = Stroke(w, cap = if (square) StrokeCap.Butt else StrokeCap.Round))
        }
    }
    when (s.deco) {
        SkinDeco.Gold -> {
            // art-deco sunburst: fine gold rays fanning out, long and short, breathing
            val gold = Color(0xFFE3C06E)
            for (i in 0 until 56) {
                val a = i * (360f / 56f) * PI.toFloat() / 180f
                val long = i % 2 == 0
                val k = 0.75f + 0.25f * sin(t * 0.8f + i * 0.4f)
                val ra = orbR * 1.12f; val rb = orbR * (if (long) 2.1f else 1.62f) * (0.96f + 0.04f * k)
                drawLine(Brush.linearGradient(listOf(gold.copy(alpha = 0.42f * k), gold.copy(alpha = 0f)), c + Offset(cos(a) * ra, sin(a) * ra), c + Offset(cos(a) * rb, sin(a) * rb)),
                    c + Offset(cos(a) * ra, sin(a) * ra), c + Offset(cos(a) * rb, sin(a) * rb), if (long) 1.3f else 0.8f)
            }
            drawCircle(gold.copy(alpha = 0.55f), r1, c, style = Stroke(0.9f)); drawCircle(gold.copy(alpha = 0.32f), r1 + 5f, c, style = Stroke(0.6f))
            rotate(t * 2f, c) { for (k in 0 until 4) { val o = polar(c, r1 + 2.5f, k * 90f)
                drawPath(Path().apply { moveTo(o.x, o.y - 7f); lineTo(o.x + 4.5f, o.y); lineTo(o.x, o.y + 7f); lineTo(o.x - 4.5f, o.y); close() }, Color(0xFFFADB90)) } }
            // the back half of the tilted ring, behind the ball
            rotate(-16f, c) { drawArc(Color(0xFF8C6526).copy(alpha = 0.85f), 180f, 180f, false, Offset(c.x - orbR * 1.42f, c.y - orbR * 0.32f), Size(orbR * 2.84f, orbR * 0.64f), style = Stroke(2.2.dp.toPx())) }
        }
        SkinDeco.Waves -> {
            // sun rays turning slowly behind the orb
            rotate(t * 4f, c) { for (i in 0 until 12) drawArc(Brush.radialGradient(listOf(Color(0x66FFE08A), Color(0x00FFE08A)), c, orbR * 2.1f), i * 30f, 11f, true, Offset(c.x - orbR * 2.1f, c.y - orbR * 2.1f), Size(orbR * 4.2f, orbR * 4.2f)) }
            ticks(ring.copy(alpha = 0.35f)); orbits(ring); ripples(ring.copy(alpha = 0.14f), 1.2f)
        }
        SkinDeco.Stars -> {
            // a constellation around the orb, its lines and stars twinkling
            val rnd = kotlin.random.Random(17)
            val pts = (0 until 9).map { i -> polar(c, orbR * (1.45f + 0.5f * rnd.nextFloat()), i * 40f + rnd.nextFloat() * 22f) }
            val star = Color(0xFFFAF1DC)
            for (i in pts.indices) if (i % 4 != 3) drawLine(star.copy(alpha = 0.22f), pts[i], pts[(i + 1) % pts.size], 0.9f)
            pts.forEachIndexed { i, p -> val k = 0.5f + 0.5f * sin(t * (1.1f + i * 0.17f) + i * 2f)
                drawCircle(star.copy(alpha = 0.5f + 0.5f * k), 2.2f, p)
                if (i % 3 == 0) { val L = 8f * k; drawLine(star.copy(alpha = 0.6f * k), p - Offset(L, 0f), p + Offset(L, 0f), 1f); drawLine(star.copy(alpha = 0.6f * k), p - Offset(0f, L), p + Offset(0f, L), 1f) } }
            ticks(ring.copy(alpha = 0.4f)); orbits(ring); ripples(ring.copy(alpha = 0.12f), 1.2f)
        }
        SkinDeco.Pixel -> {
            // stepped rings of square blocks; the outer one ticks round in hard steps
            val cell = 6.dp.toPx()
            fun pixelRing(rr: Float, step: Float, col: Color, skip: (Int) -> Boolean) {
                var a = 0f; var i = 0
                while (a < 360f) { if (!skip(i)) { val p = polar(c, rr, a); drawRect(col, Offset(floor(p.x / cell) * cell, floor(p.y / cell) * cell), Size(cell - 1f, cell - 1f)) }; a += step; i++ }
            }
            pixelRing(r1, 3.2f, s.ink.copy(alpha = 0.75f)) { false }
            val off = (floor(t * 2f) % 8).toInt()
            pixelRing(r2, 4f, accent) { ((it + off) % 8) >= 3 }
            ripples(s.ink.copy(alpha = 0.2f), 2f)
        }
        SkinDeco.Dust -> {
            // a carved stone dial: a wide groove, shadowed above and lit below, with notches every hour
            drawCircle(Color(0x1F2A221D), r1, c, style = Stroke(9.dp.toPx()))
            drawArc(Brush.verticalGradient(listOf(Color(0x332A221D), Color.Transparent), c.y - r1, c.y), 180f, 180f, false, Offset(c.x - r1 + 4.dp.toPx(), c.y - r1 + 4.dp.toPx()), Size(2 * r1 - 8.dp.toPx(), 2 * r1 - 8.dp.toPx()), style = Stroke(1.5f))
            drawArc(Color(0xAAFFFFFF), 0f, 180f, false, Offset(c.x - r1 - 4.5.dp.toPx(), c.y - r1 - 4.5.dp.toPx()), Size(2 * r1 + 9.dp.toPx(), 2 * r1 + 9.dp.toPx()), style = Stroke(1.5f))
            for (i in 0 until 12) { val a = i * 30f; drawLine(s.ink.copy(alpha = if (i % 3 == 0) 0.5f else 0.25f), polar(c, r2 - 4f, a), polar(c, r2 + (if (i % 3 == 0) 8f else 4f), a), if (i % 3 == 0) 2f else 1.2f) }
            rotate(t * 3f, c) { drawArc(accent.copy(alpha = 0.55f), -100f, 20f, false, Offset(c.x - r2, c.y - r2), Size(2 * r2, 2 * r2), style = Stroke(2f, cap = StrokeCap.Round)) }
            ripples(s.ink.copy(alpha = 0.10f), 1f)
        }
        SkinDeco.Hud -> {
            // three segmented data rings turning against each other, read-out blocks on the outer one
            rotate(t * 20f, c) { for (k in 0 until 6) drawArc(accent.copy(alpha = 0.75f), k * 60f, 34f, false, Offset(c.x - r1, c.y - r1), Size(2 * r1, 2 * r1), style = Stroke(2.5f)) }
            rotate(-t * 9f, c) { for (k in 0 until 24) if (k % 5 != 0) drawArc(s.rimB.copy(alpha = 0.5f), k * 15f, 9f, false, Offset(c.x - r2, c.y - r2), Size(2 * r2, 2 * r2), style = Stroke(4f)) }
            val r0 = orbR * 1.1f
            rotate(t * 40f, c) { drawArc(accent.copy(alpha = 0.9f * flicker(t, 5)), 0f, 70f, false, Offset(c.x - r0, c.y - r0), Size(2 * r0, 2 * r0), style = Stroke(1.5f)) }
            ripples(accent.copy(alpha = 0.16f), 2f)
            val L = 22f; val m = orbR * 1.66f; val col = accent.copy(alpha = 0.6f * flicker(t, 9))
            for ((sx, sy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) { val p = c + Offset(sx * m, sy * m * 0.92f)
                drawLine(col, p, p - Offset(sx * L, 0f), 2f); drawLine(col, p, p - Offset(0f, sy * L), 2f) }
        }
        SkinDeco.Crack -> {
            arcs(ring.copy(alpha = 0.45f), 1.4f, crack = true); ticks(ring.copy(alpha = 0.35f)); ripples(ring.copy(alpha = 0.12f), 1.2f)
            // shards drifting on an orbit, each a sliver of prism
            for (i in 0 until 7) {
                val a = t * (0.18f + (i % 3) * 0.05f) + i * 0.9f
                val rr = orbR * (1.62f + 0.14f * sin(t * 0.5f + i))
                val o = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr * 0.85f)
                val sz = 5f + (i % 3) * 3f
                rotate(t * 30f + i * 50f, o) {
                    val p = Path().apply { moveTo(o.x, o.y - sz); lineTo(o.x + sz * 0.55f, o.y + sz * 0.6f); lineTo(o.x - sz * 0.45f, o.y + sz * 0.3f); close() }
                    drawPath(p, Brush.linearGradient(listOf(Color(0xCCE6F4FE), Color(0x99E8C3E4), Color(0x66B9DEF4)), o - Offset(sz, sz), o + Offset(sz, sz)))
                    drawPath(p, Color.White.copy(alpha = 0.7f), style = Stroke(0.8f))
                }
            }
        }
        SkinDeco.Frost -> {
            // a prismatic halo
            rotate(t * 10f, c) { drawCircle(Brush.sweepGradient(listOf(Color(0x99BBCFEF), Color(0x88F7CCC4), Color(0x66FFFFFF), Color(0x99C9F0E4), Color(0x99BBCFEF)), c), r1 + 6f, c, style = Stroke(3.dp.toPx())) }
            ticks(ring.copy(alpha = 0.35f)); orbits(ring); ripples(ring.copy(alpha = 0.10f), 1.2f)
        }
        else -> { arcs(ring.copy(alpha = 0.4f), 1.2f); ticks(ring.copy(alpha = 0.4f)); orbits(ring); ripples(ring.copy(alpha = 0.12f), 1.2f) }
    }
    // the theme's orbiters
    val n = when (s.deco) { SkinDeco.Snow, SkinDeco.Petal, SkinDeco.Stitch, SkinDeco.Leafy -> 7; SkinDeco.Lantern -> 6; SkinDeco.Waves -> 4; else -> 0 }
    for (i in 0 until n) {
        val a = t * (0.3f + (i % 2) * 0.1f) + i * (2f * PI.toFloat() / n)
        val rr = orbR * (1.64f + 0.12f * sin(t * 0.7f + i))
        val o = c + Offset(cos(a) * rr, sin(a) * rr * 0.85f)
        val z = 1.4f + 0.35f * sin(a)  // nearer ones a little bigger
        when (s.deco) {
            SkinDeco.Snow -> { drawCircle(Color.White.copy(alpha = 0.9f), 2.6f * z, o); for (k in 0 until 3) { val b = k * PI.toFloat() / 3 + t * 0.6f; drawLine(Color.White.copy(alpha = 0.75f), o - Offset(cos(b) * 6f * z, sin(b) * 6f * z), o + Offset(cos(b) * 6f * z, sin(b) * 6f * z), 1.3f) } }
            SkinDeco.Petal -> rotate(a * 57f + t * 40f, o) { drawOval(Color(0xFFF7B6C8), Offset(o.x - 7f * z, o.y - 4f * z), Size(14f * z, 8f * z)); drawOval(Color(0x88FFFFFF), Offset(o.x - 4.5f * z, o.y - 2.5f * z), Size(5f * z, 2.5f * z)) }
            SkinDeco.Stitch -> rotate(a * 57f + t * 30f, o) { translate(o.x, o.y) { leaf(8f * z, if (i % 2 == 0) Color(0xFFEA6F2F) else Color(0xFFEFA831)) } }
            SkinDeco.Leafy -> rotate(a * 57f, o) { translate(o.x, o.y) { leaf(7.5f * z, if (i % 2 == 0) Color(0xFF6CB26F) else Color(0xFFA0B747)) } }
            SkinDeco.Lantern -> if (i % 2 == 0) bat(o, 9f * z, 0.5f + 0.5f * sin(t * 9f + i * 2f), Color(0xFF1A0E22).copy(alpha = 0.9f))
                else { val f = flicker(t, i); drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC070).copy(alpha = 0.7f * f), Color.Transparent), o, 16f), 16f, o); drawCircle(Color(0xFFFFE08A).copy(alpha = f), 2.8f, o) }
            SkinDeco.Waves -> drawCircle(Color(0xFF46AEC5).copy(alpha = 0.55f), (5f + 2f * sin(t * 2f + i)) * z, o, style = Stroke(1.6f))
            else -> {}
        }
    }
}
