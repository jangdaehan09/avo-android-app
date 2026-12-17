package app.avo.ui.screens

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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The default (graphite) home, drawn after the "Dark Dashboard" reference: a grid of tall
 * matte-graphite tiles with silver knobs, dials, a wave strip and bar charts, and a soft
 * glass "ask" pill with a chrome rim. Every number on it is real app data.
 */

private object G {
    val tileTop = Color(0xFF2A2C30); val tileBottom = Color(0xFF1A1B1E)
    val rimHi = Color(0x38FFFFFF); val rimLo = Color(0x0FFFFFFF)
    val ink = Color(0xFFE9EBEE); val ink2 = Color(0xFFA9ADB3); val faint = Color(0xFF6E7278)
    val silverHi = Color(0xFFF4F5F7); val silverMid = Color(0xFFA4A8AE); val silverLo = Color(0xFF3A3C40)
    val label = TextStyle(fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
}

/** Matte graphite slab: vertical sheen, a bright top rim, a dark drop under it. */
@Composable
private fun Modifier.slate(radius: Dp = 18.dp, pressed: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .shadow(if (pressed) 2.dp else 10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .background(Brush.verticalGradient(if (pressed) listOf(G.tileBottom, G.tileTop) else listOf(G.tileTop, G.tileBottom)))
        .border(1.dp, Brush.verticalGradient(listOf(G.rimHi, G.rimLo, Color(0x22000000))), shape)
}

@Composable
private fun Slate(modifier: Modifier, onClick: (() -> Unit)? = null, pad: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    Column(
        modifier.scale(if (pressed) 0.97f else 1f).slate(pressed = pressed)
            .then(if (onClick != null) Modifier.clickable(src, null, onClick = onClick) else Modifier)
            .padding(pad),
        horizontalAlignment = Alignment.CenterHorizontally, content = content,
    )
}

@Composable private fun Cap(s: String, color: Color = G.faint) = Text(s.uppercase(), color = color, style = G.label, maxLines = 1, overflow = TextOverflow.Clip)

/** A brushed silver ball, the "knob" from the reference. */
private fun DrawScope.knob(c: Offset, r: Float, lit: Boolean) {
    drawCircle(Color(0x66000000), r * 1.08f, c + Offset(0f, r * 0.35f))
    drawCircle(Brush.radialGradient(listOf(G.silverHi, G.silverMid, G.silverLo), center = c + Offset(-r * 0.35f, -r * 0.45f), radius = r * 1.6f), r, c)
    drawCircle(Color(0x55FFFFFF), r, c, style = Stroke(1f))
    if (lit) drawCircle(Color(0xFFDFE3E8), r * 0.18f, c + Offset(r * 1.75f, 0f))
}

@Composable
private fun Knob(size: Dp, lit: Boolean = false) = Canvas(Modifier.size(size)) { knob(center, this.size.minDimension / 2.4f, lit) }

/** Dial: hairline ring with ticks and a bright arc for the share that is done. */
private fun DrawScope.dial(frac: Float, ticks: Int = 60) {
    val r = size.minDimension / 2f - 6f
    drawCircle(Color(0x22FFFFFF), r, style = Stroke(1.2f))
    for (i in 0 until ticks) {
        val a = (i / ticks.toFloat()) * 2 * PI - PI / 2
        val long = i % 5 == 0
        val r1 = r - (if (long) 9f else 5f)
        drawLine(Color(if (long) 0x88FFFFFF else 0x33FFFFFF), center + Offset((cos(a) * r1).toFloat(), (sin(a) * r1).toFloat()), center + Offset((cos(a) * (r - 2f)).toFloat(), (sin(a) * (r - 2f)).toFloat()), 1.2f)
    }
    drawArc(Brush.sweepGradient(listOf(Color(0x00FFFFFF), G.silverHi, G.silverHi), center), -90f, 360f * frac.coerceIn(0.02f, 1f), false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), style = Stroke(3f, cap = StrokeCap.Round))
    val a = (-90f + 360f * frac.coerceIn(0.02f, 1f)) * PI / 180
    drawCircle(G.silverHi, 4f, center + Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat()))
}

@Composable
fun DashHome(nav: Navigator, ask: (String) -> Unit, ready: List<AgentDef>, recent: List<Conversation>?, err: String?, unread: Int, onRetry: () -> Unit) {
    val all = recent.orEmpty()
    val running = all.count { it.status == "running" }
    val done = all.count { it.status == "done" }
    val today = LocalDate.now()
    // activity per day for the last 7 days, from the rooms you touched
    val week = (6 downTo 0).map { d -> all.count { c -> c.updated_at?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() }.getOrNull() } == today.minusDays(d.toLong()) } }

    Screen(null, tab = Tab.Home, nav = nav, bottom = { AskPill(ask) { nav.go(Route.Voice) } }) {
        // top bar: search · wordmark · actions
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundGlyph(Icons.Rounded.Search, "기록 검색") { nav.go(Route.History) }
            Text("a:vo", color = G.ink, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Light, letterSpacing = 3.sp))
            Box { RoundGlyph(Icons.Rounded.NotificationsNone, "알림") { nav.go(Route.Inbox) }
                if (unread > 0) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Color(0xFFE6B55D))) }
            Spacer(Modifier.width(8.dp))
            RoundGlyph(Icons.Rounded.Tune, "설정") { nav.go(Route.Settings) }
        }

        // row 1: connected AIs · ASTRA dial · running
        Row(Modifier.fillMaxWidth().height(206.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Slate(Modifier.weight(1f).fillMaxHeight(), onClick = { nav.go(Route.Agents) }) {
                Cap("연결된 AI")
                Text("${ready.size}", color = G.ink, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light), modifier = Modifier.padding(vertical = 6.dp))
                val shown = ready.take(4)
                if (shown.isEmpty()) {
                    Spacer(Modifier.weight(1f)); Knob(26.dp); Text("연결하기", color = G.ink2, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)); Spacer(Modifier.weight(1f))
                } else shown.forEach { a ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Knob(22.dp, lit = true)
                        Text(a.name, color = G.ink2, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            Slate(Modifier.weight(1.25f).fillMaxHeight(), onClick = { nav.go(Route.FullScale) }) {
                Cap("ASTRA")
                Box(Modifier.padding(top = 8.dp).size(112.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { dial(if (all.isEmpty()) 0f else done / all.size.toFloat()) }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("%02d".format(all.size), color = G.ink, style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = 1.sp))
                        Text("최근 방", color = G.faint, fontSize = 9.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(if (ready.isEmpty()) "AI 연결 필요" else "결론 ${done} · 진행 ${running}", color = G.ink2, fontSize = 11.sp, maxLines = 1)
                Text("눌러서 풀스케일", color = G.faint, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp))
            }
            Slate(Modifier.weight(1f).fillMaxHeight(), onClick = { nav.go(Route.History) }) {
                Cap("진행 중")
                Text("$running", color = G.ink, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light), modifier = Modifier.padding(vertical = 6.dp))
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2 - 4f
                        drawCircle(Color(0x26FFFFFF), r, style = Stroke(1.2f))
                        drawCircle(Brush.radialGradient(listOf(Color(0x30FFFFFF), Color.Transparent)), r * 0.7f)
                        if (running > 0) drawCircle(G.silverHi, 3.5f, center)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(if (running > 0) "토론이 돌고 있어요" else "쉬는 중", color = G.ink2, fontSize = 10.sp, textAlign = TextAlign.Center)
            }
        }

        // row 2: activity wave over the last 7 days
        Slate(Modifier.fillMaxWidth().padding(top = 10.dp).height(74.dp), onClick = { nav.go(Route.History) }, pad = 0.dp) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.fillMaxSize()) {
                    val max = (week.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
                    val pts = week.mapIndexed { i, v -> Offset(size.width * (i + 0.5f) / 7f, size.height * (0.78f - 0.55f * v / max)) }
                    val p = Path().apply {
                        moveTo(0f, pts.first().y)
                        pts.forEachIndexed { i, o -> if (i == 0) lineTo(o.x, o.y) else { val q = pts[i - 1]; cubicTo((q.x + o.x) / 2, q.y, (q.x + o.x) / 2, o.y, o.x, o.y) } }
                        lineTo(size.width, pts.last().y)
                    }
                    val fill = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                    drawPath(fill, Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x05FFFFFF))))
                    drawPath(p, Color(0xCCFFFFFF), style = Stroke(1.6f))
                    pts.forEachIndexed { i, o -> if (week[i] > 0) drawCircle(G.silverHi, 3.5f, o) }
                    drawLine(Color(0x22FFFFFF), Offset(0f, size.height - 14f), Offset(size.width, size.height - 14f), 1f)
                }
                Column(Modifier.align(Alignment.TopEnd).padding(10.dp), horizontalAlignment = Alignment.End) {
                    Cap("이번 주 활동"); Text("${week.sum()}건", color = G.ink2, fontSize = 11.sp)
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
            ).forEach { (label, icon, go) ->
                Slate(Modifier.weight(1f).height(104.dp), onClick = go, pad = 8.dp) {
                    Cap(label, G.ink2)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2 - 2f
                            drawCircle(Color(0x30000000), r)
                            drawCircle(Brush.verticalGradient(listOf(Color(0xFF34363B), Color(0xFF17181B))), r - 3f)
                            drawCircle(Color(0x30FFFFFF), r - 3f, style = Stroke(1f))
                            drawArc(Color(0x99FFFFFF), 200f, 140f, false, Offset(2f, 2f), Size(size.width - 4f, size.height - 4f), style = Stroke(1.4f, cap = StrokeCap.Round))
                        }
                        Icon(icon, label, tint = G.ink, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // row 4: memory · conclusions (bars) · projects (ring) · recent (lines)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(176.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Slate(Modifier.weight(1f).fillMaxHeight(), onClick = { nav.go(Route.Memory) }, pad = 8.dp) {
                Cap("기억"); Spacer(Modifier.height(8.dp))
                repeat(3) { Knob(20.dp); Spacer(Modifier.height(6.dp)) }
                Spacer(Modifier.weight(1f)); Text("ASTRA", color = G.faint, fontSize = 8.sp)
            }
            Slate(Modifier.weight(1f).fillMaxHeight(), onClick = { nav.go(Route.History) }, pad = 8.dp) {
                Cap("결론"); Text("$done", color = G.ink, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Light), modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.weight(1f))
                Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                    val max = (week.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
                    val w = size.width / 14f
                    week.forEachIndexed { i, v ->
                        // empty days still show a faint stub, so the chart reads as a chart
                        val h = size.height * (0.12f + 0.88f * v / max)
                        drawRoundRect(Color(0x14FFFFFF), Offset(w * (2 * i + 0.5f), 0f), Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(w / 2))
                        drawRoundRect(Brush.verticalGradient(listOf(if (v > 0) G.silverHi else Color(0x55FFFFFF), Color(0x33FFFFFF)), startY = size.height - h, endY = size.height),
                            Offset(w * (2 * i + 0.5f), size.height - h), Size(w, h), androidx.compose.ui.geometry.CornerRadius(w / 2))
                    }
                }
            }
            Slate(Modifier.weight(1f).fillMaxHeight(), onClick = { nav.go(Route.Projects) }, pad = 8.dp) {
                Cap("프로젝트"); Spacer(Modifier.weight(1f))
                Canvas(Modifier.size(52.dp)) {
                    val r = size.minDimension / 2 - 3f
                    drawCircle(Color(0xCCFFFFFF), r, style = Stroke(2f))
                    drawCircle(Color(0x22FFFFFF), r - 8f, style = Stroke(1f))
                }
                Spacer(Modifier.weight(1f)); Text("모아 보기", color = G.faint, fontSize = 9.sp)
            }
            Slate(Modifier.weight(1f).fillMaxHeight(), onClick = { nav.go(Route.History) }, pad = 8.dp) {
                Cap("최근"); Spacer(Modifier.height(10.dp))
                val lines = all.take(6)
                if (lines.isEmpty()) repeat(6) { i -> Box(Modifier.padding(vertical = 3.dp).fillMaxWidth(if (i % 2 == 0) 0.9f else 0.6f).height(2.dp).background(Color(0x22FFFFFF))) }
                else lines.forEach { c -> Text(c.title, color = G.ink2, fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) }
            }
        }

        // recent rooms as full rows below the grid
        if (err != null && all.isEmpty()) Box(Modifier.padding(top = 16.dp)) { ErrorNote(err, onRetry) }
        if (all.isNotEmpty()) {
            Text("최근 방", color = G.ink2, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 22.dp, bottom = 10.dp))
            all.take(4).forEach { c ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).slate(16.dp).clickable { nav.go(convRoute(c)) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Knob(18.dp, lit = c.status == "running")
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

@Composable
private fun RoundGlyph(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).slate(19.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = G.ink2, modifier = Modifier.size(18.dp))
    }
}

/** The "Ask Anything" pill: dark glass, chrome rim, ASTRA mark on the left, mic on the right. */
@Composable
private fun AskPill(onSend: (String) -> Unit, onMic: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp).fillMaxWidth().height(56.dp)
            .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF26282C), Color(0xFF141518))))
            .border(1.2.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x14FFFFFF), Color(0x66FFFFFF))), shape)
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
        Box(Modifier.size(40.dp).clip(CircleShape).clickable { if (text.isNotBlank()) { onSend(text.trim()); text = "" } else onMic() }, contentAlignment = Alignment.Center) {
            Icon(if (text.isNotBlank()) Icons.Rounded.ArrowUpward else Icons.Rounded.Mic, if (text.isNotBlank()) "보내기" else "음성", tint = G.ink)
        }
    }
}
