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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.Prefs
import kotlin.math.*
import kotlin.random.Random

/**
 * The theme's living background, drawn behind every screen. Each theme has its own world:
 * liquid chrome for graphite, prism light for white, sunbeams and dust for stone, a night sky with shooting stars and an aurora,
 * snow that piles into drifts, fog, embers and bats for Halloween, water caustics for summer, fluttering petals for spring,
 * tumbling maple leaves, fireflies over grass, a neon grid with code rain, 8-bit clouds, gold dust and ice that cracks.
 * Off when effects are off or reduce-motion is on; density follows the effect level.
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val t = avo
    val on = LocalFx.current
    val level by Prefs.effectLevel.collectAsStateWithLifecycle()
    if (!on || t.effect == Effect.None) return
    // one simulation per theme, kept across screens, so snow that has piled up (or leaves, or petals) stays when you move around
    val sim = remember(t.id, t.effect, level) { Sims.get(t, level) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(sim) {
        var last = 0L
        // about 30 frames a second is plenty for drifting things, and halves the drawing work
        while (true) withFrameNanos { n ->
            if (last == 0L) last = n
            if (n - last >= 32_000_000L) { sim.step(((n - last) / 1e9f).coerceAtMost(0.06f)); last = n; frame = n }
        }
    }
    Canvas(modifier) {
        frame // read so the canvas redraws every frame
        // the world is 400 units wide whatever the phone, so sizes and speeds look the same on every screen density
        val u = size.width / 400f
        if (u <= 0f) return@Canvas
        sim.size(Size(400f, size.height / u))
        scale(u, u, Offset.Zero) { sim.draw(this) }
    }
}

/** Debug builds only (CI): seconds the scene has already run when it first shows, so frames can be measured with the snow or leaves piled up. */
var fxWarmSeconds = 0

private object Sims {
    private var last: Sim? = null
    fun get(t: AvoTheme, level: Int): Sim = last?.takeIf { it.t.id == t.id && it.t.effect == t.effect && it.level == level } ?: Sim(t, level).also { last = it }
}

/** One moving thing. c is a layer or colour slot; z is depth (bigger = nearer); stuck = settled on the ground. */
private class P(
    var x: Float, var y: Float, var vx: Float = 0f, var vy: Float = 0f, var r: Float = 1f, var a: Float = 1f,
    var spin: Float = 0f, var life: Float = 0f, var c: Int = 0, var z: Float = 1f, var stuck: Boolean = false, var seed: Int = 0,
) {
    // a leaf, petal or flake keeps its shape and colours for life: built once, not again for every frame
    var path: Path? = null
    private var brush: Brush? = null
    private var brushKey = Float.NaN
    fun brush(key: Float, make: () -> Brush): Brush = brush?.takeIf { brushKey == key } ?: make().also { brush = it; brushKey = key }
}

private class Crack(val pts: MutableList<Offset>, var dir: Float, var grow: Float, var age: Float, val branchOf: Int) {
    private var path: Path? = null
    private var n = 0
    /** The first [keep] points as a line; rebuilt only while the crack grows or heals. */
    fun line(keep: Int): Path = path?.takeIf { n == keep } ?: Path().apply { moveTo(pts[0].x, pts[0].y); for (i in 1 until keep) lineTo(pts[i].x, pts[i].y) }.also { path = it; n = keep }
}

private val TAU = (2 * PI).toFloat()

private class Sim(val t: AvoTheme, val level: Int) {
    val rnd = Random(t.id.hashCode())
    var w = 0f; var h = 0f; var time = 0f
    val mult = when (level) { 0 -> 0.5f; 2 -> 1.8f; else -> 1f }
    val ps = mutableListOf<P>()          // main particles
    val fx = mutableListOf<P>()          // short-lived extras: glints, sparks, shooting stars, shards, bats, embers
    val cracks = mutableListOf<Crack>()
    var pile = FloatArray(0)             // drift height along the bottom
    val c0 = t.fx.getOrElse(0) { t.accent }; val c1 = t.fx.getOrElse(1) { t.accent }; val c2 = t.fx.getOrElse(2) { t.ink }
    fun col(i: Int) = when (i % 3) { 0 -> c0; 1 -> c1; else -> c2 }
    var wind = 0f; var gust = 0f; var gustT = 0f
    var timer = 0f
    var glitch = 0f

    fun size(s: Size) {
        if (s.width == w && s.height == h) return
        val keep = w > 0f && abs(s.width - w) < 1f   // a keyboard or bar change keeps what has piled up
        w = s.width; h = s.height
        if (keep) return
        pile = FloatArray(180); ps.clear(); fx.clear(); cracks.clear(); seed()
        repeat(fxWarmSeconds * 30) { step(1f / 30f) }
    }

    fun n(base: Int) = (base * mult).roundToInt().coerceAtLeast(1)
    fun rf() = rnd.nextFloat()

    fun seed() {
        when (t.effect) {
            Effect.Snow -> {
                repeat(n(120)) { ps += P(rf() * w, rf() * h, r = 0.7f + rf() * 1.1f, a = 0.35f + rf() * 0.3f, spin = rf() * 6f, c = 0) }
                repeat(n(70)) { ps += P(rf() * w, rf() * h, r = 1.8f + rf() * 2f, a = 0.6f + rf() * 0.35f, spin = rf() * 6f, life = rf() * 6f, c = 1) }
                repeat(n(12)) { ps += P(rf() * w, rf() * h, r = 6f + rf() * 6f, a = 0.55f + rf() * 0.3f, spin = rf() * 6f, life = rf() * 6f, c = 2) }
            }
            Effect.Stars -> repeat(n(170)) {
                val z = listOf(0.3f, 0.6f, 1f)[rnd.nextInt(3)]
                ps += P(rf() * w, rf() * h, r = (0.5f + rf() * 1.4f) * (0.6f + z * 0.6f), a = 0.4f + rf() * 0.6f, spin = rf() * 6f, c = rnd.nextInt(3), z = z)
            }
            Effect.Dust -> repeat(n(70)) { ps += P(rf() * w, rf() * h, r = 0.8f + rf() * 2.4f, a = 0.25f + rf() * 0.5f, spin = rf() * 6f, c = rnd.nextInt(3), z = 0.5f + rf()) }
            Effect.Petals -> repeat(n(40)) { ps += petal(rf() * h) }
            Effect.Leaves -> repeat(n(24)) { ps += leaf(rf() * h) }
            Effect.Green -> repeat(n(20)) { ps += P(rf() * w, h * (0.3f + rf() * 0.62f), r = 2f + rf() * 1.5f, spin = rf() * 6f, life = rf() * 10f, c = rnd.nextInt(2)) }
            Effect.Eyes -> {
                repeat(n(5)) { ps += P(rf() * w, h * (0.15f + rf() * 0.55f), r = 3f + rf() * 3f, life = rf() * 6f, c = rnd.nextInt(2)) }
                repeat(n(28)) { fx += ember(rf() * h) }
            }
            Effect.Glints, Effect.Sheen -> repeat(n(60)) { ps += P(rf() * w, rf() * h, r = 0.6f + rf() * 2f, a = 0.3f + rf() * 0.6f, spin = rf() * 6f, c = rnd.nextInt(3), z = 0.4f + rf() * 1.2f) }
            Effect.Prism -> repeat(n(16)) { ps += P(rf() * w, rf() * h, r = 18f + rf() * 46f, a = 0.25f + rf() * 0.35f, spin = rf() * 6f, c = rnd.nextInt(5), z = 0.5f + rf()) }
            Effect.Grid -> repeat(n(16)) { ps += P((it + rf() * 0.6f) / n(16) * w, -rf() * h, vy = 90f + rf() * 160f, r = 9f + rf() * 4f, life = rf() * 100f, seed = rnd.nextInt()) }
            Effect.Pixel -> {
                repeat(n(5)) { ps += P(rf() * w, h * (0.06f + rf() * 0.5f), vx = 6f + rf() * 10f, r = 4f + rnd.nextInt(3), seed = rnd.nextInt(3), c = 0) }
                repeat(n(26)) { ps += P(rf() * w, rf() * h, life = rf() * 4f, spin = 0.8f + rf() * 1.6f, c = 1 + rnd.nextInt(2), r = 1f + rnd.nextInt(2)) }
            }
            Effect.Sun -> repeat(n(26)) { ps += P(rf() * w, h * (0.5f + rf() * 0.5f), vy = -(8f + rf() * 18f), r = 1.5f + rf() * 4f, spin = rf() * 6f, life = rf() * 5f) }
            else -> {}
        }
    }

    // ---------- spawners ----------
    fun petal(y: Float): P { val z = listOf(0.55f, 1f, 1.6f)[rnd.nextInt(3)]; return P(rf() * w, y, vy = (22f + rf() * 20f) * z, r = (5f + rf() * 4f) * z, a = rf() * TAU, spin = (rf() - 0.5f) * 2.4f, life = rf() * 6f, c = rnd.nextInt(3), z = z) }
    fun leaf(y: Float): P { val z = listOf(0.6f, 1f, 1.5f)[rnd.nextInt(3)]; return P(rf() * w, y, vy = (28f + rf() * 26f) * z, r = (8f + rf() * 6f) * z, a = rf() * TAU, spin = (rf() - 0.5f) * 3f, life = rf() * 6f, c = rnd.nextInt(5), z = z) }
    fun ember(y: Float) = P(rf() * w, y, vy = -(14f + rf() * 30f), r = 0.8f + rf() * 1.8f, spin = rf() * 6f, life = rf() * 6f, c = rnd.nextInt(2))

    fun pileAt(x: Float): Float { val i = (x / w * (pile.size - 1)).roundToInt().coerceIn(0, pile.size - 1); return pile[i] }
    fun addPile(x: Float, amt: Float, cap: Float) {
        val i = (x / w * (pile.size - 1)).roundToInt().coerceIn(0, pile.size - 1)
        for (d in -3..3) { val j = i + d; if (j in pile.indices) pile[j] = (pile[j] + amt * (1f - abs(d) * 0.22f)).coerceAtMost(cap) }
    }
    fun settle(lim: Float) {
        for (pass in 0 until 2) for (i in 1 until pile.size) {
            val d = pile[i] - pile[i - 1]
            if (abs(d) > lim) { val m = (abs(d) - lim) * 0.25f * sign(d); pile[i] -= m; pile[i - 1] += m }
        }
    }
    fun gusts(dt: Float, strength: Float) {
        gustT -= dt
        if (gustT <= 0f) { gust = (rf() - 0.35f) * strength; gustT = 4f + rf() * 6f }
        wind += (gust - wind) * (dt * 0.6f)
    }
    fun wrapX(p: P, m: Float = 30f) { if (p.x > w + m) p.x -= w + 2 * m; if (p.x < -m) p.x += w + 2 * m }

    // ---------- step ----------
    fun step(dt: Float) {
        if (w == 0f) return
        time += dt
        when (t.effect) {
            Effect.Snow -> {
                gusts(dt, 70f)
                val cap = h * 0.16f
                for (p in ps) {
                    val depth = when (p.c) { 0 -> 0.45f; 1 -> 1f; else -> 1.9f }
                    p.y += (13f + p.r * 9f) * depth * dt
                    p.x += (sin(time * (0.6f + p.spin * 0.05f) + p.spin) * 14f + wind) * depth * dt
                    p.life += dt * (0.6f + p.spin * 0.1f)
                    wrapX(p, 20f)
                    val ground = if (p.c == 1) h - pileAt(p.x.coerceIn(0f, w)) else h + 30f
                    if (p.y > ground) {
                        if (p.c == 1) addPile(p.x.coerceIn(0f, w), p.r * 0.55f, cap)
                        p.y = -12f - rf() * 40f; p.x = rf() * w
                    }
                }
                settle(2.4f)
                for (i in pile.indices) if (pile[i] > cap * 0.85f) pile[i] -= dt * 0.4f
                sparkleOnPile(dt)
            }
            Effect.Petals, Effect.Leaves -> {
                val leaves = t.effect == Effect.Leaves
                gusts(dt, if (leaves) 90f else 60f)
                val cap = h * (if (leaves) 0.05f else 0.035f)
                for (p in ps) {
                    if (p.stuck) { p.life += dt; continue }
                    p.y += p.vy * dt * (if (leaves) 0.8f + 0.4f * sin(p.life * 1.7f) else 1f)
                    p.x += (sin(time * 1.1f + p.life) * (if (leaves) 50f else 34f) + 10f + wind) * p.z * dt
                    p.a += p.spin * dt
                    p.life += dt
                    wrapX(p)
                    // the mid layer lands and stays a while, building a carpet; the near layer passes in front
                    if (p.z in 0.9f..1.1f && p.y > h - pileAt(p.x.coerceIn(0f, w)) - p.r * 0.3f) {
                        p.stuck = true; p.life = 0f; p.y = h - pileAt(p.x.coerceIn(0f, w)) - p.r * 0.2f
                        addPile(p.x.coerceIn(0f, w), if (leaves) 1.6f else 0.9f, cap)
                    } else if (p.y > h + 30f) { p.y = -30f; p.x = rf() * w }
                }
                val maxStuck = if (leaves) 70 else 90
                val stuck = ps.filter { it.stuck }
                if (stuck.size > maxStuck) ps.removeAll(stuck.sortedByDescending { it.life }.take(stuck.size - maxStuck).toSet())
                ps.removeAll { it.stuck && it.life > 60f }
                val want = n(if (leaves) 24 else 40)
                repeat((want - ps.count { !it.stuck }).coerceAtLeast(0)) { ps += if (leaves) leaf(-30f) else petal(-30f) }
                settle(1.6f)
                for (i in pile.indices) pile[i] = (pile[i] - dt * 0.02f).coerceAtLeast(0f)
                // warm motes drifting in the light
                if (rf() < dt * 3f * mult) fx += P(rf() * w, h * (0.2f + rf() * 0.7f), vx = (rf() - 0.5f) * 8f, vy = -4f - rf() * 6f, r = 1f + rf() * 1.6f, c = rnd.nextInt(2))
                fx.forEach { it.life += dt; it.x += it.vx * dt; it.y += it.vy * dt }; fx.removeAll { it.life > 6f }
            }
            Effect.Stars -> {
                for (p in ps) { p.x -= p.z * 2.5f * dt; if (p.x < -4f) p.x += w + 8f }
                timer -= dt
                if (timer <= 0f) {
                    timer = (4f + rf() * 7f) / mult
                    val fromLeft = rnd.nextBoolean()
                    val x = if (fromLeft) rf() * w * 0.5f else w * (0.5f + rf() * 0.5f)
                    val ang = (if (fromLeft) 0.35f else PI.toFloat() - 0.35f) + (rf() - 0.5f) * 0.3f
                    val sp = 650f + rf() * 400f
                    fx += P(x, rf() * h * 0.35f, vx = cos(ang) * sp, vy = sin(ang) * sp, r = 1.6f + rf(), c = rnd.nextInt(2))
                }
                fx.forEach { it.life += dt; it.x += it.vx * dt; it.y += it.vy * dt }; fx.removeAll { it.life > 1.1f }
            }
            Effect.Dust -> for (p in ps) {
                p.x += (sin(time * 0.2f + p.spin) * 5f + 3f) * p.z * dt
                p.y += (cos(time * 0.17f + p.spin * 2f) * 4f - 2f) * p.z * dt
                if (p.y < -5) p.y = h + 5; if (p.y > h + 5) p.y = -5f; wrapX(p, 5f)
            }
            Effect.Green -> {
                for (p in ps) {
                    p.life += dt
                    p.x += (sin(time * 0.5f + p.spin) * 18f + sin(time * 1.3f + p.spin * 3f) * 8f) * dt
                    p.y += (cos(time * 0.4f + p.spin * 2f) * 12f) * dt
                    p.y = p.y.coerceIn(h * 0.25f, h * 0.95f); wrapX(p)
                }
                if (rf() < dt * 1.2f) fx += P(rf() * w, -10f, vy = 30f + rf() * 30f, r = 1.4f + rf() * 1.2f)   // falling seed fluff
                fx.forEach { it.life += dt; it.y += it.vy * dt; it.x += sin(time + it.y * 0.02f) * 14f * dt }; fx.removeAll { it.y > h + 10 }
            }
            Effect.Eyes -> {
                for (p in ps) { p.life += dt; if (p.life > 12f) { p.life = 0f; p.x = rf() * w; p.y = h * (0.15f + rf() * 0.55f) } }
                timer -= dt
                if (timer <= 0f) { timer = (5f + rf() * 6f) / mult; val l = rnd.nextBoolean(); fx += P(if (l) -40f else w + 40f, h * (0.08f + rf() * 0.4f), vx = (if (l) 1 else -1) * (90f + rf() * 70f), r = 9f + rf() * 7f, c = 9, spin = rf() * 6f) }
                for (e in fx) {
                    e.life += dt
                    if (e.c == 9) { e.x += e.vx * dt; e.y += sin(time * 3f + e.spin) * 18f * dt }
                    else { e.y += e.vy * dt; e.x += sin(time * 1.4f + e.spin) * 10f * dt }
                }
                fx.removeAll { (it.c == 9 && (it.x < -80f || it.x > w + 80f)) || (it.c != 9 && it.y < -10f) }
                repeat((n(28) - fx.count { it.c != 9 }).coerceAtLeast(0)) { fx += ember(h + 10f) }
            }
            Effect.Glints, Effect.Sheen -> {
                for (p in ps) { p.y -= (3f + p.z * 5f) * dt; p.x += sin(time * 0.3f + p.spin) * 6f * p.z * dt; if (p.y < -5f) { p.y = h + 5f; p.x = rf() * w } }
                if (rf() < dt * 1.6f * mult) fx += P(rf() * w, rf() * h, r = 6f + rf() * 12f, c = rnd.nextInt(2))
                // now and then a flake of gold leaf drifts down, turning
                if (t.effect == Effect.Glints && rf() < dt * 0.25f * mult) fx += P(rf() * w, -20f, vy = 26f + rf() * 20f, r = 5f + rf() * 4f, c = 7, spin = (rf() - 0.5f) * 3f, a = rf() * TAU)
                for (e in fx) { e.life += dt; if (e.c == 7) { e.y += e.vy * dt; e.x += sin(time + e.life) * 20f * dt; e.a += e.spin * dt } }
                fx.removeAll { (it.c != 7 && it.life > 1.6f) || it.y > h + 30f }
            }
            Effect.Prism -> for (p in ps) {
                p.y -= (4f + p.z * 6f) * dt; p.x += sin(time * 0.25f + p.spin) * 7f * dt
                if (p.y < -p.r * 2) { p.y = h + p.r * 2; p.x = rf() * w }
            }
            Effect.Sun -> {
                for (p in ps) { p.life += dt; p.y += p.vy * dt; p.x += sin(time * 2f + p.spin) * 8f * dt; if (p.y < h * 0.45f) { p.y = h + 10f; p.x = rf() * w } }
                if (rf() < dt * 4f * mult) fx += P(rf() * w, h * (0.55f + rf() * 0.45f), r = 3f + rf() * 6f)
                fx.forEach { it.life += dt }; fx.removeAll { it.life > 0.9f }
            }
            Effect.Grid -> {
                for (p in ps) { p.y += p.vy * dt; p.life += dt * 8f; if (p.y > h + 300f) { p.y = -rf() * h * 0.5f; p.vy = 90f + rf() * 160f; p.seed = rnd.nextInt() } }
                glitch -= dt
                if (glitch < -2f && rf() < dt * 0.5f * mult) glitch = 0.18f
            }
            Effect.Pixel -> for (p in ps) {
                if (p.c == 0) { p.x += p.vx * dt; if (p.x > w + p.r * 40f) { p.x = -p.r * 40f; p.y = h * (0.06f + rf() * 0.5f) } }
                else { p.life += dt * p.spin; if (p.life > 4f) { p.life = 0f; p.x = rf() * w; p.y = rf() * h } }
            }
            Effect.Cracks -> {
                if (cracks.count { it.grow > 0 } < (2 * mult).roundToInt().coerceAtLeast(1) && rf() < dt * 0.6f) {
                    val o = Offset(w * (0.08f + rf() * 0.84f), h * (0.06f + rf() * 0.88f))
                    val base = rf() * TAU
                    // an impact: a small star of cracks from one point, a flash, and shards that fly off
                    repeat(3 + rnd.nextInt(3)) { k -> cracks += Crack(mutableListOf(o), base + k * TAU / 5 + (rf() - 0.5f) * 0.6f, 1f, 0f, -1) }
                    fx += P(o.x, o.y, c = 5)   // flash
                    repeat(n(7)) { val a = rf() * TAU; val sp = 60f + rf() * 160f; fx += P(o.x, o.y, vx = cos(a) * sp, vy = sin(a) * sp - 60f, r = 4f + rf() * 7f, a = rf() * TAU, spin = (rf() - 0.5f) * 8f, c = 6, seed = rnd.nextInt()) }
                }
                val born = mutableListOf<Crack>()
                for (c in cracks) {
                    c.age += dt
                    if (c.grow > 0 && c.pts.size < 22) {
                        val last = c.pts.last()
                        c.dir += (rf() - 0.5f) * 0.7f
                        val len = 5f + rf() * 9f
                        c.pts += Offset(last.x + cos(c.dir) * len, last.y + sin(c.dir) * len)
                        if (rf() < 0.14f && c.branchOf < 0) { born += Crack(mutableListOf(c.pts.last()), c.dir + (if (rnd.nextBoolean()) 0.9f else -0.9f), 1f, 0f, 1); fx += P(c.pts.last().x, c.pts.last().y, r = 5f + rf() * 6f, c = 4) }
                    } else c.grow = 0f
                }
                cracks += born
                cracks.removeAll { it.age > 8f }
                for (e in fx) { e.life += dt; if (e.c == 6) { e.vy += 420f * dt; e.x += e.vx * dt; e.y += e.vy * dt; e.a += e.spin * dt } }
                fx.removeAll { (it.c == 5 && it.life > 0.5f) || (it.c == 4 && it.life > 1.2f) || (it.c == 6 && (it.y > h + 20f || it.life > 3f)) }
            }
            else -> {}
        }
    }

    fun sparkleOnPile(dt: Float) {
        if (rf() < dt * 3f * mult) { val x = rf() * w; val p = pileAt(x); if (p > 6f) fx += P(x, h - p + 2f + rf() * p * 0.5f, r = 2f + rf() * 3f) }
        fx.forEach { it.life += dt }; fx.removeAll { it.life > 1.2f }
    }

    // ---------- draw ----------
    fun draw(d: DrawScope) = with(d) {
        when (t.effect) {
            Effect.Sheen -> drawChrome()
            Effect.Prism -> drawPrism()
            Effect.Dust -> drawDust()
            Effect.Stars -> drawSky()
            Effect.Snow -> drawSnow()
            Effect.Eyes -> drawHalloween()
            Effect.Sun -> drawSummer()
            Effect.Petals -> drawPetals()
            Effect.Leaves -> drawLeaves()
            Effect.Green -> drawNature()
            Effect.Grid -> drawCyber()
            Effect.Pixel -> drawPixel()
            Effect.Glints -> drawGold()
            Effect.Cracks -> drawCracks()
            else -> {}
        }
    }

    fun DrawScope.star4(o: Offset, r: Float, cc: Color, a: Float) {
        if (a <= 0.01f) return
        drawCircle(Brush.radialGradient(listOf(cc.copy(alpha = a * 0.45f), Color.Transparent), o, r * 1.2f), r * 1.2f, o)
        drawLine(cc.copy(alpha = a), Offset(o.x - r, o.y), Offset(o.x + r, o.y), 1.1f, cap = StrokeCap.Round)
        drawLine(cc.copy(alpha = a), Offset(o.x, o.y - r * 1.4f), Offset(o.x, o.y + r * 1.4f), 1.1f, cap = StrokeCap.Round)
        drawCircle(Color.White.copy(alpha = a), 1.5f, o)
    }

    fun DrawScope.glow(o: Offset, r: Float, cc: Color) = drawCircle(Brush.radialGradient(listOf(cc, Color.Transparent), o, r), r, o)

    /** A smooth line through the pile heights. */
    fun pileLine(): Path {
        val pts = pile.indices.map { i -> Offset(i / (pile.size - 1f) * w, h - pile[i]) }
        return Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) { val a = pts[i - 1]; val b = pts[i]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }
            lineTo(pts.last().x, pts.last().y)
        }
    }

    // graphite: slow liquid-chrome ribbons near the top and bottom, each with a soft body, a bright specular edge and a dark crease
    fun DrawScope.drawChrome() {
        val bands = listOf(Triple(0.07f, 1f, 0f), Triple(0.93f, -1f, 2.1f))
        bands.forEachIndexed { k, (yy, dir, ph) ->
            val path = Path(); val hi = Path()
            var x = -20f
            val amp = h * (if (k == 2) 0.02f else 0.045f)
            fun y(x: Float) = h * yy + amp * sin(x / w * 5.2f + time * 0.35f * dir + ph) + amp * 0.6f * sin(x / w * 11f - time * 0.22f + ph * 2f)
            path.moveTo(x, y(x)); hi.moveTo(x, y(x) - 2f)
            while (x < w + 20f) { x += 18f; path.lineTo(x, y(x)); hi.lineTo(x, y(x) - 2f) }
            val a = if (k == 2) 0.5f else 1f
            drawPath(path, c0.copy(alpha = 0.05f * a), style = Stroke(34f, cap = StrokeCap.Round))
            translate(0f, 4f) { drawPath(path, Color.Black.copy(alpha = 0.18f * a), style = Stroke(3f)) }
            drawPath(path, c0.copy(alpha = 0.16f * a), style = Stroke(7f))
            drawPath(hi, Color.White.copy(alpha = 0.6f * a), style = Stroke(0.8f))
            // a glint that runs along the ribbon's edge
            val gx = ((time * 0.08f + k * 0.5f) % 1f) * w
            star4(Offset(gx, y(gx) - 2f), 5f, Color.White, 0.8f)
        }
        // a specular sweep that crosses the screen every nine seconds, and a warm reflection in one corner
        val s = (time % 9f) / 9f
        val x = -w * 0.6f + s * w * 2.2f
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.07f), c1.copy(alpha = 0.05f), Color.Transparent), Offset(x - 260f, 0f), Offset(x + 260f, h)))
        glow(Offset(w * 0.9f, h * 0.04f), w * 0.6f, c1.copy(alpha = 0.08f))
        for (p in ps) if (p.c == 0 && p.z > 1f) drawCircle(Color.White.copy(alpha = p.a * 0.3f * (0.5f + 0.5f * sin(time * 2f + p.spin))), p.r * 0.7f, Offset(p.x, p.y))
    }

    // white: rainbow refraction streaks that slowly turn, and soft prism bokeh rising through the light
    fun DrawScope.drawPrism() {
        val spectrum = listOf(Color(0xFFFF8A8A), Color(0xFFFFD48A), Color(0xFFB4F0A0), Color(0xFF8AE0FF), Color(0xFFA9A2FF), Color(0xFFF0A0F0))
        for (k in 0 until 3) {
            val cx = w * (0.2f + 0.3f * k) + sin(time * 0.15f + k) * w * 0.1f
            val ang = -35f + k * 22f + sin(time * 0.1f + k * 2f) * 8f
            rotate(ang, Offset(cx, h * 0.5f)) {
                val bw = 70f + 30f * k
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent) + spectrum.map { it.copy(alpha = 0.10f) } + Color.Transparent, cx - bw, cx + bw), Offset(cx - bw, -h), Size(bw * 2, h * 3))
            }
        }
        for (p in ps) {
            val o = Offset(p.x, p.y); val cc = spectrum[p.c]
            drawCircle(Brush.radialGradient(listOf(cc.copy(alpha = p.a * 0.35f), cc.copy(alpha = p.a * 0.12f), Color.Transparent), o, p.r), p.r, o)
            drawCircle(Color.White.copy(alpha = p.a * 0.5f), p.r * 0.92f, o, style = Stroke(1f))
        }
        // caustic shimmer at the top
        for (i in 0 until 5) {
            val yy = h * 0.04f + i * 9f
            val path = Path().apply { moveTo(0f, yy); var x = 0f; while (x < w) { x += 16f; lineTo(x, yy + sin(x * 0.03f + time * 1.4f + i) * 6f) } }
            drawPath(path, Color.White.copy(alpha = 0.18f - i * 0.03f), style = Stroke(1.4f))
        }
    }

    // stone: two sunbeams through a high window, swaying slowly; dust motes light up when they drift into a beam
    fun DrawScope.drawDust() {
        val beams = listOf(Pair(w * 0.15f, 0.42f), Pair(w * 0.55f, 0.36f))
        beams.forEachIndexed { i, (x0, tilt) ->
            val sway = sin(time * 0.12f + i * 1.7f) * 0.05f
            val dx = h * (tilt + sway)
            val wTop = w * 0.12f; val wBot = w * 0.32f
            val path = Path().apply { moveTo(x0, 0f); lineTo(x0 + wTop, 0f); lineTo(x0 + wTop + dx + wBot - wTop, h); lineTo(x0 + dx, h); close() }
            val pulse = 0.8f + 0.2f * sin(time * 0.4f + i)
            drawPath(path, Brush.verticalGradient(listOf(Color(0xFFFFF4DC).copy(alpha = 0.20f * pulse), Color(0xFFFFE6B8).copy(alpha = 0.06f * pulse), Color.Transparent), 0f, h))
        }
        for (p in ps) {
            var lit = 0f
            beams.forEachIndexed { i, (x0, tilt) ->
                val dx = h * (tilt + sin(time * 0.12f + i * 1.7f) * 0.05f)
                val k = p.y / h
                val left = x0 + dx * k; val right = left + w * 0.12f + (w * 0.2f) * k
                if (p.x in left..right) lit = max(lit, 1f - k * 0.6f)
            }
            val o = Offset(p.x, p.y)
            val a = p.a * (0.25f + 0.75f * lit) * (0.7f + 0.3f * sin(time * 1.5f + p.spin))
            if (lit > 0.2f) glow(o, p.r * 4f, Color(0xFFFFF1D6).copy(alpha = a * 0.5f))
            drawCircle((if (lit > 0.2f) Color(0xFFFFF7E6) else col(p.c)).copy(alpha = a), p.r * (0.6f + 0.4f * p.z), o)
        }
    }

    // midnight: three depths of stars drifting with parallax, diffraction spikes on the bright ones, shooting stars and an aurora
    fun DrawScope.drawSky() {
        for (k in 0 until 2) {
            val base = h * (0.08f + k * 0.07f)
            var x = 0f
            while (x < w) {
                val yy = base + sin(x * 0.006f + time * 0.18f + k * 2f) * 34f + sin(x * 0.017f - time * 0.1f) * 14f
                val tall = 120f + 80f * (0.5f + 0.5f * sin(x * 0.01f + time * 0.3f + k))
                val cc = if (k == 0) Color(0xFF7CFFCB) else c1
                drawLine(Brush.verticalGradient(listOf(Color.Transparent, cc.copy(alpha = 0.07f), cc.copy(alpha = 0.16f), Color.Transparent), yy - tall, yy + 12f), Offset(x, yy - tall), Offset(x, yy + 12f), 7f)
                x += 6f
            }
        }
        for (p in ps) {
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(time * (0.8f + p.spin * 0.4f) + p.spin * 3f))
            val o = Offset(p.x, p.y); val cc = col(p.c)
            drawCircle(cc.copy(alpha = p.a * tw), p.r, o)
            if (p.r > 1.6f && p.z > 0.9f) {
                glow(o, p.r * 5f, cc.copy(alpha = 0.25f * tw))
                val L = p.r * 5f * tw
                drawLine(cc.copy(alpha = tw * 0.45f), Offset(o.x - L, o.y), Offset(o.x + L, o.y), 0.8f)
                drawLine(cc.copy(alpha = tw * 0.45f), Offset(o.x, o.y - L), Offset(o.x, o.y + L), 0.8f)
            }
        }
        for (s in fx) {
            val f = (1f - s.life / 1.1f).coerceIn(0f, 1f)
            val head = Offset(s.x, s.y); val len = 0.16f
            val tail = Offset(s.x - s.vx * len, s.y - s.vy * len)
            drawLine(Brush.linearGradient(listOf(Color.Transparent, col(s.c).copy(alpha = 0.6f * f), Color.White.copy(alpha = f)), tail, head), tail, head, s.r * 1.4f, cap = StrokeCap.Round)
            glow(head, 10f, Color.White.copy(alpha = 0.7f * f))
        }
    }

    fun DrawScope.drawSnow() {
        for (p in ps) if (p.c == 0) drawCircle(Color.White.copy(alpha = p.a * 0.7f), p.r, Offset(p.x, p.y))
        for (p in ps) if (p.c == 1) {
            val o = Offset(p.x, p.y)
            flakeGlow(p, p.r * 2.6f, p.a * 0.35f)
            drawCircle(Color.White.copy(alpha = p.a), p.r, o)
        }
        drawSnowDrift()
        for (p in ps) if (p.c == 2) { flakeGlow(p, p.r * 1.8f, p.a * 0.28f); drawCrystal(Offset(p.x, p.y), p.r, p.life, p.a) }
        drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), Offset(0f, 0f), w * 0.55f))
        drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent), Offset(w, 0f), w * 0.5f))
        val cap = Path().apply {
            moveTo(0f, 0f); lineTo(0f, 10f); var x = 0f
            while (x < w) { val k = (x / 41f).toInt(); val dip = 9f + (k * 7 % 5) * 2.2f; cubicTo(x + 10f, dip + 5f, x + 30f, dip + 5f, x + 41f, 8f); x += 41f }
            lineTo(w, 0f); close()
        }
        drawPath(cap, Brush.verticalGradient(listOf(Color.White, Color(0xFFE6EEF8)), 0f, 24f))
        drawPath(cap, Color(0x553E5A80), style = Stroke(0.8f))
    }

    /** Same as [glow] in white, with the flake's gradient kept: about 80 of them were built again on every frame. */
    fun DrawScope.flakeGlow(p: P, r: Float, a: Float) = translate(p.x, p.y) {
        drawCircle(p.brush(a) { Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), Offset.Zero, r) }, r, Offset.Zero)
    }

    fun DrawScope.drawSnowDrift() {
        val top = pile.maxOrNull() ?: 0f
        if (top < 0.5f) return
        val line = pileLine()
        val body = Path().apply { addPath(line); lineTo(w, h); lineTo(0f, h); close() }
        translate(0f, -3f) { drawPath(body, Color(0x2A1A2A44)) }
        drawPath(body, Brush.verticalGradient(listOf(Color.White, Color(0xFFF1F5FB), Color(0xFFC9D6E8), Color(0xFF9FB2CC)), h - top, h))
        for (i in 2 until pile.size - 2 step 3) {
            val dd = (pile[i - 2] + pile[i + 2]) / 2 - pile[i]
            if (dd > 1.5f) drawCircle(Color(0x223A6AA8), dd * 3f, Offset(i / (pile.size - 1f) * w, h - pile[i] + dd * 2.5f))
        }
        drawPath(line, Color.White, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(line, Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color.Transparent), h - top - 6f, h - top + 14f), style = Stroke(7f))
        for (g in fx) star4(Offset(g.x, g.y), g.r, Color(0xFFDDEBFF), sin(g.life / 1.2f * PI.toFloat()))
    }

    fun DrawScope.drawCrystal(o: Offset, r: Float, turn: Float, a: Float) {
        val c = Color.White.copy(alpha = a)
        for (k in 0 until 6) {
            val ang = turn * 0.4f + k * PI.toFloat() / 3
            val dx = cos(ang); val dy = sin(ang)
            drawLine(c, o, Offset(o.x + dx * r, o.y + dy * r), r * 0.12f, cap = StrokeCap.Round)
            for (f in listOf(0.45f, 0.72f)) {
                val b = Offset(o.x + dx * r * f, o.y + dy * r * f); val L = r * (0.95f - f) * 0.7f
                for (s2 in listOf(-1f, 1f)) { val ba = ang + s2 * 0.9f; drawLine(c, b, Offset(b.x + cos(ba) * L, b.y + sin(ba) * L), r * 0.08f, cap = StrokeCap.Round) }
            }
        }
        drawCircle(c, r * 0.14f, o)
    }

    // halloween: drifting ground fog, embers rising from the pumpkins, eyes that open in the dark, and bats that flap across
    fun DrawScope.drawHalloween() {
        for (k in 0 until 4) {
            val x = ((time * (12f + k * 6f) + k * w * 0.4f) % (w * 1.8f)) - w * 0.4f
            val y = h * (0.78f + 0.05f * k) + sin(time * 0.3f + k) * 12f
            val r = w * (0.45f + 0.1f * k)
            drawOval(Brush.radialGradient(listOf(Color(0xFF8A6BB0).copy(alpha = 0.16f), Color(0xFF5B3F7A).copy(alpha = 0.06f), Color.Transparent), Offset(x, y), r), Offset(x - r, y - r * 0.35f), Size(r * 2, r * 0.7f))
        }
        for (e in fx) if (e.c != 9) {
            val f = (0.5f + 0.5f * sin(time * 9f + e.spin * 5f))
            val o = Offset(e.x, e.y); val a = ((e.y / h) * 1.3f).coerceIn(0f, 1f)
            glow(o, e.r * 6f, c1.copy(alpha = 0.35f * f * a))
            drawCircle(Color(0xFFFFD08A).copy(alpha = (0.6f + 0.4f * f) * a), e.r, o)
        }
        for (p in ps) {
            val open = when { p.life < 0.6f -> p.life / 0.6f; p.life > 5f -> 0f; p.life > 4.4f -> (5f - p.life) / 0.6f; else -> if (((time * 10).toInt() + p.life.toInt()) % 41 == 0) 0.1f else 1f }.coerceIn(0f, 1f)
            if (open <= 0.02f) continue
            val cc = if (p.c == 0) c0 else c1
            val look = sin(time * 0.7f + p.x) * p.r * 0.35f
            for (dx in listOf(-p.r * 1.7f, p.r * 1.7f)) {
                val o = Offset(p.x + dx, p.y)
                glow(o, p.r * 4.5f, cc.copy(alpha = 0.45f * open))
                drawOval(cc.copy(alpha = 0.95f * open), Offset(o.x - p.r, o.y - p.r * open * 0.65f), Size(p.r * 2, p.r * 1.3f * open))
                drawOval(Color.Black.copy(alpha = 0.9f * open), Offset(o.x + look - p.r * 0.18f, o.y - p.r * open * 0.55f), Size(p.r * 0.36f, p.r * 1.1f * open))
            }
        }
        for (b in fx) if (b.c == 9) {
            val flap = sin(time * 16f + b.spin)
            val s = b.r; val dir = if (b.vx > 0) 1f else -1f
            translate(b.x, b.y) { scale(dir, 1f, Offset.Zero) {
                val wing = Path().apply {
                    moveTo(0f, 0f)
                    for (side in listOf(-1f, 1f)) {
                        moveTo(0f, 0f)
                        quadraticTo(side * s * 0.8f, -s * 0.9f * flap - s * 0.2f, side * s * 1.9f, -s * 0.5f * flap)
                        quadraticTo(side * s * 1.4f, s * 0.15f, side * s * 1.1f, s * 0.25f)
                        quadraticTo(side * s * 0.8f, s * 0.05f, side * s * 0.55f, s * 0.35f)
                        quadraticTo(side * s * 0.3f, s * 0.1f, 0f, s * 0.2f)
                    }
                }
                drawPath(wing, Color(0xFF0B0710).copy(alpha = 0.92f))
                drawOval(Color(0xFF0B0710), Offset(-s * 0.22f, -s * 0.25f), Size(s * 0.44f, s * 0.6f))
                drawCircle(c0.copy(alpha = 0.9f), s * 0.05f, Offset(s * 0.08f, -s * 0.12f))
            } }
        }
    }

    // summer: a caustic net of light rippling over the water, a sun with turning rays and a lens flare, sparkles and bubbles
    fun DrawScope.drawSummer() {
        val sun = Offset(w * 0.86f, h * 0.06f)
        glow(sun, w * 0.8f, c0.copy(alpha = 0.40f))
        rotate(time * 3f, sun) { for (i in 0 until 14) { val a = i * TAU / 14; drawLine(c0.copy(alpha = 0.08f + 0.04f * sin(time + i)), sun, Offset(sun.x + cos(a) * w * 1.2f, sun.y + sin(a) * w * 1.2f), 22f + 10f * (i % 3)) } }
        val axis = Offset(w * 0.5f, h * 0.5f) - sun
        listOf(0.35f to 22f, 0.6f to 10f, 0.85f to 34f, 1.15f to 16f).forEachIndexed { i, (k, r) ->
            val o = sun + axis * k * 2f
            drawCircle(listOf(c1, c0, Color.White, c1)[i].copy(alpha = 0.10f), r, o)
            drawCircle(Color.White.copy(alpha = 0.12f), r, o, style = Stroke(1f))
        }
        val top = h * 0.48f
        for (set in 0 until 2) for (j in 0 until 16) {
            val path = Path(); var first = true
            var s = 0f
            while (s <= 1.02f) {
                val x: Float; val y: Float
                if (set == 0) { x = s * w; y = top + j * (h - top) / 15f + sin(s * 9f + time * 1.1f + j) * 14f + sin(s * 23f - time * 1.7f) * 5f }
                else { y = top + s * (h - top); x = j * w / 15f + sin(s * 7f - time * 0.9f + j * 1.3f) * 16f + sin(s * 19f + time * 1.5f) * 6f }
                if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y)
                s += 0.04f
            }
            drawPath(path, Color.White.copy(alpha = 0.10f), style = Stroke(5f))
            drawPath(path, Color.White.copy(alpha = 0.22f), style = Stroke(1.4f))
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, c1.copy(alpha = 0.10f)), top - 60f, h), Offset(0f, top - 60f), Size(w, h - top + 60f))
        for (p in ps) {
            val o = Offset(p.x, p.y)
            drawCircle(Color.White.copy(alpha = 0.35f), p.r, o, style = Stroke(1f))
            drawCircle(Color.White.copy(alpha = 0.55f), p.r * 0.25f, Offset(o.x - p.r * 0.35f, o.y - p.r * 0.35f))
        }
        for (g in fx) star4(Offset(g.x, g.y), g.r, Color.White, sin(g.life / 0.9f * PI.toFloat()))
    }

    // spring: petals that flip over as they fall (3D flutter), in three depths, gusts, and a soft carpet of fallen petals
    fun DrawScope.petalShape(one: P, cc: Color, shade: Float) {
        val r = one.r
        val p = one.path ?: Path().apply {
            moveTo(0f, r)
            cubicTo(-r * 0.95f, r * 0.35f, -r * 0.7f, -r * 0.8f, -r * 0.12f, -r * 0.95f)
            lineTo(0f, -r * 0.7f); lineTo(r * 0.12f, -r * 0.95f)
            cubicTo(r * 0.7f, -r * 0.8f, r * 0.95f, r * 0.35f, 0f, r)
            close()
        }.also { one.path = it }
        drawPath(p, one.brush(cc.alpha) { Brush.verticalGradient(listOf(cc, cc.copy(red = min(1f, cc.red * 0.95f), green = cc.green * 0.82f, blue = cc.blue * 0.9f)), -r, r) })
        drawPath(p, Color.Black.copy(alpha = shade * 0.18f))
        drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, r * 0.8f), Offset(0f, -r * 0.4f), 0.8f)
    }

    fun DrawScope.drawPetals() {
        val pink = listOf(Color(0xFFFFC3D6), Color(0xFFFFDCE8), Color(0xFFF7A8C2))
        for (k in 0 until 6) {
            val o = Offset(w * ((k * 0.37f + time * 0.008f) % 1f), h * (0.15f + (k * 0.23f) % 0.7f))
            glow(o, 40f + k * 9f, pink[k % 3].copy(alpha = 0.10f))
        }
        val pileH = pile.maxOrNull() ?: 0f
        if (pileH > 0.5f) drawPath(Path().apply { addPath(pileLine()); lineTo(w, h); lineTo(0f, h); close() }, Brush.verticalGradient(listOf(pink[0].copy(alpha = 0.55f), pink[2].copy(alpha = 0.35f)), h - pileH, h))
        for (layer in listOf(0.55f, 1f, 1.6f)) for (p in ps) if (p.z == layer) {
            val flip = if (p.stuck) 0.85f else cos(p.life * (1.4f + p.spin * 0.3f))
            val a = if (p.stuck) (1f - ((p.life - 40f) / 20f)).coerceIn(0f, 1f) else 1f
            translate(p.x, p.y) { rotate(Math.toDegrees(p.a.toDouble()).toFloat(), Offset.Zero) { scale(0.15f + 0.85f * abs(flip), 1f, Offset.Zero) {
                petalShape(p, pink[p.c].copy(alpha = (if (layer > 1.2f) 0.75f else 0.92f) * a), if (flip < 0) 1f else 0f)
            } } }
        }
    }

    // autumn: real maple leaves in five colours, tumbling (flip + spin), gusts, a carpet building up, and warm light motes
    fun maplePath(r: Float): Path {
        val path = Path()
        val pts = 11
        for (i in 0..pts * 2) {
            val a = -PI.toFloat() / 2 + i * PI.toFloat() / pts
            val lobe = when (i % 4) { 0 -> 1f; 2 -> 0.78f; else -> 0.42f }
            val rr = r * lobe * (if (i in pts - 2..pts + 2) 0.55f else 1f)
            val x = cos(a) * rr; val y = sin(a) * rr
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    fun DrawScope.mapleShape(one: P, cc: Color) {
        val r = one.r
        val path = one.path ?: maplePath(r).also { one.path = it }
        drawPath(path, one.brush(cc.alpha) { Brush.radialGradient(listOf(cc.copy(red = min(1f, cc.red * 1.1f)), cc, cc.copy(red = cc.red * 0.75f, green = cc.green * 0.7f, blue = cc.blue * 0.7f)), Offset.Zero, r) })
        for (k in 0 until 5) { val a = -PI.toFloat() / 2 + (k - 2) * 0.62f; drawLine(Color.Black.copy(alpha = 0.18f), Offset(0f, r * 0.15f), Offset(cos(a) * r * 0.85f, sin(a) * r * 0.85f), 0.8f) }
        drawLine(cc.copy(red = cc.red * 0.6f, green = cc.green * 0.5f, blue = cc.blue * 0.4f), Offset(0f, r * 0.15f), Offset(0f, r * 0.95f), 1.4f)
    }

    fun DrawScope.drawLeaves() {
        val cols = listOf(c0, c1, c2, Color(0xFFC0392B), Color(0xFFE8B04A))
        glow(Offset(w * 0.2f, h * 0.05f), w * 0.9f, c1.copy(alpha = 0.10f))
        val pileH = pile.maxOrNull() ?: 0f
        if (pileH > 0.5f) drawPath(Path().apply { addPath(pileLine()); lineTo(w, h); lineTo(0f, h); close() }, Brush.verticalGradient(listOf(c2.copy(alpha = 0.55f), Color(0xFF3A1D10).copy(alpha = 0.55f)), h - pileH, h))
        for (layer in listOf(0.6f, 1f, 1.5f)) for (p in ps) if (p.z == layer) {
            val flip = if (p.stuck) 0.9f else cos(p.life * (1.1f + p.spin * 0.2f))
            val a = if (p.stuck) (1f - ((p.life - 40f) / 20f)).coerceIn(0f, 1f) else 1f
            translate(p.x, p.y) { rotate(Math.toDegrees(p.a.toDouble()).toFloat(), Offset.Zero) { scale(0.12f + 0.88f * abs(flip), 1f, Offset.Zero) {
                mapleShape(p, cols[p.c].copy(alpha = (if (layer > 1.2f) 0.8f else 0.95f) * a))
            } } }
        }
        for (m in fx) { val k = sin(m.life / 6f * PI.toFloat()); glow(Offset(m.x, m.y), m.r * 5f, c1.copy(alpha = 0.35f * k)); drawCircle(Color(0xFFFFE2A8).copy(alpha = 0.8f * k), m.r * 0.6f, Offset(m.x, m.y)) }
    }

    // nature: shafts of forest light, two layers of grass swaying in a wave, fireflies with glowing trails, seed fluff drifting down
    fun DrawScope.drawNature() {
        for (i in 0 until 3) {
            val x0 = w * (0.1f + i * 0.32f) + sin(time * 0.1f + i) * 20f
            drawPath(Path().apply { moveTo(x0, 0f); lineTo(x0 + 50f, 0f); lineTo(x0 + 180f, h * 0.8f); lineTo(x0 + 40f, h * 0.8f); close() },
                Brush.verticalGradient(listOf(Color(0xFFF4FFD8).copy(alpha = 0.14f), Color.Transparent), 0f, h * 0.8f))
        }
        for (layer in 0..1) {
            var x = -10f
            val dark = layer == 0
            while (x < w + 10f) {
                val seedv = sin(x * 12.9898f + layer * 78.233f) * 43758.547f
                val rr = seedv - floor(seedv)
                val hh = (if (dark) 70f else 44f) + rr * (if (dark) 60f else 46f)
                val sway = sin(time * 1.3f - x * 0.012f) * (if (dark) 10f else 14f) + sin(time * 2.7f + x) * 2f
                val base = Offset(x, h + 4f)
                val tip = Offset(x + sway, h - hh)
                val ctrl = Offset(x + sway * 0.3f, h - hh * 0.5f)
                val blade = Path().apply { moveTo(base.x - 3f, base.y); quadraticTo(ctrl.x - 1f, ctrl.y, tip.x, tip.y); quadraticTo(ctrl.x + 1f, ctrl.y, base.x + 3f, base.y); close() }
                drawPath(blade, Brush.verticalGradient(if (dark) listOf(c2.copy(alpha = 0.55f), c2.copy(alpha = 0.85f)) else listOf(c1.copy(alpha = 0.7f), c0.copy(alpha = 0.85f)), h - hh, h))
                x += if (dark) 7f else 9f
            }
        }
        for (p in ps) {
            val g = (0.5f + 0.5f * sin(time * 2.2f + p.spin * 5f)).pow(2)
            for (k in 1..5) { val tx = p.x - sin(time * 0.5f + p.spin) * 18f * k * 0.03f * 10f; drawCircle(Color(0xFFE9FF8A).copy(alpha = 0.06f * g * (6 - k) / 5f), p.r * 0.8f, Offset(tx - k * 3f, p.y + k * 1.5f)) }
            glow(Offset(p.x, p.y), 22f, Color(0xFFE5FF7A).copy(alpha = 0.55f * g))
            drawCircle(Color(0xFFFBFFD8).copy(alpha = 0.4f + 0.6f * g), p.r * 0.8f, Offset(p.x, p.y))
        }
        for (s in fx) {
            val o = Offset(s.x, s.y)
            for (k in 0 until 6) { val a = k * TAU / 6 + time; drawLine(Color.White.copy(alpha = 0.5f), o, Offset(o.x + cos(a) * s.r * 3f, o.y + sin(a) * s.r * 3f), 0.6f) }
            drawCircle(Color.White.copy(alpha = 0.8f), s.r * 0.5f, o)
        }
    }

    // cyber: a neon perspective grid that runs toward you, code rain with bright heads, scan lines and the odd glitch
    fun DrawScope.drawCyber() {
        val horizon = h * 0.64f
        glow(Offset(w / 2, horizon), w * 0.9f, c1.copy(alpha = 0.14f))
        drawLine(c1.copy(alpha = 0.7f), Offset(0f, horizon), Offset(w, horizon), 1.6f)
        drawLine(c1.copy(alpha = 0.18f), Offset(0f, horizon), Offset(w, horizon), 12f)
        val sp = 1f; val off = (time * 0.6f) % sp
        for (i in 0..18) {
            val z = i + 1 - off
            val yy = horizon + (h - horizon) / z   // perspective: rows bunch up toward the horizon
            if (yy > h || yy < horizon) continue
            val a = ((yy - horizon) / (h - horizon)).coerceIn(0f, 1f)
            drawLine(c0.copy(alpha = 0.10f * a), Offset(0f, yy), Offset(w, yy), 6f)
            drawLine(c0.copy(alpha = 0.55f * a), Offset(0f, yy), Offset(w, yy), 1f)
        }
        for (i in -14..14) {
            val bx = w / 2 + i * w * 0.16f
            drawLine(Brush.verticalGradient(listOf(c0.copy(alpha = 0f), c0.copy(alpha = 0.5f)), horizon, h), Offset(w / 2 + i * 16f, horizon), Offset(bx, h), 1f)
        }
        // code rain: each column is a string of tiny 3x5 glyphs, brightest at the falling head
        for (p in ps) {
            val cell = p.r * 1.3f
            val len = 14
            for (k in 0 until len) {
                val yy = p.y - k * cell
                if (yy < -cell || yy > horizon + 40f) continue
                val g = Random(p.seed + k * 31 + (p.life.toInt() + k) / 3)
                val a = (1f - k / len.toFloat()) * (if (yy > horizon) ((horizon + 40f - yy) / 40f) else 1f)
                val cc = if (k == 0) Color.White else c0
                val px = p.r / 4.2f
                for (gy in 0 until 5) for (gx in 0 until 3) if (g.nextFloat() < 0.55f) drawRect(cc.copy(alpha = a * (if (k == 0) 1f else 0.6f)), Offset(p.x + gx * px * 1.25f, yy + gy * px * 1.25f), Size(px, px))
                if (k == 0) glow(Offset(p.x + px * 2f, yy + px * 3f), cell * 1.2f, c0.copy(alpha = 0.5f))
            }
        }
        var yy = 0f; while (yy < h) { drawRect(Color.Black.copy(alpha = 0.10f), Offset(0f, yy), Size(w, 1.2f)); yy += 4f }
        val sy = (time * 160f) % (h + 200f) - 100f
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, c0.copy(alpha = 0.08f), Color.Transparent), sy - 60f, sy + 60f), Offset(0f, sy - 60f), Size(w, 120f))
        if (glitch > 0f) {
            val g = Random((time * 30).toInt())
            repeat(4) {
                val gy = g.nextFloat() * h; val gh = 4f + g.nextFloat() * 18f; val dx = (g.nextFloat() - 0.5f) * 40f
                drawRect(c1.copy(alpha = 0.22f), Offset(dx, gy), Size(w, gh))
                drawRect(c0.copy(alpha = 0.18f), Offset(-dx * 0.6f, gy + gh), Size(w, gh * 0.4f))
            }
        }
    }

    // retro: chunky 8-bit clouds drifting by, plus-shaped pixel twinkles, a slow rolling band and CRT scan lines
    fun DrawScope.drawPixel() {
        val clouds = listOf(
            listOf("..XXXX....", ".XXXXXX.X.", "XXXXXXXXXX", ".XXXXXXXX."),
            listOf("...XXX...", ".XXXXXXX.", "XXXXXXXXX"),
            listOf(".XX..XXX..", "XXXXXXXXXX", "XXXXXXXXXX", "..XXXXXX.."),
        )
        for (p in ps) if (p.c == 0) {
            val px = p.r * 2f; val shape = clouds[p.seed % clouds.size]
            val ox = (p.x / px).roundToInt() * px; val oy = (p.y / px).roundToInt() * px
            shape.forEachIndexed { r, row -> row.forEachIndexed { c, ch -> if (ch == 'X') {
                drawRect(c2.copy(alpha = 0.12f), Offset(ox + c * px + px * 0.5f, oy + r * px + px * 0.5f), Size(px, px))
                drawRect(Color.White.copy(alpha = 0.55f), Offset(ox + c * px, oy + r * px), Size(px, px))
            } } }
        }
        for (p in ps) if (p.c != 0) {
            val px = 3f * p.r + 2f
            val k = sin(p.life / 4f * PI.toFloat())
            val step = when { k > 0.75f -> 2; k > 0.35f -> 1; else -> 0 }
            val cc = (if (p.c == 1) c0 else c1).copy(alpha = 0.85f)
            val ox = (p.x / px).roundToInt() * px; val oy = (p.y / px).roundToInt() * px
            drawRect(cc, Offset(ox, oy), Size(px, px))
            for (s in 1..step) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) drawRect(cc.copy(alpha = 0.85f - s * 0.25f), Offset(ox + dx * s * px, oy + dy * s * px), Size(px, px))
        }
        val by = (time * 40f) % (h + 120f) - 60f
        drawRect(Color.White.copy(alpha = 0.05f), Offset(0f, by), Size(w, 50f))
        var yy = 0f; while (yy < h) { drawRect(Color.Black.copy(alpha = 0.035f), Offset(0f, yy), Size(w, 1.5f)); yy += 4f }
    }

    // luxury: gold dust floating up through a warm sweep, four-point flares, and gold leaf turning as it drifts down
    fun DrawScope.drawGold() {
        val s = (time % 11f) / 11f
        val x = -w * 0.6f + s * w * 2.2f
        drawRect(Brush.linearGradient(listOf(Color.Transparent, c0.copy(alpha = 0.07f), c1.copy(alpha = 0.10f), c0.copy(alpha = 0.07f), Color.Transparent), Offset(x - 300f, 0f), Offset(x + 300f, h)))
        glow(Offset(w * 0.5f, h * 1.02f), w * 0.9f, c1.copy(alpha = 0.10f))
        for (p in ps) {
            val tw = 0.5f + 0.5f * sin(time * 2f + p.spin * 4f)
            val o = Offset(p.x, p.y)
            if (p.z > 1.2f) glow(o, p.r * 5f, c0.copy(alpha = 0.25f * tw))
            drawCircle(col(p.c).copy(alpha = p.a * (0.5f + 0.5f * tw)), p.r * p.z * 0.8f, o)
        }
        for (e in fx) {
            if (e.c == 7) translate(e.x, e.y) { rotate(Math.toDegrees(e.a.toDouble()).toFloat(), Offset.Zero) { scale(0.2f + 0.8f * abs(cos(e.life * 2f)), 1f, Offset.Zero) {
                val r = e.r
                val leafP = Path().apply { moveTo(-r, -r * 0.6f); lineTo(r * 0.8f, -r); lineTo(r, r * 0.5f); lineTo(-r * 0.7f, r * 0.9f); close() }
                drawPath(leafP, Brush.linearGradient(listOf(Color(0xFFFFF1B8), c0, c1, Color(0xFF8C6A2E)), Offset(-r, -r), Offset(r, r)))
            } } }
            else {
                val k = sin(e.life / 1.6f * PI.toFloat())
                val o = Offset(e.x, e.y); val cc = if (e.c == 0) c0 else Color(0xFFFFF6DA)
                glow(o, e.r * 2.2f, cc.copy(alpha = 0.3f * k))
                rotate(45f * k, o) {
                    drawLine(cc.copy(alpha = k), Offset(o.x - e.r * 1.6f * k, o.y), Offset(o.x + e.r * 1.6f * k, o.y), 1.2f, cap = StrokeCap.Round)
                    drawLine(cc.copy(alpha = k), Offset(o.x, o.y - e.r * 1.6f * k), Offset(o.x, o.y + e.r * 1.6f * k), 1.2f, cap = StrokeCap.Round)
                }
                drawCircle(Color.White.copy(alpha = k), 1.6f, o)
            }
        }
    }

    // fracture: ice that takes an impact: a flash, cracks running out with a refracted double line, shards that fall, glints at the forks
    fun DrawScope.drawCracks() {
        for (e in fx) if (e.c == 5) { val k = 1f - e.life / 0.5f; glow(Offset(e.x, e.y), 160f * (1.2f - k), Color.White.copy(alpha = 0.5f * k)) }
        for (c in cracks) {
            val heal = ((c.age - 5f) / 3f).coerceIn(0f, 1f)
            val keep = (c.pts.size * (1f - heal)).roundToInt().coerceAtLeast(1)
            if (keep < 2) continue
            val path = c.line(keep)
            val a = 1f - heal
            drawPath(path, c0.copy(alpha = 0.08f * a), style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, c1.copy(alpha = 0.2f * a), style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, Color.White.copy(alpha = 0.85f * a), style = Stroke(0.6f, join = StrokeJoin.Round))
            translate(1.2f, 0.7f) { drawPath(path, c1.copy(alpha = 0.55f * a), style = Stroke(0.4f)) }
            translate(-0.7f, 1f) { drawPath(path, Color(0xFF8AD8FF).copy(alpha = 0.4f * a), style = Stroke(0.4f)) }
        }
        for (e in fx) when (e.c) {
            4 -> star4(Offset(e.x, e.y), e.r, Color.White, sin(e.life / 1.2f * PI.toFloat()))
            6 -> translate(e.x, e.y) { rotate(Math.toDegrees(e.a.toDouble()).toFloat(), Offset.Zero) {
                val g = Random(e.seed); val r = e.r
                val tri = Path().apply { moveTo(-r, -r * g.nextFloat()); lineTo(r * (0.4f + g.nextFloat() * 0.6f), -r); lineTo(r * g.nextFloat(), r); close() }
                val fade = (1f - e.life / 3f).coerceIn(0f, 1f)
                drawPath(tri, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f * fade), c0.copy(alpha = 0.35f * fade), c1.copy(alpha = 0.45f * fade)), Offset(-r, -r), Offset(r, r)))
                drawPath(tri, Color.White.copy(alpha = 0.8f * fade), style = Stroke(0.8f))
            } }
            else -> {}
        }
    }
}
