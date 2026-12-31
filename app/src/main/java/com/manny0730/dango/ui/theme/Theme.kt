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
import androidx.compose.ui.platform.LocalContext

private val LocalDangoExtendedColors = staticCompositionLocalOf { DangoLightExtendedColors }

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
    dynamicColor: Boolean = true,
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

    CompositionLocalProvider(LocalDangoExtendedColors provides extendedColors) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = DangoTypography,
            shapes = DangoShapes,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}
