package com.manny0730.dango.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

private val LocalDangoExtendedColors = staticCompositionLocalOf { DangoLightExtendedColors }

private object NoOpHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

object DangoTheme {
    val extendedColors: DangoExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDangoExtendedColors.current
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DangoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DangoDarkColorScheme
        else -> DangoLightColorScheme
    }

    val extendedColors = if (darkTheme) DangoDarkExtendedColors else DangoLightExtendedColors
    val effectiveHaptics = if (hapticsEnabled) LocalHapticFeedback.current else NoOpHapticFeedback

    CompositionLocalProvider(
        LocalDangoExtendedColors provides extendedColors,
        LocalHapticFeedback provides effectiveHaptics,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = DangoTypography,
            shapes = DangoShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
