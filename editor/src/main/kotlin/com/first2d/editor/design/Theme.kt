package com.first2d.editor.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
import com.first2d.editor.R

/**
 * First2D's design system.
 *
 * One dark "graphite" palette with a blue accent, tuned for long editing
 * sessions on a phone in landscape: low-luminance surfaces so the colorful game
 * viewport is the brightest thing on screen, a small set of semantic accents,
 * and consistent 4 dp spacing.
 *
 * The palette lives in [First2DColors]; screens read it through
 * [LocalFirst2DColors] so a future light theme only has to supply another
 * instance.
 */
@Immutable
data class First2DColors(
    val canvas: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val panelBorder: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val selection: Color,
    val selectionSoft: Color,
    val viewportGrid: Color,
    val toolbar: Color,
    val toolbarHighlight: Color,
)

val GraphiteColors = First2DColors(
    canvas = Color(0xFF0B0D12),
    surface = Color(0xFF12151C),
    surfaceRaised = Color(0xFF191D26),
    surfaceSunken = Color(0xFF0E1116),
    panelBorder = Color(0xFF252B37),
    divider = Color(0xFF1F242E),
    textPrimary = Color(0xFFE8EBF2),
    textSecondary = Color(0xFF98A2B5),
    textTertiary = Color(0xFF647085),
    accent = Color(0xFF4C8DF6),
    accentHover = Color(0xFF689DF8),
    accentSoft = Color(0x334C8DF6),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF3FD68A),
    warning = Color(0xFFF2B33D),
    danger = Color(0xFFF16A6A),
    info = Color(0xFF63B3F7),
    selection = Color(0xFF4C8DF6),
    selectionSoft = Color(0x2E4C8DF6),
    viewportGrid = Color(0x22FFFFFF),
    toolbar = Color(0xFF141821),
    toolbarHighlight = Color(0xFF1F2531),
)

/** Semantic spacing scale shared by all screens. */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object Radii {
    val sm = 6.dp
    val md = 10.dp
    val lg = 14.dp
    val xl = 20.dp
}

/** Typography built on the bundled Manrope family. */
object First2DFonts {
    val family: FontFamily by lazy {
        FontFamily(
            Font(R.font.manrope_regular, FontWeight.Normal),
            Font(R.font.manrope_medium, FontWeight.Medium),
            Font(R.font.manrope_semibold, FontWeight.SemiBold),
            Font(R.font.manrope_bold, FontWeight.Bold),
        )
    }

    /** Tabular-ish monospace for the console, uses the platform monospace. */
    val mono: FontFamily = FontFamily.Monospace
}

private val First2DTypography = Typography(
    displayLarge = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Bold, fontSize = 52.sp, lineHeight = 58.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleMedium = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = First2DFonts.family, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.4.sp),
)

private val First2DDarkScheme = darkColorScheme(
    primary = GraphiteColors.accent,
    onPrimary = GraphiteColors.onAccent,
    primaryContainer = GraphiteColors.accentSoft,
    onPrimaryContainer = GraphiteColors.textPrimary,
    secondary = GraphiteColors.success,
    onSecondary = Color(0xFF04240F),
    background = GraphiteColors.canvas,
    onBackground = GraphiteColors.textPrimary,
    surface = GraphiteColors.surface,
    onSurface = GraphiteColors.textPrimary,
    surfaceVariant = GraphiteColors.surfaceRaised,
    onSurfaceVariant = GraphiteColors.textSecondary,
    outline = GraphiteColors.panelBorder,
    outlineVariant = GraphiteColors.divider,
    error = GraphiteColors.danger,
    onError = Color.White,
)

val LocalFirst2DColors = staticCompositionLocalOf { GraphiteColors }

/** Accessor for the palette inside composables. */
val f2d: First2DColors
    @Composable get() = LocalFirst2DColors.current

@Composable
fun First2DTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFirst2DColors provides GraphiteColors) {
        MaterialTheme(
            colorScheme = First2DDarkScheme,
            typography = First2DTypography,
            content = content,
        )
    }
}
