package app.reelbox

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* Where the navigation lives: this is what makes the designs structurally different */
enum class Nav { Bar, Expressive, Minimal, Tabs, Rail, Header, Floating }
enum class Browse { Grid, Captioned, Table }

class Design(
    val id: String, val name: String, val note: String,
    val nav: Nav, val browse: Browse, val mono: Boolean = false, val expressive: Boolean = false,
    val shapes: Shapes, val typography: Typography,
    val scheme: (Boolean) -> ColorScheme,
)

private fun corners(a: Int, b: Int, c: Int, d: Int, e: Int) = Shapes(
    extraSmall = RoundedCornerShape(a.dp), small = RoundedCornerShape(b.dp), medium = RoundedCornerShape(c.dp),
    large = RoundedCornerShape(d.dp), extraLarge = RoundedCornerShape(e.dp))

private fun type(heading: FontFamily?, body: FontFamily?, light: Boolean = false, tracking: Double = 0.0): Typography {
    val t = Typography()
    val weight = if (light) FontWeight.Light else FontWeight.Normal
    fun TextStyleHead(s: androidx.compose.ui.text.TextStyle) = s.copy(fontFamily = heading, fontWeight = weight, letterSpacing = tracking.sp)
    fun TextStyleBody(s: androidx.compose.ui.text.TextStyle) = s.copy(fontFamily = body)
    return t.copy(
        headlineLarge = TextStyleHead(t.headlineLarge), headlineMedium = TextStyleHead(t.headlineMedium), headlineSmall = TextStyleHead(t.headlineSmall),
        titleLarge = TextStyleHead(t.titleLarge), titleMedium = TextStyleBody(t.titleMedium), titleSmall = TextStyleBody(t.titleSmall),
        bodyLarge = TextStyleBody(t.bodyLarge), bodyMedium = TextStyleBody(t.bodyMedium), bodySmall = TextStyleBody(t.bodySmall),
        labelLarge = TextStyleBody(t.labelLarge), labelMedium = TextStyleBody(t.labelMedium), labelSmall = TextStyleBody(t.labelSmall))
}

private fun palette(dark: Boolean, bg: Long, bgLight: Long, surface: Long, surfaceLight: Long, accent: Long, accentLight: Long, ink: Long, inkLight: Long, line: Long, lineLight: Long): ColorScheme {
    val a = Color(if (dark) accent else accentLight)
    val back = Color(if (dark) bg else bgLight)
    val card = Color(if (dark) surface else surfaceLight)
    val text = Color(if (dark) ink else inkLight)
    val outline = Color(if (dark) line else lineLight)
    val on = if (dark) Color.Black else Color.White
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = a, onPrimary = if (a.luminance() > .5f) Color.Black else Color.White, secondaryContainer = a.copy(alpha = .2f), onSecondaryContainer = text,
        background = back, surface = back, onSurface = text, onBackground = text, onSurfaceVariant = text.copy(alpha = .65f),
        surfaceContainer = card, surfaceContainerLow = card, surfaceContainerHigh = card, surfaceContainerHighest = card, surfaceContainerLowest = back,
        outline = outline, outlineVariant = outline.copy(alpha = .6f), inverseSurface = text, inverseOnSurface = on)
}

private fun Color.luminance() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

val DESIGNS = listOf(
    Design("m3", "Material 3", "Google's current system. Dynamic color, tonal surfaces and a bottom navigation bar.", Nav.Bar, Browse.Grid,
        shapes = Shapes(), typography = Typography(), scheme = { if (it) darkColorScheme() else lightColorScheme() }),
    Design("expressive", "Material 3 Expressive", "Google's newest look. Bolder shapes, emphasized type, springy motion and a short navigation bar.", Nav.Expressive, Browse.Grid, expressive = true,
        shapes = Shapes(extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp), largeIncreased = RoundedCornerShape(32.dp)),
        typography = Typography().let { t ->
            t.copy(headlineLarge = t.headlineLargeEmphasized, headlineMedium = t.headlineMediumEmphasized, headlineSmall = t.headlineSmallEmphasized,
                titleLarge = t.titleLargeEmphasized, titleMedium = t.titleMediumEmphasized, labelLarge = t.labelLargeEmphasized)
        },
        scheme = { if (it) darkColorScheme() else expressiveLightColorScheme() }),
    Design("swiss", "Swiss Editorial", "Type first. Serif headings, square edges, text tabs on top and captioned columns.", Nav.Tabs, Browse.Captioned,
        shapes = corners(0, 0, 0, 0, 0), typography = type(FontFamily.Serif, FontFamily.SansSerif, light = true, tracking = -0.2),
        scheme = { palette(it, 0xFF111111, 0xFFF6F4EF, 0xFF1A1A1A, 0xFFFFFFFF, 0xFFFF4A3D, 0xFFD6281C, 0xFFF4F4F2, 0xFF111111, 0xFF3A3A3A, 0xFFD8D4CB) }),
    Design("fluent", "Fluent 2", "Microsoft's productivity style. Side rail on wide screens, line-indicator bar on phones, list browsing.", Nav.Rail, Browse.Table,
        shapes = corners(2, 4, 6, 8, 12), typography = type(FontFamily.SansSerif, FontFamily.SansSerif),
        scheme = { palette(it, 0xFF1F1F1F, 0xFFF3F3F3, 0xFF292929, 0xFFFFFFFF, 0xFF479EF5, 0xFF0F6CBD, 0xFFFFFFFF, 0xFF242424, 0xFF424242, 0xFFD1D1D1) }),
    Design("geist", "Geist", "Developer minimal. Monochrome, hairline borders, segmented top tabs and a table with monospace data.", Nav.Tabs, Browse.Table, mono = true,
        shapes = corners(4, 6, 8, 10, 12), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, tracking = -0.3),
        scheme = { palette(it, 0xFF000000, 0xFFFFFFFF, 0xFF0A0A0A, 0xFFFAFAFA, 0xFFEDEDED, 0xFF171717, 0xFFEDEDED, 0xFF171717, 0xFF2E2E2E, 0xFFEAEAEA) }),
    Design("carbon", "Carbon", "IBM's enterprise system. Header with tab bar, square corners, table with clear data hierarchy.", Nav.Header, Browse.Table,
        shapes = corners(0, 0, 0, 0, 0), typography = type(FontFamily.SansSerif, FontFamily.SansSerif),
        scheme = { palette(it, 0xFF161616, 0xFFF4F4F4, 0xFF262626, 0xFFFFFFFF, 0xFF4589FF, 0xFF0F62FE, 0xFFF4F4F4, 0xFF161616, 0xFF525252, 0xFFC6C6C6) }),
    Design("cupertino", "Cupertino", "Calm and rounded. A floating tab bar over the content and soft, generous shapes.", Nav.Floating, Browse.Grid,
        shapes = corners(8, 12, 16, 22, 28), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, tracking = -0.1),
        scheme = { palette(it, 0xFF000000, 0xFFF2F2F7, 0xFF1C1C1E, 0xFFFFFFFF, 0xFF0A84FF, 0xFF007AFF, 0xFFFFFFFF, 0xFF000000, 0xFF38383A, 0xFFC6C6C8) }),
    Design("noir", "Noir", "Deep charcoal, grayscale, hairlines and an icon-only bar. Nothing competes with the video.", Nav.Minimal, Browse.Grid,
        shapes = corners(4, 6, 8, 12, 16), typography = type(FontFamily.SansSerif, FontFamily.SansSerif, light = true, tracking = 0.2),
        scheme = { palette(it, 0xFF0B0B0C, 0xFFEFEFEF, 0xFF151516, 0xFFFFFFFF, 0xFFD6D6D6, 0xFF2B2B2B, 0xFFE8E8E8, 0xFF161616, 0xFF2A2A2C, 0xFFD0D0D0) }),
)

fun designOf(id: String) = DESIGNS.find { it.id == id } ?: DESIGNS.first()
