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
import fit.daft.app.data.ThemeMode
import fit.daft.app.domain.PowerZone

val LexendDecaFamily = FontFamily(Font(R.font.lexend_deca, FontWeight.Normal))
val BarlowCondensedFamily = FontFamily(Font(R.font.barlow_condensed, FontWeight.Bold))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Medium))

@Immutable
data class DaftExtendedColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val line: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val good: Color,
    val warn: Color,
    val danger: Color,
    val hr: Color,
    val cadence: Color,
    val wbal: Color,
    val zoneColors: List<Color>,
    val onZone: Color,
) {
    fun zoneColor(zone: PowerZone): Color = zoneColors[zone.index.coerceIn(0, zoneColors.lastIndex)]
}

val LocalDaftColors = staticCompositionLocalOf {
    daftColorsFor(ThemeMode.DARK, DaftPalette.DAFT)
}

fun daftColorsFor(mode: ThemeMode, palette: DaftPalette): DaftExtendedColors {
    val isDark = mode == ThemeMode.DARK
    val isOutdoor = mode == ThemeMode.OUTDOOR

    val darkZones = listOf(
        Color(0xFF939496), // Z1 Recovery
        Color(0xFF6285FE), // Z2 Endurance
        Color(0xFF2ED8E8), // Z3 Tempo
        Color(0xFF9FDF9F), // Z4 Sweet Spot
        Color(0xFFFDF382), // Z5 Threshold
        Color(0xFFF9910A), // Z6 VO2 Max
        Color(0xFFF8524B), // Z7 Anaerobic
    )
    val lightZones = listOf(
        Color(0xFF7B818C),
        Color(0xFF4371EF),
        Color(0xFF0097D3),
        Color(0xFF1E8758),
        Color(0xFFBA8400),
        Color(0xFFB06419),
        Color(0xFFFB205D),
    )

    if (isDark) {
        return when (palette) {
            DaftPalette.DAFT -> DaftExtendedColors(
                bg = Color(0xFF101112), surface = Color(0xFF1A1B1D), surface2 = Color(0xFF242628),
                line = Color(0xFF3A3D41), ink = Color(0xFFF2F3F4), muted = Color(0xFFA3A7AD),
                accent = Color(0xFF0099CC), onAccent = Color(0xFF000000),
                good = Color(0xFF00CC99), warn = Color(0xFFFF9900), danger = Color(0xFFFF4D4D),
                hr = Color(0xFFFF5C7A), cadence = Color(0xFFB38CFF), wbal = Color(0xFF39D0E8),
                zoneColors = darkZones, onZone = Color(0xFF0B1220),
            )
            DaftPalette.SLATE -> DaftExtendedColors(
                bg = Color(0xFF151B23), surface = Color(0xFF1C242F), surface2 = Color(0xFF232D3A),
                line = Color(0xFF364354), ink = Color(0xFFE9EEF4), muted = Color(0xFF8C98A8),
                accent = Color(0xFF4C9AFF), onAccent = Color(0xFF0B1220),
                good = Color(0xFF57C057), warn = Color(0xFFF8C73A), danger = Color(0xFFFF663A),
                hr = Color(0xFFFF5C7A), cadence = Color(0xFFB38CFF), wbal = Color(0xFF39D0E8),
                zoneColors = darkZones, onZone = Color(0xFF0B1220),
            )
            DaftPalette.CARBON -> DaftExtendedColors(
                bg = Color(0xFF090A0B), surface = Color(0xFF121417), surface2 = Color(0xFF1B1F23),
                line = Color(0xFF2E343B), ink = Color(0xFFF6F8F9), muted = Color(0xFFA1ABB5),
                accent = Color(0xFFC8FF2E), onAccent = Color(0xFF090A0B),
                good = Color(0xFF3CE088), warn = Color(0xFFFFB82E), danger = Color(0xFFFF5C5C),
                hr = Color(0xFFFF5C7A), cadence = Color(0xFFB38CFF), wbal = Color(0xFF39D0E8),
                zoneColors = darkZones, onZone = Color(0xFF090A0B),
            )
            DaftPalette.FOREST -> DaftExtendedColors(
                bg = Color(0xFF0D1411), surface = Color(0xFF141F1A), surface2 = Color(0xFF1C2A24),
                line = Color(0xFF30443B), ink = Color(0xFFEDF5F1), muted = Color(0xFF9BB0A6),
                accent = Color(0xFF34D399), onAccent = Color(0xFF071A12),
                good = Color(0xFF4ADE80), warn = Color(0xFFFBBF24), danger = Color(0xFFFB7185),
                hr = Color(0xFFFF5C7A), cadence = Color(0xFFB38CFF), wbal = Color(0xFF39D0E8),
                zoneColors = darkZones, onZone = Color(0xFF071A12),
            )
            DaftPalette.CRIMSON -> DaftExtendedColors(
                bg = Color(0xFF130F11), surface = Color(0xFF1C1619), surface2 = Color(0xFF261E22),
                line = Color(0xFF3E3137), ink = Color(0xFFF7EEF1), muted = Color(0xFFB5A1AA),
                accent = Color(0xFFFF5C77), onAccent = Color(0xFF16070A),
                good = Color(0xFF3FD18C), warn = Color(0xFFFFB32C), danger = Color(0xFFFF5C5C),
                hr = Color(0xFFFF5C7A), cadence = Color(0xFFB38CFF), wbal = Color(0xFF39D0E8),
                zoneColors = darkZones, onZone = Color(0xFF16070A),
            )
        }
    }

    val accentLight = when (palette) {
        DaftPalette.DAFT -> if (isOutdoor) Color(0xFF085D80) else Color(0xFF0A6F97)
        DaftPalette.SLATE -> if (isOutdoor) Color(0xFF1A55A8) else Color(0xFF2A64B6)
        DaftPalette.CARBON -> if (isOutdoor) Color(0xFF2D6301) else Color(0xFF3D7401)
        DaftPalette.FOREST -> if (isOutdoor) Color(0xFF036445) else Color(0xFF0C7654)
        DaftPalette.CRIMSON -> if (isOutdoor) Color(0xFFA22244) else Color(0xFFB73854)
    }
    return DaftExtendedColors(
        bg = if (isOutdoor) Color(0xFFFFFFFF) else Color(0xFFF4F5F6),
        surface = Color(0xFFFFFFFF),
        surface2 = if (isOutdoor) Color(0xFFF2F4F6) else Color(0xFFECEEF0),
        line = if (isOutdoor) Color(0xFF8A8F96) else Color(0xFFC9CDD2),
        ink = if (isOutdoor) Color(0xFF000000) else Color(0xFF111213),
        muted = if (isOutdoor) Color(0xFF3D4146) else Color(0xFF5A5F66),
        accent = accentLight,
        onAccent = Color(0xFFFFFFFF),
        good = if (isOutdoor) Color(0xFF0A604A) else Color(0xFF0D7557),
        warn = if (isOutdoor) Color(0xFF7E4303) else Color(0xFF9E5304),
        danger = if (isOutdoor) Color(0xFFA01C12) else Color(0xFFB42015),
        hr = Color(0xFFC81E42),
        cadence = Color(0xFF6C3FD6),
        wbal = Color(0xFF0B7D92),
        zoneColors = lightZones,
        onZone = Color(0xFFFFFFFF),
    )
}

val DaftTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 64.sp,
        lineHeight = 66.sp,
        letterSpacing = (-0.5).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.25).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 34.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = LexendDecaFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.8.sp,
    ),
)

val DaftShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
    extraLarge = RoundedCornerShape(8.dp),
)

@Composable
fun DaftFitTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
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
            surfaceVariant = ext.surface2,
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
            surfaceVariant = ext.surface2,
            onSurfaceVariant = ext.muted,
            outline = ext.line,
            error = ext.danger,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalDaftColors provides ext) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DaftTypography,
            shapes = DaftShapes,
            content = content,
        )
    }
}
