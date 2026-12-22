package app.avo.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import app.avo.R
import app.avo.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/*
 * Pictures and drawings only the home uses: ASTRA's orb cast in each theme's material, and the engraving
 * in the corner of each big card. The orb pictures are the chrome orb re-graded offline (dark, body, light and
 * highlight colours mapped onto its brightness), a pixel sprite for retro, and shattered holographic glass for fracture.
 */

@DrawableRes
internal fun Skin.orbArt(): Int = when (deco) {
    SkinDeco.Frost -> R.drawable.orb_white
    SkinDeco.Dust -> R.drawable.orb_stone
    SkinDeco.Stars -> R.drawable.orb_midnight
    SkinDeco.Snow -> R.drawable.orb_christmas
    SkinDeco.Lantern -> R.drawable.orb_halloween
    SkinDeco.Waves -> R.drawable.orb_summer
    SkinDeco.Petal -> R.drawable.orb_spring
    SkinDeco.Stitch -> R.drawable.orb_autumn
    SkinDeco.Leafy -> R.drawable.orb_nature
    SkinDeco.Hud -> R.drawable.orb_cyber
    SkinDeco.Pixel -> R.drawable.orb_retro
    SkinDeco.Gold -> R.drawable.orb_luxury
    SkinDeco.Crack -> R.drawable.orb_fracture
    SkinDeco.None -> R.drawable.astra_orb
}

private fun at(c: Offset, r: Float, deg: Float): Offset { val a = deg * PI.toFloat() / 180f; return c + Offset(cos(a) * r, sin(a) * r) }

/** Christmas: the orb hangs like a glass bauble, on a gold cap and a thread that fades up into the branches. */
internal fun DrawScope.baubleCap(c: Offset, r: Float, up: Float) {
    val gold = listOf(Color(0xFF7A5418), Color(0xFFFFEDB4), Color(0xFFD9A441), Color(0xFF8A6120))
    val w = r * 0.36f; val h = r * 0.17f
    val top = c.y - r * 0.985f - h * 0.72f
    val ring = Offset(c.x, top - r * 0.075f)
    drawLine(Brush.verticalGradient(listOf(Color(0x00F3DFA8), Color(0xCCF3DFA8)), ring.y - up, ring.y), Offset(c.x, ring.y - up), Offset(c.x, ring.y - r * 0.05f), 1.6f)
    drawCircle(Brush.linearGradient(gold, ring - Offset(r * 0.08f, r * 0.08f), ring + Offset(r * 0.08f, r * 0.08f)), r * 0.075f, ring, style = Stroke(r * 0.026f))
    drawRoundRect(Brush.horizontalGradient(gold, c.x - w / 2, c.x + w / 2), Offset(c.x - w / 2, top), Size(w, h), CornerRadius(h * 0.28f))
    for (i in 1..6) { val x = c.x - w / 2 + w * i / 7f; drawLine(Color(0x55402A08), Offset(x, top + h * 0.3f), Offset(x, top + h * 0.95f), 1.2f) }
    drawLine(Color(0xB3FFF6D8), Offset(c.x - w * 0.4f, top + h * 0.2f), Offset(c.x + w * 0.4f, top + h * 0.2f), 1.4f)
}

/**
 * The engraving in a card's corner, drawn under its content: a cobweb, an ammonite, a fern, a fan of gold...
 * It sits in the bottom-right of wide cards and the top-right of square tiles, where no text goes. Small parts skip it.
 */
internal fun DrawScope.cardMotif(s: Skin, accent: Color, t: Float, seed: Int = 0, topRight: Boolean = size.width < size.height * 2f) {
    val w = size.width; val h = size.height
    if (h < 84.dp.toPx() || w < 100.dp.toPx()) return
    val u = min(h, w * 0.5f).coerceAtMost(132.dp.toPx())
    val o = Offset(w, if (topRight) 0f else h)
    val a0 = if (topRight) 90f else 180f // the quarter turn that lies inside the card
    val fy = if (topRight) 1f else -1f
    val dp = 1.dp.toPx()
    when (s.deco) {
        SkinDeco.Lantern -> {
            val c = Color(0xFFFFB25E)
            val n = 5; val far = u * 0.95f
            val len = floatArrayOf(0.86f, 1f, 0.9f, 1.04f, 0.88f)
            fun knot(i: Int, k: Float) = at(o, far * len[i] * k, a0 + 90f * i / (n - 1))
            for (i in 0 until n) drawLine(c.copy(alpha = 0.26f), o, knot(i, 1f), 0.9f * dp)
            for (k in listOf(0.24f, 0.42f, 0.62f, 0.84f)) for (i in 0 until n - 1) {
                val p = knot(i, k); val q = knot(i + 1, k); val m = Offset((p.x + q.x) / 2, (p.y + q.y) / 2)
                val sag = m + (o - m) * 0.2f
                drawPath(Path().apply { moveTo(p.x, p.y); quadraticTo(sag.x, sag.y, q.x, q.y) }, c.copy(alpha = 0.22f), style = Stroke(0.8f * dp))
            }
            // the spider lowers itself on a thread
            val y = u * (0.60f + 0.07f * sin(t * 0.7f)); val x = w - u * 0.34f
            if (topRight) {
                drawLine(c.copy(alpha = 0.4f), Offset(x, u * 0.3f), Offset(x, y), 0.7f * dp)
                for (k in -1..1) for (side in listOf(-1f, 1f)) drawLine(c.copy(alpha = 0.5f), Offset(x, y + 3 * dp), Offset(x + side * 5f * dp, y + (3f + k * 3.4f) * dp), 0.8f * dp)
                drawCircle(Color(0xFFD9822E), 2.6f * dp, Offset(x, y + 3 * dp))
            }
        }
        SkinDeco.Petal -> {
            val tip = at(o, u * 0.98f, a0 + 28f)
            val stem = Path().apply { moveTo(o.x, o.y + fy * u * 0.34f); quadraticTo(o.x - u * 0.35f, o.y + fy * u * 0.42f, tip.x, tip.y) }
            drawPath(stem, Color(0x668A5A5A), style = Stroke(1.8f * dp, cap = StrokeCap.Round))
            for ((d, r, deg) in listOf(Triple(0.42f, 0.17f, 50f), Triple(0.70f, 0.12f, 26f), Triple(0.94f, 0.08f, 34f), Triple(0.66f, 0.07f, 48f)))
                sakura(at(o, u * d, a0 + deg), u * r, d * 200f + 4f * sin(t * 0.8f + d * 9f), 0.9f)
        }
        SkinDeco.Leafy -> {
            val c = Color(0xFF3F8A45)
            for ((lean, L, al) in listOf(Triple(30f, 1.0f, 0.30f), Triple(66f, 0.74f, 0.20f))) {
                val sway = 2f * sin(t * 0.6f + lean)
                val n = 11
                for (i in 1..n) {
                    val f = i / n.toFloat()
                    val deg = a0 + lean + sway * f - 10f * f * f
                    val p = at(o, u * L * f, deg)
                    val leafR = u * 0.15f * (1f - f * 0.75f)
                    for (side in listOf(-1f, 1f)) { val q = deg + side * 52f; val m = at(p, leafR, q); translate(m.x, m.y) { rotate(q, Offset.Zero) { drawPath(Path().apply { moveTo(-leafR, 0f); quadraticTo(-leafR * 0.1f, -leafR * 0.62f, leafR, 0f); quadraticTo(-leafR * 0.1f, leafR * 0.62f, -leafR, 0f); close() }, c.copy(alpha = al)) } } }
                }
            }
        }
        SkinDeco.Stitch -> { val m = at(o, u * 0.44f, a0 + 45f); translate(m.x, m.y) { rotate(-18f + 3f * sin(t * 0.5f), Offset.Zero) { maple(u * 0.37f, Color(0xFFE8792E), 0.34f) } } }
        SkinDeco.Snow -> { val m = at(o, u * 0.36f, a0 + 45f); rotate(t * 3f, m) { flake(m, u * 0.46f, Color(0xFFDDF0FF).copy(alpha = 0.26f), 1.3f * dp) } }
        SkinDeco.Stars -> {
            // an astrolabe: rings of an orrery with planets on them
            val c = Color(0xFFE9CA80)
            for ((i, k) in listOf(0.34f, 0.56f, 0.78f, 0.98f).withIndex()) {
                drawArc(c.copy(alpha = 0.30f - i * 0.04f), a0, 90f, false, o - Offset(u * k, u * k), Size(2 * u * k, 2 * u * k),
                    style = Stroke(0.8f * dp, pathEffect = if (i % 2 == 1) PathEffect.dashPathEffect(floatArrayOf(2f * dp, 4f * dp)) else null))
                val p = at(o, u * k, a0 + 45f + 34f * sin(t * (0.22f - i * 0.03f) + i * 2.1f))
                drawCircle(c.copy(alpha = 0.18f), 5.5f * dp, p); drawCircle(if (i % 2 == 0) c else Color(0xFFBFD0FF), (2.6f - i * 0.3f) * dp, p)
            }
            for (i in 0..9) { val a = a0 + i * 10f; drawLine(c.copy(alpha = 0.3f), at(o, u * 0.98f, a), at(o, u * (if (i % 3 == 0) 1.06f else 1.02f), a), 0.8f * dp) }
        }
        SkinDeco.Dust -> {
            // an ammonite pressed into the stone: a dark groove with a lit edge just below it
            val m = at(o, u * 0.42f, a0 + 45f); val turns = 3.1f; val rMax = u * 0.44f
            fun spiral(d: Float): Path = Path().apply {
                var th = 0f; val end = turns * 2 * PI.toFloat()
                while (th <= end) { val r = rMax * exp((th - end) * 0.165f); val p = m + Offset(cos(th + 0.6f) * r, sin(th + 0.6f) * r + d); if (th == 0f) moveTo(p.x, p.y) else lineTo(p.x, p.y); th += 0.12f }
            }
            fun ribs(d: Float, c: Color) {
                var th = 2.2f * PI.toFloat(); val end = turns * 2 * PI.toFloat()
                while (th <= end) {
                    val r2 = rMax * exp((th - end) * 0.165f) * 0.97f; val r1 = r2 * 0.52f
                    val a = m + Offset(cos(th + 0.6f) * r1, sin(th + 0.6f) * r1 + d); val b = m + Offset(cos(th + 0.72f) * r2, sin(th + 0.72f) * r2 + d)
                    drawLine(c, a, b, 1.1f * dp, StrokeCap.Round); th += 0.26f
                }
            }
            ribs(1.2f * dp, Color(0x99FFFFFF)); drawPath(spiral(1.4f * dp), Color(0xCCFFFFFF), style = Stroke(1.6f * dp))
            ribs(0f, Color(0x2E5A4636)); drawPath(spiral(0f), Color(0x4D5A4636), style = Stroke(1.6f * dp, cap = StrokeCap.Round))
        }
        SkinDeco.Frost -> {
            // white light through a prism: a soft spectrum fanning out of the corner
            val col = listOf(Color(0xFFFFB9C6), Color(0xFFFFD9B0), Color(0xFFFFF3B8), Color(0xFFBFF0D2), Color(0xFFB4DBFF), Color(0xFFD1C3FF))
            val sway = 3f * sin(t * 0.4f)
            val n = 36; val from = a0 + (if (topRight) 30f else 16f) + sway; val span = 40f
            for (i in 0 until n) {
                val f = i / (n - 1f); val x = f * (col.size - 1); val k = x.toInt().coerceAtMost(col.size - 2)
                val c = lerp(col[k], col[k + 1], x - k); val edge = sin(f * PI.toFloat()) // fades at both sides, so it reads as light, not as paint
                drawArc(Brush.radialGradient(listOf(c.copy(alpha = 0.72f * edge), c.copy(alpha = 0.34f * edge), c.copy(alpha = 0f)), o, u * 1.35f), from + f * span, span / n + 0.15f, true, o - Offset(u * 1.35f, u * 1.35f), Size(u * 2.7f, u * 2.7f))
            }
        }
        SkinDeco.Waves -> {
            // the card stands in clear water: two swells and a line of foam
            if (topRight) {
                val m = Offset(w - u * 0.12f, u * 0.10f)
                drawCircle(Brush.radialGradient(listOf(Color(0xCCFFE27A), Color(0x55FFD25A), Color(0x00FFD25A)), m, u * 0.72f), u * 0.72f, m)
                rotate(t * 5f, m) { for (i in 0 until 14) { val a = i * 360f / 14; drawLine(Color(0x80F5A623), at(m, u * 0.44f, a), at(m, u * (if (i % 2 == 0) 0.60f else 0.53f), a), 1.8f * dp, StrokeCap.Round) } }
                drawCircle(Color(0xB3FFC94A), u * 0.34f, m)
            } else for (k in 0..1) {
                val base = h - (22f - k * 9f) * dp; val amp = (3.2f - k) * dp
                val top = Path(); var x = 0f
                fun y(x: Float) = base + sin(x / (30f * dp) + t * (0.8f + k * 0.5f) + k * 2f) * amp + sin(x / (13f * dp) - t * 0.6f) * amp * 0.35f
                top.moveTo(0f, y(0f)); while (x < w) { x += 6f * dp; top.lineTo(x, y(x)) }
                val fill = Path().apply { addPath(top); lineTo(w, h); lineTo(0f, h); close() }
                drawPath(fill, Brush.verticalGradient(listOf(Color(0xFF5CC9D6).copy(alpha = 0.42f), Color(0xFF2FA9C0).copy(alpha = 0.20f)), base, h))
                drawPath(top, Color.White.copy(alpha = 0.85f - k * 0.35f), style = Stroke(1.5f * dp, cap = StrokeCap.Round))
            }
        }
        SkinDeco.Gold -> {
            // an art-deco fan in fine gold line
            val g = Color(0xFFE6C376)
            for (k in listOf(0.30f, 0.34f, 0.66f, 0.96f, 1f)) drawArc(g.copy(alpha = 0.42f), a0, 90f, false, o - Offset(u * k, u * k), Size(2 * u * k, 2 * u * k), style = Stroke(0.7f * dp))
            val n = 9
            for (i in 0 until n) { val a = a0 + 90f * (i + 0.5f) / n; val sh = 0.6f + 0.4f * sin(t * 0.9f + i * 0.5f)
                drawLine(g.copy(alpha = 0.22f + 0.26f * sh), at(o, u * 0.34f, a), at(o, u * 0.96f, a), 0.7f * dp)
                val half = 90f / n / 2f * 0.98f; val pk = at(o, u * 0.96f, a); val l = at(o, u * 0.66f, a - half); val r = at(o, u * 0.66f, a + half)
                drawPath(Path().apply { moveTo(l.x, l.y); quadraticTo(at(o, u * 0.86f, a - half).x, at(o, u * 0.86f, a - half).y, pk.x, pk.y); quadraticTo(at(o, u * 0.86f, a + half).x, at(o, u * 0.86f, a + half).y, r.x, r.y) }, g.copy(alpha = 0.34f), style = Stroke(0.7f * dp)) }
        }
        SkinDeco.Hud -> {
            // circuit traces running to the edge, a pulse travelling along each
            val g = u / 10f
            fun p(x: Float, y: Float) = Offset(w - x * g, o.y + fy * y * g)
            val traces = listOf(listOf(p(0f, 2f), p(3f, 2f), p(5f, 4f), p(8.4f, 4f)), listOf(p(0f, 3.2f), p(2.4f, 3.2f), p(4.6f, 5.4f), p(6.4f, 5.4f)), listOf(p(2f, 0f), p(2f, 0.8f), p(6.2f, 0.8f), p(7.4f, 2f), p(9.6f, 2f)), listOf(p(0f, 6.6f), p(1.6f, 6.6f), p(3f, 8f), p(4.2f, 8f)))
            traces.forEachIndexed { i, tr ->
                drawPath(Path().apply { moveTo(tr[0].x, tr[0].y); tr.drop(1).forEach { lineTo(it.x, it.y) } }, accent.copy(alpha = 0.30f), style = Stroke(1.1f * dp))
                drawRect(accent.copy(alpha = 0.6f), tr.last() - Offset(2.2f * dp, 2.2f * dp), Size(4.4f * dp, 4.4f * dp), style = Stroke(1.1f * dp))
                val f = ((t * 0.35f + i * 0.27f) % 1f) * (tr.size - 1); val k = f.toInt().coerceAtMost(tr.size - 2)
                drawRect(accent, tr[k] + (tr[k + 1] - tr[k]) * (f - k) - Offset(1.4f * dp, 1.4f * dp), Size(2.8f * dp, 2.8f * dp))
            }
        }
        SkinDeco.Pixel -> {
            // a cassette tape; its reels turn in two frames
            val a = listOf(".xxxxxxxxx.", "xxxxxxxxxxx", "xx.......xx", "xx.xx..x.xx", "xx.......xx", "xxxxxxxxxxx", "xxx.xxx.xxx", ".xxxxxxxxx.")
            val b = listOf(".xxxxxxxxx.", "xxxxxxxxxxx", "xx.......xx", "xx.x..xx.xx", "xx.......xx", "xxxxxxxxxxx", "xxx.xxx.xxx", ".xxxxxxxxx.")
            // the tool tiles carry their own sprites: a bolt for debates, a heart for 1:1, a floppy disk for memory
            val bolt = listOf(".....xxxx..", "....xxxx...", "...xxxx....", "..xxxxxxx..", "....xxxx...", "...xxx.....", "..xx.......", "..x........")
            val heart = listOf("..xx...xx..", ".xxxx.xxxx.", ".x.xxxxxxx.", ".x.xxxxxxx.", "..xxxxxxx..", "...xxxxx...", "....xxx....", ".....x.....")
            val disk = listOf(".xxxxxxxx..", ".xx....xxx.", ".xx....xxx.", ".xxxxxxxxx.", ".xxxxxxxxx.", ".xx.....xx.", ".xx.....xx.", ".xxxxxxxxx.")
            val cell = floor(u * (if (topRight) 0.036f else 0.040f)); val rows = if (topRight && seed == 6) bolt else if (topRight && seed == 7) heart else if (topRight && seed == 8) disk else if (floor(t * 1.5f).toInt() % 2 == 0) a else b
            val ox = floor(w - 14.dp.toPx() - 11 * cell); val oy = floor(if (topRight) 16.dp.toPx() else h - 14.dp.toPx() - 8 * cell)
            rows.forEachIndexed { y, r -> r.forEachIndexed { x, ch -> if (ch == 'x') drawRect(accent.copy(alpha = 0.9f), Offset(ox + x * cell, oy + y * cell), Size(cell, cell)) } }
        }
        SkinDeco.Crack -> {
            // the corner is cracked into facets, each tilting the light its own way
            val pts = listOf(at(o, u * 1.05f, a0), at(o, u * 0.78f, a0 + 20f), at(o, u * 1.02f, a0 + 43f), at(o, u * 0.7f, a0 + 66f), at(o, u * 0.98f, a0 + 90f))
            val hub = at(o, u * 0.36f, a0 + 48f)
            val tint = listOf(Color(0xFFE8C3E4), Color(0xFFB9DEF4), Color(0xFFC9B8FF), Color(0xFFA9E4F2), Color(0xFFB7A8FF), Color(0xFFB9DEF4))
            val ring = pts + o
            for (i in ring.indices) { val p = ring[i]; val q = ring[(i + 1) % ring.size]
                val lit = 0.10f + 0.10f * (0.5f + 0.5f * sin(t * 0.7f + i * 1.9f))
                drawPath(Path().apply { moveTo(hub.x, hub.y); lineTo(p.x, p.y); lineTo(q.x, q.y); close() }, Brush.linearGradient(listOf(tint[i].copy(alpha = lit * 1.9f), tint[i].copy(alpha = lit * 0.25f)), hub, q))
                drawLine(Color.White.copy(alpha = 0.34f), hub, p, 0.7f * dp); drawLine(Color.White.copy(alpha = 0.22f), p, q, 0.7f * dp) }
        }
        SkinDeco.None -> {}
    }
}

internal fun DrawScope.sakura(o: Offset, r: Float, turn: Float, alpha: Float) {
    for (i in 0 until 5) rotate(turn + i * 72f, o) {
        // a petal with a notched tip
        val p = Path().apply {
            moveTo(o.x, o.y)
            cubicTo(o.x - r * 0.62f, o.y - r * 0.35f, o.x - r * 0.5f, o.y - r * 0.95f, o.x - r * 0.12f, o.y - r)
            lineTo(o.x, o.y - r * 0.86f); lineTo(o.x + r * 0.12f, o.y - r)
            cubicTo(o.x + r * 0.5f, o.y - r * 0.95f, o.x + r * 0.62f, o.y - r * 0.35f, o.x, o.y); close()
        }
        drawPath(p, Brush.radialGradient(listOf(Color(0xFFF58FB4), Color(0xFFFFC6D9), Color(0xFFFFE3EC)), o, r), alpha = alpha)
        drawPath(p, Color(0x33C86A90), style = Stroke(0.6.dp.toPx()))
    }
    drawCircle(Color(0xFFD9557F), r * 0.12f, o)
    for (i in 0 until 5) { val e = at(o, r * 0.34f, turn + 36f + i * 72f); drawLine(Color(0x99D9557F), o, e, 0.7.dp.toPx()); drawCircle(Color(0xFFF7C948), r * 0.055f, e) }
}

internal fun DrawScope.maple(r: Float, c: Color, alpha: Float) {
    // half of a maple leaf, from the tip down to the stem; mirrored for the other half
    val half = listOf(0f to -1f, 0.13f to -0.70f, 0.30f to -0.78f, 0.25f to -0.36f, 0.46f to -0.56f, 0.53f to -0.42f, 0.86f to -0.48f, 0.74f to -0.24f, 0.88f to -0.14f, 0.50f to 0.14f, 0.54f to 0.30f, 0.06f to 0.24f)
    val p = Path().apply {
        moveTo(0f, -r); half.drop(1).forEach { lineTo(it.first * r, it.second * r) }; lineTo(0.03f * r, 0.72f * r); lineTo(-0.03f * r, 0.72f * r)
        half.drop(1).reversed().forEach { lineTo(-it.first * r, it.second * r) }; close()
    }
    drawPath(p, Brush.linearGradient(listOf(Color(0xFFFFB347), c), Offset(0f, -r), Offset(0f, r)), alpha = alpha)
    val v = Color(0xFF2A1206).copy(alpha = alpha * 1.2f)
    val base = Offset(0f, 0.22f * r)
    for ((x, y) in listOf(0f to -0.86f, 0.38f to -0.46f, -0.38f to -0.46f, 0.7f to -0.3f, -0.7f to -0.3f)) drawLine(v, base, Offset(x * r, y * r), 0.9.dp.toPx())
}

private fun DrawScope.flake(o: Offset, r: Float, c: Color, w: Float) {
    for (i in 0 until 6) rotate(i * 60f, o) {
        drawLine(c, o, o - Offset(0f, r), w, StrokeCap.Round)
        for ((k, b) in listOf(0.38f to 0.20f, 0.60f to 0.24f, 0.80f to 0.14f)) for (side in listOf(-1f, 1f))
            drawLine(c, o - Offset(0f, r * k), o + Offset(side * r * b * 0.87f, -r * (k + b * 0.5f)), w, StrokeCap.Round)
        drawLine(c, o - Offset(0f, r * 0.2f), at(o, r * 0.2f, -30f), w)
    }
}
