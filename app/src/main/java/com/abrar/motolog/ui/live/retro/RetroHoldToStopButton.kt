package com.abrar.motolog.ui.live.retro

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.ui.theme.JewelRed
import com.abrar.motolog.ui.theme.RetroBrass
import com.abrar.motolog.ui.theme.RetroIvory
import kotlinx.coroutines.delay

/**
 * Glove-friendly 2-second hold-to-stop button meeting the 56dp minimum touch target.
 * Requires sustained press for [holdDurationMs] to prevent accidental stops on bumps.
 */
@Composable
fun ThemedHoldToStopButton(
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "HOLD TO STOP",
    holdDurationMs: Long = TrackingConstants.HOLD_TO_STOP_DURATION_MS,
    borderColor: Color = RetroBrass,
    gradientColors: List<Color> = listOf(
        Color(0xFF5E1717),
        Color(0xFF2C0B0B)
    ),
    textColor: Color = RetroIvory,
    cornerRadius: Dp = 8.dp
) {
    val currentOnStopConfirmed by rememberUpdatedState(onStopConfirmed)
    val haptic = LocalHapticFeedback.current
    var isHolding by remember { mutableStateOf(false) }
    var rawProgress by remember { mutableFloatStateOf(0f) }

    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = if (isHolding) 40 else 180),
        label = "holdToStopProgress"
    )

    LaunchedEffect(isHolding, holdDurationMs) {
        if (!isHolding) {
            rawProgress = 0f
            return@LaunchedEffect
        }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val startMs = System.currentTimeMillis()
        while (true) {
            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val fraction = (elapsed.toFloat() / holdDurationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            rawProgress = fraction
            if (fraction >= 1f) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnStopConfirmed()
                break
            }
            delay(16L)
        }
    }

    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.verticalGradient(colors = gradientColors))
            .border(
                width = if (isHolding) 2.dp else 1.5.dp,
                color = if (isHolding) JewelRed else borderColor,
                shape = RoundedCornerShape(cornerRadius)
            )
            .semantics {
                role = Role.Button
                contentDescription = "Hold for ${holdDurationMs / 1000} seconds to stop ride"
            }
            .pointerInput(holdDurationMs) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isHolding = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        isHolding = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Horizontal fill sweep inside the button proportional to hold duration
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(JewelRed.copy(alpha = 0.55f))
            )
        }

        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val strokeWidth = 2.5.dp.toPx()
                drawCircle(
                    color = textColor.copy(alpha = 0.25f),
                    style = Stroke(width = strokeWidth)
                )
                if (animatedProgress > 0f) {
                    drawArc(
                        color = textColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }

            Text(
                text = if (isHolding) "HOLD..." else label,
                color = textColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Vintage stop button wrapper with classic kill-switch styling.
 */
@Composable
fun RetroHoldToStopButton(
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "HOLD TO STOP"
) {
    ThemedHoldToStopButton(
        onStopConfirmed = onStopConfirmed,
        modifier = modifier,
        label = label
    )
}

