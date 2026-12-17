package app.avo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The look from the reference shots: graphite slabs lit from above, a hairline of light on the top edge,
 * a soft drop shadow below, chrome-finished primary buttons and smoked glass bars. Every theme gets the same
 * material; only its colours change.
 */
object Mat {
    fun top(t: AvoTheme) = if (t.dark) lerp(t.paper3, t.ink, 0.05f) else lerp(t.paper2, Color.White, 0.6f)
    fun bottom(t: AvoTheme) = if (t.dark) lerp(t.paper2, t.paper, 0.55f) else lerp(t.paper3, t.paper, 0.2f)
    fun slab(t: AvoTheme) = Brush.verticalGradient(listOf(top(t), bottom(t)))
    fun inset(t: AvoTheme) = Brush.verticalGradient(if (t.dark) listOf(lerp(t.paper, Color.Black, 0.4f), t.paper2) else listOf(t.paper3, t.paper2))
    fun rim(t: AvoTheme) = Brush.verticalGradient(
        if (t.dark) listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f), Color.Black.copy(alpha = 0.25f))
        else listOf(Color.White, Color.White.copy(alpha = 0.4f), Color.Black.copy(alpha = 0.06f)))
    fun glass(t: AvoTheme) = Brush.verticalGradient(
        if (t.dark) listOf(lerp(t.paper3, Color.White, 0.06f).copy(alpha = 0.92f), t.paper2.copy(alpha = 0.92f))
        else listOf(Color.White.copy(alpha = 0.92f), t.paper2.copy(alpha = 0.9f)))
    /** Polished metal for the main button: the theme's primary colour with a lit top and a darker foot. */
    fun chrome(c: Color) = Brush.verticalGradient(listOf(lerp(c, Color.White, 0.28f), c, lerp(c, Color.Black, 0.22f)))
    fun shadowColor(t: AvoTheme) = if (t.dark) Color.Black else Color(0xFF8A8F99)
    /** The page itself: a dim light falling from the top centre onto the theme's ground colour. */
    fun page(t: AvoTheme) = Brush.radialGradient(
        listOf(if (t.dark) lerp(t.paper, t.ink, 0.09f) else lerp(t.paper, Color.White, 0.7f), t.paper),
        center = Offset(540f, -200f), radius = 2200f)
}

/** Shadow, fill and rim of a raised slab, in that order; put clickable/padding after it. */
fun Modifier.slab(t: AvoTheme, shape: androidx.compose.ui.graphics.Shape, elevation: Dp = 14.dp, fill: Brush = Mat.slab(t)): Modifier =
    this.shadow(elevation, shape, clip = false, ambientColor = Mat.shadowColor(t), spotColor = Mat.shadowColor(t))
        .background(fill, shape)
        .border(1.dp, Mat.rim(t), shape)
