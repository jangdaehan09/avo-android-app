package app.avo.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.Prefs
import kotlin.math.*
import kotlin.random.Random

/**
 * The theme's living background, drawn behind every screen. Each theme gets its own behaviour:
 * snow that falls and piles up, leaves that tumble and settle, cracks that spread from the edges and heal, and so on.
 * Off when effects are off or reduce-motion is on; density follows the effect level.
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val t = avo
    val on = LocalFx.current
    val level by Prefs.effectLevel.collectAsStateWithLifecycle()
    if (!on || t.effect == Effect.None) return
    val sim = remember(t.id, level) { Sim(t, level) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sim) {
        var last = 0L
        // about 30 frames a second is plenty for drifting snow and leaves, and halves the drawing work
        while (true) withFrameNanos { n ->
            if (last == 0L) last = n
            if (n - last >= 32_000_000L) { sim.step(((n - last) / 1e9f).coerceAtMost(0.06f)); last = n; frame = n }
        }
    }
    Canvas(modifier) {
        frame // read so the canvas redraws every frame
        sim.size(size); sim.draw(this)
    }
}

private class P(var x: Float, var y: Float, var vx: Float, var vy: Float, var r: Float, var a: Float, var spin: Float, var life: Float, var c: Int, var stuck: Boolean = false)

private class Crack(val pts: MutableList<Offset>, var dir: Float, var grow: Float, var age: Float, val branchOf: Int)

private class Sim(val t: AvoTheme, level: Int) {
    val rnd = Random(t.id.hashCode())
    var w = 0f; var h = 0f; var time = 0f
    val mult = when (level) { 0 -> 0.5f; 2 -> 1.8f; else -> 1f }
    val ps = mutableListOf<P>()
    val cracks = mutableListOf<Crack>()
    var pile = FloatArray(0)            // snow / leaf height along the bottom
    val c0 = t.fx.getOrElse(0) { t.accent }; val c1 = t.fx.getOrElse(1) { t.accent }; val c2 = t.fx.getOrElse(2) { t.ink }
    fun col(i: Int) = when (i % 3) { 0 -> c0; 1 -> c1; else -> c2 }

    fun size(s: Size) {
        if (s.width == w && s.height == h) return
        w = s.width; h = s.height; pile = FloatArray(64); ps.clear(); cracks.clear(); seed()
    }

    fun n(base: Int) = (base * mult).roundToInt()

    fun seed() {
        when (t.effect) {
            Effect.Snow -> repeat(n(90)) { ps += P(rnd.nextFloat() * w, rnd.nextFloat() * h, 0f, 0f, 1.2f + rnd.nextFloat() * 3.2f, 0.5f + rnd.nextFloat() * 0.5f, rnd.nextFloat() * 6f, 0f, 0) }
            Effect.Stars -> repeat(n(110)) { ps += P(rnd.nextFloat() * w, rnd.nextFloat() * h, 0f, 0f, 0.6f + rnd.nextFloat() * 1.6f, rnd.nextFloat(), rnd.nextFloat() * 6f, 0f, rnd.nextInt(3)) }
            Effect.Dust -> repeat(n(45)) { ps += P(rnd.nextFloat() * w, rnd.nextFloat() * h, 0f, 0f, 1f + rnd.nextFloat() * 2.4f, 0.15f + rnd.nextFloat() * 0.35f, rnd.nextFloat() * 6f, 0f, rnd.nextInt(3)) }
            Effect.Petals, Effect.Leaves -> repeat(n(if (t.effect == Effect.Leaves) 26 else 34)) { ps += spawnFall(rnd.nextFloat() * h) }
            Effect.Green -> repeat(n(22)) { ps += P(rnd.nextFloat() * w, h * (0.35f + rnd.nextFloat() * 0.6f), 0f, 0f, 2f, 0f, rnd.nextFloat() * 6f, 0f, 1) }
            Effect.Eyes -> repeat(n(7)) { ps += P(rnd.nextFloat() * w, rnd.nextFloat() * h, 0f, 0f, 3f + rnd.nextFloat() * 3f, 0f, 0f, rnd.nextFloat() * 6f, rnd.nextInt(2)) }
            Effect.Glints -> {}
            Effect.Cracks -> {}
            else -> {}
        }
    }

    fun spawnFall(y: Float) = P(rnd.nextFloat() * w, y, 0f, 30f + rnd.nextFloat() * 40f, 6f + rnd.nextFloat() * 7f, rnd.nextFloat() * 6.28f,
        (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 6f, rnd.nextInt(3))

    fun pileAt(x: Float): Float { val i = (x / w * (pile.size - 1)).roundToInt().coerceIn(0, pile.size - 1); return pile[i] }
    fun addPile(x: Float, amt: Float, cap: Float) {
        val i = (x / w * (pile.size - 1)).roundToInt().coerceIn(0, pile.size - 1)
        for (d in -2..2) { val j = i + d; if (j in pile.indices) pile[j] = (pile[j] + amt * (1f - abs(d) * 0.3f)).coerceAtMost(cap) }
    }

    fun step(dt: Float) {
        if (w == 0f) return
        time += dt
        when (t.effect) {
            Effect.Snow -> {
                for (p in ps) {
                    p.y += (18f + p.r * 12f) * dt
                    p.x += sin(time * 0.8f + p.spin) * 12f * dt + 6f * dt
                    if (p.x > w) p.x -= w
                    if (p.y > h - pileAt(p.x)) { addPile(p.x, p.r * 0.35f, h * 0.06f); p.y = -10f; p.x = rnd.nextFloat() * w }
                }
                for (i in pile.indices) pile[i] = (pile[i] - dt * 0.25f).coerceAtLeast(0f)   // slow melt keeps it from filling the screen
            }
            Effect.Petals, Effect.Leaves -> {
                val add = mutableListOf<P>()
                for (p in ps) {
                    if (p.stuck) { p.life += dt; continue }
                    p.y += p.vy * dt
                    p.x += (sin(time * 1.3f + p.life) * 40f + 14f) * dt
                    p.a += p.spin * dt
                    if (t.effect == Effect.Leaves && p.y > h - pileAt(p.x) - p.r * 0.4f) { p.stuck = true; p.life = 0f; addPile(p.x, 1.2f, h * 0.035f) }
                    else if (p.y > h + 20f) { p.y = -20f; p.x = rnd.nextFloat() * w }
                    if (p.x > w + 20f) p.x = -20f
                }
                ps.removeAll { it.stuck && it.life > 9f }
                repeat((n(if (t.effect == Effect.Leaves) 26 else 34) - ps.count { !it.stuck }).coerceAtLeast(0)) { add += spawnFall(-20f) }
                ps += add
                for (i in pile.indices) pile[i] = (pile[i] - dt * 0.12f).coerceAtLeast(0f)
            }
            Effect.Dust -> for (p in ps) { p.x += sin(time * 0.2f + p.spin) * 6f * dt; p.y -= 4f * dt; if (p.y < -5) p.y = h + 5 }
            Effect.Green -> for (p in ps) { p.x += sin(time * 0.6f + p.spin) * 14f * dt; p.y += cos(time * 0.5f + p.spin * 2) * 10f * dt }
            Effect.Eyes -> for (p in ps) { p.life += dt; if (p.life > 14f) { p.life = 0f; p.x = rnd.nextFloat() * w; p.y = rnd.nextFloat() * h } }
            Effect.Glints -> {
                if (rnd.nextFloat() < dt * 2.2f * mult) ps += P(rnd.nextFloat() * w, rnd.nextFloat() * h, 0f, 0f, 5f + rnd.nextFloat() * 9f, 0f, 0f, 0f, rnd.nextInt(2))
                ps.forEach { it.life += dt }; ps.removeAll { it.life > 1.4f }
            }
            Effect.Cracks -> {
                if (cracks.count { it.grow > 0 } < (2 * mult).roundToInt().coerceAtLeast(1) && rnd.nextFloat() < dt * 0.6f) {
                    val side = rnd.nextInt(4)
                    val (o, d) = when (side) {
                        0 -> Offset(rnd.nextFloat() * w, 0f) to (PI / 2).toFloat()
                        1 -> Offset(w, rnd.nextFloat() * h) to PI.toFloat()
                        2 -> Offset(rnd.nextFloat() * w, h) to (-PI / 2).toFloat()
                        else -> Offset(0f, rnd.nextFloat() * h) to 0f
                    }
                    cracks += Crack(mutableListOf(o), d + (rnd.nextFloat() - 0.5f), 1f, 0f, -1)
                }
                val born = mutableListOf<Crack>()
                for (c in cracks) {
                    c.age += dt
                    if (c.grow > 0 && c.pts.size < 26) {
                        val last = c.pts.last()
                        c.dir += (rnd.nextFloat() - 0.5f) * 0.9f
                        val len = 10f + rnd.nextFloat() * 16f
                        c.pts += Offset(last.x + cos(c.dir) * len, last.y + sin(c.dir) * len)
                        if (rnd.nextFloat() < 0.12f && c.branchOf < 0) born += Crack(mutableListOf(c.pts.last()), c.dir + (if (rnd.nextBoolean()) 0.9f else -0.9f), 1f, 0f, 1)
                    } else c.grow = 0f
                }
                cracks += born
                cracks.removeAll { it.age > 7f }   // healed
            }
            else -> {}
        }
    }

    fun draw(d: DrawScope) = with(d) {
        when (t.effect) {
            Effect.Sheen -> {
                val x = ((time * 0.06f) % 1.6f - 0.3f) * w * 1.6f
                drawRect(Brush.linearGradient(listOf(Color.Transparent, c0.copy(alpha = 0.06f), Color.Transparent), Offset(x - 220f, 0f), Offset(x + 220f, h)))
                drawRect(Brush.radialGradient(listOf(c1.copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.85f, h * 0.08f), w * 0.7f))
            }
            Effect.Stars -> for (p in ps) {
                val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(time * (0.8f + p.spin * 0.3f) + p.spin * 3f))
                drawCircle(col(p.c).copy(alpha = p.a * tw * 0.9f), p.r, Offset(p.x, p.y))
                if (p.r > 1.8f) { drawLine(col(p.c).copy(alpha = tw * 0.35f), Offset(p.x - p.r * 3, p.y), Offset(p.x + p.r * 3, p.y), 0.8f); drawLine(col(p.c).copy(alpha = tw * 0.35f), Offset(p.x, p.y - p.r * 3), Offset(p.x, p.y + p.r * 3), 0.8f) }
            }
            Effect.Dust -> for (p in ps) drawCircle(col(p.c).copy(alpha = p.a), p.r, Offset(p.x, p.y))
            Effect.Snow -> {
                for (p in ps) drawCircle(Color.White.copy(alpha = p.a * 0.85f), p.r, Offset(p.x, p.y))
                drawPile(Color.White.copy(alpha = 0.92f))
                // snow caps along the top edge, as if settled on the frame
                val cap = Path().apply { moveTo(0f, 0f); var x = 0f; while (x < w) { quadraticTo(x + 18f, 14f + sin(x) * 4f, x + 36f, 4f); x += 36f }; lineTo(w, 0f); close() }
                drawPath(cap, Color.White.copy(alpha = 0.85f))
            }
            Effect.Petals -> for (p in ps) translate(p.x, p.y) { rotate(Math.toDegrees(p.a.toDouble()).toFloat(), Offset.Zero) {
                drawOval(col(p.c).copy(alpha = 0.75f), Offset(-p.r, -p.r * 0.55f), Size(p.r * 2, p.r * 1.1f))
            } }
            Effect.Leaves -> {
                drawPile(c1.copy(alpha = 0.55f))
                for (p in ps) translate(p.x, if (p.stuck) h - pileAt(p.x) - p.r * 0.3f else p.y) {
                    val a = if (p.stuck) (1f - (p.life / 9f)).coerceIn(0f, 1f) else 1f
                    rotate(Math.toDegrees(p.a.toDouble()).toFloat(), Offset.Zero) { drawLeaf(p.r, col(p.c).copy(alpha = 0.85f * a)) }
                }
            }
            Effect.Green -> {
                // grass along the bottom that sways
                var x = 0f
                while (x < w) {
                    val hh = 26f + (sin(x * 0.13f) * 0.5f + 0.5f) * 30f
                    val sway = sin(time * 1.2f + x * 0.03f) * 8f
                    drawLine(c1.copy(alpha = 0.55f), Offset(x, h), Offset(x + sway, h - hh), 3f, cap = StrokeCap.Round)
                    x += 9f
                }
                for (p in ps) { val g = 0.5f + 0.5f * sin(time * 2f + p.spin * 5f); drawCircle(Brush.radialGradient(listOf(c0.copy(alpha = 0.7f * g), Color.Transparent), Offset(p.x, p.y), 14f), 14f, Offset(p.x, p.y)) }
            }
            Effect.Eyes -> for (p in ps) {
                val open = when { p.life < 1f -> p.life; p.life > 4f -> 0f; p.life > 3f -> 4f - p.life; else -> if ((time * 10).toInt() % 37 == 0) 0.1f else 1f }.coerceIn(0f, 1f)
                if (open <= 0.02f) continue
                val cc = if (p.c == 0) c0 else c1
                for (dx in listOf(-p.r * 1.6f, p.r * 1.6f)) {
                    drawCircle(Brush.radialGradient(listOf(cc.copy(alpha = 0.5f * open), Color.Transparent), Offset(p.x + dx, p.y), p.r * 4), p.r * 4, Offset(p.x + dx, p.y))
                    drawOval(cc.copy(alpha = 0.95f * open), Offset(p.x + dx - p.r, p.y - p.r * open * 0.7f), Size(p.r * 2, p.r * 1.4f * open))
                }
            }
            Effect.Sun -> {
                val o = Offset(w * 0.88f, h * 0.06f)
                drawCircle(Brush.radialGradient(listOf(c0.copy(alpha = 0.45f), c1.copy(alpha = 0.12f), Color.Transparent), o, w * 0.75f), w * 0.75f, o)
                rotate(time * 4f, o) { for (i in 0 until 12) { val a = i * PI.toFloat() / 6; drawLine(c0.copy(alpha = 0.10f), o, Offset(o.x + cos(a) * w, o.y + sin(a) * w), 26f) } }
                val y = h * 0.82f + sin(time) * 6f
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, c1.copy(alpha = 0.10f)), y, h), Offset(0f, y), Size(w, h - y))
            }
            Effect.Grid -> {
                val horizon = h * 0.62f
                val sp = 36f; val off = (time * 40f) % sp
                for (i in 0..24) { val yy = horizon + (i * sp + off).pow(1.25f) * 0.35f; if (yy > h) break; drawLine(c0.copy(alpha = 0.22f), Offset(0f, yy), Offset(w, yy), 1f) }
                for (i in -12..12) drawLine(c1.copy(alpha = 0.18f), Offset(w / 2 + i * 30f, horizon), Offset(w / 2 + i * 150f, h), 1f)
                val sy = (time * 120f) % h
                drawRect(c0.copy(alpha = 0.05f), Offset(0f, sy), Size(w, 3f))
            }
            Effect.Glints -> for (p in ps) {
                val k = sin(p.life / 1.4f * PI.toFloat()); val cc = if (p.c == 0) c0 else c1
                drawLine(cc.copy(alpha = k), Offset(p.x - p.r * k, p.y), Offset(p.x + p.r * k, p.y), 1.4f)
                drawLine(cc.copy(alpha = k), Offset(p.x, p.y - p.r * k * 1.6f), Offset(p.x, p.y + p.r * k * 1.6f), 1.4f)
                drawCircle(cc.copy(alpha = k * 0.6f), 1.6f, Offset(p.x, p.y))
            }
            Effect.Cracks -> for (c in cracks) {
                // spreads for a moment, holds, then heals from the tip back while a refracted highlight fades
                val heal = ((c.age - 4f) / 3f).coerceIn(0f, 1f)
                val keep = (c.pts.size * (1f - heal)).roundToInt().coerceAtLeast(1)
                if (keep < 2) continue
                val path = Path().apply { moveTo(c.pts[0].x, c.pts[0].y); for (i in 1 until keep) lineTo(c.pts[i].x, c.pts[i].y) }
                drawPath(path, c0.copy(alpha = 0.18f * (1 - heal)), style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, c0.copy(alpha = 0.85f * (1 - heal)), style = Stroke(1.2f, join = StrokeJoin.Round))
                translate(2.5f, 1.5f) { drawPath(path, c1.copy(alpha = 0.45f * (1 - heal)), style = Stroke(0.8f)) }
            }
            else -> {}
        }
    }

    fun DrawScope.drawPile(cc: Color) {
        val path = Path().apply {
            moveTo(0f, h)
            for (i in pile.indices) { val x = i / (pile.size - 1f) * w; lineTo(x, h - pile[i]) }
            lineTo(w, h); close()
        }
        drawPath(path, cc)
    }

    fun DrawScope.drawLeaf(r: Float, cc: Color) {
        val p = Path().apply { moveTo(-r, 0f); quadraticTo(0f, -r * 0.9f, r, 0f); quadraticTo(0f, r * 0.9f, -r, 0f); close() }
        drawPath(p, cc)
        drawLine(cc.copy(alpha = 0.5f).compositeOver(Color.Black.copy(alpha = 0.3f)), Offset(-r, 0f), Offset(r, 0f), 0.8f)
    }
}
