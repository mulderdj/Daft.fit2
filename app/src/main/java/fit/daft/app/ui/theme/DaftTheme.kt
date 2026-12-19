package fit.daft.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fit.daft.app.R
import fit.daft.app.data.DaftPalette
import fit.daft.app.data.ShadeStyle
import fit.daft.app.data.ThemeMode
import fit.daft.app.domain.PowerZone

val LexendDecaFamily = FontFamily(
    Font(R.font.lexend_deca, FontWeight.Light),
    Font(R.font.lexend_deca, FontWeight.Normal),
    Font(R.font.lexend_deca, FontWeight.Medium),
    Font(R.font.lexend_deca, FontWeight.SemiBold),
    Font(R.font.lexend_deca, FontWeight.Bold),
)

val BarlowCondensedFamily = FontFamily(
    Font(R.font.barlow_condensed, FontWeight.SemiBold),
    Font(R.font.barlow_condensed, FontWeight.Bold),
    Font(R.font.barlow_condensed, FontWeight.ExtraBold),
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono, FontWeight.Bold),
)

@Immutable
data class DaftExtendedColors(
    // Core stepped flat-shade surfaces (zero gradients / zero blur)
    val bg: Color,          // --bg-canvas
    val surface: Color,     // --bg-surface (cards)
    val surface2: Color,    // legacy alias -> recessed / secondary flat well
    val recessed: Color,    // --bg-recessed (plot wells, filter rail)
    val elevated: Color,    // --bg-elevated (card headers, action footers)
    val line: Color,        // --border-subtle (1px hairline dividers)
    val borderStrong: Color,// --border-strong (1.5px borders in Hard Shade)
    val shadowColor: Color, // --shadow-color (0px-blur crisp offset shadow)

    // Ink hierarchy
    val ink: Color,         // --ink-strong
    val inkBody: Color,     // --ink-body
    val muted: Color,       // --ink-muted
    val inkInverse: Color,  // --ink-inverse

    // Brand & semantic flat accents
    val accent: Color,      // --accent (Vermilion #E84A27 / #FF5A36)
    val onAccent: Color,    // --on-accent
    val good: Color,
    val warn: Color,
    val danger: Color,
    val hr: Color,
    val cadence: Color,
    val wbal: Color,
    val zoneColors: List<Color>,
    val onZone: Color,

    // Stepped flat chart fills
    val chartGrid: Color,
    val chartPolyTop: Color,
    val chartPolyMid: Color,
    val chartPolyBase: Color,
    val chartBarIdle: Color,
) {
    fun zoneColor(zone: PowerZone): Color = zoneColors[zone.index.coerceIn(0, zoneColors.lastIndex)]
}

val LocalDaftColors = staticCompositionLocalOf {
    daftColorsFor(ThemeMode.LIGHT, DaftPalette.DAFT)
}

val LocalShadeStyle = staticCompositionLocalOf {
    ShadeStyle.SWISS
}

fun daftColorsFor(mode: ThemeMode, palette: DaftPalette): DaftExtendedColors {
    val isDark = mode == ThemeMode.DARK
    val isOutdoor = mode == ThemeMode.OUTDOOR

    // Flat semantic zone bands (Z1..Z7) matching TRAC flat-shade spec
    val darkZones = listOf(
        Color(0xFF475569), // Z1 Recovery
        Color(0xFF3B82F6), // Z2 Endurance
        Color(0xFF10B981), // Z3 Tempo
        Color(0xFFF59E0B), // Z4 Threshold / Sweet Spot
        Color(0xFFFF5A36), // Z5 VO2 / Peak Vermilion
        Color(0xFFEF4444), // Z6 Anaerobic
        Color(0xFFA855F7), // Z7 Neuromuscular
    )
    val lightZones = listOf(
        Color(0xFF94A3B8), // Z1 Recovery
        Color(0xFF3B82F6), // Z2 Endurance
        Color(0xFF10B981), // Z3 Tempo
        Color(0xFFF59E0B), // Z4 Threshold / Sweet Spot
        Color(0xFFE84A27), // Z5 VO2 / Peak Vermilion
        Color(0xFFDC2626), // Z6 Anaerobic
        Color(0xFF9333EA), // Z7 Neuromuscular
    )

    if (isDark) {
        // Dark Mode: Stepped Luminance (Closer = Lighter)
        val accentDark = when (palette) {
            DaftPalette.DAFT -> Color(0xFFFF5A36)    // TRAC Vermilion
            DaftPalette.SLATE -> Color(0xFF4C9AFF)   // Cobalt
            DaftPalette.CARBON -> Color(0xFFC8FF2E)  // Carbon Volt
            DaftPalette.FOREST -> Color(0xFF10B981)  // Alpine Emerald
            DaftPalette.CRIMSON -> Color(0xFFFF4D6D) // Velodrome Crimson
        }
        val onAccentDark = Color(0xFF0C0F14)

        return DaftExtendedColors(
            bg = Color(0xFF0C0F14),
            surface = Color(0xFF151A22),
            surface2 = Color(0xFF1E2530),
            recessed = Color(0xFF090B0F),
            elevated = Color(0xFF1E2530),
            line = Color(0xFF27303F),
            borderStrong = Color(0xFF4F5D75),
            shadowColor = Color(0xFF000000),
            ink = Color(0xFFF2F5F8),
            inkBody = Color(0xFFB6C0CE),
            muted = Color(0xFF768396),
            inkInverse = Color(0xFF0C0F14),
            accent = accentDark,
            onAccent = onAccentDark,
            good = Color(0xFF10B981),
            warn = Color(0xFFF59E0B),
            danger = Color(0xFFEF4444),
            hr = Color(0xFFFF5A36),
            cadence = Color(0xFF3B82F6),
            wbal = Color(0xFF22D3EE),
            zoneColors = darkZones,
            onZone = Color(0xFF0C0F14),
            chartGrid = Color(0xFF222A37),
            chartPolyTop = Color(0xFF384457),
            chartPolyMid = Color(0xFF273140),
            chartPolyBase = Color(0xFF1B222D),
            chartBarIdle = Color(0xFF2D3748),
        )
    }

    // Light Mode (default TRAC Swiss Tonal / Hard Shade) & Outdoor High-Contrast
    val accentLight = when (palette) {
        DaftPalette.DAFT -> if (isOutdoor) Color(0xFFC93818) else Color(0xFFE84A27) // TRAC Vermilion
        DaftPalette.SLATE -> if (isOutdoor) Color(0xFF1D4ED8) else Color(0xFF2563EB)
        DaftPalette.CARBON -> if (isOutdoor) Color(0xFF2D6301) else Color(0xFF3F7D08)
        DaftPalette.FOREST -> if (isOutdoor) Color(0xFF047857) else Color(0xFF059669)
        DaftPalette.CRIMSON -> if (isOutdoor) Color(0xFFBE123C) else Color(0xFFE11D48)
    }

    return DaftExtendedColors(
        bg = if (isOutdoor) Color(0xFFFFFFFF) else Color(0xFFEFF1F4),
        surface = Color(0xFFFFFFFF),
        surface2 = if (isOutdoor) Color(0xFFEAECEF) else Color(0xFFE4E7EC),
        recessed = if (isOutdoor) Color(0xFFE2E5EB) else Color(0xFFE4E7EC),
        elevated = if (isOutdoor) Color(0xFFF4F6F8) else Color(0xFFF7F8FA),
        line = if (isOutdoor) Color(0xFF6B7280) else Color(0xFFD0D5DD),
        borderStrong = Color(0xFF111318),
        shadowColor = Color(0xFF111318),
        ink = if (isOutdoor) Color(0xFF000000) else Color(0xFF111318),
        inkBody = if (isOutdoor) Color(0xFF111318) else Color(0xFF343A46),
        muted = if (isOutdoor) Color(0xFF374151) else Color(0xFF636C7B),
        inkInverse = Color(0xFFFFFFFF),
        accent = accentLight,
        onAccent = Color(0xFFFFFFFF),
        good = if (isOutdoor) Color(0xFF047857) else Color(0xFF10B981),
        warn = if (isOutdoor) Color(0xFFB45309) else Color(0xFFF59E0B),
        danger = if (isOutdoor) Color(0xFFB91C1C) else Color(0xFFDC2626),
        hr = if (isOutdoor) Color(0xFFC93818) else Color(0xFFE84A27),
        cadence = Color(0xFF3B82F6),
        wbal = Color(0xFF0284C7),
        zoneColors = lightZones,
        onZone = Color(0xFFFFFFFF),
        chartGrid = if (isOutdoor) Color(0xFF9CA3AF) else Color(0xFFD5DAE2),
        chartPolyTop = Color(0xFFB8C0CC),
        chartPolyMid = Color(0xFFCFD5DE),
        chartPolyBase = Color(0xFFDCE1E8),
        chartBarIdle = Color(0xFFC5CBD5),
    )
}

val DaftTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 62.sp,
        lineHeight = 58.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    displayMedium = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    ),
    displaySmall = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 29.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.7.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.85.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.9.sp,
        fontFeatureSettings = "tnum",
    ),
)

val DaftShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp),
)

@Composable
fun DaftFitTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    shadeStyle: ShadeStyle = ShadeStyle.SWISS,
    palette: DaftPalette = DaftPalette.DAFT,
    content: @Composable () -> Unit,
) {
    val ext = daftColorsFor(themeMode, palette)
    val colorScheme: ColorScheme = if (themeMode == ThemeMode.DARK) {
        darkColorScheme(
            primary = ext.accent,
            onPrimary = ext.onAccent,
            secondary = ext.good,
            onSecondary = ext.onAccent,
            tertiary = ext.warn,
            background = ext.bg,
            onBackground = ext.ink,
            surface = ext.surface,
            onSurface = ext.ink,
            surfaceVariant = ext.recessed,
            onSurfaceVariant = ext.muted,
            outline = ext.line,
            error = ext.danger,
            onError = ext.onAccent,
        )
    } else {
        lightColorScheme(
            primary = ext.accent,
            onPrimary = ext.onAccent,
            secondary = ext.good,
            onSecondary = Color.White,
            tertiary = ext.warn,
            background = ext.bg,
            onBackground = ext.ink,
            surface = ext.surface,
            onSurface = ext.ink,
            surfaceVariant = ext.recessed,
            onSurfaceVariant = ext.muted,
            outline = ext.line,
            error = ext.danger,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(
        LocalDaftColors provides ext,
        LocalShadeStyle provides shadeStyle,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DaftTypography,
            shapes = DaftShapes,
            content = content,
        )
    }
}
