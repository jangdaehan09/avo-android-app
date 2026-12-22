package app.avo.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.Agents
import app.avo.data.Message
import app.avo.data.Prefs
import app.avo.data.str
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.math.max
import kotlin.math.min

/*
 * The parts every room (debate, work room, 1:1 chat) is built from: message bubbles with a clear speaker,
 * a typing bubble, round dividers, code blocks and small readable labels that sit on the theme photo.
 */

private fun contrast(a: Color, b: Color): Float { val la = a.luminance() + 0.05f; val lb = b.luminance() + 0.05f; return max(la, lb) / min(la, lb) }

/** The surface a bubble roughly has on this theme, to check text colours against. */
private val AvoTheme.bubbleSurface: Color get() = if (isGlass) Color(0xFF1E2024) else paper2

/** A brand colour nudged toward the theme's ink until it reads on a bubble (Grok's grey on white, DeepSeek's blue on midnight). */
fun AvoTheme.readable(c: Color): Color {
    var x = c
    repeat(10) { if (contrast(x, bubbleSurface) >= 4.5f) return x; x = lerp(x, ink, 0.18f) }
    return x
}

/** The colour that stands for a speaker: its brand colour, ASTRA's silver/accent, or the theme's ink for the user. */
@Composable
fun speakerColor(author: String): Color {
    val t = avo
    return when (author) {
        "astra" -> if (t.isGlass) Silver.hi else t.accent
        "user" -> t.ink2
        else -> Agents.get(author)?.brand ?: t.accent
    }
}

fun speakerName(author: String) = when (author) { "user" -> "나"; "astra" -> "ASTRA"; else -> Agents.get(author)?.name ?: author }

/** "오후 2:05" from a server timestamp; null when the message has none yet (still being written on this phone). */
fun clockOf(iso: String?): String? = iso?.let {
    runCatching {
        val z = java.time.OffsetDateTime.parse(it).atZoneSameInstant(java.time.ZoneId.systemDefault())
        "${if (z.hour < 12) "오전" else "오후"} ${(z.hour + 11) % 12 + 1}:%02d".format(z.minute)
    }.getOrNull()
}

/** Bubbles arrive from their speaker's side and settle on a soft spring; still when motion is reduced. */
@Composable
fun Modifier.bubbleIn(key: Any, fromEnd: Boolean): Modifier {
    val reduce = Prefs.reduceMotion.collectAsStateWithLifecycle().value
    val a = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key) { if (!reduce) a.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 240f)) }
    return graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f)
        translationX = (1f - v) * (if (fromEnd) 28f else -28f)
        translationY = (1f - v) * 22f
    }
}

/** A short label that sits right on the theme photo (round divider, group header): a small frosted capsule so it always reads. */
@Composable
fun RoomLabel(text: String, modifier: Modifier = Modifier, color: Color? = null, maxLines: Int = 1, leading: (@Composable () -> Unit)? = null) {
    val t = avo
    val shape = RoundedCornerShape(50)
    Row(modifier.clip(shape).background(if (t.isGlass) GlassSmoke else t.paper.copy(alpha = if (t.dark) 0.72f else 0.82f))
        .border(1.dp, t.rule2, shape).padding(start = if (leading != null) 6.dp else 12.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(6.dp)) }
        Text(text, color = color ?: t.ink2, style = MaterialTheme.typography.labelMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** "2라운드" between rounds of a debate: a hairline, the label, a hairline. */
@Composable
fun RoundDivider(round: Int, of: Int?) {
    val t = avo
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, t.rule2))))
        RoomLabel(if (of != null && of > 0) "${round}라운드 · $of 중" else "${round}라운드", Modifier.padding(horizontal = 10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Brush.horizontalGradient(listOf(t.rule2, Color.Transparent))))
    }
}

/** Three dots that rise one after another in the speaker's colour; still dots when motion is reduced. */
@Composable
fun TypingDots(color: Color, modifier: Modifier = Modifier) {
    val reduce = Prefs.reduceMotion.collectAsStateWithLifecycle().value
    val tr = rememberInfiniteTransition(label = "dots")
    val p by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "p")
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val k = if (reduce) 0.5f + 0.25f * (2 - i) / 2f else {
                val x = ((p - i * 0.16f + 1f) % 1f)
                if (x < 0.4f) kotlin.math.sin(x / 0.4f * Math.PI.toFloat()) else 0f
            }
            Box(Modifier.size(7.dp).graphicsLayer { translationY = -5f * k * density / 2.5f; alpha = 0.45f + 0.55f * k }.clip(CircleShape).background(color))
        }
    }
}

/** Someone is writing: their face, and a small bubble with typing dots and what they're doing. */
@Composable
fun TypingBubble(author: String, label: String, modifier: Modifier = Modifier) {
    val t = avo
    val c = t.readable(speakerColor(author))
    Row(modifier.fillMaxWidth().bubbleIn("typing$author$label", false), verticalAlignment = Alignment.CenterVertically) {
        if (author == "astra") Orb(34.dp, thinking = true) else AgentFace(author, 34.dp, ring = true)
        Spacer(Modifier.width(10.dp))
        Row(Modifier.glass(RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp), author.hashCode() and 7, sweep = false)
            .padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            TypingDots(c)
            Text(label, color = t.ink2, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp).widthIn(max = 220.dp))
        }
    }
}

/** A code block from an answer: monospace on a recessed well, its language, and a copy key. */
@Composable
fun CodeBlock(lang: String, code: String, modifier: Modifier = Modifier) {
    val t = avo
    val clip = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val well = if (t.dark || t.isGlass) Color.Black.copy(alpha = 0.34f) else t.ink.copy(alpha = 0.055f)
    Column(modifier.fillMaxWidth().clip(shape).background(well).border(1.dp, t.rule2, shape)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lang.ifBlank { "code" }, color = t.muted, style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono), modifier = Modifier.weight(1f))
            Box(Modifier.size(40.dp).clickable(role = Role.Button, onClickLabel = "코드 복사") { clip.setText(AnnotatedString(code)); copied = true }, contentAlignment = Alignment.Center) {
                Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, if (copied) "복사했어요" else "코드 복사", tint = if (copied) t.ok else t.muted, modifier = Modifier.size(16.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.rule))
        Text(code, color = t.ink, style = TextStyle(fontFamily = Mono, fontSize = 12.5.sp, lineHeight = 19.sp), softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

/** **bold** and `code` inside a line. */
private fun inline(s: String, ink: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    val rx = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")
    rx.findAll(s).forEach { m ->
        append(s.substring(i, m.range.first))
        if (m.groupValues[1].isNotEmpty()) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = ink)) { append(m.groupValues[1]) }
        else withStyle(SpanStyle(fontFamily = Mono, background = codeBg, fontSize = 13.sp)) { append(" ${m.groupValues[2]} ") }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

private sealed interface Block {
    data class Para(val text: String) : Block
    data class Item(val mark: String, val text: String, val numbered: Boolean) : Block
    data class Head(val text: String) : Block
    data class Code(val lang: String, val code: String) : Block
}

private val BULLET = Regex("^\\s*([•\\-*·])\\s+(.*)")
private val NUMBER = Regex("^\\s*(\\d{1,2})[.)]\\s+(.*)")
private val HEAD = Regex("^#{1,4}\\s+(.*)")

private fun blocks(text: String): List<Block> {
    val out = mutableListOf<Block>()
    text.split("```").forEachIndexed { pi, part ->
        if (pi % 2 == 1) {
            val nl = part.indexOf('\n')
            val lang = if (nl > 0) part.substring(0, nl).trim() else ""
            val code = (if (nl >= 0) part.substring(nl + 1) else part).trimEnd()
            if (code.isNotBlank()) out += Block.Code(lang, code)
            return@forEachIndexed
        }
        val para = StringBuilder()
        fun flush() { if (para.isNotBlank()) out += Block.Para(para.toString().trim()); para.clear() }
        part.lines().forEach { raw ->
            val l = raw.trimEnd()
            val b = BULLET.find(l); val n = NUMBER.find(l); val h = HEAD.find(l)
            when {
                b != null -> { flush(); out += Block.Item("•", b.groupValues[2], false) }
                n != null -> { flush(); out += Block.Item(n.groupValues[1] + ".", n.groupValues[2], true) }
                h != null -> { flush(); out += Block.Head(h.groupValues[1]) }
                l.isBlank() -> flush()
                else -> { if (para.isNotEmpty()) para.append('\n'); para.append(l) }
            }
        }
        flush()
    }
    return out
}

/** An answer as the AI wrote it: paragraphs, bullet and numbered lists with hanging indents, headings, and code blocks. */
@Composable
fun RichText(text: String, color: Color, modifier: Modifier = Modifier) {
    val t = avo
    val body = MaterialTheme.typography.bodyMedium
    val codeBg = if (t.dark || t.isGlass) Color.White.copy(alpha = 0.10f) else t.ink.copy(alpha = 0.07f)
    val bs = remember(text) { blocks(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        bs.forEach { b ->
            when (b) {
                is Block.Para -> Text(inline(b.text, color, codeBg), color = color, style = body)
                is Block.Item -> Row {
                    Text(b.mark, color = if (b.numbered) color else t.muted, style = body, modifier = Modifier.width(if (b.numbered) 22.dp else 16.dp))
                    Text(inline(b.text, color, codeBg), color = color, style = body)
                }
                is Block.Head -> Text(inline(b.text, color, codeBg), color = color, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 2.dp))
                is Block.Code -> CodeBlock(b.lang, b.code, Modifier.padding(vertical = 3.dp))
            }
        }
    }
}

/** Web sources under an answer: numbered, one line each, tappable. */
@Composable
private fun Sources(task: JsonObject?, accent: Color) {
    val t = avo
    val src = (task?.get("sources") as? JsonArray).orEmpty().mapNotNull { e -> (e as? JsonObject)?.let { o -> (o.str("t") ?: "") to (o.str("u") ?: return@let null) } }
    if (src.isEmpty()) return
    val uri = LocalUriHandler.current
    Column(Modifier.padding(top = 10.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.rule))
        Text("출처 ${src.size}", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
        src.forEachIndexed { i, (title, u) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { runCatching { uri.openUri(u) } },
                verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = accent, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(16.dp))
                Text(title.ifBlank { u }, color = t.ink2, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Link, null, tint = t.muted, modifier = Modifier.size(14.dp))
            }
        }
    }
}

private val STANCE = mapOf("A" to "찬성", "B" to "반대", "N" to "중립")

/**
 * One message. AI: its face, a bubble with a hairline in its colour along the top, its name in that colour, round,
 * stance, step and time. Me: a solid bubble on the right. ASTRA: a full-width card (a conclusion in a debate),
 * or with [note] a small centred line (ASTRA handing work out in a work room).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bubble(m: Message, showHead: Boolean = true, note: Boolean = false, onLong: () -> Unit = {}) {
    val t = avo
    val mine = m.author == "user"
    val astra = m.author == "astra"
    val glassy = t.isGlass
    val time = clockOf(m.created_at)
    val src = remember { MutableInteractionSource() }
    val press by pressScale(src, 0.98f)

    // a one-line hand-off from ASTRA in a work room ("Claude에게 맡길게요.") is a quiet centred line, not a bubble
    if (astra && note && m.content.length <= 64 && '\n' !in m.content) {
        Row(Modifier.fillMaxWidth().bubbleIn(m.id, false).combinedClickable(src, null, onClick = {}, onLongClick = onLong), horizontalArrangement = Arrangement.Center) {
            RoomLabel(m.content, Modifier.widthIn(max = 330.dp), leading = { Orb(20.dp) }, color = t.ink, maxLines = 2)
        }
        return
    }

    val brand = speakerColor(m.author)
    val nameColor = t.readable(brand)
    Row(Modifier.fillMaxWidth().bubbleIn(m.id, mine), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Top) {
        if (!mine && !astra && showHead) { AgentFace(m.author, 34.dp, ring = true); Spacer(Modifier.width(10.dp)) }
        val bshape = when { astra -> RoundedCornerShape(22.dp); mine -> RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp); else -> RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp) }
        val inkC = if (mine) (if (glassy) Silver.ink else t.buttonInk(false)) else t.ink
        Column(Modifier.let { if (astra) it.fillMaxWidth() else it.widthIn(max = if (mine) 300.dp else 316.dp) }.graphicsLayer { scaleX = press; scaleY = press }
            .let { when {
                mine && glassy -> it.clip(bshape).background(Silver.pill)
                mine -> it.buttonMaterial(t, bshape, false)
                else -> it.glass(bshape, m.id.hashCode() and 7, sweep = astra, live = astra, tint = if (astra) (if (glassy) Color(0x10FFFFFF) else t.accent.copy(alpha = 0.06f)) else null)
            } }.clip(bshape)
            .let { if (astra) it.border(1.dp, Brush.verticalGradient(listOf(brand.copy(alpha = 0.7f), brand.copy(alpha = 0.15f))), bshape) else it }
            // the speaker's colour as a hairline along the top edge, fading out: who is talking, at a glance
            .let { if (!mine && !astra) it.drawWithContent { drawContent(); drawLine(Brush.horizontalGradient(listOf(brand.copy(alpha = 0.9f), brand.copy(alpha = 0f)), startX = 0f, endX = size.width * 0.7f),
                Offset(14.dp.toPx(), 1.dp.toPx()), Offset(size.width * 0.7f, 1.dp.toPx()), 1.5.dp.toPx()) } else it }
            .combinedClickable(src, null, onClick = {}, onLongClick = onLong, onLongClickLabel = "메시지 메뉴")
            .padding(start = if (astra) 18.dp else 14.dp, end = if (astra) 18.dp else 14.dp, top = if (astra) 16.dp else 11.dp, bottom = 10.dp)) {
            if (!mine && (showHead || astra)) Row(verticalAlignment = Alignment.CenterVertically) {
                if (astra) { Orb(26.dp); Spacer(Modifier.width(8.dp)) }
                Text(speakerName(m.author), color = if (astra) t.ink else nameColor, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                if (astra && !note) { Spacer(Modifier.width(8.dp)); Tag("결론", nameColor) }
                m.round?.let { Text("R$it", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp)) }
                m.stance?.let { s -> STANCE[s]?.let { Spacer(Modifier.width(8.dp)); Tag(it, stanceColor(s)) } }
                m.task?.let { tk -> tk.int("step")?.let { s -> Spacer(Modifier.width(8.dp)); Tag("${s}/${tk.int("of") ?: s}단계", t.ink2) } }
                Spacer(Modifier.weight(1f).widthIn(min = 10.dp))
                time?.let { Text(it, color = t.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
            }
            if (m.status == "waiting") Row(Modifier.padding(top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TypingDots(nameColor)
                Text("초대한 AI의 답을 기다려요", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 10.dp))
            } else if (m.status == "failed") Text(m.content, color = t.err, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = if (showHead && !mine) 5.dp else 0.dp))
            else if (mine) Text(m.content, color = inkC, style = MaterialTheme.typography.bodyMedium)
            else RichText(m.content, inkC, Modifier.padding(top = if (showHead || astra) 6.dp else 0.dp))
            if (!mine) Sources(m.task, nameColor)
            if (mine && time != null) Text(time, color = inkC.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).padding(top = 3.dp))
            else if (!mine && !showHead && !astra && time != null) Text(time, color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).padding(top = 4.dp))
        }
    }
}
