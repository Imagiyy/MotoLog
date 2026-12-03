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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlin.math.max
import kotlin.math.min

/**
 * MotoLog single unified Racing TFT theme.
 * Retained as a single-value enum for Settings/Backup schema compatibility.
 */
enum class ThemeMode {
    RACING_TFT
}

private fun contrastRatio(foreground: Color, background: Color): Float {
    val l1 = foreground.luminance()
    val l2 = background.luminance()
    return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f)
}

private fun bestReadableOnColor(background: Color, preferred: Color): Color {
    if (contrastRatio(preferred, background) >= 4.5f) return preferred
    val whiteRatio = contrastRatio(Color.White, background)
    val blackRatio = contrastRatio(Color.Black, background)
    return if (whiteRatio >= blackRatio) Color.White else Color.Black
}

fun createDynamicColorScheme(
    textColor: Color = Color(0xFFFFFFFF),
    backgroundColor: Color = RacingTftBackground,
    accentColor: Color = RacingTftCyan,
    componentColor: Color = RacingTftSurface
): ColorScheme {
    val isLight = backgroundColor.luminance() > 0.5f
    val onAccent = bestReadableOnColor(accentColor, if (accentColor.luminance() > 0.5f) Color.Black else Color.White)
    val onBackground = bestReadableOnColor(backgroundColor, textColor)
    val onSurface = bestReadableOnColor(componentColor, textColor)

    val derivedSurfaceVariant = lerp(componentColor, onSurface, if (isLight) 0.06f else 0.08f)
    val onSurfaceVariant = lerp(derivedSurfaceVariant, onSurface, 0.72f)
    val derivedPrimaryContainer = lerp(componentColor, accentColor, if (isLight) 0.16f else 0.22f)
    val onPrimaryContainer = bestReadableOnColor(derivedPrimaryContainer, onSurface)
    val derivedSecondary = lerp(accentColor, onSurface, 0.30f)
    val onSecondary = bestReadableOnColor(derivedSecondary, onAccent)
    val derivedSecondaryContainer = lerp(componentColor, derivedSecondary, 0.16f)
    val onSecondaryContainer = bestReadableOnColor(derivedSecondaryContainer, onSurface)

    return if (isLight) {
        lightColorScheme(
            primary = accentColor,
            onPrimary = onAccent,
            primaryContainer = derivedPrimaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = derivedSecondary,
            onSecondary = onSecondary,
            secondaryContainer = derivedSecondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = lerp(accentColor, RacingTftRed, 0.35f),
            onTertiary = Color.White,
            error = RacingTftRed,
            onError = Color.White,
            background = backgroundColor,
            onBackground = onBackground,
            surface = componentColor,
            onSurface = onSurface,
            surfaceVariant = derivedSurfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = accentColor.copy(alpha = 0.55f),
            outlineVariant = onSurface.copy(alpha = 0.16f)
        )
    } else {
        darkColorScheme(
            primary = accentColor,
            onPrimary = onAccent,
            primaryContainer = derivedPrimaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = derivedSecondary,
            onSecondary = onSecondary,
            secondaryContainer = derivedSecondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = lerp(accentColor, RacingTftRed, 0.35f),
            onTertiary = Color.White,
            error = RacingTftRed,
            onError = Color.White,
            background = backgroundColor,
            onBackground = onBackground,
            surface = componentColor,
            onSurface = onSurface,
            surfaceVariant = derivedSurfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = accentColor.copy(alpha = 0.55f),
            outlineVariant = onSurface.copy(alpha = 0.18f)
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
    val readableText = bestReadableOnColor(backgroundColor, textColor)
    return CockpitThemePalette(
        background = backgroundColor,
        surface = componentColor,
        surfaceBorder = lerp(accentColor, componentColor, 0.25f),
        dialText = readableText,
        needle = accentColor,
        primaryAccent = accentColor,
        secondaryAccent = lerp(accentColor, readableText, 0.35f),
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
