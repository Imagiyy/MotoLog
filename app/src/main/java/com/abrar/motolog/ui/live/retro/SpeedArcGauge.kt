package com.abrar.motolog.ui.live.retro

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.abrar.motolog.shared.domain.engine.SpeedArcColorBlender
import com.abrar.motolog.ui.theme.SpeedGaugeStyle
import com.abrar.motolog.ui.theme.ThemeColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val GAUGE_START_ANGLE = 140f
private const val GAUGE_SWEEP_ANGLE = 260f

/**
 * Computes bright arc stroke color transitioning from [ThemeColors.arcLow] -> [ThemeColors.arcMid]
 * -> [ThemeColors.arcHigh], and shifting toward [ThemeColors.accent] and [ThemeColors.gpsError]
 * as speed approaches the configured alert threshold.
 */
fun resolveSpeedArcColor(
    speedKmh: Double,
    maxScaleKmh: Double,
    speedAlertEnabled: Boolean,
    speedAlertThresholdKmh: Double,
    isSpeedAlert: Boolean,
    themeColors: ThemeColors
): Color {
    val weights = SpeedArcColorBlender.computeWeights(
        speedKmh = speedKmh,
        maxScaleKmh = maxScaleKmh,
        speedAlertEnabled = speedAlertEnabled,
        speedAlertThresholdKmh = speedAlertThresholdKmh,
        isSpeedAlert = isSpeedAlert
    )
    if (themeColors.arcStyle == SpeedGaugeStyle.CLEAN) {
        // One colour while riding normally; amber as the alert speed nears, red once past it.
        val shift = weights.alertShiftFraction
        return when {
            shift <= 0f -> themeColors.accent
            shift <= 0.5f -> lerp(themeColors.accent, themeColors.arcMid, shift * 2f)
            else -> lerp(themeColors.arcMid, themeColors.gpsError, (shift - 0.5f) * 2f)
        }
    }
    val baseMid = lerp(themeColors.arcLow, themeColors.arcMid, weights.midWeight)
    val baseColor = lerp(baseMid, themeColors.arcHigh, weights.highWeight)
    if (weights.alertShiftFraction <= 0f) return baseColor

    return if (weights.alertShiftFraction <= 0.5f) {
        lerp(baseColor, themeColors.accent, weights.alertShiftFraction * 2f)
    } else {
        lerp(themeColors.accent, themeColors.gpsError, (weights.alertShiftFraction - 0.5f) * 2f)
    }
}

@Composable
fun SpeedArcGauge(
    currentSpeedDisplay: Double,
    maxScaleDisplay: Double,
    speedKmh: Double,
    maxScaleKmh: Double,
    speedAlertEnabled: Boolean,
    speedAlertThresholdKmh: Double,
    isSpeedAlert: Boolean,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    animateSweep: Boolean = true
) {
    val speedRatio = (currentSpeedDisplay / maxScaleDisplay.coerceAtLeast(1.0)).coerceIn(0.0, 1.0).toFloat()
    val animatedSweep by animateFloatAsState(
        targetValue = speedRatio * GAUGE_SWEEP_ANGLE,
        animationSpec = tween(durationMillis = if (animateSweep) 180 else 0),
        label = "speedArcSweep"
    )
    val activeColor = resolveSpeedArcColor(
        speedKmh = speedKmh,
        maxScaleKmh = maxScaleKmh,
        speedAlertEnabled = speedAlertEnabled,
        speedAlertThresholdKmh = speedAlertThresholdKmh,
        isSpeedAlert = isSpeedAlert,
        themeColors = themeColors
    )

    Canvas(modifier = modifier) {
        drawSpeedArcStyle(
            themeColors = themeColors,
            activeSweep = animatedSweep,
            activeColor = activeColor
        )
    }
}

private fun DrawScope.drawSpeedArcStyle(
    themeColors: ThemeColors,
    activeSweep: Float,
    activeColor: Color
) {
    when (themeColors.arcStyle) {
        SpeedGaugeStyle.CLEAN -> drawCleanDial(themeColors, activeSweep, activeColor)
        SpeedGaugeStyle.SUMI_SEGMENTED -> drawSumiSegmentedDial(themeColors, activeSweep, activeColor)
        SpeedGaugeStyle.AI_COMPASS_SPOKES -> drawAiCompassSpokesDial(themeColors, activeSweep, activeColor)
        SpeedGaugeStyle.MATCHA_CHRONOGRAPH -> drawMatchaChronographDial(themeColors, activeSweep, activeColor)
        SpeedGaugeStyle.WASHI_WOODBLOCK -> drawWashiWoodblockDial(themeColors, activeSweep, activeColor)
    }
}

/** Thin rounded track with a rounded progress arc and no tick clutter. */
private fun DrawScope.drawCleanDial(
    themeColors: ThemeColors,
    activeSweep: Float,
    activeColor: Color
) {
    val minDim = size.minDimension
    val center = Offset(size.width / 2f, size.height / 2f)
    val stroke = minDim * 0.055f
    val radius = minDim * 0.43f - stroke / 2f
    val topLeft = Offset(center.x - radius, center.y - radius)
    val arcSize = Size(radius * 2, radius * 2)
    drawArc(
        color = themeColors.arcTrack,
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = stroke, cap = StrokeCap.Round)
    )
    if (activeSweep > 0.5f) {
        drawArc(
            color = activeColor,
            startAngle = GAUGE_START_ANGLE,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawSumiSegmentedDial(
    themeColors: ThemeColors,
    activeSweep: Float,
    activeColor: Color
) {
    val minDim = size.minDimension
    val center = Offset(size.width / 2f, size.height / 2f)
    val outerRadius = minDim * 0.43f
    val arcStrokeWidth = minDim * 0.085f
    val innerRadius = outerRadius - arcStrokeWidth

    // Tonal background track
    drawArc(
        color = themeColors.arcTrack,
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
        size = Size(outerRadius * 2, outerRadius * 2),
        style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Butt)
    )

    // Bright active arc sweep
    if (activeSweep > 0.5f) {
        drawArc(
            color = activeColor,
            startAngle = GAUGE_START_ANGLE,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
            size = Size(outerRadius * 2, outerRadius * 2),
            style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Butt)
        )
    }

    // Precision segment dividers + subtle outer rule ticks every 4 blocks
    val totalSegments = 24
    val ruleRadius = outerRadius + arcStrokeWidth * 0.62f
    for (i in 0..totalSegments) {
        val angleRad = (GAUGE_START_ANGLE + (GAUGE_SWEEP_ANGLE * i / totalSegments)) * PI.toFloat() / 180f
        val p1 = Offset(center.x + (innerRadius - arcStrokeWidth * 0.52f) * cos(angleRad), center.y + (innerRadius - arcStrokeWidth * 0.52f) * sin(angleRad))
        val p2 = Offset(center.x + (outerRadius + arcStrokeWidth * 0.52f) * cos(angleRad), center.y + (outerRadius + arcStrokeWidth * 0.52f) * sin(angleRad))
        drawLine(
            color = themeColors.surface,
            start = p1,
            end = p2,
            strokeWidth = (minDim * 0.012f).coerceAtLeast(2f)
        )

        if (i % 4 == 0) {
            val tickInner = outerRadius + arcStrokeWidth * 0.48f
            drawLine(
                color = themeColors.mutedText.copy(alpha = 0.65f),
                start = Offset(center.x + tickInner * cos(angleRad), center.y + tickInner * sin(angleRad)),
                end = Offset(center.x + ruleRadius * cos(angleRad), center.y + ruleRadius * sin(angleRad)),
                strokeWidth = (minDim * 0.009f).coerceAtLeast(1.5f),
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawAiCompassSpokesDial(
    themeColors: ThemeColors,
    activeSweep: Float,
    activeColor: Color
) {
    val minDim = size.minDimension
    val center = Offset(size.width / 2f, size.height / 2f)
    val arcRadius = minDim * 0.43f
    val arcStrokeWidth = minDim * 0.072f
    val compassRingRadius = arcRadius - arcStrokeWidth * 0.9f

    // Track
    drawArc(
        color = themeColors.arcTrack,
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
        size = Size(arcRadius * 2, arcRadius * 2),
        style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Round)
    )

    // Smooth active ribbon
    if (activeSweep > 0.5f) {
        drawArc(
            color = activeColor,
            startAngle = GAUGE_START_ANGLE,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2, arcRadius * 2),
            style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Round)
        )
    }

    // Inner compass hairline circle + radial spoke ticks
    drawArc(
        color = themeColors.mutedText.copy(alpha = 0.3f),
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(center.x - compassRingRadius, center.y - compassRingRadius),
        size = Size(compassRingRadius * 2, compassRingRadius * 2),
        style = Stroke(width = (minDim * 0.006f).coerceAtLeast(1f))
    )

    val spokeCount = 12
    for (i in 0..spokeCount) {
        val isCardinal = i % 3 == 0
        val angleRad = (GAUGE_START_ANGLE + (GAUGE_SWEEP_ANGLE * i / spokeCount)) * PI.toFloat() / 180f
        val outerR = compassRingRadius
        val innerR = compassRingRadius - if (isCardinal) minDim * 0.045f else minDim * 0.024f
        drawLine(
            color = if (isCardinal) themeColors.accent else themeColors.mutedText.copy(alpha = 0.6f),
            start = Offset(center.x + innerR * cos(angleRad), center.y + innerR * sin(angleRad)),
            end = Offset(center.x + outerR * cos(angleRad), center.y + outerR * sin(angleRad)),
            strokeWidth = if (isCardinal) (minDim * 0.012f).coerceAtLeast(2f) else (minDim * 0.007f).coerceAtLeast(1.2f),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawMatchaChronographDial(
    themeColors: ThemeColors,
    activeSweep: Float,
    activeColor: Color
) {
    val minDim = size.minDimension
    val center = Offset(size.width / 2f, size.height / 2f)
    val outerRadius = minDim * 0.435f
    val arcStrokeWidth = minDim * 0.068f
    val scaleRadius = outerRadius - arcStrokeWidth * 1.15f

    // Dual track: subtle background + crisper inner track line
    drawArc(
        color = themeColors.arcTrack,
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
        size = Size(outerRadius * 2, outerRadius * 2),
        style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Round)
    )

    if (activeSweep > 0.5f) {
        drawArc(
            color = activeColor,
            startAngle = GAUGE_START_ANGLE,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
            size = Size(outerRadius * 2, outerRadius * 2),
            style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Round)
        )
    }

    // Chronograph alternating dash and dot ticks
    val tickCount = 16
    val dotRadius = (minDim * 0.010f).coerceAtLeast(1.6f)
    for (i in 0..tickCount) {
        val angleRad = (GAUGE_START_ANGLE + (GAUGE_SWEEP_ANGLE * i / tickCount)) * PI.toFloat() / 180f
        val isLit = (GAUGE_SWEEP_ANGLE * i / tickCount) <= activeSweep
        val markColor = if (isLit) activeColor else themeColors.mutedText.copy(alpha = 0.5f)
        if (i % 2 == 0) {
            val rInner = scaleRadius - minDim * 0.032f
            drawLine(
                color = markColor,
                start = Offset(center.x + rInner * cos(angleRad), center.y + rInner * sin(angleRad)),
                end = Offset(center.x + scaleRadius * cos(angleRad), center.y + scaleRadius * sin(angleRad)),
                strokeWidth = (minDim * 0.011f).coerceAtLeast(1.8f),
                cap = StrokeCap.Round
            )
        } else {
            val rMid = scaleRadius - minDim * 0.014f
            drawCircle(
                color = markColor,
                radius = dotRadius,
                center = Offset(center.x + rMid * cos(angleRad), center.y + rMid * sin(angleRad))
            )
        }
    }
}

private fun DrawScope.drawWashiWoodblockDial(
    themeColors: ThemeColors,
    activeSweep: Float,
    activeColor: Color
) {
    val minDim = size.minDimension
    val center = Offset(size.width / 2f, size.height / 2f)
    val arcRadius = minDim * 0.415f
    val arcStrokeWidth = minDim * 0.088f
    val outerBaselineRadius = arcRadius + arcStrokeWidth * 0.65f

    // Woodblock outer ink frame ring for sharp daylight contrast
    drawArc(
        color = themeColors.onSurface.copy(alpha = 0.32f),
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(center.x - outerBaselineRadius, center.y - outerBaselineRadius),
        size = Size(outerBaselineRadius * 2, outerBaselineRadius * 2),
        style = Stroke(width = (minDim * 0.008f).coerceAtLeast(1.5f), cap = StrokeCap.Butt)
    )

    // Tonal paper track
    drawArc(
        color = themeColors.arcTrack,
        startAngle = GAUGE_START_ANGLE,
        sweepAngle = GAUGE_SWEEP_ANGLE,
        useCenter = false,
        topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
        size = Size(arcRadius * 2, arcRadius * 2),
        style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Butt)
    )

    if (activeSweep > 0.5f) {
        drawArc(
            color = activeColor,
            startAngle = GAUGE_START_ANGLE,
            sweepAngle = activeSweep,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2, arcRadius * 2),
            style = Stroke(width = arcStrokeWidth, cap = StrokeCap.Butt)
        )
    }

    // Bold inward wedge markers at 8 intervals
    val wedges = 8
    for (i in 0..wedges) {
        val angleDeg = GAUGE_START_ANGLE + (GAUGE_SWEEP_ANGLE * i / wedges)
        val angleRad = angleDeg * PI.toFloat() / 180f
        val perpRad = angleRad + PI.toFloat() / 2f
        val baseOuter = arcRadius - arcStrokeWidth * 0.58f
        val tipInner = baseOuter - minDim * 0.042f
        val halfBase = minDim * 0.014f

        val baseCenter = Offset(center.x + baseOuter * cos(angleRad), center.y + baseOuter * sin(angleRad))
        val tip = Offset(center.x + tipInner * cos(angleRad), center.y + tipInner * sin(angleRad))
        val left = Offset(baseCenter.x + halfBase * cos(perpRad), baseCenter.y + halfBase * sin(perpRad))
        val right = Offset(baseCenter.x - halfBase * cos(perpRad), baseCenter.y - halfBase * sin(perpRad))

        val wedgePath = Path().apply {
            moveTo(tip.x, tip.y)
            lineTo(left.x, left.y)
            lineTo(right.x, right.y)
            close()
        }
        val isLit = (GAUGE_SWEEP_ANGLE * i / wedges) <= activeSweep
        drawPath(
            path = wedgePath,
            color = if (isLit) themeColors.onSurface else themeColors.mutedText.copy(alpha = 0.6f)
        )
    }
}

