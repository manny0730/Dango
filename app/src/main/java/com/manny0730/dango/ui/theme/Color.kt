package com.manny0730.dango.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Hanami Dango Light Palette (Sakura Rose, Matcha Sage, Warm Cream/Amber)
private val SakuraPrimaryLight = Color(0xFF9E435A)
private val OnSakuraPrimaryLight = Color(0xFFFFFFFF)
private val SakuraPrimaryContainerLight = Color(0xFFFFD9E0)
private val OnSakuraPrimaryContainerLight = Color(0xFF3F0A19)

private val MatchaSecondaryLight = Color(0xFF4C664A)
private val OnMatchaSecondaryLight = Color(0xFFFFFFFF)
private val MatchaSecondaryContainerLight = Color(0xFFCEEBC9)
private val OnMatchaSecondaryContainerLight = Color(0xFF0B200B)

private val CreamAmberTertiaryLight = Color(0xFF7C582B)
private val OnCreamAmberTertiaryLight = Color(0xFFFFFFFF)
private val CreamAmberTertiaryContainerLight = Color(0xFFFFDDB7)
private val OnCreamAmberTertiaryContainerLight = Color(0xFF2B1700)

private val ErrorLight = Color(0xFFBA1A1A)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410002)

private val SurfaceLight = Color(0xFFFFFBF8)
private val OnSurfaceLight = Color(0xFF211A18)
private val OnSurfaceVariantLight = Color(0xFF534340)
private val OutlineLight = Color(0xFF857370)
private val OutlineVariantLight = Color(0xFFD7C2BE)
private val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
private val SurfaceContainerLowLight = Color(0xFFFAF2EE)
private val SurfaceContainerLight = Color(0xFFF4EAE5)
private val SurfaceContainerHighLight = Color(0xFFEEE2DC)
private val SurfaceContainerHighestLight = Color(0xFFE8DAD3)
private val InverseSurfaceLight = Color(0xFF362E2C)
private val InverseOnSurfaceLight = Color(0xFFFCEDE8)
private val InversePrimaryLight = Color(0xFFFFB1C3)

// Hanami Dango Dark Palette (OLED-friendly deep warm charcoal surfaces)
private val SakuraPrimaryDark = Color(0xFFFFB1C3)
private val OnSakuraPrimaryDark = Color(0xFF61142D)
private val SakuraPrimaryContainerDark = Color(0xFF7F2B43)
private val OnSakuraPrimaryContainerDark = Color(0xFFFFD9E0)

private val MatchaSecondaryDark = Color(0xFFB2CFAF)
private val OnMatchaSecondaryDark = Color(0xFF1F371E)
private val MatchaSecondaryContainerDark = Color(0xFF354E34)
private val OnMatchaSecondaryContainerDark = Color(0xFFCEEBC9)

private val CreamAmberTertiaryDark = Color(0xFFEFC088)
private val OnCreamAmberTertiaryDark = Color(0xFF472B02)
private val CreamAmberTertiaryContainerDark = Color(0xFF614116)
private val OnCreamAmberTertiaryContainerDark = Color(0xFFFFDDB7)

private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

private val SurfaceDark = Color(0xFF161211)
private val OnSurfaceDark = Color(0xFFEFE0DC)
private val OnSurfaceVariantDark = Color(0xFFD7C2BE)
private val OutlineDark = Color(0xFF9F8C88)
private val OutlineVariantDark = Color(0xFF534340)
private val SurfaceContainerLowestDark = Color(0xFF100D0C)
private val SurfaceContainerLowDark = Color(0xFF1E1918)
private val SurfaceContainerDark = Color(0xFF231D1C)
private val SurfaceContainerHighDark = Color(0xFF2E2726)
private val SurfaceContainerHighestDark = Color(0xFF393230)
private val InverseSurfaceDark = Color(0xFFEFE0DC)
private val InverseOnSurfaceDark = Color(0xFF362E2C)
private val InversePrimaryDark = Color(0xFF9E435A)

val DangoLightColorScheme = lightColorScheme(
    primary = SakuraPrimaryLight,
    onPrimary = OnSakuraPrimaryLight,
    primaryContainer = SakuraPrimaryContainerLight,
    onPrimaryContainer = OnSakuraPrimaryContainerLight,
    secondary = MatchaSecondaryLight,
    onSecondary = OnMatchaSecondaryLight,
    secondaryContainer = MatchaSecondaryContainerLight,
    onSecondaryContainer = OnMatchaSecondaryContainerLight,
    tertiary = CreamAmberTertiaryLight,
    onTertiary = OnCreamAmberTertiaryLight,
    tertiaryContainer = CreamAmberTertiaryContainerLight,
    onTertiaryContainer = OnCreamAmberTertiaryContainerLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceContainerHighLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    inverseSurface = InverseSurfaceLight,
    inverseOnSurface = InverseOnSurfaceLight,
    inversePrimary = InversePrimaryLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
)

val DangoDarkColorScheme = darkColorScheme(
    primary = SakuraPrimaryDark,
    onPrimary = OnSakuraPrimaryDark,
    primaryContainer = SakuraPrimaryContainerDark,
    onPrimaryContainer = OnSakuraPrimaryContainerDark,
    secondary = MatchaSecondaryDark,
    onSecondary = OnMatchaSecondaryDark,
    secondaryContainer = MatchaSecondaryContainerDark,
    onSecondaryContainer = OnMatchaSecondaryContainerDark,
    tertiary = CreamAmberTertiaryDark,
    onTertiary = OnCreamAmberTertiaryDark,
    tertiaryContainer = CreamAmberTertiaryContainerDark,
    onTertiaryContainer = OnCreamAmberTertiaryContainerDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceContainerHighDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    inverseSurface = InverseSurfaceDark,
    inverseOnSurface = InverseOnSurfaceDark,
    inversePrimary = InversePrimaryDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
)

@Immutable
data class DangoExtendedColors(
    val malContainer: Color,
    val onMalContainer: Color,
    val malAccent: Color,
    val anilistContainer: Color,
    val onAnilistContainer: Color,
    val anilistAccent: Color,
)

val DangoLightExtendedColors = DangoExtendedColors(
    malContainer = Color(0xFFDCE4FF),
    onMalContainer = Color(0xFF163074),
    malAccent = Color(0xFF2E51A2),
    anilistContainer = Color(0xFFD2F0FF),
    onAnilistContainer = Color(0xFF00435E),
    anilistAccent = Color(0xFF0288D1),
)

val DangoDarkExtendedColors = DangoExtendedColors(
    malContainer = Color(0xFF1F356E),
    onMalContainer = Color(0xFFD6E2FF),
    malAccent = Color(0xFF9AB4FF),
    anilistContainer = Color(0xFF0B4661),
    onAnilistContainer = Color(0xFFC7ECFF),
    anilistAccent = Color(0xFF7ED4FF),
)
