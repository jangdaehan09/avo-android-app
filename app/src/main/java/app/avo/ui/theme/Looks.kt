package app.avo.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import app.avo.R

/** What a theme's buttons are made of. */
enum class ButtonMat { Chrome, Frost, Stone, Velvet, Candy, Pumpkin, Wave, Petal, Wood, Leaf, Neon, Pixel, Gold, Crystal }

/** A theme's materials: the painted background, the grain on its cards, and its button finish. */
data class Look(@DrawableRes val bg: Int, @DrawableRes val tex: Int, val texAlpha: Float, val button: ButtonMat, val cardAlpha: Float)

fun AvoTheme.look(): Look = when (if (id == "studio") app.avo.data.Prefs.studioBase else id) {
    "graphite" -> Look(R.drawable.bg_graphite, R.drawable.tex_brushed, 0.07f, ButtonMat.Chrome, 0.86f)
    "white" -> Look(R.drawable.bg_white, R.drawable.tex_frost, 0.035f, ButtonMat.Frost, 0.72f)
    "stone" -> Look(R.drawable.bg_stone, R.drawable.tex_stone, 0.10f, ButtonMat.Stone, 0.8f)
    "midnight" -> Look(R.drawable.bg_midnight, R.drawable.tex_velvet, 0.06f, ButtonMat.Velvet, 0.74f)
    "christmas" -> Look(R.drawable.bg_christmas, R.drawable.tex_felt, 0.09f, ButtonMat.Candy, 0.8f)
    "halloween" -> Look(R.drawable.bg_halloween, R.drawable.tex_velvet, 0.07f, ButtonMat.Pumpkin, 0.78f)
    "summer" -> Look(R.drawable.bg_summer, R.drawable.tex_water, 0.08f, ButtonMat.Wave, 0.74f)
    "spring" -> Look(R.drawable.bg_spring, R.drawable.tex_paper, 0.07f, ButtonMat.Petal, 0.78f)
    "autumn" -> Look(R.drawable.bg_autumn, R.drawable.tex_wood, 0.07f, ButtonMat.Wood, 0.82f)
    "nature" -> Look(R.drawable.bg_nature, R.drawable.tex_leaf, 0.07f, ButtonMat.Leaf, 0.78f)
    "cyber" -> Look(R.drawable.bg_cyber, R.drawable.tex_scan, 0.05f, ButtonMat.Neon, 0.7f)
    "retro" -> Look(R.drawable.bg_retro, R.drawable.tex_dither, 0.05f, ButtonMat.Pixel, 0.92f)
    "luxury" -> Look(R.drawable.bg_luxury, R.drawable.tex_marble, 0.06f, ButtonMat.Gold, 0.84f)
    "fracture" -> Look(R.drawable.bg_fracture, R.drawable.tex_crystal, 0.06f, ButtonMat.Crystal, 0.72f)
    else -> Look(R.drawable.bg_graphite, R.drawable.tex_brushed, 0.07f, ButtonMat.Chrome, 0.86f)
}

/** A small (216px wide) copy of the theme's photo for the theme picker, so 14 tiles don't decode 14 full photos. */
@DrawableRes fun AvoTheme.thumb(): Int = when (id) {
    "graphite" -> R.drawable.thumb_graphite; "white" -> R.drawable.thumb_white; "stone" -> R.drawable.thumb_stone; "midnight" -> R.drawable.thumb_midnight
    "christmas" -> R.drawable.thumb_christmas; "halloween" -> R.drawable.thumb_halloween; "summer" -> R.drawable.thumb_summer; "spring" -> R.drawable.thumb_spring
    "autumn" -> R.drawable.thumb_autumn; "nature" -> R.drawable.thumb_nature; "cyber" -> R.drawable.thumb_cyber; "retro" -> R.drawable.thumb_retro
    "luxury" -> R.drawable.thumb_luxury; "fracture" -> R.drawable.thumb_fracture; else -> R.drawable.thumb_graphite
}

/** Korean names of the live background effects (theme tiles, the studio). */
val EFFECT_NAMES: List<Pair<String, String>> = listOf("None" to "없음", "Sheen" to "액체 크롬", "Dust" to "먼지", "Stars" to "별", "Snow" to "눈", "Petals" to "꽃잎", "Leaves" to "낙엽",
    "Green" to "풀과 반딧불", "Grid" to "그리드", "Glints" to "반짝임", "Cracks" to "균열", "Sun" to "햇살", "Eyes" to "눈빛", "Prism" to "프리즘", "Pixel" to "픽셀")

@Composable
fun texBrush(@DrawableRes res: Int): ShaderBrush {
    val img = ImageBitmap.imageResource(res)
    return remember(res) { ShaderBrush(ImageShader(img, TileMode.Repeated, TileMode.Repeated)) }
}

/** Card surface: the theme's slab, let a little of the background through, then its grain. */
@Composable
fun Modifier.cardMaterial(t: AvoTheme, shape: androidx.compose.ui.graphics.Shape, elevation: androidx.compose.ui.unit.Dp): Modifier {
    val l = t.look()
    val tex = texBrush(l.tex)
    val fill = Brush.verticalGradient(listOf(Mat.top(t).copy(alpha = l.cardAlpha), Mat.bottom(t).copy(alpha = (l.cardAlpha + 0.06f).coerceAtMost(1f))))
    return this.shadow(elevation, shape, clip = false, ambientColor = Mat.shadowColor(t), spotColor = Mat.shadowColor(t))
        .background(fill, shape).background(tex, shape, alpha = l.texAlpha)
        .border(1.dp, if (l.button == ButtonMat.Gold) Brush.verticalGradient(listOf(Color(0xFFE9CF86).copy(alpha = .55f), Color(0xFF8A6A2A).copy(alpha = .25f))) else Mat.rim(t), shape)
}

private val GOLD = Brush.linearGradient(listOf(Color(0xFFF6E3A1), Color(0xFFC9A04A), Color(0xFF8C6526), Color(0xFFE9CF86)))

/** Text colour that sits on a theme's main button. */
fun AvoTheme.buttonInk(onAccent: Boolean): Color = when (look().button) {
    ButtonMat.Frost -> ink
    ButtonMat.Velvet -> Color(0xFFF4E3B0)
    ButtonMat.Neon -> accent
    ButtonMat.Gold -> Color(0xFF1A1206)
    ButtonMat.Petal -> Color(0xFF4A2030)
    ButtonMat.Wood, ButtonMat.Pumpkin, ButtonMat.Candy, ButtonMat.Leaf, ButtonMat.Wave, ButtonMat.Crystal -> Color.White
    else -> if (onAccent) accentInk else priInk
}

/** The main button's finish, drawn per theme: chrome, frosted glass, stone, velvet, candy, pumpkin, sea glass, petal, wood, leaf, neon, pixel, gold foil, crystal. */
@Composable
fun Modifier.buttonMaterial(t: AvoTheme, shape: androidx.compose.ui.graphics.Shape, accent: Boolean): Modifier {
    val l = t.look()
    val base = if (accent) t.accent else t.pri
    val sh = Mat.shadowColor(t)
    val lift = this.shadow(12.dp, shape, clip = false, ambientColor = sh, spotColor = sh)
    return when (l.button) {
        ButtonMat.Chrome -> lift.background(Mat.chrome(base), shape).border(1.dp, Mat.rim(t), shape)
        ButtonMat.Frost -> lift.background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE3E8EF), Color(0xFFCDD4DE))), shape)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White, Color(0xFFAEB7C4))), shape)
        ButtonMat.Stone -> lift.background(Brush.verticalGradient(listOf(lerp(base, Color.White, .12f), lerp(base, Color.Black, .1f))), shape)
            .background(texBrush(R.drawable.tex_stone), shape, alpha = .22f).border(1.dp, Mat.rim(t), shape)
        ButtonMat.Velvet -> lift.background(Brush.verticalGradient(listOf(Color(0xFF26305E), Color(0xFF0E1433))), shape)
            .background(texBrush(R.drawable.tex_velvet), shape, alpha = .12f).border(1.dp, Brush.verticalGradient(listOf(Color(0xFFF1D98E), Color(0xFF7A6430))), shape)
        ButtonMat.Candy -> lift.background(Brush.verticalGradient(listOf(Color(0xFFFF6B5E), Color(0xFFD7262A), Color(0xFF9C1418))), shape).clip(shape)
            .drawWithContent { drawContent(); var x = -size.height; while (x < size.width) { drawLine(Color.White.copy(alpha = .16f), Offset(x, size.height), Offset(x + size.height, 0f), 7f); x += 26f }
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .35f), Color.Transparent), 0f, size.height * .45f)) }
        ButtonMat.Pumpkin -> lift.background(Brush.verticalGradient(listOf(Color(0xFFFFA64A), Color(0xFFE86A12), Color(0xFFA9430A))), shape).clip(shape)
            .drawWithContent { drawContent(); val n = 6; for (i in 1 until n) { val x = size.width * i / n; drawLine(Color(0xFF6A2A05).copy(alpha = .35f), Offset(x, 2f), Offset(x, size.height - 2f), 2.5f) } }
        ButtonMat.Wave -> lift.background(Brush.verticalGradient(listOf(Color(0xFF6FE0FF), Color(0xFF1AA6C9), Color(0xFF0B6F9A))), shape)
            .background(texBrush(R.drawable.tex_water), shape, alpha = .14f)
            .drawWithContent { drawContent(); drawOval(Color.White.copy(alpha = .35f), Offset(size.width * .08f, size.height * .1f), androidx.compose.ui.geometry.Size(size.width * .5f, size.height * .32f)) }
        ButtonMat.Petal -> lift.background(Brush.verticalGradient(listOf(Color(0xFFFFE1E8), Color(0xFFF7B6C8))), shape)
            .background(texBrush(R.drawable.tex_paper), shape, alpha = .12f).border(1.dp, Color.White.copy(alpha = .8f), shape)
        ButtonMat.Wood -> lift.background(Brush.verticalGradient(listOf(Color(0xFFB0703C), Color(0xFF7A4321), Color(0xFF55290F))), shape)
            .background(texBrush(R.drawable.tex_wood), shape, alpha = .18f).border(1.dp, Color(0xFFE2B27A).copy(alpha = .45f), shape)
        ButtonMat.Leaf -> lift.background(Brush.verticalGradient(listOf(Color(0xFF8CC26A), Color(0xFF4E8A3A), Color(0xFF2F5E24))), shape)
            .background(texBrush(R.drawable.tex_leaf), shape, alpha = .16f).border(1.dp, Color.White.copy(alpha = .35f), shape)
        ButtonMat.Neon -> this.shadow(18.dp, shape, clip = false, ambientColor = base, spotColor = base)
            .background(Color(0xFF05070D).copy(alpha = .9f), shape).background(texBrush(R.drawable.tex_scan), shape, alpha = .08f)
            .border(1.5.dp, Brush.horizontalGradient(listOf(t.accent, t.accent2)), shape)
        ButtonMat.Pixel -> this.drawWithContent { drawRect(t.ink, Offset(6f, 6f), size); drawContent() }
            .background(base, shape).background(texBrush(R.drawable.tex_dither), shape, alpha = .08f).border(2.dp, t.ink, shape)
        ButtonMat.Gold -> lift.background(GOLD, shape).border(1.dp, Color(0xFFFFF1C2).copy(alpha = .7f), shape)
        ButtonMat.Crystal -> lift.background(Brush.linearGradient(listOf(Color(0xFF8FD8FF), Color(0xFF7A7CFF), Color(0xFFD08BFF), Color(0xFF8FFFE0))), shape)
            .background(texBrush(R.drawable.tex_crystal), shape, alpha = .22f).border(1.dp, Color.White.copy(alpha = .7f), shape)
    }
}
