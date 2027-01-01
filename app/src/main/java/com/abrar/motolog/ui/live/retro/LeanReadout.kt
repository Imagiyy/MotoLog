package com.abrar.motolog.ui.live.retro

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.TABULAR_NUMERIC_FEATURE
import com.abrar.motolog.ui.theme.ThemeColors
import kotlin.math.abs
import kotlin.math.roundToInt

/** Current lean during a ride (degrees, + right), or null when not measuring. */
val LocalLeanDegrees = compositionLocalOf<Float?> { null }

/** "23° R", "31° L" or "0°". */
fun formatLean(degrees: Float): String {
    val whole = abs(degrees).roundToInt()
    return when {
        whole == 0 -> "0°"
        degrees > 0 -> "$whole° R"
        else -> "$whole° L"
    }
}

/** Small "Lean 23° R" label; shows nothing when the lean is not being measured. */
@Composable
fun LeanReadout(themeColors: ThemeColors, modifier: Modifier = Modifier) {
    val lean = LocalLeanDegrees.current ?: return
    Text(
        text = "Lean ${formatLean(lean)}",
        color = themeColors.onSurface,
        style = MotoLogTelemetryTypography.midRideLabel.copy(fontFeatureSettings = TABULAR_NUMERIC_FEATURE),
        maxLines = 1,
        modifier = modifier
    )
}
