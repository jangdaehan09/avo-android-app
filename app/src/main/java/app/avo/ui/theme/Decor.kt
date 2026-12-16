package app.avo.ui.theme

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * What each theme adds on top of colour and shape, ported from the prototype's ornament rules:
 * snow on cards (christmas), pumpkin ribs (halloween), stitched edges (autumn), a light pass on the primary (cyber, luxury),
 * hard pixel shadows (retro), double gold hairlines (luxury), glass facets (fracture).
 */
fun Modifier.themeCard(t: AvoTheme): Modifier = when (t.id) {
    "christmas" -> snowCap(t)
    "autumn" -> drawWithContent {
        drawContent()
        val i = 6.dp.toPx()
        drawRoundRect(t.rule2, Offset(i, i), Size(size.width - i * 2, size.height - i * 2), CornerRadius((t.rCard - 6).coerceAtLeast(2).dp.toPx()),
            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
    }
    "luxury" -> drawWithContent {
        drawContent()
        val i = 4.dp.toPx()
        drawRoundRect(t.accent.copy(alpha = 0.55f), Offset(i, i), Size(size.width - i * 2, size.height - i * 2), CornerRadius((t.rCard - 4).coerceAtLeast(0).dp.toPx()), style = Stroke(0.8f))
    }
    "fracture" -> drawWithContent {
        drawContent()
        val w = size.width; val h = size.height
        drawLine(Brush.linearGradient(listOf(Color.Transparent, t.accent.copy(alpha = 0.35f), Color.Transparent), Offset(w * 0.55f, 0f), Offset(w, h * 0.45f)), Offset(w * 0.6f, 0f), Offset(w, h * 0.4f), 1f)
        drawLine(t.fx.getOrElse(1) { t.accent }.copy(alpha = 0.18f), Offset(0f, h * 0.7f), Offset(w * 0.28f, h), 1f)
    }
    "retro" -> drawBehind { drawRect(t.ink.copy(alpha = 0.85f), Offset(3.dp.toPx(), 3.dp.toPx()), size) }
    else -> this
}

/** Outside the button's clip: snow that overhangs, the retro block shadow. */
fun Modifier.themePrimary(t: AvoTheme): Modifier = when (t.id) {
    "christmas" -> snowCap(t)
    "retro" -> drawBehind { drawRect(t.ink, Offset(3.dp.toPx(), 3.dp.toPx()), size) }
    else -> this
}

/** Inside the button's clip: pumpkin rib, light passes. */
fun Modifier.themePrimaryInner(t: AvoTheme): Modifier = when (t.id) {
    "halloween" -> drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = 0.22f), Offset(0f, size.height - 6.dp.toPx()), Size(size.width, 6.dp.toPx())) }
    "cyber" -> sheen(t, 4000)
    "luxury" -> sheen(t, 7000)
    else -> this
}

private fun Modifier.snowCap(t: AvoTheme) = drawWithContent {
    drawContent()
    val snow = Color(0xFFF7FBFF)
    val y = 0f; val r = 6.dp.toPx(); val x0 = 6.dp.toPx(); val x1 = size.width - 6.dp.toPx()
    drawRoundRect(snow, Offset(x0, y), Size(x1 - x0, r), CornerRadius(r / 2))
    var x = x0 + r
    while (x < x1 - r) { drawCircle(snow, r * 0.85f, Offset(x, y + r * 0.2f)); x += r * 2.6f }
}

private fun Modifier.sheen(t: AvoTheme, ms: Int) = composed {
    val inf = rememberInfiniteTransition(label = "sheen")
    val p by inf.animateFloat(-0.6f, 1.6f, infiniteRepeatable(keyframes { durationMillis = ms; -0.6f at 0; -0.6f at (ms * 0.6f).toInt(); 1.6f at ms }), label = "s")
    val on = LocalFx.current
    drawWithContent {
        drawContent()
        if (!on) return@drawWithContent
        val x = size.width * p
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.28f), Color.Transparent), Offset(x - size.width * 0.2f, 0f), Offset(x + size.width * 0.2f, size.height)))
    }
}

/** The settings icon changes with the theme, like the prototype's tab bar. */
fun AvoTheme.settingsIcon(): ImageVector = when (id) {
    "christmas" -> Icons.Rounded.AcUnit
    "halloween" -> Icons.Rounded.DarkMode
    "nature" -> Icons.Rounded.Spa
    "cyber" -> Icons.Rounded.Hexagon
    "spring" -> Icons.Rounded.LocalFlorist
    "autumn" -> Icons.Rounded.Eco
    "summer" -> Icons.Rounded.WbSunny
    "luxury" -> Icons.Rounded.Diamond
    "retro" -> Icons.Rounded.VideogameAsset
    "fracture" -> Icons.Rounded.Diamond
    "midnight" -> Icons.Rounded.NightsStay
    else -> Icons.Rounded.Settings
}

/** Home posture per theme: where the orb sits and how the quick actions are laid out. */
enum class HeroLayout { Beside, TextLeft, Center }
enum class ActionLayout { Tiles, List, WideFirst }
val AvoTheme.hero: HeroLayout get() = when (id) {
    "white", "summer" -> HeroLayout.Beside
    "midnight", "fracture", "cyber", "christmas", "halloween" -> HeroLayout.Center
    else -> HeroLayout.TextLeft
}
val AvoTheme.actions: ActionLayout get() = when (id) {
    "autumn", "retro" -> ActionLayout.List
    "spring", "nature" -> ActionLayout.WideFirst
    else -> ActionLayout.Tiles
}

/** Screen transitions per theme: stepped pixels for retro, a shatter-in for fracture, a curtain for luxury, drifting down for snow and leaves. */
fun AvoTheme.transition(forward: Boolean, reduce: Boolean): ContentTransform {
    if (reduce) return fadeIn(tween(120)) togetherWith fadeOut(tween(80))
    val d = if (forward) 1 else -1
    return when (id) {
        "retro" -> (fadeIn(tween(240, easing = StepsEasing(4))) + expandVertically(tween(240, easing = StepsEasing(4)), Alignment_Top)) togetherWith fadeOut(tween(120, easing = StepsEasing(2)))
        "fracture" -> (scaleIn(tween(320, easing = FastOutSlowInEasing), 0.92f) + fadeIn(tween(200))) togetherWith (scaleOut(tween(200), 1.06f) + fadeOut(tween(180)))
        "luxury" -> (expandHorizontally(tween(420, easing = FastOutSlowInEasing), androidx.compose.ui.Alignment.CenterHorizontally) + fadeIn(tween(300))) togetherWith fadeOut(tween(220))
        "christmas", "autumn", "spring" -> (slideInVertically(tween(320)) { -it / 12 } + fadeIn(tween(280))) togetherWith (slideOutVertically(tween(220)) { it / 16 } + fadeOut(tween(180)))
        "cyber" -> (slideInHorizontally(tween(180, easing = LinearEasing)) { it / 3 * d } + fadeIn(tween(120))) togetherWith (slideOutHorizontally(tween(140)) { -it / 3 * d } + fadeOut(tween(100)))
        else -> (slideInHorizontally(tween(260)) { it / 5 * d } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(220)) { -it / 6 * d } + fadeOut(tween(160)))
    }
}
private val Alignment_Top = androidx.compose.ui.Alignment.Top

private class StepsEasing(val n: Int) : Easing { override fun transform(fraction: Float) = (fraction * n).toInt().coerceAtMost(n) / n.toFloat() }
