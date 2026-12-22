package app.avo.ui

import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.Prefs
import app.avo.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin

/*
 * Liquid-glass parts shared by every screen except the home (which has its own copies in Dash.kt).
 * On graphite they are the home's frosted glass: translucent fill, a refracting rim lit cool at the top-left
 * and warm at the bottom-right, a dark lip, and a band of light that crosses now and then. On other themes the
 * card keeps the theme's own material and colours, and only the rim and the passing light are added, tinted
 * to the theme. Motion (rising in, press springs, light passes) stops when "reduce motion" is on.
 */

/** True when the screen should look like the graphite home: clear glass over dark graphite. */
val AvoTheme.isGlass: Boolean get() = id == "graphite" || (id == "studio" && Prefs.studioBase == "graphite")

/**
 * Smoke under graphite glass. The glass itself is nearly clear, and over the chrome-ribbon photo text on it was
 * unreadable; this tinted layer under every glass surface keeps the frosted look and gives text a dark ground.
 */
val GlassSmoke = Color(0xBF0D0E11)

object Silver {
    val hi = Color(0xFFF6F7F9); val mid = Color(0xFFA4A8AE); val lo = Color(0xFF3A3C40)
    val ink = Color(0xFF15161A)
    val pill = Brush.verticalGradient(listOf(Color(0xFFF2F3F5), Color(0xFFB9BDC3)))
}

/** The colours glass is lit with on a theme. */
class GlassTone(val cool: Color, val warm: Color, val lip: Color, val sweep: Color, val strength: Float)

fun AvoTheme.glassTone(): GlassTone = when {
    isGlass -> GlassTone(Color(0xFFDDEBFF), Color(0xFFFFEAD2), Color(0x55000000), Color(0x16FFFFFF), 1f)
    dark -> GlassTone(lerp(Color.White, fx.getOrElse(0) { accent }, 0.35f), lerp(Color.White, accent, 0.45f), Color(0x44000000), Color(0x12FFFFFF), 0.75f)
    else -> GlassTone(Color.White, lerp(Color.White, accent, 0.4f), ink.copy(alpha = 0.10f), Color(0x40FFFFFF), 0.9f)
}

/** Seconds since the screen opened, ticking about 25 times a second; frozen when motion is reduced. Read it only while drawing. */
@Composable
fun rememberGlassClock(): State<Float> {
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

val LocalGlassClock = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }
/** 0→1 over the screen's opening; each item reads its own slice of it. */
val LocalGlassIntro = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(1f) }

/** Gives everything inside one clock and one opening animation. Wrap a whole screen in it. */
@Composable
fun GlassStage(content: @Composable () -> Unit) {
    val reduce = Prefs.reduceMotion.collectAsStateWithLifecycle().value
    val clock = rememberGlassClock()
    val intro = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (reduce) intro.snapTo(1f) else intro.animateTo(1f, tween(1500, easing = LinearEasing)) }
    CompositionLocalProvider(LocalGlassClock provides clock, LocalGlassIntro provides intro.asState()) { content() }
}

/** Rises and fades in, a beat after the item before it. */
@Composable
fun Modifier.rise(i: Int): Modifier {
    val intro = LocalGlassIntro.current
    val k = i.coerceIn(0, 14)
    return graphicsLayer {
        val x = ((intro.value - k * 0.045f) / 0.32f).coerceIn(0f, 1f)
        val e = 1f + 2.2f * (x - 1f).let { it * it * it } + 1.2f * (x - 1f).let { it * it }
        alpha = x; translationY = (1f - e) * 48f; scaleX = 0.95f + 0.05f * e; scaleY = scaleX
    }
}

/** One-off entrance for items that arrive later (chat bubbles): slides up and settles on a spring. */
@Composable
fun Modifier.popIn(key: Any, delayMs: Long = 0): Modifier {
    val reduce = Prefs.reduceMotion.collectAsStateWithLifecycle().value
    val a = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key) { if (!reduce) { kotlinx.coroutines.delay(delayMs); a.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 260f)) } }
    return graphicsLayer {
        val v = a.value
        alpha = v.coerceIn(0f, 1f); translationY = (1f - v) * 36f; scaleX = 0.96f + 0.04f * v; scaleY = scaleX
    }
}

/** Press feedback: the element sinks a little and springs back. */
@Composable
fun pressScale(src: MutableInteractionSource, to: Float = 0.96f): State<Float> {
    val pressed by src.collectIsPressedAsState()
    return animateFloatAsState(if (pressed) to else 1f, spring(dampingRatio = 0.5f, stiffness = 650f), label = "press")
}

/**
 * iOS-26-style liquid glass edge, for any shape: a hairline rim, a refracting band just inside it that is bright
 * where the light hits (top-left, cool) and again on the far corner (bottom-right, warm), and a dark lip along
 * the bottom. The light angle drifts slowly so the edge seems to catch it.
 */
fun DrawScope.glassEdge(shape: androidx.compose.ui.graphics.Shape, t: Float, tone: GlassTone) {
    val w = size.width; val h = size.height
    if (w < 4f || h < 4f) return
    val tilt = 0.35f * sin(t * 0.35f)
    val a = Offset(w * (0.5f - 0.5f * cos(0.8f + tilt)), h * (0.5f - 0.5f * sin(0.8f + tilt)))
    val b = Offset(w - a.x, h - a.y)
    fun band(inset: Float, width: Float, hi0: Float) {
        val hi = hi0 * tone.strength
        val br = Brush.linearGradient(listOf(tone.cool.copy(alpha = hi), Color.White.copy(alpha = hi * 0.15f), Color.Transparent, Color.White.copy(alpha = hi * 0.12f), tone.warm.copy(alpha = hi * 0.8f)), a, b)
        val o = shape.createOutline(Size(w - 2 * inset, h - 2 * inset), layoutDirection, this)
        translate(inset, inset) { drawOutline(o, br, style = Stroke(width)) }
    }
    band(0.75f, 1.5f, 0.85f)
    band(3f, 4f, 0.22f)
    band(7f, 6f, 0.07f)
    val o = shape.createOutline(Size(w - 3f, h - 3f), layoutDirection, this)
    translate(1.5f, 1.5f) { drawOutline(o, Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, tone.lip), startY = 0f, endY = h), style = Stroke(1.5f)) }
}

/** A band of light crossing the surface every ~7 s; [seed] staggers it between cards. */
fun DrawScope.lightPass(t: Float, seed: Int, color: Color) {
    val p = ((t + seed * 0.37f) % 7f) / 7f * 2.2f - 0.6f
    val x = p * size.width
    drawRect(Brush.linearGradient(listOf(Color.Transparent, color, Color.Transparent),
        start = Offset(x - size.width * 0.35f, 0f), end = Offset(x + size.width * 0.1f, size.height)))
}

/** The shape glass cards take on a theme. */
@Composable
fun glassShape(radius: Dp = 22.dp): androidx.compose.ui.graphics.Shape = avo.let { if (it.isGlass) RoundedCornerShape(radius) else it.skinShape(it.skin()) }

/** Capsules (buttons, chips, segmented controls) in the theme's corner language: pills, cut corners, pixel steps, facets, leaves. */
fun AvoTheme.pillShape(): androidx.compose.ui.graphics.Shape = if (isGlass) RoundedCornerShape(50) else skinPill()
/** Round header keys; on cut, pixel, facet and leaf themes they take that corner instead, as on the home. */
fun AvoTheme.keyShape(): androidx.compose.ui.graphics.Shape = if (isGlass || shape == app.avo.ui.theme.Shape.Round) CircleShape else skinPill()

/** The page colour under a themed card, dense enough for small text over any theme photo. Pixel cards are paper: solid. */
fun AvoTheme.cardBase(s: Skin): Color = when {
    s.deco == SkinDeco.Pixel -> paper2
    s.dark -> lerp(paper2, paper, 0.3f).copy(alpha = 0.8f)
    else -> paper2.copy(alpha = 0.76f)
}

/**
 * The home's skin surface without its ornaments, for small parts (keys, chips, quiet buttons, segmented controls):
 * no drop shadow showing through the glass, just the fill and a hairline rim; pixel themes keep their hard edge.
 */
@Composable
fun Modifier.skinPlain(shape: androidx.compose.ui.graphics.Shape, pressed: Boolean = false, hard: Boolean = true): Modifier {
    val t = avo
    val s = remember(t) { t.skin() }
    val pixel = s.deco == SkinDeco.Pixel
    val rim: Brush = when {
        pixel -> SolidColor(t.ink)
        s.dark -> Brush.verticalGradient(listOf(s.rimA.copy(alpha = 0.42f), s.rimA.copy(alpha = 0.12f), s.rimB.copy(alpha = 0.26f)))
        else -> Brush.verticalGradient(listOf(t.ink.copy(alpha = 0.07f), t.ink.copy(alpha = 0.18f)))
    }
    return this.then(if (pixel && hard && !pressed) Modifier.drawBehind { pixelShadow(shape, s.ink) } else Modifier)
        .clip(shape).background(t.cardBase(s).let { if (s.dark || pixel) it else it.copy(alpha = 0.9f) }).background(Brush.verticalGradient(s.fill))
        .let { if (pressed) it.background(s.press) else it }
        .border(if (pixel) 1.5.dp else 1.dp, rim, shape)
}

/**
 * Glass surface. Graphite: milky top, clear bottom, liquid rim and a passing light. Other themes: the home's
 * skin card (its fill, rim and ornaments) on a base dense enough to read on.
 */
@Composable
fun Modifier.glass(shape: androidx.compose.ui.graphics.Shape, seed: Int = 0, pressed: Boolean = false, tint: Color? = null, sweep: Boolean = true, live: Boolean = true): Modifier {
    val t = avo
    val tone = t.glassTone()
    val clock = LocalGlassClock.current
    if (!t.isGlass) {
        // every themed card is the same surface as the home's: one card language per theme
        val skin = remember(t) { t.skin() }
        return this.skinCard(skin, shape, t.cardBase(skin), pressed, seed)
            .let { if (tint != null) it.background(tint) else it }
            .let { if (sweep && live) it.drawWithContent { drawContent(); lightPass(clock.value, seed, skin.sweep) } else it }
    }
    val base = this.clip(shape)
        .background(GlassSmoke)
        .background(Brush.verticalGradient(listOf(Color(if (pressed) 0x26FFFFFF else 0x16FFFFFF), Color(0x08FFFFFF), Color(0x10000000))))
    return base
        .let { if (tint != null) it.background(tint) else it }
        .drawWithContent {
            drawRect(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color.Transparent), endY = size.height * 0.3f))
            drawContent()
            val tt = if (live) clock.value else seed * 1.3f
            glassEdge(shape, tt, tone)
            if (sweep && live) lightPass(tt, seed, tone.sweep)
        }
}

/** The card used on every screen but the home: glass, rising in on the opening, springing when pressed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassCard(
    modifier: Modifier = Modifier, i: Int = 0, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    pad: Dp = 16.dp, tint: Color? = null, radius: Dp = 22.dp, content: @Composable ColumnScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by pressScale(src, 0.97f)
    val shape = glassShape(radius)
    Column(
        modifier.rise(i).graphicsLayer { scaleX = s; scaleY = s }.glass(shape, i, pressed, tint)
            .let { if (onClick != null || onLongClick != null) it.combinedClickable(src, null, onClick = onClick ?: {}, onLongClick = onLongClick) else it }
            .padding(pad), content = content,
    )
}

/** Silver pill (main action), glass pill (quiet) on graphite; the theme's own buttons elsewhere. */
@Composable
fun GlassBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.Primary, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null) {
    val t = avo
    if (!t.isGlass) { Btn(text, onClick, modifier, kind, enabled, busy, icon); return }
    val haptic = LocalHapticFeedback.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by pressScale(src, 0.95f)
    val clock = LocalGlassClock.current
    val tone = t.glassTone()
    val shape = RoundedCornerShape(50)
    // disabled: the quiet glass with muted text, never a faded silver pill (grey on grey over the photo)
    val solid = enabled && (kind == Kind.Primary || kind == Kind.Accent)
    val fg = if (!enabled) t.muted else when (kind) { Kind.Danger -> t.err; Kind.Quiet -> t.ink; else -> Silver.ink }
    Row(
        modifier.heightIn(min = Ds.btn).graphicsLayer { scaleX = s; scaleY = s }.clip(shape)
            .let { if (solid) it.background(Silver.pill) else it.background(GlassSmoke).background(Brush.verticalGradient(listOf(Color(if (pressed) 0x30FFFFFF else 0x1EFFFFFF), Color(0x08FFFFFF)))) }
            .let { if (kind == Kind.Danger && enabled) it.background(t.err.copy(alpha = 0.12f)) else it }
            .drawWithContent {
                drawContent()
                if (solid) {
                    val p = (clock.value % 3.5f) / 3.5f; val x = size.width * (p * 2f - 0.5f)
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x88FFFFFF), Color.Transparent), startX = x - 50f, endX = x + 50f))
                } else glassEdge(shape, clock.value, tone)
            }
            .clickable(src, null, enabled = enabled && !busy) { if (Prefs.haptics.value) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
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

/** Filter/choice chip: a clear glass capsule that turns silver when picked. */
@Composable
fun GlassChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null) {
    val t = avo
    val src = remember { MutableInteractionSource() }
    val s by pressScale(src, 0.92f)
    if (!t.isGlass) {
        Box(modifier.graphicsLayer { scaleX = s; scaleY = s }) { Chip(text, selected, onClick, leading = leading, src = src) }
        return
    }
    val sel by animateFloatAsState(if (selected) 1f else 0f, tween(260), label = "chip")
    val fg by animateColorAsState(if (selected) Silver.ink else t.ink2, tween(260), label = "chipInk")
    val shape = RoundedCornerShape(50)
    // a 40dp capsule inside a 48dp touch band
    Box(modifier.graphicsLayer { scaleX = s; scaleY = s }.clickable(src, null, onClick = onClick).padding(vertical = Ds.s1)
        .semantics { this.selected = selected }) {
        Row(
            Modifier.heightIn(min = 40.dp).clip(shape)
                .background(GlassSmoke).background(Color(0x14FFFFFF))
                .drawBehind { if (sel > 0f) drawRect(Silver.pill, alpha = sel) }
                .border(Ds.hair, Color(0x40FFFFFF), shape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.let { it(); Spacer(Modifier.width(6.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Text well pressed into the glass; its rim brightens while typing. */
@Composable
fun GlassField(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true, minLines: Int = 1, error: String? = null, mono: Boolean = false,
) {
    val t = avo
    if (!t.isGlass) { Field(value, onChange, placeholder, modifier, secret, keyboard, singleLine, minLines, error); return }
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(300), label = "focus")
    val shape = RoundedCornerShape(20.dp)
    val style = MaterialTheme.typography.bodyLarge.copy(color = t.ink).let { if (mono) it.copy(fontFamily = Mono, fontSize = 14.sp) else it }
    Column(modifier) {
        BasicTextField(
            value, onChange, singleLine = singleLine, minLines = minLines, textStyle = style, cursorBrush = SolidColor(Silver.hi),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard), interactionSource = src,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xB0060708), Color(0x99121316))))
                .border(1.dp, if (error != null) SolidColor(t.err) else Brush.verticalGradient(listOf(Color(0x30000000), Color.White.copy(alpha = 0.16f + 0.3f * lit))), shape)
                .padding(horizontal = 18.dp, vertical = 15.dp),
            decorationBox = { inner -> Box { if (value.isEmpty()) Text(placeholder, color = t.muted, style = MaterialTheme.typography.bodyLarge); inner() } },
        )
        if (error != null) Text(error, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, start = 6.dp))
    }
}

/**
 * ON/OFF switch in a 48dp touch band: a silver ball on a glass track on graphite; elsewhere the theme's accent track
 * and corner language (square on retro, cut on cyber), so no stock switch shows up on any theme.
 */
@Composable
fun GlassSwitch(on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val t = avo
    val glass = t.isGlass
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "tog")
    val round = glass || (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8)
    val track = if (round) RoundedCornerShape(50) else t.skinPill()
    val knob = if (round) CircleShape else t.skinPill()
    val pixel = t.shape == app.avo.ui.theme.Shape.Pixel
    // a real switch for TalkBack and UI tests: role and on/off state, not just a tappable box
    Box(Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }
        .toggleable(on, remember { MutableInteractionSource() }, null, enabled = enabled, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange).padding(vertical = 9.dp)) {
        Box(Modifier.width(52.dp).height(30.dp).clip(track)
            .let { if (glass) it.background(GlassSmoke).background(Silver.pill, alpha = x).background(Color(0x18FFFFFF)) else it.background(if (t.dark) lerp(t.paper3, t.ink, 0.08f) else lerp(t.paper3, t.ink, 0.10f)).background(t.accent.copy(alpha = x.coerceIn(0f, 1f))) }
            .border(if (pixel) 1.5.dp else 1.dp, if (glass) Color(0x33FFFFFF) else if (pixel) t.ink else if (t.dark) Color.White.copy(alpha = 0.18f) else t.ink.copy(alpha = 0.10f), track).padding(3.dp)) {
            Box(Modifier.size(24.dp).offset(x = 22.dp * x).clip(knob).let {
                if (glass) it.background(Brush.radialGradient(if (on) listOf(Color(0xFF55585E), Silver.ink) else listOf(Silver.hi, Silver.mid)))
                else it.background(if (on) t.accentInk else if (t.dark) t.ink2 else Color.White).border(Ds.hair, t.ink.copy(alpha = if (pixel) 1f else 0.12f), knob) })
        }
    }
}

/**
 * Slider with a hairline-thin track and a small ball, in place of Material's thick bar and stick: silver on graphite,
 * the accent elsewhere, square on pixel themes. [steps] shows as small notches.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, steps: Int = 0) {
    val t = avo
    val glass = t.isGlass
    val pixel = t.shape == app.avo.ui.theme.Shape.Pixel
    val round = glass || (t.shape == app.avo.ui.theme.Shape.Round && t.rCtl >= 8)
    val live = if (glass) Color(0xFFD5D8DD) else t.accent
    val rest = if (t.dark) Color.White.copy(alpha = 0.16f) else t.ink.copy(alpha = if (pixel) 0.35f else 0.14f)
    // own gestures instead of Material's: a finger that lands here and moves up or down scrolls the page and leaves the value alone;
    // only a sideways drag or a clean tap changes it
    var held by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (held) 1.15f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "thumb")
    val change by rememberUpdatedState(onChange)
    fun snap(f: Float): Float {
        val q = f.coerceIn(0f, 1f)
        return range.start + (if (steps > 0) kotlin.math.round(q * (steps + 1)) / (steps + 1) else q) * (range.endInclusive - range.start)
    }
    val f = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp)
        .semantics {
            progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(value.coerceIn(range.start, range.endInclusive), range, steps)
            setProgress { v -> change(snap((v - range.start) / (range.endInclusive - range.start))); true }
        }
        .pointerInput(range, steps) {
            val e = 12.dp.toPx()
            fun at(x: Float) = snap((x - e) / (size.width - 2 * e))
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume(); change(at(c.position.x)) }
                if (drag != null) {
                    held = true
                    try { horizontalDrag(drag.id) { c -> c.consume(); change(at(c.position.x)) } } finally { held = false }
                } else {
                    // lifted without moving: a tap. Taken over by the page's scroll, or still down: not ours.
                    val c = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (c != null && !c.pressed && !c.isConsumed && (c.position - down.position).getDistance() < viewConfiguration.touchSlop) { c.consume(); change(at(c.position.x)) }
                }
            }
        }, contentAlignment = Alignment.CenterStart) {
        Canvas(Modifier.fillMaxWidth().height(24.dp)) {
            val e = 12.dp.toPx(); val h = (if (pixel) 6.dp else 4.dp).toPx(); val y = (size.height - h) / 2
            val r = if (round) CornerRadius(h / 2) else CornerRadius.Zero
            val w = size.width - 2 * e
            drawRoundRect(rest, Offset(0f, y), Size(size.width, h), r)
            drawRoundRect(live, Offset(0f, y), Size(w * f + e, h), r)
            if (steps > 0) for (i in 0..steps + 1) { val q = i / (steps + 1f)
                drawCircle(if (q <= f) live else rest.copy(alpha = (rest.alpha * 2.4f).coerceAtMost(1f)), 3.dp.toPx(), Offset(e + w * q, size.height / 2)) }
        }
        val sh = if (round) CircleShape else t.skinPill()
        Box(Modifier.offset(x = (maxWidth - 24.dp) * f).size(24.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(sh)
            .background(if (glass) Brush.radialGradient(listOf(Silver.hi, Silver.mid)) else if (pixel) SolidColor(t.accent) else Mat.chrome(t.accent))
            .border(if (pixel) 1.5.dp else 1.dp, if (pixel) t.ink else Color.White.copy(alpha = if (glass) 0.7f else 0.55f), sh))
    }
}

/** Slider colours: silver on graphite, the accent elsewhere. */
@Composable
fun glassSliderColors(): SliderColors {
    val t = avo
    return if (t.isGlass) SliderDefaults.colors(thumbColor = Silver.hi, activeTrackColor = Color(0xFFD5D8DD), inactiveTrackColor = Color(0x22FFFFFF), activeTickColor = Color(0x5515161A), inactiveTickColor = Color(0x44FFFFFF))
    else SliderDefaults.colors(thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.rule2)
}

/** Section heading that rises in with the rest. */
@Composable
fun GlassSection(text: String, i: Int = 0, more: String? = null, onMore: (() -> Unit)? = null) =
    SectionLabel(text, Modifier.rise(i), more, onMore)

/**
 * A thin liquid progress bar. With [frac] it fills to that share (and the fill shines); without it a glowing
 * segment glides back and forth, for "working on it".
 */
@Composable
fun GlassProgress(modifier: Modifier = Modifier, frac: Float? = null, color: Color? = null) {
    val t = avo
    val clock = LocalGlassClock.current
    val fill = color ?: if (t.isGlass) Silver.hi else t.accent
    val reduce = Prefs.reduceMotion.collectAsStateWithLifecycle().value
    val shown by animateFloatAsState(frac ?: 0f, tween(900, easing = FastOutSlowInEasing), label = "bar")
    // an indeterminate bar still has to move with reduce-motion on, or it would look stuck; keep it slow then
    val idle = rememberInfiniteTransition(label = "idle")
    val slide by idle.animateFloat(0f, 1f, infiniteRepeatable(tween(if (reduce) 3200 else 1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "slide")
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(if (t.dark) Color(0x1AFFFFFF) else t.ink.copy(alpha = 0.08f), cornerRadius = r)
        if (frac != null) {
            val w = size.width * shown.coerceIn(0f, 1f)
            drawRoundRect(Brush.horizontalGradient(listOf(fill.copy(alpha = 0.55f), fill), endX = w.coerceAtLeast(1f)), size = Size(w, size.height), cornerRadius = r)
            val p = (clock.value % 2.8f) / 2.8f; val x = w * (p * 1.6f - 0.3f)
            if (w > 0f) drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent), startX = x - 30f, endX = x + 30f), size = Size(w, size.height), cornerRadius = r)
        } else {
            val seg = size.width * 0.32f
            val x = (size.width - seg) * slide
            drawRoundRect(fill.copy(alpha = 0.25f), Offset(x - 12f, -2f), Size(seg + 24f, size.height + 4f), CornerRadius(size.height))
            drawRoundRect(Brush.horizontalGradient(listOf(fill.copy(alpha = 0f), fill, fill.copy(alpha = 0f)), startX = x, endX = x + seg), Offset(x, 0f), Size(seg, size.height), r)
        }
    }
}

/** Voice-waveform bars that breathe while something is talking or thinking, and lie flat when not. */
@Composable
fun Wave(active: Boolean, modifier: Modifier = Modifier, bars: Int = 18, color: Color? = null) {
    val t = avo
    val clock = LocalGlassClock.current
    val c = color ?: if (t.isGlass) Silver.hi else t.accent
    val amp by animateFloatAsState(if (active) 1f else 0.12f, tween(500), label = "amp")
    Canvas(modifier) {
        val gap = size.width / bars
        val bw = (gap * 0.45f).coerceAtLeast(2f)
        for (i in 0 until bars) {
            val tt = clock.value
            val v = 0.5f + 0.5f * sin(tt * 5.2f + i * 0.7f) * cos(tt * 2.1f + i * 0.31f)
            val h = size.height * (0.14f + 0.86f * v * amp)
            val x = gap * i + (gap - bw) / 2
            val mid = 1f - kotlin.math.abs(i - bars / 2f) / (bars / 2f)
            drawRoundRect(c.copy(alpha = 0.35f + 0.6f * mid), Offset(x, (size.height - h) / 2), Size(bw, h), CornerRadius(bw / 2))
        }
    }
}

/** A number that counts up to its value. */
@Composable
fun Count(n: Int, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fmt: (Int) -> String = { "$it" }) {
    var target by remember { mutableIntStateOf(0) }
    SideEffect { target = n }
    val v by animateIntAsState(target, tween(900, 200, FastOutSlowInEasing), label = "count")
    Text(fmt(v), color = color, style = style, modifier = modifier)
}

/** Drifting light behind the glass on graphite (the same pools as the home); nothing on other themes. */
@Composable
fun GlassBackdrop() {
    val t = avo
    if (!t.isGlass) return
    val clock = LocalGlassClock.current
    Canvas(Modifier.fillMaxSize()) {
        val tt = clock.value
        val w = size.width; val h = size.height
        fun glow(c: Color, x: Float, y: Float, r: Float) = drawRect(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r))
        glow(Color(0x26B9C6B0), w * (0.85f + 0.08f * sin(tt * 0.21f)), h * (0.18f + 0.04f * cos(tt * 0.17f)), w * 0.7f)
        glow(Color(0x1ED8DCE2), w * (0.1f + 0.1f * cos(tt * 0.15f)), h * (0.5f + 0.06f * sin(tt * 0.13f)), w * 0.6f)
        glow(Color(0x301C3FA8), w * (0.5f + 0.2f * sin(tt * 0.11f + 2f)), h * 1.02f, w * 0.9f)
    }
}

/** Small round glass key with an icon (send, stop, add); pops when pressed. */
@Composable
fun GlassKey(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, solid: Boolean = false, tint: Color? = null, enabled: Boolean = true, size: Dp = 48.dp) {
    val t = avo
    val src = remember { MutableInteractionSource() }
    val s by pressScale(src, 0.86f)
    val clock = LocalGlassClock.current
    val tone = t.glassTone()
    val fill: Brush = when {
        solid && t.isGlass -> Brush.radialGradient(listOf(Silver.hi, Silver.mid))
        solid -> Mat.chrome(t.accent)
        t.isGlass -> Brush.verticalGradient(listOf(Color(0xB0303237), Color(0xA6121316)))
        else -> Mat.slab(t)
    }
    val kshape = t.keyShape()
    val quiet = !solid && !t.isGlass
    val fg = tint ?: when { solid && t.isGlass -> Silver.ink; solid -> t.accentInk; else -> t.ink }
    Box(modifier.size(size).graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.4f }.let { if (quiet) it.skinPlain(kshape) else it.clip(kshape).background(fill) }
        .drawWithContent { drawContent(); if (!solid && !quiet) glassEdge(CircleShape, clock.value, tone) }
        .clickable(src, null, enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = fg, modifier = Modifier.size(if (size >= 44.dp) Ds.icM else size * 0.45f))
    }
}

/** A short coloured tag (stance, status): a tinted glass capsule. */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp))
}
