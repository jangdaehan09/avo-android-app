package app.avo.ui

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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.avo.R
import app.avo.data.Agents
import app.avo.data.Prefs
import app.avo.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin

/** The four places you can always reach from the bottom bar. */
enum class Tab(val label: String, val icon: ImageVector) {
    Home("홈", Icons.Rounded.SpaceDashboard), Rooms("기록", Icons.Rounded.Forum), Agents("AI", Icons.Rounded.Hub), Settings("설정", Icons.Rounded.Tune)
}

/**
 * The design system's fixed steps. Every screen outside the rooms takes its spacing, corners, icon sizes and touch
 * sizes from here, so the same gap or corner never shows up as 12 on one card and 14 on the next.
 */
object Ds {
    // spacing: 4-pt steps
    val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s5 = 20.dp; val s6 = 24.dp; val s8 = 32.dp
    /** Page side margin, card inner padding, gap between cards. */
    val page = 20.dp; val cardPad = 16.dp; val cardGap = 12.dp
    // corners: cards, controls (fields, segmented), small tiles; pills are RoundedCornerShape(50)
    val rCard = 22.dp; val rCtl = 16.dp; val rTile = 11.dp
    // icons: inline glyphs, row/list icons, header keys
    val icS = 16.dp; val icM = 20.dp; val icL = 24.dp
    /** Smallest touch size; also the round header keys. */
    val touch = 48.dp
    /** List rows: one line / with a subtitle. */
    val row = 56.dp
    /** Button height for every button kind. */
    val btn = 52.dp
    /** A hairline: about one device pixel. */
    val hair = 0.5.dp
}

/**
 * Text that sits straight on the theme photo (titles, section labels, intro lines, empty states) gets a soft halo in
 * the page's own dark or light, so it stays readable over stars, chrome ribbons and leaves without a box behind it.
 */
@Composable
fun androidx.compose.ui.text.TextStyle.legible(): androidx.compose.ui.text.TextStyle {
    val t = avo
    return copy(shadow = Shadow(if (t.dark) Color.Black.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.9f), Offset(0f, 1f), 10f))
}

/** An intro line under a screen title, on the photo. */
@Composable
fun Lede(text: String, modifier: Modifier = Modifier) {
    val t = avo
    Text(text, color = t.ink.copy(alpha = 0.86f), style = MaterialTheme.typography.bodyMedium.legible(), modifier = modifier.padding(top = Ds.s1, bottom = Ds.s2))
}

/**
 * Every screen: lit graphite page with the theme's living backdrop, a glass back button and title,
 * scrolling content, and optionally the floating tab bar.
 */
@Composable
fun Screen(
    title: String?, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable (() -> Unit)? = null, scroll: Boolean = true, tab: Tab? = null, nav: Navigator? = null,
    backdrop: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = avo
    Box(Modifier.fillMaxSize().background(t.paper)) {
        Image(LocalBackdrop.current, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        PhotoVeil(calm = tab != Tab.Home)
        ThemeBackdrop(Modifier.fillMaxSize())
        backdrop?.invoke()
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            if (title != null || onBack != null) Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) { GlassIcon(Icons.AutoMirrored.Rounded.ArrowBack, "뒤로", onBack); Spacer(Modifier.width(12.dp)) }
                Text(title.orEmpty(), style = MaterialTheme.typography.titleLarge.legible(), color = t.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
            // scrolling content fades out at its edges instead of being cut by a hard line under the header and above the bars
            val m = Modifier.weight(1f).fillMaxWidth().let { if (scroll) it.scrollFade(top = 10.dp, bottom = if (bottom != null || tab != null) 28.dp else 16.dp).verticalScroll(rememberScrollState()) else it }
            Column(m.padding(horizontal = 20.dp), content = content)
            bottom?.invoke()
            if (tab != null && nav != null) TabBar(tab, nav)
        }
    }
}

/**
 * A quiet veil between the theme photo and everything else: darker (or lighter, on light themes) behind the status bar
 * and the header, and a touch over the whole picture, so titles and greetings stay readable over busy photos
 * (chrome ribbons, leaves, moons). Off the home ([calm]) the photo steps further back: those screens are for reading and
 * setting things, and graphite's bright chrome ribbons compete hardest. The living effects are drawn above it, so they keep their full brightness.
 */
@Composable
private fun PhotoVeil(calm: Boolean) {
    val t = avo
    val c = if (t.dark) Color.Black else Color.White
    Canvas(Modifier.fillMaxSize()) {
        drawRect(c.copy(alpha = if (!calm) (if (t.dark) 0.16f else 0.10f) else if (t.isGlass) 0.46f else if (t.dark) 0.38f else if (t.id == "white") 0.18f else 0.34f))
        drawRect(Brush.verticalGradient(listOf(c.copy(alpha = if (t.dark) 0.55f else 0.5f), c.copy(alpha = 0f)), startY = 0f, endY = 190.dp.toPx()))
    }
}

/** Fades content out over [top] and [bottom] at the edges of a scrolling area. */
fun Modifier.scrollFade(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = size.height
        if (h <= 0f) return@drawWithContent
        val a = (top.toPx() / h).coerceIn(0f, 0.4f); val b = (1f - bottom.toPx() / h).coerceIn(0.6f, 1f)
        drawRect(Brush.verticalGradient(0f to Color.Transparent, a to Color.Black, b to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }

/** Floating smoked-glass tab bar; the current tab sits in a chrome capsule. */
@Composable
fun TabBar(current: Tab, nav: Navigator) {
    val t = avo
    if (t.id != "graphite") { SkinTabBar(current, nav); return }
    val shape = RoundedCornerShape(30.dp)
    Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(64.dp).slab(t, shape, 18.dp, Mat.glass(t)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tab.entries.forEach { tb ->
            val on = tb == current
            Row(Modifier.weight(if (on) 1.5f else 1f).fillMaxHeight().clip(RoundedCornerShape(24.dp))
                .let { if (on) it.buttonMaterial(t, RoundedCornerShape(24.dp), false) else it }
                .clickable(enabled = !on) {
                    nav.tab(when (tb) { Tab.Home -> Route.Home; Tab.Rooms -> Route.History; Tab.Agents -> Route.Agents; Tab.Settings -> Route.Settings })
                }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(tb.icon, tb.label, tint = if (on) t.buttonInk(false) else t.muted, modifier = Modifier.size(22.dp))
                if (on) Text("  ${tb.label}", color = t.buttonInk(false), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The tab bar in the theme's glass: no drop shadow, the current tab in the theme's button finish. */
@Composable
private fun SkinTabBar(current: Tab, nav: Navigator) {
    val t = avo
    val skin = remember(t) { t.skin() }
    val shape = if (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8) RoundedCornerShape(30.dp) else t.skinPill()
    val inner = if (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8) RoundedCornerShape(24.dp) else t.skinPill()
    val base = if (skin.dark) androidx.compose.ui.graphics.lerp(t.paper, Color.Black, 0.2f).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.82f)
    Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(64.dp).skinCard(skin, shape, base, seed = 5).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Tab.entries.forEach { tb ->
            val on = tb == current
            val icon = if (tb == Tab.Settings) t.settingsIcon().takeIf { it != Icons.Rounded.Settings } ?: tb.icon else tb.icon
            Row(Modifier.weight(if (on) 1.5f else 1f).fillMaxHeight()
                .let { if (on) it.buttonMaterial(t, inner, false) else it }.clip(inner)
                .clickable(enabled = !on) {
                    nav.tab(when (tb) { Tab.Home -> Route.Home; Tab.Rooms -> Route.History; Tab.Agents -> Route.Agents; Tab.Settings -> Route.Settings })
                }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, tb.label, tint = if (on) t.buttonInk(false) else skin.ink2, modifier = Modifier.size(22.dp))
                if (on) Text("  ${tb.label}", color = t.buttonInk(false), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Round glass button for top bars (back, bell, settings). */
@Composable
fun GlassIcon(icon: ImageVector, label: String, onClick: () -> Unit, badge: Int = 0, iconMod: Modifier = Modifier) {
    val t = avo
    val shape = t.keyShape()
    Box(Modifier.size(Ds.touch).let { if (t.isGlass) it.slab(t, shape, 8.dp, Mat.glass(t)) else it.skinPlain(shape) }.clip(shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = t.ink, modifier = iconMod.size(20.dp))
        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(8.dp).clip(CircleShape).background(t.accent))
    }
}

/** Raised graphite slab: the card used everywhere. */
@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Dp = 18.dp, tint: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = avo
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.98f else 1f, label = "press")
    Column(
        modifier.scale(s).glass(glassShape(), 2, pressed, tint, sweep = false)
            .let { if (onClick != null) it.clickable(src, LocalIndication.current, onClick = onClick) else it }
            .padding(pad), content = content,
    )
}

enum class Kind { Primary, Accent, Quiet, Danger }

/** Chrome capsule for the main action, a lit accent capsule, or a quiet glass one. */
@Composable
fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.Primary, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null) {
    val t = avo
    val haptic = LocalHapticFeedback.current
    // a disabled button keeps its shape but drops to the quiet glass with muted text: readable on any photo, and plainly not the next step
    val k = if (enabled) kind else Kind.Quiet
    val fg = if (!enabled) t.muted else when (kind) { Kind.Primary -> t.buttonInk(false); Kind.Accent -> t.buttonInk(true); Kind.Quiet -> t.ink; Kind.Danger -> t.err }
    val shape = t.pillShape()
    val flat = if (t.dark) t.paper2.copy(alpha = 0.72f) else lerp(t.paper3, t.paper2, 0.4f).copy(alpha = 0.85f)
    Row(
        modifier.heightIn(min = Ds.btn).let { if (k == Kind.Primary || k == Kind.Accent) it.themePrimary(t) else it }
            .let { when (k) {
                Kind.Primary -> it.buttonMaterial(t, shape, false)
                Kind.Accent -> it.buttonMaterial(t, shape, true)
                // disabled lies flat (no rim light, no hard shadow), so it can't be taken for a quiet button that works
                Kind.Quiet -> if (enabled) it.skinPlain(shape) else it.background(flat, shape).border(1.dp, t.muted.copy(alpha = 0.35f), shape)
                Kind.Danger -> it.skinPlain(shape)
            } }.clip(shape)
            .let { if (k == Kind.Primary || k == Kind.Accent) it.themePrimaryInner(t) else it }
            .clickable(enabled = enabled && !busy) { if (Prefs.haptics.value) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .padding(horizontal = 22.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
        else {
            if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null, src: MutableInteractionSource? = null) {
    val t = avo
    val shape = t.pillShape()
    val fg = if (selected) t.buttonInk(false) else t.ink2
    val own = remember { MutableInteractionSource() }
    Box(modifier.clickable(src ?: own, null, onClick = onClick).padding(vertical = Ds.s1)
        .semantics { this.selected = selected }) {
        Row(
            Modifier.heightIn(min = 40.dp).let { if (selected) it.buttonMaterial(t, shape, false) else it.skinPlain(shape, hard = false) }.clip(shape)
                .padding(start = if (selected && leading == null) 10.dp else 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected && leading == null) { Icon(Icons.Rounded.Check, null, tint = fg, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
            leading?.let { it(); Spacer(Modifier.width(6.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Inset field: pressed into the surface, like the reference's search wells. */
@Composable
fun Field(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true, minLines: Int = 1, error: String? = null,
) {
    val t = avo
    val shape = if (t.shape == app.avo.ui.theme.Shape.Round) RoundedCornerShape(20.dp) else t.skinPill()
    val pixel = t.shape == app.avo.ui.theme.Shape.Pixel
    Column(modifier) {
        BasicTextField(
            value, onChange, singleLine = singleLine, minLines = minLines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().clip(shape).background(Mat.inset(t))
                .border(if (pixel) 1.5.dp else 1.dp, SolidColor(if (error != null) t.err else if (pixel) t.ink else if (t.dark) Color.White.copy(alpha = 0.14f) else t.ink.copy(alpha = 0.12f)), shape).padding(horizontal = 18.dp, vertical = 15.dp),
            decorationBox = { inner -> Box { if (value.isEmpty()) Text(placeholder, color = t.muted, style = MaterialTheme.typography.bodyLarge); inner() } },
        )
        if (error != null) Text(error, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, start = 6.dp))
    }
}

/** "Ask anything" capsule with a mic, as in the reference widget. */
@Composable
fun AskBar(placeholder: String, onSend: (String) -> Unit, onMic: () -> Unit, modifier: Modifier = Modifier) {
    val t = avo
    var text by rememberDraft()
    val shape = RoundedCornerShape(30.dp)
    Row(modifier.fillMaxWidth().height(60.dp).slab(t, shape, 14.dp, Mat.glass(t)).padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Mat.slab(t)).border(1.dp, Mat.rim(t), CircleShape), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.astra_orb), null, Modifier.size(30.dp))
        }
        BasicTextField(text, { text = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSend(text.trim()); text = "" } }),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            decorationBox = { inner -> Box { if (text.isEmpty()) Text(placeholder, color = t.muted, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); inner() } })
        Box(Modifier.size(44.dp).clip(CircleShape).background(if (text.isBlank()) Mat.slab(t) else Mat.chrome(t.pri)).border(1.dp, Mat.rim(t), CircleShape)
            .clickable { if (text.isBlank()) onMic() else { onSend(text.trim()); text = "" } }, contentAlignment = Alignment.Center) {
            Icon(if (text.isBlank()) Icons.Rounded.Mic else Icons.AutoMirrored.Rounded.Send, if (text.isBlank()) "음성" else "보내기", tint = if (text.isBlank()) t.ink else t.priInk, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun AgentFace(key: String, size: Dp = 36.dp, ring: Boolean = false) {
    val t = avo
    val def = Agents.get(key)
    Box(Modifier.size(size).clip(CircleShape).background(Mat.slab(t)).border(if (ring) 2.dp else 1.dp, if (ring) SolidColor(def?.brand ?: t.accent) else Mat.rim(t), CircleShape),
        contentAlignment = Alignment.Center) {
        when {
            key == "astra" -> Image(painterResource(R.drawable.astra_orb), "ASTRA", Modifier.fillMaxSize())
            key == "user" -> Text("나", color = t.ink, style = MaterialTheme.typography.labelMedium)
            def != null -> Image(painterResource(def.icon), def.name, Modifier.fillMaxSize(0.7f).clip(CircleShape))
            else -> Text(key.take(1).uppercase(), color = t.ink)
        }
    }
}

/** Small caps section heading with an optional "모두 보기" link on the right. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, more: String? = null, onMore: (() -> Unit)? = null) {
    val t = avo
    Row(modifier.fillMaxWidth().padding(top = Ds.s5, bottom = Ds.s1, start = Ds.s1).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold).legible(), modifier = Modifier.weight(1f))
        if (more != null && onMore != null) Text(more, color = t.ink2, style = MaterialTheme.typography.labelMedium.legible(),
            modifier = Modifier.heightIn(min = Ds.touch).clickable(onClick = onMore).padding(horizontal = 8.dp, vertical = 15.dp))
    }
}

/**
 * The one list row: optional leading (an [IconTile] or a face), a title, an optional one-line subtitle, and a trailing
 * slot (switch, value, [Chevron]). At least 56dp tall; [danger] tints the title for destructive rows.
 */
@Composable
fun Row2(title: String, sub: String? = null, onClick: (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null, danger: Boolean = false) {
    val t = avo
    Row(Modifier.fillMaxWidth().heightIn(min = Ds.row).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        leading?.let { it(); Spacer(Modifier.width(Ds.s3)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) t.err else t.ink, style = MaterialTheme.typography.titleSmall)
            if (sub != null) Text(sub, color = t.ink2.copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 1.dp))
        }
        trailing?.let { Spacer(Modifier.width(Ds.s3)); it() }
    }
}

/** The square tile that leads a list row: the theme's wash with a 20dp glyph. */
@Composable
fun IconTile(icon: ImageVector, tint: Color? = null) {
    val t = avo
    val c = tint ?: t.ink
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(Ds.rTile)).background(if (tint != null) tint.copy(alpha = 0.14f) else if (t.dark) Color.White.copy(alpha = 0.08f) else t.ink.copy(alpha = 0.06f))
        .border(Ds.hair, if (t.dark) Color.White.copy(alpha = 0.12f) else t.ink.copy(alpha = 0.08f), RoundedCornerShape(Ds.rTile)),
        contentAlignment = Alignment.Center) { Icon(icon, null, tint = c, modifier = Modifier.size(Ds.icM)) }
}

/** The "opens another screen" mark at the end of a row. */
@Composable
fun Chevron() = Icon(Icons.Rounded.ChevronRight, null, tint = avo.muted, modifier = Modifier.size(Ds.icM))

/** A small value shown at the end of a row or a slider's label line. */
@Composable
fun ValueText(text: String) = Text(text, color = avo.ink2, style = MaterialTheme.typography.labelLarge)

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(Ds.hair).background(avo.rule2))

@Composable
fun ErrorNote(text: String, onRetry: (() -> Unit)? = null) {
    val t = avo
    Card(Modifier.fillMaxWidth(), tint = t.err.copy(alpha = 0.10f), pad = Ds.cardPad) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = t.err, modifier = Modifier.size(Ds.icM))
            Column(Modifier.weight(1f).padding(start = Ds.s3)) {
                Text("문제가 생겼어요", color = t.err, style = MaterialTheme.typography.titleSmall)
                Text(text, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
            }
            if (onRetry != null) Text("다시 시도", color = t.ink, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.heightIn(min = Ds.touch).clip(t.pillShape()).clickable(onClick = onRetry).padding(start = Ds.s3, top = 15.dp, bottom = 15.dp, end = Ds.s1))
        }
    }
}

@Composable
fun Empty(title: String, sub: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val t = avo
    Column(Modifier.fillMaxWidth().padding(vertical = Ds.s8), horizontalAlignment = Alignment.CenterHorizontally) {
        Orb(72.dp)
        Text(title, color = t.ink, style = MaterialTheme.typography.titleMedium.legible(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = Ds.s3))
        Text(sub, color = t.ink.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium.legible().copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = Ds.s1, start = Ds.s6, end = Ds.s6))
        if (action != null && onAction != null) GlassBtn(action, onAction, Modifier.padding(top = Ds.s4), kind = Kind.Accent)
    }
}

@Composable
fun Confirm(title: String, body: String, yes: String, onYes: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false, no: String = "취소") {
    val t = avo
    AlertDialog(onDismissRequest = onDismiss, containerColor = Mat.top(t), shape = t.cardShape(),
        title = { Text(title, color = t.ink) }, text = { Text(body, color = t.ink2) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = if (danger) t.err else t.accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(no, color = t.ink2) } })
}

/**
 * ASTRA: the liquid-chrome core inside a monochrome HUD — a tick ring, two tilted orbits with satellites,
 * and a breathing glow. Faster while thinking.
 */
@Composable
fun Orb(size: Dp, thinking: Boolean = false, hud: Boolean = size >= 120.dp) {
    val t = avo
    val fx = LocalFx.current
    val inf = rememberInfiniteTransition(label = "orb")
    // states read only in layer/draw lambdas, so the orb animates without recomposing every frame
    val pS = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(if (thinking) 900 else 3400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val spinS = inf.animateFloat(0f, 360f, infiniteRepeatable(tween(if (thinking) 6000 else 28000, easing = LinearEasing)), label = "s")
    val ring = if (t.dark) Color.White else t.ink
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize(0.92f).graphicsLayer { val k = 0.92f + pS.value * 0.12f; scaleX = k; scaleY = k }.clip(CircleShape)
            .background(Brush.radialGradient(listOf(t.accent.copy(alpha = if (thinking) 0.45f else 0.26f), Color.Transparent))))
        if (hud) Canvas(Modifier.fillMaxSize()) {
            val c = center; val r = this.size.minDimension / 2f
            val spin = spinS.value
            // tick ring
            rotate(if (fx) spin * 0.25f else 0f, c) {
                for (i in 0 until 72) {
                    val a = Math.toRadians(i * 5.0).toFloat(); val long = i % 6 == 0
                    val r1 = r * 0.93f; val r2 = r * (if (long) 0.86f else 0.895f)
                    drawLine(ring.copy(alpha = if (long) 0.55f else 0.22f), Offset(c.x + cos(a) * r1, c.y + sin(a) * r1), Offset(c.x + cos(a) * r2, c.y + sin(a) * r2), if (long) 2f else 1f)
                }
            }
            drawCircle(ring.copy(alpha = 0.12f), r * 0.98f, c, style = Stroke(1f))
            // two tilted orbits
            for ((k, tilt) in listOf(0 to -24f, 1 to 34f)) {
                rotate(tilt, c) {
                    val w = r * 1.62f; val h = r * 0.46f
                    drawOval(ring.copy(alpha = 0.28f), Offset(c.x - w / 2, c.y - h / 2), Size(w, h), style = Stroke(1.3f))
                    val a = Math.toRadians((spin * (if (k == 0) 1.6 else -1.1)).toDouble())
                    val sat = Offset(c.x + (w / 2) * cos(a).toFloat(), c.y + (h / 2) * sin(a).toFloat())
                    drawCircle(t.accent.copy(alpha = 0.35f), 9f, sat); drawCircle(if (k == 0) t.accent else ring, 4.2f, sat)
                }
            }
        }
        Image(painterResource(R.drawable.astra_orb), "ASTRA", Modifier.fillMaxSize(if (hud) 0.58f else 0.82f).graphicsLayer { val k = 0.98f + pS.value * 0.03f; scaleX = k; scaleY = k; rotationZ = if (fx) spinS.value * 0.05f else 0f })
    }
}

fun ago(iso: String?): String {
    if (iso == null) return ""
    val ms = runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull() ?: return ""
    val m = (System.currentTimeMillis() - ms) / 60000
    return when { m < 1 -> "방금"; m < 60 -> "${m}분 전"; m < 1440 -> "${m / 60}시간 전"; m < 10080 -> "${m / 1440}일 전"
        else -> java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().let { "${it.monthValue}월 ${it.dayOfMonth}일" } }
}
