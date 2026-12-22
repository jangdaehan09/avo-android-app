package app.avo.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/** How tiles come in when a screen opens. */
enum class SkinMotion { Rise, Fall, Step, Glitch, Slow, Shatter }
/** What lives on a theme's cards. */
enum class SkinDeco { None, Frost, Dust, Stars, Snow, Lantern, Waves, Petal, Stitch, Leafy, Hud, Pixel, Gold, Crack }
/** ASTRA's outfit per theme. */
enum class BuddyHat { None, Santa, Witch, Straw, Flower, Leaf, Sprout, Visor, Crown, Moon }
enum class BuddyBody { Matte, Pumpkin, Pixel, Crystal, Neon, Gold }

/**
 * A theme's surface for the new home: what the glass is tinted with, how its rim catches light,
 * the slab under the widgets, the light pools behind everything, ASTRA's body and outfit, the opening motion
 * and the ornament that lives on the cards. Colours only; drawing is in the functions below.
 */
data class Skin(
    val dark: Boolean,
    val ink: Color, val ink2: Color, val faint: Color,
    val fill: List<Color>, val press: Color, val sheen: Color,
    val rimA: Color, val rimB: Color, val hair: Float, val glassy: Float, val lip: Color, val sweep: Color,
    val well: Color, val wellRim: Color, val solid: List<Color>,
    val glow: List<Color>,
    val body: List<Color>, val eye: Color, val bodyKind: BuddyBody, val hat: BuddyHat,
    val radius: Dp, val motion: SkinMotion, val deco: SkinDeco,
    val tagline: String, val taglineFont: FontFamily?,
)

private fun c(v: Long) = Color(v)

fun AvoTheme.skin(): Skin {
    val base = if (id == "studio") app.avo.data.Prefs.studioBase else id
    val darkBase = Skin(
        dark = true, ink = ink, ink2 = ink2, faint = muted,
        fill = listOf(c(0x16FFFFFF), c(0x08FFFFFF), c(0x10000000)), press = c(0x14FFFFFF), sheen = c(0x14FFFFFF),
        rimA = c(0xFFDDEBFF), rimB = c(0xFFFFEAD2), hair = 0.85f, glassy = 1f, lip = c(0x55000000), sweep = c(0x16FFFFFF),
        well = c(0x1EFFFFFF), wellRim = c(0x33FFFFFF), solid = listOf(c(0xFF2B2D31), c(0xFF141518)),
        glow = listOf(c(0x2EB9C6B0), c(0x24D8DCE2), c(0x3A1C3FA8)),
        body = listOf(c(0xFFE4E9E1), c(0xFFA7B1A5), c(0xFF5A6359), c(0xFF2A2F2A)), eye = Color.White, bodyKind = BuddyBody.Matte, hat = BuddyHat.None,
        radius = 22.dp, motion = SkinMotion.Rise, deco = SkinDeco.None, tagline = "intelligence, in motion.", taglineFont = SerifItalic,
    )
    val lightBase = darkBase.copy(
        dark = false, fill = listOf(c(0xA6FFFFFF), c(0x73FFFFFF), c(0x59FFFFFF)), press = c(0x1A000000), sheen = c(0x66FFFFFF),
        rimA = Color.White, rimB = c(0xFFC9D3E0), hair = 1f, glassy = 0.9f, lip = c(0x1F000000), sweep = c(0x55FFFFFF),
        well = c(0x8CFFFFFF), wellRim = ink.copy(alpha = 0.12f), solid = listOf(Color.White, c(0xFFE9ECF1)),
    )
    return when (base) {
        "white" -> lightBase.copy(
            fill = listOf(c(0x9EFFFFFF), c(0x66FFFFFF), c(0x4DFFFFFF)), rimB = c(0xFFB9C4D3),
            glow = listOf(c(0x55BBCFEF), c(0x40F7CCC4), c(0x26B9C4D3)),
            body = listOf(Color.White, c(0xFFE6E9EF), c(0xFFB9C0CB), c(0xFF7D8594)), eye = c(0xFF2B3140),
            radius = 26.dp, deco = SkinDeco.Frost, tagline = "clear minds, together.")
        "stone" -> lightBase.copy(
            fill = listOf(c(0xC8F4EFE9), c(0x9EEDE6DE), c(0x9EE0DAD1)), sheen = c(0x40FFFFFF), rimA = c(0xCCFFFFFF), rimB = c(0xFFC6BCB0), glassy = 0.45f,
            lip = c(0x262A221D), sweep = c(0x30FFFFFF), well = c(0x142A221D), solid = listOf(c(0xFFF4EFE9), c(0xFFDDD5CB)),
            glow = listOf(c(0x38A85334), c(0x30647A4E), c(0x30C6BCB0)),
            body = listOf(c(0xFFE2DBD0), c(0xFFA79C8E), c(0xFF6E6357), c(0xFF3A332C)),
            radius = 26.dp, motion = SkinMotion.Slow, deco = SkinDeco.Dust, tagline = "slow thoughts, solid ground.")
        "midnight" -> darkBase.copy(
            fill = listOf(c(0x2E3A4A8E), c(0x141A2250), c(0x22050815)), sheen = c(0x18FFFFFF), rimA = c(0xFFBFD0FF), rimB = c(0xFFE9CA80),
            lip = c(0x66000000), sweep = c(0x16E9CA80), well = c(0x1AE7EBF3), solid = listOf(c(0xFF182040), c(0xFF070B18)),
            glow = listOf(c(0x403A4FA8), c(0x2A777BB0), c(0x26E9CA80)),
            body = listOf(c(0xFFE4E8FA), c(0xFF8A96C8), c(0xFF3A4477), c(0xFF141A38)), hat = BuddyHat.Moon,
            radius = 24.dp, deco = SkinDeco.Stars, tagline = "thinking under the stars.")
        "christmas" -> darkBase.copy(
            fill = listOf(c(0x2E2E7A55), c(0x14123A2A), c(0x22000000)), rimA = c(0xFFF5F9FC), rimB = c(0xFFE8C773),
            sweep = c(0x18FFFFFF), well = c(0x1AECF4EF), solid = listOf(c(0xFF174532), c(0xFF061A12)),
            glow = listOf(c(0x40E24947), c(0x30E8C773), c(0x2E83D494)),
            body = listOf(Color.White, c(0xFFF1ECEC), c(0xFFC9BDBD), c(0xFF7A6A6A)), eye = c(0xFF1A2A22), hat = BuddyHat.Santa,
            radius = 24.dp, motion = SkinMotion.Fall, deco = SkinDeco.Snow, tagline = "merry little minds.")
        "halloween" -> darkBase.copy(
            fill = listOf(c(0x2E4A2410), c(0x14190D08), c(0x30000000)), rimA = c(0xFFFFA034), rimB = c(0xFF9B7DD0), hair = 0.7f,
            lip = c(0x88000000), sweep = c(0x14FFA034), well = c(0x1AF0E6DA), solid = listOf(c(0xFF2A1A12), c(0xFF0D0806)),
            glow = listOf(c(0x45F58028), c(0x207DAE72), c(0x34401A60)),
            body = listOf(c(0xFFFFC070), c(0xFFF58028), c(0xFFB4500F), c(0xFF5A2405)), eye = c(0xFFFFE08A), bodyKind = BuddyBody.Pumpkin, hat = BuddyHat.Witch,
            radius = 18.dp, deco = SkinDeco.Lantern, tagline = "something is thinking…")
        "summer" -> lightBase.copy(
            fill = listOf(c(0xA6FFFBF0), c(0x6BFFFBF0), c(0x59F2E7CA)), rimB = c(0xFF46AEC5), lip = c(0x2211212C),
            solid = listOf(c(0xFFFFFBF0), c(0xFFF2E2B8)), glow = listOf(c(0x66FFE283), c(0x4046AEC5), c(0x30E8721C)),
            body = listOf(c(0xFFFFF6C9), c(0xFFFAC131), c(0xFFE8721C), c(0xFF8A3A0A)), eye = c(0xFF2E1A01), hat = BuddyHat.Straw,
            radius = 28.dp, deco = SkinDeco.Waves, tagline = "ideas, sun-warmed.")
        "spring" -> lightBase.copy(
            fill = listOf(c(0xB3FFFAFC), c(0x80FFF0F6), c(0x66F6E6ED)), rimB = c(0xFFFEC5DA), lip = c(0x1A2C1F28),
            solid = listOf(c(0xFFFFFAFC), c(0xFFF7DCE7)), glow = listOf(c(0x55FEC5DA), c(0x386CB26F), c(0x40FFE1EF)),
            body = listOf(Color.White, c(0xFFFFE1EF), c(0xFFF2A7C3), c(0xFFB05A80)), eye = c(0xFF4A2030), hat = BuddyHat.Flower,
            radius = 26.dp, motion = SkinMotion.Fall, deco = SkinDeco.Petal, tagline = "ideas in bloom.")
        "autumn" -> darkBase.copy(
            fill = listOf(c(0x33704020), c(0x1A2A170A), c(0x28000000)), rimA = c(0xFFEFA831), rimB = c(0xFFD6673F), hair = 0.7f,
            lip = c(0x77000000), sweep = c(0x16F2E6D6), well = c(0x1AF2E6D6), solid = listOf(c(0xFF3A2616), c(0xFF190F08)),
            glow = listOf(c(0x40EA6F2F), c(0x30EFA831), c(0x30A64831)),
            body = listOf(c(0xFFFFE9B0), c(0xFFEEA743), c(0xFFB0581F), c(0xFF4A220A)), eye = c(0xFF2A1404), hat = BuddyHat.Leaf,
            radius = 18.dp, motion = SkinMotion.Fall, deco = SkinDeco.Stitch, tagline = "a quiet harvest of ideas.")
        "nature" -> lightBase.copy(
            fill = listOf(c(0xA6F5F9F1), c(0x73EAF1E3), c(0x66DDE7D2)), rimB = c(0xFFA0B747), lip = c(0x22152619),
            solid = listOf(c(0xFFF5F9F1), c(0xFFD5E2C8)), glow = listOf(c(0x50A0B747), c(0x40549A44), c(0x30AD7B3D)),
            body = listOf(c(0xFFE9F5D8), c(0xFFA0CF7A), c(0xFF4E8A3A), c(0xFF1F4A1E)), hat = BuddyHat.Sprout,
            radius = 28.dp, deco = SkinDeco.Leafy, tagline = "grown, not built.")
        "cyber" -> darkBase.copy(
            fill = listOf(c(0x1ABAED3F), c(0x0805080C), c(0x40000000)), sheen = c(0x0ABAED3F), rimA = c(0xFFBAED3F), rimB = c(0xFFFD8358), hair = 1f, glassy = 0.6f,
            lip = Color.Transparent, sweep = c(0x22BAED3F), well = c(0x14BAED3F), wellRim = c(0x66BAED3F), solid = listOf(c(0xFF0E161D), c(0xFF05080C)),
            glow = listOf(c(0x2ABAED3F), c(0x2AFD8358), c(0x2046AEC5)),
            body = listOf(c(0xFF3A4A30), c(0xFF161E12), c(0xFF0A0F06), Color.Black), eye = c(0xFFBAED3F), bodyKind = BuddyBody.Neon, hat = BuddyHat.Visor,
            radius = 0.dp, motion = SkinMotion.Glitch, deco = SkinDeco.Hud, tagline = "> intelligence.online_", taglineFont = Mono)
        "retro" -> lightBase.copy(
            fill = listOf(c(0xFFF4EDD7), c(0xFFF4EDD7), c(0xFFEAE2C9)), press = c(0x22151B24), sheen = Color.Transparent,
            rimA = ink, rimB = ink, hair = 1f, glassy = 0f, lip = Color.Transparent, sweep = Color.Transparent,
            well = c(0xFFE9E1C8), wellRim = ink, solid = listOf(c(0xFFF4EDD7), c(0xFFE2D8BB)), glow = listOf(Color.Transparent, Color.Transparent, Color.Transparent),
            body = listOf(c(0xFFFF8A6A), c(0xFFD33D2C), c(0xFF8E2216), c(0xFF3A0E08)), eye = c(0xFFFAF5E6), bodyKind = BuddyBody.Pixel,
            radius = 0.dp, motion = SkinMotion.Step, deco = SkinDeco.Pixel, tagline = "PRESS START ▶", taglineFont = null)
        "luxury" -> darkBase.copy(
            fill = listOf(c(0x2E4A3518), c(0x140C0805), c(0x30000000)), rimA = c(0xFFFADB90), rimB = c(0xFFC8978F), hair = 0.8f, glassy = 0.7f,
            lip = c(0x88000000), sweep = c(0x22FADB90), well = c(0x14F1E7D2), wellRim = c(0x66DBB970), solid = listOf(c(0xFF241C12), c(0xFF0C0805)),
            glow = listOf(c(0x30DEB866), c(0x20C8978F), c(0x209F7849)),
            body = listOf(c(0xFFFFF4C8), c(0xFFE0B860), c(0xFF8C6526), c(0xFF3A2810)), eye = c(0xFF1A1206), bodyKind = BuddyBody.Gold, hat = BuddyHat.Crown,
            radius = 6.dp, motion = SkinMotion.Slow, deco = SkinDeco.Gold, tagline = "intelligence, refined.")
        "fracture" -> darkBase.copy(
            fill = listOf(c(0x22B9DEF4), c(0x0CE6F4FE), c(0x26000000)), rimA = c(0xFFE6F4FE), rimB = c(0xFFE8C3E4),
            lip = c(0x66000000), sweep = c(0x28E6F4FE), well = c(0x16EBEFF2), solid = listOf(c(0xFF1A2329), c(0xFF090E12)),
            glow = listOf(c(0x308EA1B0), c(0x30E8C3E4), c(0x30B9DEF4)),
            body = listOf(c(0xFFF2FAFF), c(0xFFB9DEF4), c(0xFF8A86E8), c(0xFF2A3550)), bodyKind = BuddyBody.Crystal,
            radius = 8.dp, motion = SkinMotion.Shatter, deco = SkinDeco.Crack, tagline = "break it, then mend it.")
        else -> darkBase
    }
}

/** The card outline a theme's glass is cut to. */
fun AvoTheme.skinShape(s: Skin): CornerBasedShape = when (shape) {
    app.avo.ui.theme.Shape.Round -> RoundedCornerShape(s.radius)
    app.avo.ui.theme.Shape.Cut -> CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp, topEnd = 0.dp, bottomStart = 0.dp)
    app.avo.ui.theme.Shape.Pixel -> CutCornerShape(4.dp)
    app.avo.ui.theme.Shape.Facet -> CutCornerShape(topStart = 18.dp, topEnd = 3.dp, bottomEnd = 18.dp, bottomStart = 3.dp)
    app.avo.ui.theme.Shape.Leaf -> RoundedCornerShape(topStart = 30.dp, bottomEnd = 30.dp, topEnd = 8.dp, bottomStart = 8.dp)
}

/** Pills: buttons, chips, the ask bar. */
fun AvoTheme.skinPill(): CornerBasedShape = when (shape) {
    app.avo.ui.theme.Shape.Round -> if (rCtl < 8) RoundedCornerShape(4.dp) else RoundedCornerShape(50)
    app.avo.ui.theme.Shape.Cut -> CutCornerShape(topStart = 9.dp, bottomEnd = 9.dp, topEnd = 0.dp, bottomStart = 0.dp)
    app.avo.ui.theme.Shape.Pixel -> CutCornerShape(3.dp)
    app.avo.ui.theme.Shape.Facet -> CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)
    app.avo.ui.theme.Shape.Leaf -> RoundedCornerShape(topStart = 22.dp, bottomEnd = 22.dp, topEnd = 6.dp, bottomStart = 6.dp)
}

/** Retro moves in hard steps; everything else is smooth. */
fun Skin.time(t: Float) = if (motion == SkinMotion.Step) floor(t * 6f) / 6f else t

/** A cheap flicker for neon and lanterns: mostly on, with short dips. */
fun flicker(t: Float, seed: Int): Float {
    val a = sin(t * 13f + seed) * sin(t * 7.3f + seed * 2f)
    return if (a > 0.82f) 0.35f else 0.85f + 0.15f * sin(t * 2f + seed)
}

private fun DrawScope.outline(shape: androidx.compose.ui.graphics.Shape) = shape.createOutline(size, layoutDirection, this)

/**
 * The glass edge in the theme's light: a hairline rim lit cool on one corner and warm on the far one,
 * a refracting band inside it, and a dark lip along the bottom. The light angle drifts with time.
 */
fun DrawScope.skinEdge(s: Skin, shape: androidx.compose.ui.graphics.Shape, t: Float, seed: Int = 0) {
    if (s.deco == SkinDeco.Pixel) {
        val sw = 2.dp.toPx()
        inset(sw / 2) { drawOutline(outline(shape), s.rimA, style = Stroke(sw)) }
        return
    }
    val w = size.width; val h = size.height
    val tilt = 0.35f * sin(t * 0.35f)
    val a = Offset(w * (0.5f - 0.5f * cos(0.8f + tilt)), h * (0.5f - 0.5f * sin(0.8f + tilt)))
    val b = Offset(w - a.x, h - a.y)
    val k = if (s.deco == SkinDeco.Hud) flicker(t, seed) else 1f
    fun band(d: Float, width: Float, hi: Float) {
        if (hi <= 0.005f) return
        val br = Brush.linearGradient(listOf(s.rimA.copy(alpha = hi), s.rimA.copy(alpha = hi * 0.18f), Color.Transparent, s.rimB.copy(alpha = hi * 0.14f), s.rimB.copy(alpha = hi * 0.85f)), a, b)
        inset(d + width / 2) { drawOutline(outline(shape), br, style = Stroke(width)) }
    }
    band(0f, 1.5f, s.hair * k)
    band(2.5f, 4f, 0.22f * s.glassy * k)
    band(6f, 6f, 0.07f * s.glassy)
    if (s.lip.alpha > 0f) inset(1.5f) { drawOutline(outline(shape), Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, s.lip)), style = Stroke(1.5f)) }
}

/** The light band that crosses a card now and then, a little later on each card. */
fun DrawScope.skinSweep(s: Skin, t: Float, seed: Int) {
    if (s.sweep.alpha <= 0f) return
    val period = if (s.motion == SkinMotion.Slow) 10f else 7f
    val p = ((t + seed * 0.37f) % period) / period * 2.2f - 0.6f
    val x = p * size.width
    drawRect(Brush.linearGradient(listOf(Color.Transparent, s.sweep, Color.Transparent), start = Offset(x - size.width * 0.35f, 0f), end = Offset(x + size.width * 0.1f, size.height)))
}

/** Ornaments that live inside a card's glass (drawn over its content, under the rim). */
fun DrawScope.skinDecoInside(s: Skin, shape: androidx.compose.ui.graphics.Shape, t: Float, seed: Int, accent: Color) {
    val w = size.width; val h = size.height
    when (s.deco) {
        SkinDeco.Frost -> {
            // a prism caught in the top edge of the glass: a pastel hairline that fades out across the card
            drawLine(Brush.horizontalGradient(listOf(Color(0x00BBCFEF), Color(0xCCBBCFEF), Color(0xAAF7CCC4), Color(0x88C9F0E4), Color(0x00FFFFFF)), w * 0.08f, w * 0.75f),
                Offset(w * 0.08f, 1.6f), Offset(w * 0.75f, 1.6f), 1.4f)
            frostGlints(seed, t, w, h)
        }
        else -> skinDecoInside2(s, shape, t, seed, accent)
    }
}

private fun DrawScope.frostGlints(seed: Int, t: Float, w: Float, h: Float) {
    repeat(2) { i ->
            // a glint that blooms on the silver now and then
            val r = Random(seed * 7 + i)
            val per = 5f + r.nextFloat() * 3f
            val ph = ((t + r.nextFloat() * per) % per) / per
            val k = if (ph < 0.18f) sin(ph / 0.18f * PI.toFloat()) else 0f
            if (k > 0f) {
                val o = Offset(w * (0.15f + 0.7f * r.nextFloat()), h * (0.1f + 0.3f * r.nextFloat()))
                val L = 9f * k
                drawLine(Color.White.copy(alpha = k), Offset(o.x - L, o.y), Offset(o.x + L, o.y), 1.3f)
                drawLine(Color.White.copy(alpha = k), Offset(o.x, o.y - L * 1.4f), Offset(o.x, o.y + L * 1.4f), 1.3f)
                drawCircle(Color(0xFFB9C4D3).copy(alpha = 0.5f * k), 3f * k, o)
            }
        }
}

private fun DrawScope.skinDecoInside2(s: Skin, shape: androidx.compose.ui.graphics.Shape, t: Float, seed: Int, accent: Color) {
    val w = size.width; val h = size.height
    when (s.deco) {
        SkinDeco.Dust -> {
            // carved: a groove inside the edge, dark above and light below, and the pores of travertine
            val d = 7.dp.toPx()
            inset(d) { drawOutline(outline(shape), Color(0x262A221D), style = Stroke(1.2f)) }
            inset(d + 1.2f) { drawOutline(outline(shape), Color(0xA6FFFFFF), style = Stroke(1f)) }
            val r = Random(seed * 17 + 3)
            repeat(9) {
                val o = Offset(w * (0.06f + 0.88f * r.nextFloat()), h * (0.1f + 0.8f * r.nextFloat()))
                val ew = 2f + r.nextFloat() * 5f
                drawOval(Color(0x1A5A4636), Offset(o.x - ew / 2, o.y - 0.9f), Size(ew, 1.8f))
                drawLine(Color(0x55FFFFFF), Offset(o.x - ew / 2, o.y + 1.4f), Offset(o.x + ew / 2, o.y + 1.4f), 0.8f)
            }
        }
        SkinDeco.Stars -> if (h > 60.dp.toPx()) repeat(3) { i ->
            val r = Random(seed * 11 + i)
            val o = Offset(w * (0.55f + 0.4f * r.nextFloat()), h * (0.08f + 0.35f * r.nextFloat()))
            val tw = 0.5f + 0.5f * sin(t * (1.2f + r.nextFloat()) + i * 2f)
            drawCircle(Color(0xFFFAF1DC).copy(alpha = 0.25f + 0.6f * tw), 1.2f + 1.2f * r.nextFloat(), o)
            if (i == 0) { val L = 6f * tw; drawLine(Color(0xFFFAF1DC).copy(alpha = 0.5f * tw), Offset(o.x - L, o.y), Offset(o.x + L, o.y), 0.8f); drawLine(Color(0xFFFAF1DC).copy(alpha = 0.5f * tw), Offset(o.x, o.y - L), Offset(o.x, o.y + L), 0.8f) }
        }
        SkinDeco.Snow -> if (h > 60.dp.toPx()) repeat(5) { i ->
            val r = Random(seed * 13 + i)
            val sp = 14f + r.nextFloat() * 14f
            val y = ((t * sp + r.nextFloat() * h) % (h + 20f)) - 10f
            val x = w * r.nextFloat() + sin(t * 0.9f + i) * 10f
            drawCircle(Color.White.copy(alpha = 0.55f), 1.4f + r.nextFloat() * 1.8f, Offset(x, y))
        }
        SkinDeco.Lantern -> {
            // a candle-lit pool rising from the bottom of the card, flickering
            val f = flicker(t, seed)
            drawRect(Brush.radialGradient(listOf(Color(0xFFF58028).copy(alpha = 0.22f * f), Color.Transparent), Offset(w * 0.5f, h * 1.05f), w * 0.75f))
        }
        SkinDeco.Waves -> for (k in 0..1) {
            // sunlight caustics wobbling along the bottom of the card
            val path = Path()
            val base = h - 10f - k * 9f
            var x = 0f
            path.moveTo(0f, base)
            while (x <= w) { path.lineTo(x, base + sin(x * 0.025f + t * (1.4f + k * 0.5f) + seed) * 4f); x += 12f }
            drawPath(path, Color(0xFF46AEC5).copy(alpha = 0.3f - k * 0.1f), style = Stroke(2f, cap = StrokeCap.Round))
            // and a warm glare in the top corner, as if the sun were on the glass
            if (k == 0) drawRect(Brush.radialGradient(listOf(Color(0x55FFE283), Color.Transparent), Offset(w * 0.92f, 0f), w * 0.4f))
        }
        SkinDeco.Petal -> drawRect(Brush.radialGradient(listOf(Color(0xFFFEC5DA).copy(alpha = 0.35f), Color.Transparent), Offset(w, 0f), w * 0.5f))
        SkinDeco.Stitch -> {
            val d = 6.dp.toPx()
            inset(d) { drawOutline(outline(shape), s.rimA.copy(alpha = 0.32f), style = Stroke(1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f)))) }
        }
        SkinDeco.Leafy -> {
            // a dew drop slides down the right edge, pauses, slides again
            val per = 9f; val ph = ((t + seed * 1.3f) % per) / per
            val y = h * (0.12f + 0.76f * (ph * ph))
            val o = Offset(w - 14.dp.toPx(), y)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color(0x8899CC88), Color.Transparent), o + Offset(-1.5f, -1.5f), 7f), 5f, o)
            // green light filtering through leaves, from the lower corner
            drawRect(Brush.radialGradient(listOf(Color(0x30A0B747), Color.Transparent), Offset(0f, h), w * 0.5f))
        }
        SkinDeco.Hud -> {
            // corner brackets, a scanline and a tiny readout blinking in the corner
            val L = 14.dp.toPx(); val m = 6.dp.toPx(); val sw = 1.6f
            val col = s.rimA.copy(alpha = 0.75f * flicker(t, seed + 3))
            drawLine(col, Offset(w - m - L, m), Offset(w - m, m), sw); drawLine(col, Offset(w - m, m), Offset(w - m, m + L), sw)
            drawLine(col, Offset(m, h - m), Offset(m + L, h - m), sw); drawLine(col, Offset(m, h - m - L), Offset(m, h - m), sw)
            val sy = ((t * 60f + seed * 37f) % (h + 40f)) - 20f
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, s.rimA.copy(alpha = 0.10f), Color.Transparent), sy - 14f, sy + 14f), Offset(0f, sy - 14f), Size(w, 28f))
            if (((t * 2f).toInt() + seed) % 2 == 0) drawRect(s.rimB.copy(alpha = 0.8f), Offset(w - m - L, m + 5f), Size(4f, 4f))
        }
        SkinDeco.Gold -> {
            val d = 4.dp.toPx()
            inset(d) { drawOutline(outline(shape), Color(0xFFDEB866).copy(alpha = 0.5f), style = Stroke(0.8f)) }
            // tiny diamonds on two corners
            if (h > 52.dp.toPx()) for (o in listOf(Offset(d * 2.6f, d * 2.6f), Offset(w - d * 2.6f, h - d * 2.6f))) {
                val p = Path().apply { moveTo(o.x, o.y - 4f); lineTo(o.x + 4f, o.y); lineTo(o.x, o.y + 4f); lineTo(o.x - 4f, o.y); close() }
                drawPath(p, Color(0xFFFADB90).copy(alpha = 0.7f))
            }
        }
        SkinDeco.Crack -> if (h > 60.dp.toPx()) crack(s, t, seed)
        else -> {}
    }
}

/** Fracture: a crack runs in from the edge, holds with a prism glint, then heals back from the tip. */
private fun DrawScope.crack(s: Skin, t: Float, seed: Int) {
    val per = 9f
    val ph = (t + seed * 2.1f) % per
    val cycle = floor((t + seed * 2.1f) / per).toInt()
    val grow = (ph / 1.2f).coerceIn(0f, 1f)
    val heal = ((ph - 4.5f) / 2.5f).coerceIn(0f, 1f)
    if (ph > 7.2f) return
    val r = Random(seed * 31 + cycle)
    val w = size.width; val h = size.height
    val fromLeft = r.nextBoolean()
    var p = Offset(if (fromLeft) 0f else w, h * (0.2f + 0.6f * r.nextFloat()))
    var dir = if (fromLeft) 0f else PI.toFloat()
    val pts = mutableListOf(p)
    repeat(10) { dir += (r.nextFloat() - 0.5f) * 0.9f; val len = 10f + r.nextFloat() * 16f; p = Offset(p.x + cos(dir) * len, p.y + sin(dir) * len); pts += p }
    val n = ((pts.size - 1) * grow * (1f - heal)).toInt() + 1
    if (n < 2) return
    val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1 until n) lineTo(pts[i].x, pts[i].y) }
    drawPath(path, s.rimA.copy(alpha = 0.14f), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, s.rimA.copy(alpha = 0.8f), style = Stroke(1.1f, join = StrokeJoin.Round))
    translate(2f, 1.5f) { drawPath(path, s.rimB.copy(alpha = 0.5f), style = Stroke(0.8f)) }
}

/** Ornaments that sit on top of the card and may hang over its edge (snow caps, a resting petal or leaf, the pixel shadow is separate). */
fun DrawScope.skinDecoOutside(s: Skin, t: Float, seed: Int, radius: Float) {
    val w = size.width
    when (s.deco) {
        SkinDeco.Snow -> {
            // snow keeps settling on the top edge for a minute and a half: a lumpy, lit drift with blue shade underneath,
            // a few icicles that grow with it, and a sparkle that wanders along the crest
            val grow = (0.3f + t / 90f).coerceAtMost(1f)
            val r = 9.dp.toPx() * grow
            val x0 = radius * 0.4f; val x1 = w - radius * 0.4f
            if (x1 <= x0) return
            val rnd = Random(seed * 31 + 7)
            val n = ((x1 - x0) / (r * 1.6f)).toInt().coerceAtLeast(2)
            val crest = Path().apply {
                moveTo(x0 - r * 0.2f, r * 0.25f)
                for (i in 0..n) {
                    val x = x0 + (x1 - x0) * i / n
                    val bump = r * (0.55f + 0.45f * rnd.nextFloat()) * (if (i == 0 || i == n) 0.5f else 1f)
                    val prev = x0 + (x1 - x0) * (i - 0.5f) / n
                    quadraticTo(prev, -bump * 1.1f, x, -bump * 0.55f)
                }
                lineTo(x1 + r * 0.2f, r * 0.25f)
                // the underside hugs the card's edge and droops a little between lumps
                quadraticTo((x0 + x1) / 2, r * 0.75f, x0 - r * 0.2f, r * 0.25f)
                close()
            }
            translate(0f, 2.5f) { drawPath(crest, Color(0x33203048)) }
            drawPath(crest, Brush.verticalGradient(listOf(Color.White, Color(0xFFEFF4FB), Color(0xFFC6D4E6)), -r * 1.1f, r * 0.8f))
            drawPath(crest, Color.White.copy(alpha = 0.9f), style = Stroke(1.1f))
            repeat(3) { k ->
                val ix = x0 + (x1 - x0) * ((seed * 0.37f + k * 0.29f) % 1f).coerceIn(0.08f, 0.92f)
                val L = (6f + 10f * ((seed + k * 3) % 4) / 3f) * grow
                drawPath(Path().apply { moveTo(ix - 3.2f, r * 0.45f); lineTo(ix + 3.2f, r * 0.45f); lineTo(ix, r * 0.45f + L); close() },
                    Brush.verticalGradient(listOf(Color(0xEEF4FAFF), Color(0x88BFD9F5)), r * 0.45f, r * 0.45f + L))
                // a drop that forms at the tip and falls
                val ph = ((t * 0.35f + k * 0.7f + seed * 0.13f) % 1f)
                drawCircle(Color(0xCCE6F2FF), 1.6f, Offset(ix, r * 0.45f + L + ph * ph * 40f))
            }
            val sx = x0 + (x1 - x0) * (0.5f + 0.5f * sin(t * 0.5f + seed))
            val k = 0.5f + 0.5f * sin(t * 3f + seed)
            drawLine(Color.White.copy(alpha = k), Offset(sx - 5f * k, -r * 0.4f), Offset(sx + 5f * k, -r * 0.4f), 1.1f)
            drawLine(Color.White.copy(alpha = k), Offset(sx, -r * 0.4f - 7f * k), Offset(sx, -r * 0.4f + 7f * k), 1.1f)
        }
        SkinDeco.Petal -> if (seed % 3 == 1) translate(w - radius * 0.9f, 4f) {
            rotate(18f + 10f * sin(t * 1.1f + seed), Offset.Zero) {
                drawOval(Color(0xFFFEC5DA), Offset(-9f, -5f), Size(18f, 10f)); drawOval(Color(0x88FFFFFF), Offset(-6f, -3f), Size(7f, 3f))
            }
        }
        SkinDeco.Stitch -> if (seed % 3 == 0) translate(radius * 0.9f + 8f, 3f) {
            rotate(-30f + 12f * sin(t * 0.9f + seed), Offset.Zero) { leaf(11f, Color(0xFFEA6F2F)) }
        }
        else -> {}
    }
}

fun DrawScope.leaf(r: Float, cc: Color) {
    val p = Path().apply { moveTo(-r, 0f); quadraticTo(0f, -r * 0.9f, r, 0f); quadraticTo(0f, r * 0.9f, -r, 0f); close() }
    drawPath(p, cc)
    drawLine(lerp(cc, Color.Black, 0.35f), Offset(-r * 1.25f, 0f), Offset(r * 0.8f, 0f), 1f)
}

/** Retro's hard offset block shadow, behind the card. */
fun DrawScope.pixelShadow(shape: androidx.compose.ui.graphics.Shape, ink: Color) {
    val o = 4.dp.toPx()
    translate(o, o) { drawOutline(outline(shape), ink) }
}

/**
 * ASTRA as a character in the theme's costume: a soft sphere with "^ ^" eyes that blink and glance,
 * a slow bob and a glow below. Snowman white with a Santa hat, a jack-o'-lantern in a witch hat, a straw-hatted
 * sun, a crystal, a neon-visored drone, a pixel sprite, a gold ball with a crown...
 */
fun DrawScope.buddy(s: Skin, t0: Float, thinking: Boolean, accent: Color) {
    val t = s.time(t0)
    val r = size.minDimension * 0.34f
    val bob = sin(t * (if (thinking) 2.6f else 1.3f)) * r * 0.06f
    val c = Offset(center.x, center.y + r * 0.08f + bob)
    val glowC = when (s.bodyKind) { BuddyBody.Neon -> accent; BuddyBody.Pumpkin -> Color(0xFFF58028); else -> s.body[1] }
    drawCircle(Brush.radialGradient(listOf(glowC.copy(alpha = if (s.dark) 0.35f else 0.45f), Color.Transparent), c, r * 1.6f), r * 1.6f, c)
    drawOval(Brush.radialGradient(listOf(Color(if (s.dark) 0x66000000 else 0x33000000), Color.Transparent), Offset(center.x, c.y + r * 1.05f), r * 0.8f),
        Offset(center.x - r * 0.8f, c.y + r * 0.92f), Size(r * 1.6f, r * 0.26f))
    when (s.bodyKind) {
        BuddyBody.Pixel -> pixelBody(s, c, r)
        BuddyBody.Pumpkin -> {
            for (dx in listOf(-0.42f, 0.42f, 0f)) {
                val rw = if (dx == 0f) r * 0.72f else r * 0.66f
                drawOval(Brush.radialGradient(s.body, c + Offset(dx * r - r * 0.2f, -r * 0.4f), r * 1.5f), Offset(c.x + dx * r - rw, c.y - r * 0.92f), Size(rw * 2, r * 1.84f))
                drawOval(Color(0x33000000), Offset(c.x + dx * r - rw, c.y - r * 0.92f), Size(rw * 2, r * 1.84f), style = Stroke(1.2f))
            }
            drawRoundRect(Color(0xFF4E7A35), Offset(c.x - r * 0.07f, c.y - r * 1.12f), Size(r * 0.14f, r * 0.28f), CornerRadius(4f))
            // candle inside, seen through the eyes
            val f = flicker(t, 3)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE08A).copy(alpha = 0.35f * f), Color.Transparent), c, r * 0.7f), r * 0.7f, c)
        }
        else -> {
            drawCircle(Brush.radialGradient(s.body, c + Offset(-r * 0.35f, -r * 0.45f), r * 1.55f), r, c)
            val rim = when (s.bodyKind) { BuddyBody.Neon -> accent.copy(alpha = 0.7f); BuddyBody.Gold -> Color(0x88FFF1C2); else -> Color(0x66E8F0FF) }
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, rim), c + Offset(-r * 0.25f, -r * 0.25f), r * 1.25f), r, c)
            if (s.bodyKind == BuddyBody.Neon) drawCircle(accent.copy(alpha = 0.6f * flicker(t, 1)), r, c, style = Stroke(1.6f))
            if (s.bodyKind == BuddyBody.Crystal) {
                // facets: a few planes meeting off-centre, each catching the light differently
                val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
                clipPath(clip) {
                    val k = c + Offset(r * 0.15f, -r * 0.1f)
                    for (i in 0 until 7) {
                        val a = i * 0.9f + 0.3f
                        drawLine(Color.White.copy(alpha = 0.28f), k, k + Offset(cos(a) * r * 1.4f, sin(a) * r * 1.4f), 1.1f)
                    }
                    drawPath(Path().apply { moveTo(k.x, k.y); lineTo(c.x - r, c.y - r * 0.2f); lineTo(c.x - r * 0.3f, c.y - r); close() }, Color.White.copy(alpha = 0.12f + 0.08f * sin(t)))
                }
            }
            drawCircle(Brush.radialGradient(listOf(Color(0xAAFFFFFF), Color.Transparent), c + Offset(-r * 0.42f, -r * 0.5f), r * 0.32f), r * 0.32f, c + Offset(-r * 0.42f, -r * 0.5f))
            if (s.bodyKind == BuddyBody.Gold) { // a glint that flashes across the gold
                val g = ((t % 4f) / 4f); if (g < 0.2f) { val k = sin(g / 0.2f * PI.toFloat()); val o = c + Offset(r * 0.45f, -r * 0.55f)
                    drawLine(Color.White.copy(alpha = k), o - Offset(10f * k, 0f), o + Offset(10f * k, 0f), 1.5f); drawLine(Color.White.copy(alpha = k), o - Offset(0f, 14f * k), o + Offset(0f, 14f * k), 1.5f) }
            }
        }
    }
    // visor band (cyber) goes under the eyes
    if (s.hat == BuddyHat.Visor) {
        drawRoundRect(Color(0xCC05080C), Offset(c.x - r * 0.78f, c.y - r * 0.22f), Size(r * 1.56f, r * 0.36f), CornerRadius(r * 0.18f))
        drawRoundRect(accent.copy(alpha = 0.5f), Offset(c.x - r * 0.78f, c.y - r * 0.22f), Size(r * 1.56f, r * 0.36f), CornerRadius(r * 0.18f), style = Stroke(1.2f))
        val sx = c.x - r * 0.7f + ((t * 0.8f) % 1f) * r * 1.4f
        drawLine(accent.copy(alpha = 0.5f), Offset(sx, c.y - r * 0.2f), Offset(sx, c.y + r * 0.12f), 2f)
    }
    // eyes
    val glance = Offset(sin(t * 0.45f) * r * 0.12f, cos(t * 0.31f) * r * 0.05f)
    val bt = t % 4.2f
    val blink = if (bt > 4.0f) 1f - abs((bt - 4.1f) / 0.1f) else 0f
    val eh = r * 0.17f * (1f - 0.85f * blink)
    val ew = r * 0.2f
    for (side in listOf(-1f, 1f)) {
        val e = c + glance + Offset(side * r * 0.3f, -r * 0.04f)
        if (s.bodyKind == BuddyBody.Pumpkin) {
            // carved triangle eyes with the candle behind them
            val f = flicker(t, 3)
            val tri = Path().apply { moveTo(e.x - ew * 0.6f, e.y + eh * 0.5f); lineTo(e.x, e.y - eh * 0.9f); lineTo(e.x + ew * 0.6f, e.y + eh * 0.5f); close() }
            drawPath(tri, Color(0xFF2A0E02)); drawPath(tri, s.eye.copy(alpha = 0.6f + 0.4f * f))
            continue
        }
        val p = Path().apply { moveTo(e.x - ew / 2, e.y + eh / 2); quadraticTo(e.x, e.y - eh * 1.1f, e.x + ew / 2, e.y + eh / 2) }
        val cap = if (s.bodyKind == BuddyBody.Pixel) StrokeCap.Square else StrokeCap.Round
        drawPath(p, Color(0x33000000), style = Stroke(r * 0.09f, cap = cap))
        drawPath(p, s.eye, style = Stroke(r * 0.07f, cap = cap))
    }
    if (s.bodyKind == BuddyBody.Pumpkin) { // a jagged grin
        val m = Path().apply { moveTo(c.x - r * 0.4f, c.y + r * 0.3f); var x = -0.4f; var up = true
            while (x < 0.4f) { x += 0.1f; lineTo(c.x + x * r, c.y + r * (if (up) 0.4f else 0.3f) + glance.y); up = !up } }
        drawPath(m, s.eye.copy(alpha = 0.85f), style = Stroke(r * 0.06f, join = StrokeJoin.Round))
    }
    hat(s, c, r, t, accent)
    if (thinking) { val a = t * 3f; drawCircle(if (s.dark) Color(0xFFF6F7F9) else s.ink, r * 0.05f, c + Offset(cos(a) * r * 1.25f, sin(a) * r * 0.45f)) }
}

private fun DrawScope.pixelBody(s: Skin, c: Offset, r: Float) {
    val cell = r / 5f
    val light = c + Offset(-r * 0.35f, -r * 0.45f)
    var y = -5
    while (y < 5) {
        var x = -5
        while (x < 5) {
            val cc = Offset(c.x + (x + 0.5f) * cell, c.y + (y + 0.5f) * cell)
            val d = (cc - c).getDistance()
            if (d < r) {
                val l = (cc - light).getDistance() / (r * 1.6f)
                val col = when { l < 0.25f -> s.body[0]; l < 0.6f -> s.body[1]; l < 0.9f -> s.body[2]; else -> s.body[3] }
                drawRect(col, Offset(c.x + x * cell, c.y + y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
            x++
        }
        y++
    }
}

private fun DrawScope.hat(s: Skin, c: Offset, r: Float, t: Float, accent: Color) {
    val top = Offset(c.x, c.y - r)
    when (s.hat) {
        BuddyHat.Santa -> {
            val sway = sin(t * 1.3f) * r * 0.08f
            val tip = Offset(c.x + r * 0.95f + sway, c.y - r * 1.25f)
            val p = Path().apply { moveTo(c.x - r * 0.78f, c.y - r * 0.55f); quadraticTo(c.x - r * 0.2f, c.y - r * 1.75f, tip.x, tip.y); quadraticTo(c.x + r * 0.45f, c.y - r * 1.0f, c.x + r * 0.78f, c.y - r * 0.55f); close() }
            drawPath(p, Brush.linearGradient(listOf(Color(0xFFFF6B5E), Color(0xFFD7262A), Color(0xFF9C1418)), Offset(c.x - r, c.y - r * 1.5f), Offset(c.x + r, c.y - r * 0.5f)))
            drawRoundRect(Color(0xFFF7FBFF), Offset(c.x - r * 0.88f, c.y - r * 0.72f), Size(r * 1.76f, r * 0.3f), CornerRadius(r * 0.15f))
            drawCircle(Color(0xFFF7FBFF), r * 0.16f, tip)
        }
        BuddyHat.Witch -> {
            val lean = sin(t * 0.8f) * 4f
            rotate(-8f + lean, top) {
                drawOval(Color(0xFF2A1638), Offset(c.x - r * 1.0f, c.y - r * 0.92f), Size(r * 2.0f, r * 0.34f))
                val p = Path().apply { moveTo(c.x - r * 0.52f, c.y - r * 0.78f); lineTo(c.x + r * 0.15f, c.y - r * 2.0f); lineTo(c.x + r * 0.52f, c.y - r * 0.78f); close() }
                drawPath(p, Brush.verticalGradient(listOf(Color(0xFF4A2A66), Color(0xFF1E0E2C)), c.y - r * 2f, c.y - r * 0.8f))
                drawRect(Color(0xFFF58028), Offset(c.x - r * 0.47f, c.y - r * 1.0f), Size(r * 0.94f, r * 0.12f))
            }
        }
        BuddyHat.Straw -> {
            drawOval(Color(0xFFE9C77C), Offset(c.x - r * 1.15f, c.y - r * 0.9f), Size(r * 2.3f, r * 0.42f))
            drawArc(Color(0xFFF3D896), 180f, 180f, true, Offset(c.x - r * 0.6f, c.y - r * 1.35f), Size(r * 1.2f, r * 1.0f))
            drawRect(Color(0xFF00738D), Offset(c.x - r * 0.6f, c.y - r * 0.92f), Size(r * 1.2f, r * 0.12f))
        }
        BuddyHat.Flower -> {
            val o = Offset(c.x - r * 0.5f, c.y - r * 0.82f)
            rotate(t * 10f, o) { for (i in 0 until 5) { val a = i * 1.2566f; drawCircle(Color(0xFFFFE1EF), r * 0.16f, o + Offset(cos(a) * r * 0.17f, sin(a) * r * 0.17f)) } }
            drawCircle(Color(0xFFF7C948), r * 0.1f, o)
        }
        BuddyHat.Leaf -> translate(c.x + r * 0.1f, c.y - r * 1.02f) { rotate(-20f + 8f * sin(t * 1.1f), Offset.Zero) { leaf(r * 0.38f, Color(0xFFEA6F2F)) } }
        BuddyHat.Sprout -> {
            val sway = sin(t * 1.4f) * r * 0.06f
            val tip = Offset(c.x + sway, c.y - r * 1.35f)
            drawLine(Color(0xFF3E7A30), top, tip, 3f, StrokeCap.Round)
            translate(tip.x - r * 0.18f, tip.y + r * 0.02f) { rotate(-25f, Offset.Zero) { leaf(r * 0.2f, Color(0xFF6CB26F)) } }
            translate(tip.x + r * 0.18f, tip.y + r * 0.06f) { rotate(25f, Offset.Zero) { leaf(r * 0.2f, Color(0xFF8CC26A)) } }
        }
        BuddyHat.Crown -> {
            val y0 = c.y - r * 0.82f; val y1 = c.y - r * 1.25f
            val p = Path().apply { moveTo(c.x - r * 0.45f, y0); lineTo(c.x - r * 0.5f, y1); lineTo(c.x - r * 0.22f, y0 - r * 0.2f); lineTo(c.x, y1 - r * 0.08f); lineTo(c.x + r * 0.22f, y0 - r * 0.2f); lineTo(c.x + r * 0.5f, y1); lineTo(c.x + r * 0.45f, y0); close() }
            drawPath(p, Brush.linearGradient(listOf(Color(0xFFF6E3A1), Color(0xFFC9A04A), Color(0xFF8C6526)), Offset(c.x - r, y1), Offset(c.x + r, y0)))
            drawCircle(Color(0xFFC8978F), r * 0.06f, Offset(c.x, y0 - r * 0.1f))
        }
        BuddyHat.Moon -> {
            // a crescent moon on a slow orbit, with a star
            val a = t * 0.4f
            val o = c + Offset(cos(a) * r * 1.2f, -r * 0.9f + sin(a) * r * 0.2f)
            drawCircle(Color(0xFFF4E3B0), r * 0.2f, o)
            drawCircle(s.solid[1], r * 0.17f, o + Offset(r * 0.09f, -r * 0.05f))
            val st = c + Offset(-r * 0.95f, -r * 0.95f); val k = 0.5f + 0.5f * sin(t * 2.2f)
            drawLine(Color(0xFFFAF1DC).copy(alpha = k), st - Offset(r * 0.1f, 0f), st + Offset(r * 0.1f, 0f), 1.2f)
            drawLine(Color(0xFFFAF1DC).copy(alpha = k), st - Offset(0f, r * 0.14f), st + Offset(0f, r * 0.14f), 1.2f)
        }
        else -> {}
    }
}

/**
 * The theme's glass as a still surface, for cards on every other screen: an under-layer of the page colour so text
 * stays readable over busy backdrops, the skin's fill, its rim and its ornaments (snow caps stay, cracks don't move).
 * No elevation shadow: on translucent glass it shows through and costs a redraw.
 */
fun Modifier.skinCard(s: Skin, shape: androidx.compose.ui.graphics.Shape, base: Color, pressed: Boolean = false, seed: Int = 2): Modifier =
    this.then(if (s.deco == SkinDeco.Pixel) Modifier.drawBehind { pixelShadow(shape, s.ink) } else Modifier)
        .drawWithContent { drawContent(); skinDecoOutside(s, 30f, seed, (shape as? CornerBasedShape)?.topStart?.toPx(size, this) ?: 0f) }
        .clip(shape)
        .background(base)
        .background(Brush.verticalGradient(s.fill))
        .then(if (pressed) Modifier.background(s.press) else Modifier)
        .drawWithContent {
            if (s.sheen.alpha > 0f) drawRect(Brush.verticalGradient(listOf(s.sheen, Color.Transparent), endY = size.height * 0.3f))
            drawContent()
            skinDecoInside(s, shape, 0f, seed, s.rimA)
            skinEdge(s, shape, 0f, seed)
        }

/** What sits under a skin card so it reads over the backdrop. */
fun AvoTheme.skinBase(s: Skin): Color = if (s.dark) androidx.compose.ui.graphics.lerp(paper2, paper, 0.3f).copy(alpha = 0.62f) else paper2.copy(alpha = 0.55f)
