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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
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
            if (n - last >= 40_000_000L) { last = n; value = (n - start) / 1e9f }
        }
    }
}

private val LocalClock = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }
/** 0→1 over the opening; every tile reads its own slice of it, so no per-tile timers are needed. */
private val LocalIntro = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }

/** Rises and fades in, a beat after the tile before it. */
@Composable
private fun Modifier.rise(i: Int): Modifier {
    val intro = LocalIntro.current
    return graphicsLayer {
        // each item starts 4% later than the one before and takes 30% of the opening, with a soft overshoot
        val x = ((intro.value - i * 0.04f) / 0.3f).coerceIn(0f, 1f)
        val e = 1f + 2.2f * (x - 1f).let { it * it * it } + 1.2f * (x - 1f).let { it * it }
        alpha = x; translationY = (1f - e) * 60f; scaleX = 0.94f + 0.06f * e; scaleY = scaleX
    }
}

/** Frosted glass: milky top, clear bottom, a bright diagonal rim, and a band of light that sweeps across now and then. */
@Composable
private fun Modifier.glass(radius: Dp = 22.dp, seed: Int = 0, pressed: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    val clock = LocalClock.current
    return this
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
    SideEffect { target = n }
    val v by animateIntAsState(target, tween(900, 250, FastOutSlowInEasing), label = "count")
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
    val grow = remember { Animatable(0f) }
    LaunchedEffect(recent != null) { if (recent != null) grow.animateTo(1f, tween(1100, 350, FastOutSlowInEasing)) }
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(1800, easing = LinearEasing)) }
    val doneFrac by animateFloatAsState(if (all.isEmpty()) 0f else done / all.size.toFloat(), tween(1400, 300, FastOutSlowInEasing), label = "dial")
    val name = Secrets.email?.substringBefore('@')?.take(12)
    val hi = when (java.time.LocalTime.now().hour) { in 5..10 -> "좋은 아침이에요"; in 11..16 -> "좋은 오후예요"; in 17..21 -> "좋은 저녁이에요"; else -> "늦은 시간이네요" }
    val serif = TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontWeight = FontWeight.Light)
    var astraOn by remember { mutableStateOf(true) }

    CompositionLocalProvider(LocalClock provides clock, LocalIntro provides intro.asState()) {
    Screen(null, tab = Tab.Home, nav = nav, bottom = { AskPill(ask) { nav.go(Route.Voice) } }, backdrop = {
        // drifting light behind the glass, with a deep blue pool at the bottom like the widget reference
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.value
            val w = size.width; val h = size.height
            fun glow(c: Color, x: Float, y: Float, r: Float) = drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r))
            glow(Color(0x2EB9C6B0), w * (0.85f + 0.08f * sin(t * 0.21f)), h * (0.2f + 0.04f * cos(t * 0.17f)), w * 0.7f)
            glow(Color(0x24D8DCE2), w * (0.1f + 0.1f * cos(t * 0.15f)), h * (0.45f + 0.06f * sin(t * 0.13f)), w * 0.6f)
            glow(Color(0x3A1C3FA8), w * (0.5f + 0.2f * sin(t * 0.11f + 2f)), h * 1.02f, w * 0.9f)
        }
    }) {
        // 1 · greeting: avatar, hello, bell
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp).rise(0), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).glass(22.dp, 0).clickable { nav.go(Route.Settings) }, contentAlignment = Alignment.Center) {
                Text((name ?: "a").take(1).uppercase(), color = G.ink, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Light))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (name != null) "$hi, $name" else hi, color = G.ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("오늘은 어떤 일을 맡길까요?", color = G.faint, fontSize = 12.sp)
            }
            Box { RoundGlyph(Icons.Rounded.NotificationsNone, "알림") { nav.go(Route.Inbox) }
                if (unread > 0) Canvas(Modifier.align(Alignment.TopEnd).size(14.dp)) {
                    val p = (clock.value % 1.6f) / 1.6f
                    drawCircle(Color(0xFFE6B55D).copy(alpha = 1f - p), 3f + 9f * p); drawCircle(Color(0xFFE6B55D), 4f)
                } }
        }

        // 2 · hero: label, headline with a serif italic line, button; the liquid ASTRA orb in its HUD on the right
        Glass(Modifier.fillMaxWidth().height(214.dp), 1, onClick = { nav.go(Route.FullScale) }, pad = 0.dp) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.size(250.dp).align(Alignment.CenterEnd).offset(x = 70.dp)) {
                    val t = clock.value
                    val r = size.minDimension / 2 - 6f
                    rotate(t * 8f) { for (k in 0 until 4) drawArc(Color(0x66FFFFFF), k * 90f + 10f, 50f, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(1.2f)) }
                    rotate(-t * 14f) { for (i in 0 until 72) { val a = i * 5f * PI.toFloat() / 180; val r1 = r - 14f; val r2 = r1 - (if (i % 6 == 0) 8f else 3f)
                        drawLine(Color(if (i % 6 == 0) 0x55FFFFFF else 0x22FFFFFF), center + Offset(cos(a) * r1, sin(a) * r1), center + Offset(cos(a) * r2, sin(a) * r2), 1f) } }
                }
                Box(Modifier.align(Alignment.CenterEnd).offset(x = 52.dp)) { Orb(170.dp) }
                Column(Modifier.fillMaxHeight().fillMaxWidth(0.62f).padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(8.dp)) { val p = 0.5f + 0.5f * sin(clock.value * 3f); drawCircle(Color(if (ready.isNotEmpty()) 0xFF6DC88F else 0xFFE6B55D).copy(alpha = 0.3f + 0.7f * p)) }
                        Text("  ASTRA · ${if (ready.isNotEmpty()) "대기 중" else "연결 필요"}", color = G.ink2, style = G.label)
                    }
                    Text("여러 AI를\n한 팀으로", color = G.ink, style = TextStyle(fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Light), modifier = Modifier.padding(top = 12.dp))
                    Text("intelligence, in motion.", color = G.ink2, style = serif.copy(fontSize = 15.sp), modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.weight(1f))
                    PillButton("토론 시작") { nav.go(Route.NewDebate()) }
                }
            }
        }

        // 3 · glass control card (the "22°" card): a big thin number, an ON switch, round controls
        Glass(Modifier.fillMaxWidth().padding(top = 12.dp), 2, onClick = { nav.go(Route.Agents) }, pad = 16.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ASTRA 코어", color = G.ink, fontSize = 15.sp)
                    Text("연결된 AI · 결론 $done · 진행 $running", color = G.faint, fontSize = 11.sp)
                }
                Toggle(astraOn) { astraOn = it }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { dial(doneFrac * grow.value, if (astraOn) clock.value else 0f) }
                    Count(ready.size, TextStyle(fontSize = 38.sp, fontWeight = FontWeight.ExtraLight)) { "%02d".format(it) }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("AI ${ready.size}명 연결됨", color = G.ink2, fontSize = 12.sp)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(Icons.Rounded.Groups to { nav.go(Route.NewWork) }, Icons.Rounded.Forum to { nav.go(Route.NewDebate()) },
                            Icons.Rounded.GraphicEq to { nav.go(Route.Voice) }, Icons.Rounded.Bolt to { nav.go(Route.FullScale) }).forEachIndexed { i, (ic, go) ->
                            RoundKey(ic, i, go)
                        }
                    }
                }
            }
        }

        // 4 · soft-neumorphic widget with a chrome rim: live clock, this week, and the latest room
        ChromeWidget(Modifier.fillMaxWidth().padding(top = 12.dp).rise(3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp)) { LiveClock() }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    val d = java.time.format.DateTimeFormatter.ofPattern("M월 d일 · E", java.util.Locale.KOREAN)
                    Text(today.format(d), color = G.ink2, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Count(week.sum(), TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Light))
                        Text("  이번 주 활동", color = G.ink2, fontSize = 12.sp, modifier = Modifier.padding(bottom = 5.dp))
                    }
                    Canvas(Modifier.fillMaxWidth().height(22.dp).padding(top = 4.dp)) {
                        val max = (week.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
                        val w = size.width / 13f
                        week.forEachIndexed { i, v ->
                            val st = ((grow.value * 1.6f) - i * 0.1f).coerceIn(0f, 1f)
                            val h = size.height * (0.15f + 0.85f * v / max) * st
                            drawRoundRect(Color(0x18FFFFFF), Offset(w * 2 * i, 0f), Size(w, size.height), CornerRadius(w / 2))
                            drawRoundRect(if (v > 0) G.silverHi else Color(0x44FFFFFF), Offset(w * 2 * i, size.height - h), Size(w, h), CornerRadius(w / 2))
                        }
                    }
                }
            }
            val last = all.firstOrNull()
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x14FFFFFF))
                .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (last != null) ago(last.updated_at) else "아직 방이 없어요", color = G.faint, fontSize = 10.sp)
                    Text(last?.title ?: "첫 토론을 열어 보세요", color = G.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PillButton(if (last != null) "이어 하기" else "시작", small = true) { if (last != null) nav.go(convRoute(last)) else nav.go(Route.NewDebate()) }
            }
        }

        // 5 · tools, 2×2 glass tiles
        Section("도구", "모두 보기", 4) { nav.go(Route.Tools) }
        listOf(
            listOf(Triple("작업방", "AI들에게 일 맡기기", Icons.Rounded.Groups) to { nav.go(Route.NewWork) }, Triple("토론", "여럿이 다투고 결론", Icons.Rounded.Forum) to { nav.go(Route.NewDebate()) }),
            listOf(Triple("1:1 대화", "한 AI와 깊게", Icons.Rounded.ChatBubbleOutline) to { nav.go(Route.NewChat) }, Triple("기억", "ASTRA가 기억할 것", Icons.Rounded.Psychology) to { nav.go(Route.Memory) }),
        ).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { c, (m, go) ->
                    Glass(Modifier.weight(1f).height(118.dp), 5 + r * 2 + c, onClick = go, pad = 14.dp) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x1EFFFFFF)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                Icon(m.third, null, tint = G.ink, modifier = Modifier.size(18.dp).graphicsLayer { val b = 1f + 0.06f * sin(clock.value * 2f + r * 2 + c); scaleX = b; scaleY = b })
                            }
                            Spacer(Modifier.weight(1f))
                            Text(m.first, color = G.ink, fontSize = 15.sp)
                            Text(m.second, color = G.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 6 · explore: quick-ask chips, then list rows
        Section("탐색", null, 9) {}
        Row(Modifier.horizontalScroll(rememberScrollState()).rise(10), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("이미지 만들어줘", "간단한 게임 만들어줘", "오늘 뉴스 정리", "코드 리뷰해줘", "기획서 초안").forEach { q ->
                Text(q, color = G.ink2, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x14FFFFFF))
                    .border(1.dp, Color(0x2AFFFFFF), RoundedCornerShape(50)).clickable { ask(q) }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        val rows = all.take(3).map { c -> Triple(c.title, when { c.kind == "work" -> "작업방"; c.kind == "chat" -> "대화"; c.status == "running" -> "진행 중"; c.status == "done" -> "결론 남"; else -> c.status } + " · " + ago(c.updated_at), { nav.go(convRoute(c)) }) }
            .ifEmpty { listOf(Triple("프로젝트와 기억", "토론과 결론을 주제별로 모아 두세요", { nav.go(Route.Projects) }), Triple("AI 연결하기", "API 키 또는 초대 링크로 연결해요", { nav.go(Route.Agents) })) }
        rows.forEachIndexed { i, (title, sub, go) ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).rise(11 + i).glass(18.dp, 11 + i).clickable(onClick = go).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Knob(18.dp, lit = sub.startsWith("진행"), phase = i.toFloat())
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(title, color = G.ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sub, color = G.faint, fontSize = 10.sp, maxLines = 1)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = G.faint)
            }
        }
        if (err != null && all.isEmpty()) Box(Modifier.padding(top = 8.dp)) { ErrorNote(err, onRetry) }
        Spacer(Modifier.height(16.dp))
    }
    }
}

@Composable
private fun Section(title: String, more: String?, i: Int, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp).rise(i), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = G.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (more != null) Text(more, color = G.faint, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onMore))
    }
}

/** Light pill button (the "Update Now" / "Join Meeting" chip). */
@Composable
private fun PillButton(label: String, small: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.45f, stiffness = 700f), label = "pill")
    val clock = LocalClock.current
    Row(Modifier.graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(50))
        .background(Brush.verticalGradient(listOf(Color(0xFFF2F3F5), Color(0xFFB9BDC3))))
        .drawWithContent { drawContent()
            val p = (clock.value % 3.5f) / 3.5f; val x = size.width * (p * 2f - 0.5f)
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x88FFFFFF), Color.Transparent), startX = x - 40f, endX = x + 40f)) }
        .clickable(src, null, onClick = onClick).padding(horizontal = if (small) 14.dp else 18.dp, vertical = if (small) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color(0xFF15161A), fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.Medium)
        if (!small) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color(0xFF15161A), modifier = Modifier.padding(start = 6.dp).size(16.dp))
    }
}

/** ON/OFF switch on glass; the knob slides on a spring. */
@Composable
private fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "tog")
    Box(Modifier.width(54.dp).height(28.dp).clip(RoundedCornerShape(50)).background(Color(if (on) 0x40FFFFFF else 0x18FFFFFF))
        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(50)).clickable { onChange(!on) }.padding(3.dp)) {
        Text(if (on) "ON" else "OFF", color = G.ink2, fontSize = 9.sp, modifier = Modifier.align(if (on) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 6.dp))
        Box(Modifier.size(22.dp).offset(x = 26.dp * x).clip(CircleShape).background(Brush.radialGradient(listOf(G.silverHi, G.silverMid))))
    }
}

/** Small round glass key with an icon; it pops when pressed. */
@Composable
private fun RoundKey(icon: ImageVector, i: Int, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.85f else 1f, spring(dampingRatio = 0.4f, stiffness = 800f), label = "key")
    val clock = LocalClock.current
    Box(Modifier.size(38.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(CircleShape)
        .background(Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x0AFFFFFF)))).border(1.dp, Color(0x40FFFFFF), CircleShape)
        .drawWithContent { drawContent(); rotate(clock.value * (30f + i * 9f)) { drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color(0x99FFFFFF)), center), 0f, 90f, false, Offset(1f, 1f), Size(size.width - 2f, size.height - 2f), style = Stroke(1.2f)) } }
        .clickable(src, null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = G.ink, modifier = Modifier.size(17.dp))
    }
}

/** Soft neumorphic slab with a polished chrome rim (the widget reference). */
@Composable
private fun ChromeWidget(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    val clock = LocalClock.current
    Column(modifier.clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF2B2D31), Color(0xFF141518))))
        .border(1.5.dp, Brush.linearGradient(listOf(Color(0xCCFFFFFF), Color(0x22FFFFFF), Color(0x11FFFFFF), Color(0x88FFFFFF))), shape)
        .drawWithContent {
            drawRect(Brush.verticalGradient(listOf(Color(0x22FFFFFF), Color.Transparent), endY = size.height * 0.3f))
            drawContent()
            val p = (clock.value % 6f) / 6f
            val x = size.width * (p * 1.6f - 0.3f)
            drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xCCFFFFFF), Color.Transparent), startX = x - 80f, endX = x + 80f), cornerRadius = CornerRadius(30.dp.toPx()), style = Stroke(1.5.dp.toPx()))
        }.padding(16.dp), content = content)
}

/** A real clock face with a sweeping second hand. */
@Composable
private fun LiveClock() {
    val clock = LocalClock.current
    Canvas(Modifier.fillMaxSize()) {
        clock.value // tick
        val now = java.time.LocalTime.now()
        val r = size.minDimension / 2 - 2f
        drawCircle(Brush.radialGradient(listOf(Color(0xFF3A3C41), Color(0xFF17181B))), r)
        drawCircle(Color(0x55FFFFFF), r, style = Stroke(1.2f))
        for (i in 0 until 60) { val a = i * 6f * PI.toFloat() / 180; val l = if (i % 5 == 0) 7f else 3f
            drawLine(Color(if (i % 5 == 0) 0xAAFFFFFF else 0x33FFFFFF), center + Offset(cos(a) * (r - 3f), sin(a) * (r - 3f)), center + Offset(cos(a) * (r - 3f - l), sin(a) * (r - 3f - l)), 1f) }
        fun hand(turns: Float, len: Float, w: Float, c: Color) { val a = (turns * 360f - 90f) * PI.toFloat() / 180; drawLine(c, center, center + Offset(cos(a) * len, sin(a) * len), w, StrokeCap.Round) }
        val sec = now.second + now.nano / 1e9f
        hand((now.hour % 12 + now.minute / 60f) / 12f, r * 0.5f, 4f, G.ink)
        hand((now.minute + sec / 60f) / 60f, r * 0.72f, 3f, G.ink)
        hand(sec / 60f, r * 0.8f, 1.2f, Color(0xFFE6B55D))
        drawCircle(G.silverHi, 3.5f)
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
            .clip(shape)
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
