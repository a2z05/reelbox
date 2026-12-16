package app.reelbox

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* Where the navigation lives and how the feed is composed: what makes the designs structurally different */
enum class Nav { Bar, Toolbar, Minimal, Tabs, Rail, Header, Floating, TikTok, IconBar, Dock }
enum class Browse { Grid, Table }
enum class FeedStyle { Standard, TikTok, Instagram }

class Design(
    val id: String, val name: String, val note: String, val nav: Nav, val browse: Browse,
    val mono: Boolean = false, val expressive: Boolean = false, val feed: FeedStyle = FeedStyle.Standard,
    val like: Color = Color(0xFFFF4867), val gap: Dp = 4.dp, val dots: Boolean = false,
    val shapes: Shapes, val typography: Typography, val scheme: (Boolean) -> ColorScheme,
)

val LocalDesign = compositionLocalOf { DESIGNS.first() }

private fun corners(a: Int, b: Int, c: Int, d: Int, e: Int) = Shapes(
    extraSmall = RoundedCornerShape(a.dp), small = RoundedCornerShape(b.dp), medium = RoundedCornerShape(c.dp),
    large = RoundedCornerShape(d.dp), extraLarge = RoundedCornerShape(e.dp))

private fun type(heading: FontFamily?, body: FontFamily?, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0, monoLabels: Boolean = false): Typography {
    val t = Typography()
    fun head(s: TextStyle) = s.copy(fontFamily = heading, fontWeight = weight, letterSpacing = tracking.sp)
    fun text(s: TextStyle) = s.copy(fontFamily = body)
    fun label(s: TextStyle) = s.copy(fontFamily = if (monoLabels) FontFamily.Monospace else body)
    return t.copy(
        headlineLarge = head(t.headlineLarge), headlineMedium = head(t.headlineMedium), headlineSmall = head(t.headlineSmall),
        titleLarge = head(t.titleLarge), titleMedium = text(t.titleMedium), titleSmall = text(t.titleSmall),
        bodyLarge = text(t.bodyLarge), bodyMedium = text(t.bodyMedium), bodySmall = text(t.bodySmall),
        labelLarge = label(t.labelLarge), labelMedium = label(t.labelMedium), labelSmall = label(t.labelSmall))
}

private val DOT = FontFamily(Font(R.font.doto_bold, FontWeight.Bold))

private fun Color.bright() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private fun palette(dark: Boolean, bg: Long, bgLight: Long, surface: Long, surfaceLight: Long, accent: Long, accentLight: Long, ink: Long, inkLight: Long, line: Long, lineLight: Long): ColorScheme {
    val a = Color(if (dark) accent else accentLight)
    val back = Color(if (dark) bg else bgLight)
    val card = Color(if (dark) surface else surfaceLight)
    val text = Color(if (dark) ink else inkLight)
    val outline = Color(if (dark) line else lineLight)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val onAccent = if (a.bright() > .5f) Color.Black else Color.White
    return base.copy(
        primary = a, onPrimary = onAccent,
        primaryContainer = a.copy(alpha = .22f), onPrimaryContainer = text,
        secondary = a.copy(alpha = .8f), onSecondary = onAccent, onSecondaryContainer = text,
        secondaryContainer = a.copy(alpha = .2f),
        tertiary = a.copy(alpha = .9f), onTertiary = onAccent,
        background = back, onBackground = text,
        surface = back, onSurface = text, onSurfaceVariant = text.copy(alpha = .68f), surfaceVariant = card, surfaceTint = a,
        surfaceContainer = card, surfaceContainerLow = card, surfaceContainerHigh = card, surfaceContainerHighest = card, surfaceContainerLowest = back,
        surfaceDim = back, surfaceBright = card,
        outline = outline, outlineVariant = outline.copy(alpha = .6f),
        inverseSurface = text, inverseOnSurface = if (dark) Color.Black else Color.White, inversePrimary = a, scrim = Color.Black)
}

val DESIGNS = listOf(
    Design("m3", "Material 3", "Google's system. Dynamic color, tonal cards, a bottom navigation bar and a floating add button.", Nav.Bar, Browse.Grid,
        shapes = Shapes(), typography = Typography(), scheme = { if (it) darkColorScheme() else lightColorScheme() }),
    Design("expressive", "Material 3 Expressive", "Bolder shapes, emphasized type, springy motion, a floating toolbar and a wavy progress line.", Nav.Toolbar, Browse.Grid, expressive = true,
        shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp), largeIncreased = RoundedCornerShape(32.dp)),
        typography = Typography().let { t ->
            t.copy(headlineLarge = t.headlineLargeEmphasized, headlineMedium = t.headlineMediumEmphasized, headlineSmall = t.headlineSmallEmphasized,
                titleLarge = t.titleLargeEmphasized, titleMedium = t.titleMediumEmphasized, labelLarge = t.labelLargeEmphasized)
        },
        scheme = { if (it) darkColorScheme() else expressiveLightColorScheme() }),
    Design("tiktok", "TikTok style", "Black stage, text-only tabs with a center plus, bold For you tabs and a caption over the video.", Nav.TikTok, Browse.Grid,
        feed = FeedStyle.TikTok, like = Color(0xFFFE2C55), gap = 2.dp,
        shapes = corners(2, 4, 6, 8, 12), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, FontWeight.Bold),
        scheme = { palette(it, 0xFF000000, 0xFFFFFFFF, 0xFF161823, 0xFFF1F1F2, 0xFFFE2C55, 0xFFFE2C55, 0xFFFFFFFF, 0xFF161823, 0xFF2F2F2F, 0xFFE3E3E4) }),
    Design("instagram", "Instagram style", "Icon-only bar, a Reels title with a dropdown and a plus on top, hairline grids.", Nav.IconBar, Browse.Grid,
        feed = FeedStyle.Instagram, like = Color(0xFFFF3040), gap = 1.dp,
        shapes = corners(0, 0, 4, 8, 12), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, FontWeight.SemiBold),
        scheme = { palette(it, 0xFF000000, 0xFFFFFFFF, 0xFF121212, 0xFFFAFAFA, 0xFF0095F6, 0xFF0095F6, 0xFFF5F5F5, 0xFF000000, 0xFF262626, 0xFFDBDBDB) }),
    Design("fluent", "Fluent 2", "Microsoft's productivity style. Tab bar with filled and outlined icons, bordered cards and list browsing.", Nav.Rail, Browse.Table,
        shapes = corners(2, 4, 8, 8, 12), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, FontWeight.SemiBold),
        scheme = { palette(it, 0xFF1F1F1F, 0xFFF5F5F5, 0xFF292929, 0xFFFFFFFF, 0xFF479EF5, 0xFF0F6CBD, 0xFFFFFFFF, 0xFF242424, 0xFF424242, 0xFFE0E0E0) }),
    Design("geist", "Geist", "Developer minimal. Monochrome, hairline borders, monospace labels, segmented top tabs and a data table.", Nav.Tabs, Browse.Table, mono = true,
        shapes = corners(4, 6, 8, 10, 12), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, tracking = -0.3, monoLabels = true),
        scheme = { palette(it, 0xFF000000, 0xFFFFFFFF, 0xFF0A0A0A, 0xFFFAFAFA, 0xFFEDEDED, 0xFF171717, 0xFFEDEDED, 0xFF171717, 0xFF2E2E2E, 0xFFEAEAEA) }),
    Design("carbon", "Carbon", "IBM's enterprise system. Dark header tabs, square corners, mono labels and a clear data table.", Nav.Header, Browse.Table,
        shapes = corners(0, 0, 0, 0, 0), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, monoLabels = true),
        scheme = { palette(it, 0xFF161616, 0xFFF4F4F4, 0xFF262626, 0xFFFFFFFF, 0xFF4589FF, 0xFF0F62FE, 0xFFF4F4F4, 0xFF161616, 0xFF525252, 0xFFC6C6C6) }),
    Design("cupertino", "Cupertino", "Calm and rounded. A floating tab bar over the content, soft shapes and a circular add button.", Nav.Floating, Browse.Grid,
        shapes = corners(8, 12, 16, 22, 28), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, tracking = -0.1),
        scheme = { palette(it, 0xFF000000, 0xFFF2F2F7, 0xFF1C1C1E, 0xFFFFFFFF, 0xFF0A84FF, 0xFF007AFF, 0xFFFFFFFF, 0xFF000000, 0xFF38383A, 0xFFC6C6C8) }),
    Design("noir", "Noir", "Deep charcoal, grayscale, hairlines and an icon-only bar. Nothing competes with the video.", Nav.Minimal, Browse.Grid,
        shapes = corners(4, 6, 8, 12, 16), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, FontWeight.Light, 0.2),
        scheme = { palette(it, 0xFF0B0B0C, 0xFFEFEFEF, 0xFF151516, 0xFFFFFFFF, 0xFFD6D6D6, 0xFF2B2B2B, 0xFFE8E8E8, 0xFF161616, 0xFF2A2A2C, 0xFFD0D0D0) }),
    Design("nothing", "Nothing", "Pure black and white, dot-matrix type, a dotted background and a round dock with an add button.", Nav.Dock, Browse.Grid,
        like = Color(0xFFD71921), dots = true,
        shapes = corners(12, 16, 20, 24, 28), typography = type(DOT, FontFamily.Monospace, FontWeight.Bold),
        scheme = { palette(it, 0xFF000000, 0xFFF2F2F0, 0xFF0E0E0E, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFF3A3A3A, 0xFFBDBDBD) }),
)

fun designOf(id: String) = DESIGNS.find { it.id == id } ?: DESIGNS.first()

/* Every shell gets a floating add button except TikTok (own centre plus) and Nothing (dock button) */
val Design.fab: Boolean get() = nav != Nav.TikTok && nav != Nav.Dock
