package com.abrar.motolog.ui.live.retro

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.SemanticGpsColors
import com.abrar.motolog.ui.theme.motoColors
import kotlinx.coroutines.delay

/**
 * Glove-friendly 2-second hold-to-stop button meeting the 56dp minimum touch target.
 * Requires sustained press for [holdDurationMs] to prevent accidental stops on bumps.
 */
@Composable
fun ThemedHoldToStopButton(
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Hold to stop",
    holdDurationMs: Long = TrackingConstants.HOLD_TO_STOP_DURATION_MS,
    containerColor: Color = SemanticGpsColors.Error.copy(alpha = 0.22f),
    fillColor: Color = SemanticGpsColors.Error,
    textColor: Color = MaterialTheme.motoColors.onSurface,
    cornerRadius: Dp = 12.dp
) {
    val currentOnStopConfirmed by rememberUpdatedState(onStopConfirmed)
    val haptic = LocalHapticFeedback.current
    var isHolding by remember { mutableStateOf(false) }
    var rawProgress by remember { mutableFloatStateOf(0f) }
    var showAccessibleConfirm by remember { mutableStateOf(false) }

    if (showAccessibleConfirm) {
        AlertDialog(
            onDismissRequest = { showAccessibleConfirm = false },
            title = { Text("Stop ride?", fontWeight = FontWeight.Bold) },
            text = { Text("The ride will be stopped and saved.") },
            confirmButton = {
                Button(
                    onClick = {
                        showAccessibleConfirm = false
                        currentOnStopConfirmed()
                    },
                    modifier = Modifier.heightIn(min = 56.dp)
                ) {
                    Text("Stop ride")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAccessibleConfirm = false },
                    modifier = Modifier.heightIn(min = 56.dp)
                ) {
                    Text("Keep riding")
                }
            }
        )
    }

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

    val activeTextColor = if (animatedProgress > 0.45f) SemanticGpsColors.OnSemanticDark else textColor

    Box(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor)
            .semantics {
                role = Role.Button
                contentDescription = "Hold for ${holdDurationMs / 1000} seconds to stop ride"
                // Accessibility services (TalkBack, Switch Access) cannot perform a timed
                // press-and-hold, so expose click/long-click actions that open a confirmation.
                onClick(label = "Stop ride") {
                    showAccessibleConfirm = true
                    true
                }
                onLongClick(label = "Stop ride") {
                    showAccessibleConfirm = true
                    true
                }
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
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(fillColor)
            )
        }

        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val strokeWidth = 2.5.dp.toPx()
                drawCircle(
                    color = activeTextColor.copy(alpha = 0.3f),
                    style = Stroke(width = strokeWidth)
                )
                if (animatedProgress > 0f) {
                    drawArc(
                        color = activeTextColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }

            Text(
                text = if (isHolding) "Keep holding..." else label,
                color = activeTextColor,
                style = MotoLogTelemetryTypography.midRideAction,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Convenience wrapper for 2-second hold-to-stop button using current [ThemeColors].
 */
@Composable
fun RetroHoldToStopButton(
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Hold to stop"
) {
    val themeColors = MaterialTheme.motoColors
    ThemedHoldToStopButton(
        onStopConfirmed = onStopConfirmed,
        modifier = modifier,
        label = label,
        containerColor = if (themeColors.isLight) {
            themeColors.gpsError.copy(alpha = 0.16f)
        } else {
            themeColors.gpsError.copy(alpha = 0.24f)
        },
        fillColor = themeColors.gpsError,
        textColor = themeColors.onSurface
    )
}
