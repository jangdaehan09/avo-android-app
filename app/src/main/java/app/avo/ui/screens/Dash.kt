package app.avo.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The default (graphite) home: a dashboard of frosted-glass tiles over slowly drifting light.
 * Motion is everywhere but quiet: tiles rise in one after another, light sweeps across the
 * glass, dials turn, numbers count up, the wave breathes. "Reduce motion" stills all of it.
 * Every number on it is real app data.
 */

private object G {
    val ink = Color(0xFFEEF0F3); val ink2 = Color(0xFFB4B8BE); val faint = Color(0xFF7C8087)
    val silverHi = Color(0xFFF6F7F9); val silverMid = Color(0xFFA4A8AE); val silverLo = Color(0xFF3A3C40)
    val label = TextStyle(fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
}

/** Seconds since the home opened, ticking about 30 times a second; frozen when motion is reduced. Read it only while drawing. */
@Composable
private fun rememberClock(): State<Float> {
    val reduce by Prefs.reduceMotion.collectAsStateWithLifecycle()
    return produceState(0f, reduce) {
        if (reduce) return@produceState
        var start = 0L; var last = 0L
        while (true) withFrameNanos { n ->
            if (start == 0L) start = n
            if (n - last >= 32_000_000L) { last = n; value = (n - start) / 1e9f }
        }
    }
}

private val LocalClock = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/** Rises and fades in, a beat after the tile before it. */
@Composable
private fun Modifier.rise(i: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(60L * i); a.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 140f)) }
    return graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationY = (1f - a.value) * 60f; scaleX = 0.94f + 0.06f * a.value; scaleY = scaleX }
}

/** Frosted glass: milky top, clear bottom, a bright diagonal rim, and a band of light that sweeps across now and then. */
@Composable
private fun Modifier.glass(radius: Dp = 22.dp, seed: Int = 0, pressed: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    val clock = LocalClock.current
    return this
        .shadow(if (pressed) 4.dp else 14.dp, shape, ambientColor = Color.Black, spotColor = Color(0xAA000000))
        .clip(shape)
        .background(Brush.verticalGradient(listOf(Color(if (pressed) 0x30FFFFFF else 0x22FFFFFF), Color(0x0CFFFFFF), Color(0x14000000))))
        .border(1.dp, Brush.linearGradient(listOf(Color(0x88FFFFFF), Color(0x14FFFFFF), Color(0x10FFFFFF), Color(0x55FFFFFF))), shape)
        .drawWithContent {
            drawRect(Brush.verticalGradient(listOf(Color(0x1CFFFFFF), Color.Transparent), endY = size.height * 0.35f))
            drawContent()
            // a light band crossing the glass every ~7 s, each tile a little later than the last
            val p = ((clock.value + seed * 0.37f) % 7f) / 7f * 2.2f - 0.6f
            val x = p * size.width
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x16FFFFFF), Color.Transparent),
                start = Offset(x - size.width * 0.35f, 0f), end = Offset(x + size.width * 0.1f, size.height)))
        }
}

@Composable
private fun Glass(modifier: Modifier, i: Int, onClick: (() -> Unit)? = null, pad: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    Column(
        modifier.rise(i).graphicsLayer { scaleX = s; scaleY = s }.glass(seed = i, pressed = pressed)
            .then(if (onClick != null) Modifier.clickable(src, null, onClick = onClick) else Modifier)
            .padding(pad),
        horizontalAlignment = Alignment.CenterHorizontally, content = content,
    )
}

@Composable private fun Cap(s: String, color: Color = G.faint) = Text(s.uppercase(), color = color, style = G.label, maxLines = 1, overflow = TextOverflow.Clip)

/** A number that counts up to its value. */
@Composable
private fun Count(n: Int, style: TextStyle, modifier: Modifier = Modifier, color: Color = G.ink, fmt: (Int) -> String = { "$it" }) {
    var target by remember { mutableIntStateOf(0) }
    LaunchedEffect(n) { delay(250); target = n }
    val v by animateIntAsState(target, tween(900, easing = FastOutSlowInEasing), label = "count")
    Text(fmt(v), color = color, style = style, modifier = modifier)
}

/** A silver ball; the highlight slides around it as if the light were moving. */
private fun DrawScope.knob(c: Offset, r: Float, lit: Boolean, t: Float, phase: Float) {
    val a = t * 0.6f + phase
    val hl = Offset(cos(a) * r * 0.4f, -r * 0.45f + sin(a) * r * 0.12f)
    drawCircle(Color(0x66000000), r * 1.08f, c + Offset(0f, r * 0.35f))
    drawCircle(Brush.radialGradient(listOf(G.silverHi, G.silverMid, G.silverLo), center = c + hl, radius = r * 1.6f), r, c)
    drawCircle(Color(0x55FFFFFF), r, c, style = Stroke(1f))
    if (lit) {
        val pulse = 0.5f + 0.5f * sin(t * 3f + phase)
        drawCircle(Color(0xFFDFE3E8).copy(alpha = 0.4f + 0.6f * pulse), r * 0.18f, c + Offset(r * 1.75f, 0f))
        drawCircle(Color(0x33DFE3E8), r * (0.3f + 0.3f * pulse), c + Offset(r * 1.75f, 0f))
    }
}

@Composable
private fun Knob(size: Dp, lit: Boolean = false, phase: Float = 0f) {
    val clock = LocalClock.current
    Canvas(Modifier.size(size)) { knob(center, this.size.minDimension / 2.4f, lit, clock.value, phase) }
}

/** Dial: a slowly turning tick ring and a bright arc that sweeps up to the share that is done. */
private fun DrawScope.dial(frac: Float, t: Float) {
    val r = size.minDimension / 2f - 6f
    val f = frac.coerceIn(0.02f, 1f)
    drawCircle(Brush.radialGradient(listOf(Color(0x1AFFFFFF), Color.Transparent), radius = r * (0.9f + 0.08f * sin(t * 1.4f))), r)
    drawCircle(Color(0x22FFFFFF), r, style = Stroke(1.2f))
    rotate(t * 6f) {
        for (i in 0 until 60) {
            val a = (i / 60f) * 2 * PI - PI / 2
            val long = i % 5 == 0
            val r1 = r - (if (long) 9f else 5f)
            drawLine(Color(if (long) 0x88FFFFFF else 0x33FFFFFF), center + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()), center + Offset((cos(a) * (r - 2f)).toFloat(), (sin(a) * (r - 2f)).toFloat()), 1.2f)
        }
    }
    rotate(-t * 20f) { drawArc(Color(0x30FFFFFF), 0f, 40f, false, Offset(center.x - r + 14f, center.y - r + 14f), Size(2 * r - 28f, 2 * r - 28f), style = Stroke(1f)) }
    drawArc(Brush.sweepGradient(listOf(Color(0x00FFFFFF), G.silverHi, G.silverHi), center), -90f, 360f * f, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(3f, cap = StrokeCap.Round))
    val a = (-90f + 360f * f) * PI / 180
    val tip = center + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat())
    drawCircle(Color(0x44FFFFFF), 8f + 3f * sin(t * 3f), tip)
    drawCircle(G.silverHi, 4f, tip)
}

@Composable
fun DashHome(nav: Navigator, ask: (String) -> Unit, ready: List<AgentDef>, recent: List<Conversation>?, err: String?, unread: Int, onRetry: () -> Unit) {
    val clock = rememberClock()
    val all = recent.orEmpty()
    val running = all.count { it.status == "running" }
    val done = all.count { it.status == "done" }
    val today = LocalDate.now()
    val week = (6 downTo 0).map { d -> all.count { c -> c.updated_at?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() }.getOrNull() } == today.minusDays(d.toLong()) } }
    // charts grow in once the data is here
    val grow = remember { Animatable(0f) }
    LaunchedEffect(recent != null) { if (recent != null) { delay(350); grow.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) } }
    val doneFrac by animateFloatAsState(if (all.isEmpty()) 0f else done / all.size.toFloat(), tween(1400, 300, FastOutSlowInEasing), label = "dial")

    CompositionLocalProvider(LocalClock provides clock) {
    Screen(null, tab = Tab.Home, nav = nav, bottom = { AskPill(ask) { nav.go(Route.Voice) } }, backdrop = {
        // drifting light behind the glass, so the frost has something to show
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.value
            val w = size.width; val h = size.height
            fun glow(c: Color, x: Float, y: Float, r: Float) = drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r))
            glow(Color(0x339DB4D6), w * (0.2f + 0.15f * sin(t * 0.21f)), h * (0.15f + 0.05f * cos(t * 0.17f)), w * 0.7f)
            glow(Color(0x28E2C9A6), w * (0.85f + 0.1f * cos(t * 0.15f)), h * (0.5f + 0.07f * sin(t * 0.13f)), w * 0.6f)
            glow(Color(0x22B9C3D0), w * (0.4f + 0.2f * sin(t * 0.11f + 2f)), h * 0.85f, w * 0.75f)
        }
    }) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp).rise(0), verticalAlignment = Alignment.CenterVertically) {
            RoundGlyph(Icons.Rounded.Search, "기록 검색") { nav.go(Route.History) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("a:vo", color = G.ink, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Light, letterSpacing = 3.sp))
                Canvas(Modifier.width(44.dp).height(2.dp)) {
                    val p = (clock.value % 4f) / 4f
                    drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xAAFFFFFF), Color.Transparent), startX = size.width * (p * 2 - 1), endX = size.width * (p * 2)), Offset(0f, 1f), Offset(size.width, 1f), 1.5f)
                }
            }
            Box { RoundGlyph(Icons.Rounded.NotificationsNone, "알림") { nav.go(Route.Inbox) }
                if (unread > 0) Canvas(Modifier.align(Alignment.TopEnd).size(14.dp)) {
                    val p = (clock.value % 1.6f) / 1.6f
                    drawCircle(Color(0xFFE6B55D).copy(alpha = 1f - p), 3f + 9f * p); drawCircle(Color(0xFFE6B55D), 4f)
                } }
            Spacer(Modifier.width(8.dp))
            RoundGlyph(Icons.Rounded.Tune, "설정") { nav.go(Route.Settings) }
        }

        // row 1: connected AIs · ASTRA dial · running
        Row(Modifier.fillMaxWidth().height(206.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), 1, onClick = { nav.go(Route.Agents) }) {
                Cap("연결된 AI")
                Count(ready.size, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light), Modifier.padding(vertical = 6.dp))
                val shown = ready.take(4)
                if (shown.isEmpty()) {
                    Spacer(Modifier.weight(1f)); Knob(28.dp); Text("연결하기", color = G.ink2, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)); Spacer(Modifier.weight(1f))
                } else shown.forEachIndexed { i, a ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Knob(22.dp, lit = true, phase = i * 1.3f)
                        Text(a.name, color = G.ink2, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            Glass(Modifier.weight(1.25f).fillMaxHeight(), 2, onClick = { nav.go(Route.FullScale) }) {
                Cap("ASTRA")
                Box(Modifier.padding(top = 8.dp).size(112.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { dial(doneFrac * grow.value, clock.value) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Count(all.size, TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = 1.sp)) { "%02d".format(it) }
                        Text("최근 방", color = G.faint, fontSize = 9.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(if (ready.isEmpty()) "AI 연결 필요" else "결론 $done · 진행 $running", color = G.ink2, fontSize = 11.sp, maxLines = 1)
                Text("눌러서 풀스케일", color = G.faint, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), 3, onClick = { nav.go(Route.History) }) {
                Cap("진행 중")
                Count(running, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light), Modifier.padding(vertical = 6.dp))
                Canvas(Modifier.size(64.dp)) {
                    val r = size.minDimension / 2 - 4f
                    val t = clock.value
                    drawCircle(Color(0x26FFFFFF), r, style = Stroke(1.2f))
                    // radar: waves go out faster while something is running
                    val speed = if (running > 0) 1.4f else 3.5f
                    for (k in 0..1) { val p = ((t / speed + k * 0.5f) % 1f); drawCircle(Color.White.copy(alpha = 0.22f * (1 - p)), r * p, style = Stroke(1.2f)) }
                    rotate(t * (if (running > 0) 90f else 25f)) { drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color(0x40FFFFFF)), center), -60f, 60f, true, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r)) }
                    drawCircle(G.silverHi.copy(alpha = if (running > 0) 1f else 0.5f), 3.5f)
                }
                Spacer(Modifier.weight(1f))
                Text(if (running > 0) "토론이 돌고 있어요" else "쉬는 중", color = G.ink2, fontSize = 10.sp, textAlign = TextAlign.Center)
            }
        }

        // row 2: activity wave over the last 7 days, drawn in and gently breathing
        Glass(Modifier.fillMaxWidth().padding(top = 10.dp).height(78.dp), 4, onClick = { nav.go(Route.History) }, pad = 0.dp) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = clock.value
                    val g = grow.value
                    val max = (week.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
                    val pts = week.mapIndexed { i, v ->
                        val idle = 0.05f * sin(t * 1.2f + i * 0.9f)
                        Offset(size.width * (i + 0.5f) / 7f, size.height * (0.72f - (0.5f * v / max) * g + idle))
                    }
                    val p = Path().apply {
                        moveTo(0f, pts.first().y)
                        pts.forEachIndexed { i, o -> if (i == 0) lineTo(o.x, o.y) else { val q = pts[i - 1]; cubicTo((q.x + o.x) / 2, q.y, (q.x + o.x) / 2, o.y, o.x, o.y) } }
                        lineTo(size.width, pts.last().y)
                    }
                    val fill = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                    clipRect(right = size.width * g.coerceAtLeast(0.001f)) {
                        drawPath(fill, Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x03FFFFFF))))
                        drawPath(p, Color(0xCCFFFFFF), style = Stroke(1.6f))
                    }
                    // a bead running along the line
                    if (g > 0.99f) {
                        val bx = (t * 0.12f % 1f) * size.width
                        val seg = ((bx / size.width) * 7f - 0.5f).coerceIn(0f, 5.999f)
                        val a = pts[seg.toInt()]; val b = pts[seg.toInt() + 1]; val f = seg - seg.toInt()
                        val by = a.y + (b.y - a.y) * (f * f * (3 - 2 * f))
                        drawCircle(Color(0x33FFFFFF), 9f, Offset(bx, by)); drawCircle(G.silverHi, 3f, Offset(bx, by))
                    }
                    pts.forEachIndexed { i, o -> if (week[i] > 0) drawCircle(G.silverHi, 3.5f * g, o) }
                }
                Column(Modifier.align(Alignment.TopEnd).padding(10.dp), horizontalAlignment = Alignment.End) {
                    Cap("이번 주 활동"); Count(week.sum(), TextStyle(fontSize = 11.sp), color = G.ink2) { "${it}건" }
                }
            }
        }

        // row 3: four control knobs — the tools
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                Triple("작업방", Icons.Rounded.Groups, { nav.go(Route.NewWork) }),
                Triple("토론", Icons.Rounded.Forum, { nav.go(Route.NewDebate()) }),
                Triple("1:1", Icons.Rounded.ChatBubbleOutline, { nav.go(Route.NewChat) }),
                Triple("음성", Icons.Rounded.GraphicEq, { nav.go(Route.Voice) }),
            ).forEachIndexed { i, (label, icon, go) ->
                Glass(Modifier.weight(1f).height(104.dp), 5 + i, onClick = go, pad = 8.dp) {
                    Cap(label, G.ink2)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2 - 2f
                            val t = clock.value
                            drawCircle(Color(0x30000000), r)
                            drawCircle(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x08FFFFFF))), r - 3f)
                            drawCircle(Color(0x40FFFFFF), r - 3f, style = Stroke(1f))
                            rotate(t * (18f + i * 7f) * (if (i % 2 == 0) 1 else -1)) {
                                drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color(0xCCFFFFFF)), center), 0f, 120f, false, Offset(2f, 2f), Size(size.width - 4f, size.height - 4f), style = Stroke(1.6f, cap = StrokeCap.Round))
                            }
                        }
                        Icon(icon, label, tint = G.ink, modifier = Modifier.size(18.dp).graphicsLayer { val bob = 1f + 0.06f * sin(clock.value * 2f + i); scaleX = bob; scaleY = bob })
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // row 4: memory · conclusions (bars) · projects (ring) · recent (lines)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(176.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glass(Modifier.weight(1f).fillMaxHeight(), 9, onClick = { nav.go(Route.Memory) }, pad = 8.dp) {
                Cap("기억"); Spacer(Modifier.height(8.dp))
                repeat(3) { k -> Knob(20.dp, phase = k * 2f); Spacer(Modifier.height(6.dp)) }
                Spacer(Modifier.weight(1f)); Text("ASTRA", color = G.faint, fontSize = 8.sp)
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), 10, onClick = { nav.go(Route.History) }, pad = 8.dp) {
                Cap("결론"); Count(done, TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Light), Modifier.padding(top = 4.dp))
                Spacer(Modifier.weight(1f))
                Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                    val t = clock.value
                    val max = (week.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
                    val w = size.width / 14f
                    week.forEachIndexed { i, v ->
                        val stagger = ((grow.value * 1.6f) - i * 0.1f).coerceIn(0f, 1f)
                        val h = size.height * (0.12f + 0.88f * v / max) * stagger * (1f + 0.04f * sin(t * 2f + i))
                        drawRoundRect(Color(0x14FFFFFF), Offset(w * (2 * i + 0.5f), 0f), Size(w, size.height), CornerRadius(w / 2))
                        drawRoundRect(Brush.verticalGradient(listOf(if (v > 0) G.silverHi else Color(0x55FFFFFF), Color(0x33FFFFFF)), startY = size.height - h, endY = size.height),
                            Offset(w * (2 * i + 0.5f), size.height - h), Size(w, h), CornerRadius(w / 2))
                    }
                }
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), 11, onClick = { nav.go(Route.Projects) }, pad = 8.dp) {
                Cap("프로젝트"); Spacer(Modifier.weight(1f))
                Canvas(Modifier.size(56.dp)) {
                    val t = clock.value
                    val r = size.minDimension / 2 - 4f
                    val breathe = 1f + 0.05f * sin(t * 1.6f)
                    drawCircle(Color(0xCCFFFFFF), r * breathe, style = Stroke(2f))
                    drawCircle(Color(0x22FFFFFF), (r - 8f) / breathe, style = Stroke(1f))
                    val a = t * 1.1f
                    drawCircle(G.silverHi, 3f, center + Offset(cos(a) * r * breathe, sin(a) * r * breathe))
                }
                Spacer(Modifier.weight(1f)); Text("모아 보기", color = G.faint, fontSize = 9.sp)
            }
            Glass(Modifier.weight(1f).fillMaxHeight(), 12, onClick = { nav.go(Route.History) }, pad = 8.dp) {
                Cap("최근"); Spacer(Modifier.height(10.dp))
                val lines = all.take(6)
                if (lines.isEmpty()) Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                    val t = clock.value
                    repeat(6) { i ->
                        val wf = (if (i % 2 == 0) 0.9f else 0.6f) * (0.85f + 0.15f * sin(t * 1.3f + i))
                        drawRoundRect(Color(0x26FFFFFF), Offset(0f, i * size.height / 6f + 4f), Size(size.width * wf * grow.value, 2.5f), CornerRadius(2f))
                    }
                } else lines.forEach { c -> Text(c.title, color = G.ink2, fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) }
            }
        }

        if (err != null && all.isEmpty()) Box(Modifier.padding(top = 16.dp)) { ErrorNote(err, onRetry) }
        if (all.isNotEmpty()) {
            Text("최근 방", color = G.ink2, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp).rise(13))
            all.take(4).forEachIndexed { i, c ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).rise(14 + i).glass(18.dp, 14 + i).clickable { nav.go(convRoute(c)) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Knob(18.dp, lit = c.status == "running", phase = i.toFloat())
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(c.title, color = G.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ago(c.updated_at), color = G.faint, fontSize = 10.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = G.faint)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    }
}

@Composable
private fun RoundGlyph(icon: ImageVector, label: String, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "g")
    Box(Modifier.size(40.dp).graphicsLayer { scaleX = s; scaleY = s }.glass(20.dp, label.length, pressed).clickable(src, null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = G.ink2, modifier = Modifier.size(18.dp))
    }
}

/** The ask pill: frosted glass, a chrome rim with a glint that runs along it, and a send button that pops in when you type. */
@Composable
private fun AskPill(onSend: (String) -> Unit, onMic: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(28.dp)
    val clock = LocalClock.current
    val hasText = text.isNotBlank()
    val pop by animateFloatAsState(if (hasText) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "send")
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp).fillMaxWidth().height(56.dp).rise(16)
            .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black).clip(shape)
            .background(Color(0xB016171A))
            .background(Brush.verticalGradient(listOf(Color(0x36FFFFFF), Color(0x0AFFFFFF))))
            .border(1.2.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x14FFFFFF), Color(0x66FFFFFF))), shape)
            .drawWithContent {
                drawContent()
                val p = (clock.value % 5f) / 5f
                val x = size.width * (p * 1.6f - 0.3f)
                drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xDDFFFFFF), Color.Transparent), startX = x - 60f, endX = x + 60f),
                    cornerRadius = CornerRadius(size.height / 2), style = Stroke(1.6.dp.toPx()))
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF4A4D52), Color(0xFF16171A)))).border(1.dp, Color(0x40FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
            Orb(30.dp)
        }
        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (text.isEmpty()) Text("ASTRA에게 무엇이든 물어보세요", color = G.faint, fontSize = 14.sp)
            BasicTextField(text, { text = it }, singleLine = true, textStyle = TextStyle(color = G.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(G.ink), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSend(text.trim()); text = "" } }), modifier = Modifier.fillMaxWidth())
        }
        Box(Modifier.size(40.dp).clip(CircleShape).clickable { if (hasText) { onSend(text.trim()); text = "" } else onMic() }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Mic, "음성", tint = G.ink, modifier = Modifier.graphicsLayer { alpha = 1f - pop; scaleX = 1f - 0.4f * pop; scaleY = scaleX })
            Box(Modifier.size(34.dp).graphicsLayer { alpha = pop; scaleX = 0.5f + 0.5f * pop; scaleY = scaleX; rotationZ = (1f - pop) * -90f }
                .clip(CircleShape).background(Brush.verticalGradient(listOf(G.silverHi, G.silverMid))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ArrowUpward, "보내기", tint = Color(0xFF16171A), modifier = Modifier.size(18.dp))
            }
        }
    }
}
