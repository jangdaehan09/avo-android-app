package app.avo.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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

/** Every screen: the theme's living backdrop, a title row with back, and scrolling content. */
@Composable
fun Screen(
    title: String?, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable (() -> Unit)? = null, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit,
) {
    val t = avo
    Box(Modifier.fillMaxSize().background(t.paper)) {
        ThemeBackdrop(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            if (title != null || onBack != null) Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "뒤로", tint = t.ink) } else Spacer(Modifier.width(14.dp))
                Text(title.orEmpty(), style = MaterialTheme.typography.titleLarge, color = t.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                actions()
            }
            val m = Modifier.weight(1f).fillMaxWidth().let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
            Column(m.padding(horizontal = 18.dp), content = content)
            bottom?.invoke()
        }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, pad: Dp = 16.dp, tint: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = avo
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.985f else 1f, label = "press")
    val shape = t.cardShape()
    Column(
        modifier.scale(s).themeCard(t).clip(shape).background(t.paper2).let { if (tint != null) it.background(tint) else it }.border(if (t.id == "retro") 2.dp else 1.dp, if (t.id == "retro") t.rule2 else t.rule, shape)
            .let { if (onClick != null) it.clickable(src, LocalIndication.current, onClick = onClick) else it }
            .padding(pad), content = content,
    )
}

enum class Kind { Primary, Accent, Quiet, Danger }

@Composable
fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.Primary, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null) {
    val t = avo
    val haptic = LocalHapticFeedback.current
    val (bg, fg) = when (kind) {
        Kind.Primary -> t.pri to t.priInk
        Kind.Accent -> t.accent to t.accentInk
        Kind.Quiet -> t.wash2 to t.ink
        Kind.Danger -> t.err to t.errInk
    }
    val shape = t.ctlShape()
    Row(
        modifier.heightIn(min = 50.dp).let { if (kind == Kind.Primary || kind == Kind.Accent) it.themePrimary(t) else it }.clip(shape).background(if (enabled) bg else bg.copy(alpha = 0.35f))
            .let { if (kind == Kind.Primary || kind == Kind.Accent) it.themePrimaryInner(t) else it }
            .let { if (kind == Kind.Quiet) it.border(1.dp, t.rule2, shape) else it }
            .clickable(enabled = enabled && !busy) { if (Prefs.haptics.value) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
        else {
            if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: @Composable (() -> Unit)? = null) {
    val t = avo
    val shape = t.shapeFor(minOf(t.rCtl, 999))
    Row(
        modifier.clip(shape).background(if (selected) t.accent else t.wash).border(1.dp, if (selected) t.accent else t.rule2, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.let { it(); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (selected) t.accentInk else t.ink, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true, minLines: Int = 1, error: String? = null,
) {
    val t = avo
    val shape = t.ctlShape().let { if (t.rCtl > 40) t.shapeFor(16) else it }
    Column(modifier) {
        BasicTextField(
            value, onChange, singleLine = singleLine, minLines = minLines,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().clip(shape).background(t.paper2).border(1.dp, if (error != null) t.err else t.rule2, shape).padding(16.dp),
            decorationBox = { inner -> Box { if (value.isEmpty()) Text(placeholder, color = t.muted, style = MaterialTheme.typography.bodyLarge); inner() } },
        )
        if (error != null) Text(error, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
    }
}

@Composable
fun AgentFace(key: String, size: Dp = 36.dp, ring: Boolean = false) {
    val t = avo
    val def = Agents.get(key)
    Box(Modifier.size(size).clip(CircleShape).background(def?.brand?.copy(alpha = 0.18f) ?: t.wash2)
        .let { if (ring) it.border(2.dp, def?.brand ?: t.accent, CircleShape) else it }, contentAlignment = Alignment.Center) {
        when {
            key == "astra" -> Image(painterResource(R.drawable.astra_orb), "ASTRA", Modifier.fillMaxSize())
            key == "user" -> Text("나", color = t.ink, style = MaterialTheme.typography.labelMedium)
            def != null -> Image(painterResource(def.icon), def.name, Modifier.fillMaxSize(0.78f).clip(CircleShape))
            else -> Text(key.take(1).uppercase(), color = t.ink)
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) =
    Text(text, color = avo.muted, style = MaterialTheme.typography.labelSmall, modifier = modifier.padding(top = 22.dp, bottom = 8.dp, start = 2.dp))

@Composable
fun Row2(title: String, sub: String? = null, onClick: (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    val t = avo
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        leading?.let { it(); Spacer(Modifier.width(12.dp)) }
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
    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.astra_orb), null, Modifier.size(72.dp))
        Text(title, color = t.ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 14.dp))
        Text(sub, color = t.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, start = 20.dp, end = 20.dp))
        if (action != null && onAction != null) Btn(action, onAction, Modifier.padding(top = 16.dp), kind = Kind.Accent)
    }
}

@Composable
fun Confirm(title: String, body: String, yes: String, onYes: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false, no: String = "취소") {
    val t = avo
    AlertDialog(onDismissRequest = onDismiss, containerColor = t.paper2, shape = t.cardShape(),
        title = { Text(title, color = t.ink) }, text = { Text(body, color = t.ink2) },
        confirmButton = { TextButton(onClick = onYes) { Text(yes, color = if (danger) t.err else t.accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(no, color = t.ink2) } })
}

/** ASTRA's orb, breathing slowly; it speeds up while thinking. */
@Composable
fun Orb(size: Dp, thinking: Boolean = false) {
    val t = avo
    val inf = rememberInfiniteTransition(label = "orb")
    val p by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(if (thinking) 900 else 3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().scale(0.9f + p * 0.18f).clip(CircleShape)
            .background(Brush.radialGradient(listOf(t.accent.copy(alpha = 0.35f), Color.Transparent))))
        Image(painterResource(R.drawable.astra_orb), "ASTRA", Modifier.fillMaxSize(0.78f).scale(0.98f + p * 0.03f))
    }
}

fun ago(iso: String?): String {
    if (iso == null) return ""
    val ms = runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull() ?: return ""
    val m = (System.currentTimeMillis() - ms) / 60000
    return when { m < 1 -> "방금"; m < 60 -> "${m}분 전"; m < 1440 -> "${m / 60}시간 전"; m < 10080 -> "${m / 1440}일 전"
        else -> java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().let { "${it.monthValue}월 ${it.dayOfMonth}일" } }
}
