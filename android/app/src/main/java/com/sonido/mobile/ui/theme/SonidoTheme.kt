package com.sonido.mobile.ui.theme

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sonido.mobile.data.UiStyle
import uniffi.sonido_core.ColorPalette
import uniffi.sonido_core.RgbColor

object SonidoColors {
    val LightCanvas = Color(0xFFF6F6F8)
    val WarmCanvas = Color(0xFFFAF8F4)
    val WarmCard = Color(0xFFF1EEE7)
    val PureWhite = Color(0xFFFFFFFF)
    val LightPill = Color(0xFFECEEF1)
    val InkDark = Color(0xFF121418)
    val InkMuted = Color(0xFF6B7280)

    val HomeTeal = Color(0xFF285F73)
    val HomeTealBright = Color(0xFF3E8CA6)
    val OchreAccent = Color(0xFF8C6E29)
    val OchreTrack = Color(0xFFE5DEC9)
    val AcidLime = Color(0xFFC9FA3B)
    val SolidWarmPeach = Color(0xFFEAD0B3)
    val SolidOliveLime = Color(0xFFB5CF6B)

    val DarkDeepBase = Color(0xFF07090E)
    val DarkSurface = Color(0xFF131822)

    val QuickBlue = Color(0xFFD5E6F0)
    val QuickBlueDark = Color(0xFF9AC4DB)
    val QuickViolet = Color(0xFFDCD3EE)
    val QuickVioletDark = Color(0xFF9D8CD6)
    val QuickMint = Color(0xFFD6EAE0)
    val QuickMintDark = Color(0xFF8EC5AA)
    val QuickAmber = Color(0xFFEDE2CC)
    val QuickAmberDark = Color(0xFFCBB07A)
}

@Immutable
data class SonidoSurfaceTokens(
    val isDark: Boolean,
    val isGlass: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val border: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val pillBg: Color,
    val pillSelectedBg: Color,
    val pillSelectedInk: Color,
    val eqCanvas: Color,
    val eqCard: Color,
    val eqSurface: Color,
    val eqBorder: Color,
    val eqGraphBg: Color,
    val eqGrid: Color,
    val eqAccent: Color,
    val eqTrack: Color,
    val eqThumb: Color
)

private val LightGlassTokens = SonidoSurfaceTokens(
    isDark = false,
    isGlass = true,
    canvas = SonidoColors.LightCanvas,
    surface = Color(0xE0FFFFFF),
    surfaceAlt = Color(0xB8ECEEF1),
    border = Color(0x28000000),
    ink = SonidoColors.InkDark,
    inkMuted = SonidoColors.InkMuted,
    accent = SonidoColors.HomeTeal,
    pillBg = Color(0xD4FFFFFF),
    pillSelectedBg = SonidoColors.InkDark,
    pillSelectedInk = Color.White,
    eqCanvas = SonidoColors.WarmCanvas,
    eqCard = Color(0xE8F1EEE7),
    eqSurface = Color(0xE8FFFFFF),
    eqBorder = Color(0x288C6E29),
    eqGraphBg = Color(0xFFFCFBF8),
    eqGrid = Color(0xFFE7E2D6),
    eqAccent = SonidoColors.OchreAccent,
    eqTrack = SonidoColors.OchreTrack,
    eqThumb = Color(0xFF6B531D)
)

private val DarkGlassTokens = SonidoSurfaceTokens(
    isDark = true,
    isGlass = true,
    canvas = Color(0xFF04060A),
    surface = Color(0xC2111621),
    surfaceAlt = Color(0xB81B2232),
    border = Color(0x36FFFFFF),
    ink = Color(0xFFF6F8FC),
    inkMuted = Color(0xFFA2ADC0),
    accent = SonidoColors.HomeTealBright,
    pillBg = Color(0xA6141A25),
    pillSelectedBg = Color.White,
    pillSelectedInk = SonidoColors.InkDark,
    eqCanvas = Color(0xFF06070B),
    eqCard = Color(0xC2131720),
    eqSurface = Color(0xCC1C222E),
    eqBorder = Color(0x32FFFFFF),
    eqGraphBg = Color(0xFF0C1018),
    eqGrid = Color(0xFF202938),
    eqAccent = Color(0xFFD9B252),
    eqTrack = Color(0xFF2B3242),
    eqThumb = Color(0xFFF6D98B)
)

private val LightSolidTokens = SonidoSurfaceTokens(
    isDark = false,
    isGlass = false,
    canvas = Color(0xFFF4F2EB),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFEBE7DC),
    border = Color(0xFFE0DBD0),
    ink = SonidoColors.InkDark,
    inkMuted = Color(0xFF5F655E),
    accent = Color(0xFF546B2E),
    pillBg = Color(0xFFE9E5DA),
    pillSelectedBg = Color(0xFF2E3323),
    pillSelectedInk = Color.White,
    eqCanvas = Color(0xFFF7F4EC),
    eqCard = Color(0xFFEDE8DC),
    eqSurface = Color(0xFFFFFFFF),
    eqBorder = Color(0xFFDFD8C8),
    eqGraphBg = Color(0xFFFCFBF7),
    eqGrid = Color(0xFFE6E0D0),
    eqAccent = SonidoColors.OchreAccent,
    eqTrack = SonidoColors.OchreTrack,
    eqThumb = Color(0xFF6B531D)
)

private val DarkSolidTokens = SonidoSurfaceTokens(
    isDark = true,
    isGlass = false,
    canvas = Color(0xFF12130F),
    surface = Color(0xFF1C1E18),
    surfaceAlt = Color(0xFF262920),
    border = Color(0xFF2F3328),
    ink = Color(0xFFF3F1EA),
    inkMuted = Color(0xFFA6A79B),
    accent = SonidoColors.SolidWarmPeach,
    pillBg = Color(0xFF22251D),
    pillSelectedBg = SonidoColors.SolidWarmPeach,
    pillSelectedInk = Color(0xFF1A1510),
    eqCanvas = Color(0xFF13120E),
    eqCard = Color(0xFF1D1B15),
    eqSurface = Color(0xFF232019),
    eqBorder = Color(0xFF332E23),
    eqGraphBg = Color(0xFF171510),
    eqGrid = Color(0xFF2E281D),
    eqAccent = SonidoColors.SolidOliveLime,
    eqTrack = Color(0xFF333827),
    eqThumb = SonidoColors.SolidWarmPeach
)

val LocalSonidoSurfaces = staticCompositionLocalOf { DarkGlassTokens }
val LocalSonidoUiStyle = staticCompositionLocalOf { UiStyle.LIQUID_GLASS }

fun RgbColor.toComposeColor(): Color = Color(
    red = r.coerceIn(0f, 1f),
    green = g.coerceIn(0f, 1f),
    blue = b.coerceIn(0f, 1f),
    alpha = 1f
)

fun ColorPalette.immersiveTopTint(): Color {
    val base = primary.toComposeColor()
    return lerp(Color(0xFF0C1219), base, 0.34f)
}

fun ColorPalette.immersiveBottomTint(): Color {
    val base = secondary.toComposeColor()
    return lerp(Color(0xFF070A10), base, 0.16f)
}

fun ColorPalette.collectionBackdropTint(): Color {
    val base = accent.toComposeColor()
    return lerp(Color(0xFF081416), base, 0.24f)
}

private val SonidoLightScheme = lightColorScheme(
    primary = SonidoColors.HomeTeal,
    onPrimary = Color.White,
    secondary = SonidoColors.OchreAccent,
    onSecondary = Color.White,
    background = SonidoColors.LightCanvas,
    onBackground = SonidoColors.InkDark,
    surface = SonidoColors.PureWhite,
    onSurface = SonidoColors.InkDark,
    surfaceVariant = SonidoColors.LightPill,
    onSurfaceVariant = SonidoColors.InkMuted
)

private val SonidoDarkScheme = darkColorScheme(
    primary = SonidoColors.HomeTealBright,
    onPrimary = Color.White,
    secondary = Color(0xFFD4AC4D),
    onSecondary = Color(0xFF121418),
    background = Color(0xFF07090D),
    onBackground = Color(0xFFF5F7FA),
    surface = Color(0xFF161B24),
    onSurface = Color(0xFFF5F7FA),
    surfaceVariant = Color(0xFF202736),
    onSurfaceVariant = Color(0xFF9EA9BC)
)

private val SonidoTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
)

@Composable
fun SonidoTheme(
    darkTheme: Boolean = true,
    uiStyle: UiStyle = UiStyle.LIQUID_GLASS,
    content: @Composable () -> Unit
) {
    val surfaces = when {
        darkTheme && uiStyle == UiStyle.LIQUID_GLASS -> DarkGlassTokens
        darkTheme && uiStyle == UiStyle.SOLID_EXPRESSIVE -> DarkSolidTokens
        !darkTheme && uiStyle == UiStyle.LIQUID_GLASS -> LightGlassTokens
        else -> LightSolidTokens
    }
    CompositionLocalProvider(
        LocalSonidoSurfaces provides surfaces,
        LocalSonidoUiStyle provides uiStyle
    ) {
        MaterialExpressiveTheme(
            colorScheme = if (darkTheme) SonidoDarkScheme else SonidoLightScheme,
            motionScheme = MotionScheme.expressive(),
            typography = SonidoTypography,
            content = content
        )
    }
}
