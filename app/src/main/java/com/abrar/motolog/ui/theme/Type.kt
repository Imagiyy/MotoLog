package com.abrar.motolog.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Two-voice typographic system for MotoLog:
 * 1. Bold tabular-figure sans for telemetry speed, distance, time, and numeric charts.
 * 2. Calm humanist sans for readable mixed-case labels (>= 16sp for mid-ride telemetry).
 */
const val TABULAR_NUMERIC_FEATURE = "tnum"

val TelemetryNumericFontFamily = FontFamily.SansSerif
val MotoLogLabelFontFamily = FontFamily.SansSerif

object MotoLogTelemetryTypography {
    val distanceHero = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    )

    val statValue = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.25).sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    )

    val midRideLabel = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    )

    val midRideStatus = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    )

    val midRideAction = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    )

    val midRideUnit = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    )
}

val MotoLogTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 96.sp,
        lineHeight = 104.sp,
        letterSpacing = (-2.0).sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    displayMedium = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 60.sp,
        lineHeight = 68.sp,
        letterSpacing = (-0.75).sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    displaySmall = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 52.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    headlineLarge = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.25).sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    headlineMedium = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    headlineSmall = TextStyle(
        fontFamily = TelemetryNumericFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    titleLarge = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    titleMedium = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    titleSmall = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    bodyLarge = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    bodyMedium = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    bodySmall = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.15.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    labelLarge = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    labelMedium = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    ),
    labelSmall = TextStyle(
        fontFamily = MotoLogLabelFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.15.sp,
        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
    )
)
