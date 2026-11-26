package com.abrar.motolog.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * MotoLog single unified Racing TFT theme.
 * Retained as a single-value enum for Settings/Backup schema compatibility.
 */
enum class ThemeMode {
    RACING_TFT
}

fun createDynamicColorScheme(
    textColor: Color = Color(0xFFFFFFFF),
    backgroundColor: Color = RacingTftBackground,
    accentColor: Color = RacingTftCyan,
    componentColor: Color = RacingTftSurface
): ColorScheme {
    val isLight = backgroundColor.luminance() > 0.5f
    val onAccent = if (accentColor.luminance() > 0.5f) Color.Black else Color.White
    val onComponent = if (componentColor.luminance() > 0.5f) Color.Black else textColor

    return if (isLight) {
        lightColorScheme(
            primary = accentColor,
            onPrimary = onAccent,
            primaryContainer = componentColor,
            onPrimaryContainer = onComponent,
            secondary = accentColor,
            onSecondary = onAccent,
            secondaryContainer = componentColor,
            onSecondaryContainer = onComponent,
            tertiary = accentColor,
            onTertiary = onAccent,
            error = RacingTftRed,
            onError = Color.White,
            background = backgroundColor,
            onBackground = textColor,
            surface = componentColor,
            onSurface = textColor,
            surfaceVariant = componentColor,
            onSurfaceVariant = textColor.copy(alpha = 0.75f),
            outline = accentColor.copy(alpha = 0.5f),
            outlineVariant = accentColor.copy(alpha = 0.25f)
        )
    } else {
        darkColorScheme(
            primary = accentColor,
            onPrimary = onAccent,
            primaryContainer = componentColor,
            onPrimaryContainer = onComponent,
            secondary = accentColor,
            onSecondary = onAccent,
            secondaryContainer = componentColor,
            onSecondaryContainer = onComponent,
            tertiary = accentColor,
            onTertiary = onAccent,
            error = RacingTftRed,
            onError = Color.White,
            background = backgroundColor,
            onBackground = textColor,
            surface = componentColor,
            onSurface = textColor,
            surfaceVariant = componentColor,
            onSurfaceVariant = textColor.copy(alpha = 0.75f),
            outline = accentColor.copy(alpha = 0.5f),
            outlineVariant = accentColor.copy(alpha = 0.25f)
        )
    }
}

/**
 * Visual styling palette for the cockpit speedometer, gauges, and cards.
 */
data class CockpitThemePalette(
    val background: Color,
    val surface: Color,
    val surfaceBorder: Color,
    val dialText: Color,
    val needle: Color,
    val primaryAccent: Color,
    val secondaryAccent: Color,
    val isLight: Boolean = false
)

fun getCockpitThemePalette(
    textColor: Color = Color(0xFFF5F5F7),
    backgroundColor: Color = RacingTftBackground,
    accentColor: Color = RacingTftCyan,
    componentColor: Color = RacingTftSurface
): CockpitThemePalette {
    return CockpitThemePalette(
        background = backgroundColor,
        surface = componentColor,
        surfaceBorder = accentColor,
        dialText = textColor,
        needle = accentColor,
        primaryAccent = accentColor,
        secondaryAccent = accentColor,
        isLight = backgroundColor.luminance() > 0.5f
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * MotoLog Material 3 Theme dynamically reflecting customized dashboard colors.
 */
@Composable
fun MotoLogTheme(
    textColor: Color = Color(0xFFFFFFFF),
    backgroundColor: Color = RacingTftBackground,
    accentColor: Color = RacingTftCyan,
    componentColor: Color = RacingTftSurface,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(textColor, backgroundColor, accentColor, componentColor) {
        createDynamicColorScheme(
            textColor = textColor,
            backgroundColor = backgroundColor,
            accentColor = accentColor,
            componentColor = componentColor
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val window = activity.window
            val insetsController = WindowCompat.getInsetsController(window, view)
            val isLightBg = backgroundColor.luminance() > 0.5f
            insetsController.isAppearanceLightStatusBars = isLightBg
            insetsController.isAppearanceLightNavigationBars = isLightBg
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = backgroundColor.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = componentColor.toArgb()
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MotoLogTypography,
        content = content
    )
}
