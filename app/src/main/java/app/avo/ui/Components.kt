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
import androidx.compose.runtime.saveable.rememberSaveable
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
        PhotoVeil()
        ThemeBackdrop(Modifier.fillMaxSize())
        backdrop?.invoke()
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            if (title != null || onBack != null) Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) { GlassIcon(Icons.AutoMirrored.Rounded.ArrowBack, "뒤로", onBack); Spacer(Modifier.width(12.dp)) }
                Text(title.orEmpty(), style = MaterialTheme.typography.titleLarge, color = t.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 * (chrome ribbons, leaves, moons). The living effects are drawn above it, so they keep their full brightness.
 */
@Composable
private fun PhotoVeil() {
    val t = avo
    val c = if (t.dark) Color.Black else Color.White
    Canvas(Modifier.fillMaxSize()) {
        drawRect(c.copy(alpha = if (t.dark) 0.16f else 0.10f))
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
    Box(Modifier.size(48.dp).slab(t, CircleShape, 8.dp, Mat.glass(t)).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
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
    if (t.id != "graphite") {
        val skin = remember(t) { t.skin() }
        val shape = remember(t, skin) { t.skinShape(skin) }
        Column(
            modifier.scale(s).skinCard(skin, shape, t.skinBase(skin), pressed)
                .let { if (tint != null) it.background(tint) else it }
                .let { if (onClick != null) it.clickable(src, LocalIndication.current, onClick = onClick) else it }
                .padding(pad), content = content,
        )
        return
    }
    val shape = t.cardShape()
    Column(
        modifier.scale(s).themeCard(t).cardMaterial(t, shape, if (pressed) 4.dp else 12.dp).clip(shape)
            .let { if (tint != null) it.background(tint) else it }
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
    val fg = when (kind) { Kind.Primary -> t.buttonInk(false); Kind.Accent -> t.buttonInk(true); Kind.Quiet -> t.ink; Kind.Danger -> t.errInk }
    val shape = t.ctlShape().let { if (t.rCtl < 18 && t.shape == app.avo.ui.theme.Shape.Round) RoundedCornerShape(26.dp) else it }
    Row(
        modifier.heightIn(min = 54.dp).let { if (kind == Kind.Primary || kind == Kind.Accent) it.themePrimary(t) else it }
            .alpha(if (enabled) 1f else 0.4f)
            .let { when (kind) {
                Kind.Primary -> it.buttonMaterial(t, shape, false)
                Kind.Accent -> it.buttonMaterial(t, shape, true)
                Kind.Quiet -> it.slab(t, shape, 6.dp, Mat.glass(t))
                Kind.Danger -> it.slab(t, shape, 10.dp, Mat.chrome(t.err))
            } }.clip(shape)
            .let { if (kind == Kind.Primary || kind == Kind.Accent) it.themePrimaryInner(t) else it }
            .clickable(enabled = enabled && !busy) { if (Prefs.haptics.value) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .padding(horizontal = 22.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
        else {
            if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null) {
    val t = avo
    val shape = if (t.shape == app.avo.ui.theme.Shape.Round) RoundedCornerShape(50) else t.ctlShape()
    Row(
        modifier.let { if (selected) it.buttonMaterial(t, shape, false) else it.slab(t, shape, 2.dp, Mat.glass(t)) }.clip(shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let { it(); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (selected) t.buttonInk(false) else t.ink2, style = MaterialTheme.typography.labelMedium)
    }
}

/** Inset field: pressed into the surface, like the reference's search wells. */
@Composable
fun Field(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true, minLines: Int = 1, error: String? = null,
) {
    val t = avo
    val shape = if (t.shape == app.avo.ui.theme.Shape.Round) RoundedCornerShape(22.dp) else t.ctlShape()
    Column(modifier) {
        BasicTextField(
            value, onChange, singleLine = singleLine, minLines = minLines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().clip(shape).background(Mat.inset(t))
                .border(1.dp, if (error != null) SolidColor(t.err) else Mat.rim(t), shape).padding(horizontal = 18.dp, vertical = 16.dp),
            decorationBox = { inner -> Box { if (value.isEmpty()) Text(placeholder, color = t.muted, style = MaterialTheme.typography.bodyLarge); inner() } },
        )
        if (error != null) Text(error, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, start = 6.dp))
    }
}

/** "Ask anything" capsule with a mic, as in the reference widget. */
@Composable
fun AskBar(placeholder: String, onSend: (String) -> Unit, onMic: () -> Unit, modifier: Modifier = Modifier) {
    val t = avo
    var text by rememberSaveable { mutableStateOf("") }
    val shape = RoundedCornerShape(30.dp)
    Row(modifier.fillMaxWidth().height(60.dp).slab(t, shape, 14.dp, Mat.glass(t)).padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Mat.slab(t)).border(1.dp, Mat.rim(t), CircleShape), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.astra_orb), null, Modifier.size(30.dp))
        }
        BasicTextField(text, { text = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onSend(text.trim()); text = "" } }),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            decorationBox = { inner -> Box { if (text.isEmpty()) Text(placeholder, color = t.muted, style = MaterialTheme.typography.bodyLarge); inner() } })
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
    Row(modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp, start = 2.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
        if (more != null && onMore != null) Text(more, color = t.ink2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.clickable(onClick = onMore).padding(horizontal = 8.dp, vertical = 14.dp))
    }
}

@Composable
fun Row2(title: String, sub: String? = null, onClick: (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    val t = avo
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        leading?.let { it(); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = t.ink, style = MaterialTheme.typography.titleSmall)
            if (sub != null) Text(sub, color = t.muted, style = MaterialTheme.typography.bodySmall)
        }
        trailing?.invoke()
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(avo.rule))

@Composable
fun ErrorNote(text: String, onRetry: (() -> Unit)? = null) {
    val t = avo
    Card(Modifier.fillMaxWidth(), tint = t.err.copy(alpha = 0.10f)) {
        Text("문제가 생겼어요", color = t.err, style = MaterialTheme.typography.titleSmall)
        Text(text, color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        if (onRetry != null) Btn("다시 시도", onRetry, Modifier.padding(top = 10.dp), kind = Kind.Quiet)
    }
}

@Composable
fun Empty(title: String, sub: String, action: String? = null, onAction: (() -> Unit)? = null) {
    val t = avo
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Orb(96.dp)
        Text(title, color = t.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
        Text(sub, color = t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, start = 20.dp, end = 20.dp))
        if (action != null && onAction != null) Btn(action, onAction, Modifier.padding(top = 16.dp), kind = Kind.Primary)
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
