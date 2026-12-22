package app.avo.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.R
import app.avo.data.Prefs

val LocalAvo = staticCompositionLocalOf { THEMES[1] }
val LocalFx = staticCompositionLocalOf { true }
/** The theme's painted background, decoded once and shared by every screen. */
val LocalBackdrop = staticCompositionLocalOf<androidx.compose.ui.graphics.painter.Painter> { error("no backdrop") }

private val provider = GoogleFont.Provider("com.google.android.gms.fonts", "com.google.android.gms", R.array.com_google_android_gms_fonts_certs)
private fun gf(name: String) = FontFamily(
    Font(GoogleFont(name), provider, FontWeight.Light),
    Font(GoogleFont(name), provider, FontWeight.Normal),
    Font(GoogleFont(name), provider, FontWeight.SemiBold),
    Font(GoogleFont(name), provider, FontWeight.Medium),
    Font(GoogleFont(name), provider, FontWeight.Bold),
)
private val families = mutableMapOf<Face, FontFamily>()
fun Face.family(): FontFamily = families.getOrPut(this) {
    when (this) {
        // bundled (SIL OFL), so it works offline and without Google Play services
        Face.Pretendard -> FontFamily(
            androidx.compose.ui.text.font.Font(R.font.pretendard_extralight, FontWeight.ExtraLight), androidx.compose.ui.text.font.Font(R.font.pretendard_light, FontWeight.Light),
            androidx.compose.ui.text.font.Font(R.font.pretendard_regular, FontWeight.Normal), androidx.compose.ui.text.font.Font(R.font.pretendard_medium, FontWeight.Medium),
            androidx.compose.ui.text.font.Font(R.font.pretendard_semibold, FontWeight.SemiBold), androidx.compose.ui.text.font.Font(R.font.pretendard_semibold, FontWeight.Bold),
        )
        Face.Sans -> gf("IBM Plex Sans KR")
        Face.GowunBatang -> gf("Gowun Batang")
        Face.GowunDodum -> gf("Gowun Dodum")
        Face.Jua -> gf("Jua")
        Face.BlackHanSans -> gf("Black Han Sans")
        Face.DoHyeon -> gf("Do Hyeon")
        Face.NotoSerif -> gf("Noto Serif KR")
        // Galmuri11 (SIL OFL, quiple), bundled and subset to KS X 1001 Hangul + Latin: a pixel face that has Korean,
        // where DotGothic16 had none and Korean fell back to the system font beside pixel Latin
        Face.Galmuri -> FontFamily(
            androidx.compose.ui.text.font.Font(R.font.galmuri11_regular, FontWeight.Normal), androidx.compose.ui.text.font.Font(R.font.galmuri11_regular, FontWeight.Medium),
            androidx.compose.ui.text.font.Font(R.font.galmuri11_bold, FontWeight.SemiBold), androidx.compose.ui.text.font.Font(R.font.galmuri11_bold, FontWeight.Bold),
            androidx.compose.ui.text.font.Font(R.font.galmuri11_regular, FontWeight.Light), androidx.compose.ui.text.font.Font(R.font.galmuri11_regular, FontWeight.ExtraLight),
        )
    }
}
val Mono: FontFamily by lazy { gf("IBM Plex Mono") }
/** Display serif for short English lines ("intelligence, in motion."). */
val SerifItalic: FontFamily by lazy { FontFamily(
    androidx.compose.ui.text.font.Font(R.font.instrument_serif_italic, FontWeight.Normal, androidx.compose.ui.text.font.FontStyle.Italic),
    androidx.compose.ui.text.font.Font(R.font.instrument_serif_normal, FontWeight.Normal)) }

/** Corner language per theme: soft pills, cut corners (cyber), hard pixel steps (retro), bevelled facets (fracture), leaf corners (nature). */
fun AvoTheme.cardShape(): CornerBasedShape = shapeFor(rCard)
fun AvoTheme.ctlShape(): CornerBasedShape = shapeFor(rCtl)
fun AvoTheme.shapeFor(r: Int): CornerBasedShape = when (shape) {
    Shape.Round -> RoundedCornerShape(r.coerceAtMost(40).dp)
    Shape.Cut -> CutCornerShape(topStart = (r / 2).coerceAtLeast(6).dp, bottomEnd = (r / 2).coerceAtLeast(6).dp, topEnd = 0.dp, bottomStart = 0.dp)
    Shape.Pixel -> CutCornerShape(4.dp)
    Shape.Facet -> CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)
    Shape.Leaf -> RoundedCornerShape(topStart = r.coerceAtMost(28).dp, bottomEnd = r.coerceAtMost(28).dp, topEnd = 4.dp, bottomStart = 4.dp)
}

private fun studio(): AvoTheme {
    val base = themeById(Prefs.studioBase).takeIf { it.id != "studio" } ?: THEMES[0]
    val acc = Color(Prefs.studioAccent)
    val ink = if (acc.luminance() > 0.45f) Color(0xFF111111) else Color.White
    return base.copy(id = "studio", name = "스튜디오", group = "나만의", accent = acc, accentInk = ink,
        fx = listOf(acc, base.fx.getOrElse(1) { acc }, base.ink),
        rCtl = Prefs.studioRadius.coerceAtMost(999), rCard = (Prefs.studioRadius + 6).coerceAtMost(40),
        effect = runCatching { Effect.valueOf(Prefs.studioEffect) }.getOrDefault(Effect.None))
}
fun resolveTheme(id: String): AvoTheme = if (id == "studio") studio() else themeById(id)

/** The type scale in a theme's own face, scaled by the text-size setting. */
@Composable
fun avoType(t: AvoTheme, scale: Float): Typography {
    val fam = t.font.family()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // a pixel font is only crisp when one of its dots is a whole number of screen pixels (Galmuri11: 12 dots to the em)
    fun fit(sp: Float): Float {
        if (t.font != Face.Galmuri) return sp
        val dot = with(density) { 12f / 1.sp.toPx() }
        val n = Math.round(sp / dot - 0.1f).coerceAtLeast(1)
        return (if (n * dot < 10.5f) n + 1 else n) * dot
    }
    fun st(size: Int, w: FontWeight = FontWeight.Normal, lh: Float = 1.5f, ls: Float = 0f, br: LineBreak = LineBreak.Unspecified) = fit(size * scale).let {
        TextStyle(fontFamily = fam, fontSize = it.sp, fontWeight = w, lineHeight = (it * lh).sp, letterSpacing = if (t.font == Face.Galmuri) 0.sp else ls.sp, lineBreak = br) }
    // break between words, not inside them, and avoid a last line of one syllable
    val wrap = LineBreak(LineBreak.Strategy.HighQuality, LineBreak.Strictness.Default, LineBreak.WordBreak.Phrase)
    return Typography(
        displaySmall = st(32, FontWeight.Light, 1.18f, -0.6f),
        headlineSmall = st(24, FontWeight.Normal, 1.22f, -0.3f, LineBreak.Heading),
        titleLarge = st(20, FontWeight.SemiBold, 1.3f, -0.2f),
        titleMedium = st(16, FontWeight.Medium, 1.35f),
        titleSmall = st(14, FontWeight.Medium, 1.35f),
        bodyLarge = st(16, lh = 1.6f), bodyMedium = st(14, lh = 1.55f, br = wrap), bodySmall = st(12, lh = 1.5f, br = wrap),
        labelLarge = st(14, FontWeight.Medium, 1.2f), labelMedium = st(12, FontWeight.Medium, 1.2f), labelSmall = st(11, FontWeight.Medium, 1.2f, 0.3f),
    )
}

@Composable
fun AvoThemeHost(content: @Composable () -> Unit) {
    val id by Prefs.theme.collectAsStateWithLifecycle()
    val rev by Prefs.studioRev.collectAsStateWithLifecycle()
    val fxOn by Prefs.effects.collectAsStateWithLifecycle()
    val reduce by Prefs.reduceMotion.collectAsStateWithLifecycle()
    val scale by Prefs.textScale.collectAsStateWithLifecycle()
    val t = remember(id, rev) { resolveTheme(id) }
    val scheme = if (t.dark) darkColorScheme(
        primary = t.pri, onPrimary = t.priInk, secondary = t.accent, onSecondary = t.accentInk, background = t.paper, onBackground = t.ink,
        surface = t.paper2, onSurface = t.ink, surfaceVariant = t.paper3, onSurfaceVariant = t.ink2, outline = t.rule2, outlineVariant = t.rule,
        error = t.err, onError = t.errInk, surfaceContainer = t.paper2, surfaceContainerHigh = t.paper3, surfaceContainerHighest = t.paper3,
        surfaceContainerLow = t.paper2, surfaceContainerLowest = t.paper, scrim = t.scrim,
    ) else lightColorScheme(
        primary = t.pri, onPrimary = t.priInk, secondary = t.accent, onSecondary = t.accentInk, background = t.paper, onBackground = t.ink,
        surface = t.paper2, onSurface = t.ink, surfaceVariant = t.paper3, onSurfaceVariant = t.ink2, outline = t.rule2, outlineVariant = t.rule,
        error = t.err, onError = t.errInk, surfaceContainer = t.paper2, surfaceContainerHigh = t.paper3, surfaceContainerHighest = t.paper3,
        surfaceContainerLow = t.paper2, surfaceContainerLowest = t.paper, scrim = t.scrim,
    )
    // the clock and battery follow the app's theme, not the phone's: dark icons on the graphite photo were invisible
    val view = androidx.compose.ui.platform.LocalView.current
    SideEffect { (view.context as? android.app.Activity)?.window?.let { w ->
        androidx.core.view.WindowCompat.getInsetsController(w, view).run { isAppearanceLightStatusBars = !t.dark; isAppearanceLightNavigationBars = !t.dark }
    } }
    val type = avoType(t, scale)
    val bgRes = t.look().bg
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val backdrop = remember(bgRes) {
        val opts = android.graphics.BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
        androidx.compose.ui.graphics.painter.BitmapPainter(android.graphics.BitmapFactory.decodeResource(ctx.resources, bgRes, opts).asImageBitmap())
    }
    CompositionLocalProvider(LocalAvo provides t, LocalFx provides (fxOn && !reduce), LocalBackdrop provides backdrop) {
        MaterialTheme(colorScheme = scheme, typography = type,
            shapes = Shapes(small = t.ctlShape(), medium = t.cardShape(), large = t.cardShape(), extraLarge = t.cardShape()),
            content = content)
    }
}

val avo: AvoTheme @Composable get() = LocalAvo.current
