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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlin.math.max
import kotlin.math.min

/**
 * Distinct speedometer dial and tick geometry per theme so each combination has its own character.
 */
enum class SpeedGaugeStyle(val label: String) {
    SUMI_SEGMENTED("Segmented blocks with outer rule"),
    AI_COMPASS_SPOKES("Continuous ribbon with cardinal spokes"),
    MATCHA_CHRONOGRAPH("Chronograph dash-and-dot scale"),
    WASHI_WOODBLOCK("Woodblock baseline with bold wedge ticks")
}

/**
 * Sanzo Wada inspired MotoLog themes.
 */
enum class ThemeMode(
    val displayName: String,
    val subtitle: String,
    val description: String,
    val isLight: Boolean
) {
    SUMI_SHU(
        displayName = "Sumi & Shu",
        subtitle = "Ink & Vermilion",
        description = "Charcoal pine-soot background with warm cinnabar accents",
        isLight = false
    ),
    AI_KINCHA(
        displayName = "Ai & Kincha",
        subtitle = "Indigo & Gold",
        description = "Deep indigo dye ground with burnished gold dial markings",
        isLight = false
    ),
    MATCHA(
        displayName = "Matcha",
        subtitle = "Ceremonial Green",
        description = "Deep roasted tea shadow with crisp spring-leaf accents",
        isLight = false
    ),
    WASHI(
        displayName = "Washi",
        subtitle = "Warm Daylight Paper",
        description = "Warm unbleached paper surface tuned for direct sunlight",
        isLight = true
    );

    companion object {
        private val LEGACY_DARK_MODES = setOf(
            "RACING_TFT", "DARK", "AMOLED", "SYSTEM", "HIGH_CONTRAST",
            "RETRO", "RETRO_MECH", "NIGHT_AMOLED", "TFT"
        )

        fun fromSerialized(raw: String?): ThemeMode {
            if (raw.isNullOrBlank()) return SUMI_SHU
            val upper = raw.trim().uppercase()
            entries.firstOrNull { it.name == upper }?.let { return it }
            return when (upper) {
                "LIGHT", "DAYLIGHT", "DAYLIGHT_MONO", "DAYLIGHT_CLEAN" -> WASHI
                in LEGACY_DARK_MODES -> SUMI_SHU
                else -> SUMI_SHU
            }
        }
    }
}

/**
 * Single unified semantic color token class for every screen and custom gauge in MotoLog.
 */
@Immutable
data class ThemeColors(
    val mode: ThemeMode,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onSurface: Color,
    val mutedText: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val arcTrack: Color,
    val arcLow: Color,
    val arcMid: Color,
    val arcHigh: Color,
    val arcStyle: SpeedGaugeStyle,
    val isLight: Boolean,
    val gpsGood: Color = SemanticGpsColors.Good,
    val gpsWarning: Color = SemanticGpsColors.Warning,
    val gpsError: Color = SemanticGpsColors.Error
) {
    /**
     * Derives Material 3 ColorScheme directly from these Sanzo Wada tokens without pure black/white.
     */
    fun toMaterialColorScheme(): ColorScheme {
        val subtleOutline = mutedText.copy(alpha = 0.22f)
        val dividerTone = mutedText.copy(alpha = 0.14f)
        return if (isLight) {
            lightColorScheme(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = accentContainer,
                onPrimaryContainer = onAccentContainer,
                secondary = arcLow,
                onSecondary = onAccent,
                secondaryContainer = surfaceVariant,
                onSecondaryContainer = onSurface,
                tertiary = arcMid,
                onTertiary = onAccent,
                error = gpsError,
                onError = SemanticGpsColors.OnSemanticDark,
                background = background,
                onBackground = onSurface,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = mutedText,
                outline = subtleOutline,
                outlineVariant = dividerTone
            )
        } else {
            darkColorScheme(
                primary = accent,
                onPrimary = onAccent,
                primaryContainer = accentContainer,
                onPrimaryContainer = onAccentContainer,
                secondary = arcLow,
                onSecondary = onAccent,
                secondaryContainer = surfaceVariant,
                onSecondaryContainer = onSurface,
                tertiary = arcMid,
                onTertiary = onAccent,
                error = gpsError,
                onError = SemanticGpsColors.OnSemanticDark,
                background = background,
                onBackground = onSurface,
                surface = surface,
                onSurface = onSurface,
                surfaceVariant = surfaceVariant,
                onSurfaceVariant = mutedText,
                outline = subtleOutline,
                outlineVariant = dividerTone
            )
        }
    }
}

object MotoLogThemes {
    val SumiShu = ThemeColors(
        mode = ThemeMode.SUMI_SHU,
        background = SanzoWadaPalette.SumiBackground,
        surface = SanzoWadaPalette.SumiSurface,
        surfaceVariant = SanzoWadaPalette.SumiSurfaceVariant,
        onSurface = SanzoWadaPalette.ShironeriOnSurface,
        mutedText = SanzoWadaPalette.RikyuMutedText,
        accent = SanzoWadaPalette.ShuAccent,
        onAccent = SanzoWadaPalette.SumiOnAccent,
        accentContainer = SanzoWadaPalette.ShuAccentContainer,
        onAccentContainer = SanzoWadaPalette.ShuOnAccentContainer,
        arcTrack = SanzoWadaPalette.SumiArcTrack,
        arcLow = SanzoWadaPalette.AotakeArcLow,
        arcMid = SanzoWadaPalette.YamabukiArcMid,
        arcHigh = SanzoWadaPalette.ShuArcHigh,
        arcStyle = SpeedGaugeStyle.SUMI_SEGMENTED,
        isLight = false
    )

    val AiKincha = ThemeColors(
        mode = ThemeMode.AI_KINCHA,
        background = SanzoWadaPalette.AiBackground,
        surface = SanzoWadaPalette.AiSurface,
        surfaceVariant = SanzoWadaPalette.AiSurfaceVariant,
        onSurface = SanzoWadaPalette.KinariOnSurface,
        mutedText = SanzoWadaPalette.SoraMutedText,
        accent = SanzoWadaPalette.KinchaAccent,
        onAccent = SanzoWadaPalette.AiOnAccent,
        accentContainer = SanzoWadaPalette.KinchaAccentContainer,
        onAccentContainer = SanzoWadaPalette.KinchaOnAccentContainer,
        arcTrack = SanzoWadaPalette.AiArcTrack,
        arcLow = SanzoWadaPalette.AsagiArcLow,
        arcMid = SanzoWadaPalette.KinchaArcMid,
        arcHigh = SanzoWadaPalette.AkaneArcHigh,
        arcStyle = SpeedGaugeStyle.AI_COMPASS_SPOKES,
        isLight = false
    )

    val Matcha = ThemeColors(
        mode = ThemeMode.MATCHA,
        background = SanzoWadaPalette.MatchaBackground,
        surface = SanzoWadaPalette.MatchaSurface,
        surfaceVariant = SanzoWadaPalette.MatchaSurfaceVariant,
        onSurface = SanzoWadaPalette.TorinokoOnSurface,
        mutedText = SanzoWadaPalette.YanagiMutedText,
        accent = SanzoWadaPalette.MoegiAccent,
        onAccent = SanzoWadaPalette.MatchaOnAccent,
        accentContainer = SanzoWadaPalette.MoegiAccentContainer,
        onAccentContainer = SanzoWadaPalette.MoegiOnAccentContainer,
        arcTrack = SanzoWadaPalette.MatchaArcTrack,
        arcLow = SanzoWadaPalette.SeijiArcLow,
        arcMid = SanzoWadaPalette.MoegiArcMid,
        arcHigh = SanzoWadaPalette.KakiArcHigh,
        arcStyle = SpeedGaugeStyle.MATCHA_CHRONOGRAPH,
        isLight = false
    )

    val Washi = ThemeColors(
        mode = ThemeMode.WASHI,
        background = SanzoWadaPalette.WashiBackground,
        surface = SanzoWadaPalette.WashiSurface,
        surfaceVariant = SanzoWadaPalette.WashiSurfaceVariant,
        onSurface = SanzoWadaPalette.SumiInkOnSurface,
        mutedText = SanzoWadaPalette.KeshizumiMutedText,
        accent = SanzoWadaPalette.KachiAiAccent,
        onAccent = SanzoWadaPalette.WashiOnAccent,
        accentContainer = SanzoWadaPalette.KachiAiAccentContainer,
        onAccentContainer = SanzoWadaPalette.KachiAiOnAccentContainer,
        arcTrack = SanzoWadaPalette.WashiArcTrack,
        arcLow = SanzoWadaPalette.HanadaArcLow,
        arcMid = SanzoWadaPalette.KitsuneArcMid,
        arcHigh = SanzoWadaPalette.UrushiArcHigh,
        arcStyle = SpeedGaugeStyle.WASHI_WOODBLOCK,
        isLight = true
    )

    val all: List<ThemeColors> = listOf(SumiShu, AiKincha, Matcha, Washi)

    fun forMode(mode: ThemeMode): ThemeColors = when (mode) {
        ThemeMode.SUMI_SHU -> SumiShu
        ThemeMode.AI_KINCHA -> AiKincha
        ThemeMode.MATCHA -> Matcha
        ThemeMode.WASHI -> Washi
    }
}

fun ThemeMode.toThemeColors(): ThemeColors = MotoLogThemes.forMode(this)

/**
 * WCAG 2.1 contrast ratio helper using relative luminance.
 */
fun wcagContrastRatio(foregroundLuminance: Float, backgroundLuminance: Float): Float {
    val l1 = max(foregroundLuminance, backgroundLuminance)
    val l2 = min(foregroundLuminance, backgroundLuminance)
    return (l1 + 0.05f) / (l2 + 0.05f)
}

val LocalThemeColors = staticCompositionLocalOf { MotoLogThemes.SumiShu }

val MaterialTheme.motoColors: ThemeColors
    @Composable
    @ReadOnlyComposable
    get() = LocalThemeColors.current

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * MotoLog root Material 3 + Sanzo Wada ThemeColors provider.
 */
@Composable
fun MotoLogTheme(
    themeMode: ThemeMode = ThemeMode.SUMI_SHU,
    content: @Composable () -> Unit
) {
    val themeColors = remember(themeMode) { MotoLogThemes.forMode(themeMode) }
    val colorScheme = remember(themeColors) { themeColors.toMaterialColorScheme() }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val window = activity.window
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = themeColors.isLight
            insetsController.isAppearanceLightNavigationBars = themeColors.isLight
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = themeColors.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = themeColors.surface.toArgb()
            }
        }
    }

    CompositionLocalProvider(LocalThemeColors provides themeColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MotoLogTypography,
            content = content
        )
    }
}
