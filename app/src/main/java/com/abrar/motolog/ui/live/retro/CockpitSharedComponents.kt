package com.abrar.motolog.ui.live.retro

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.SemanticGpsColors
import com.abrar.motolog.ui.theme.ThemeColors

enum class JewelColor(val activeColor: Color) {
    GREEN(SemanticGpsColors.Good),
    AMBER(SemanticGpsColors.Warning),
    RED(SemanticGpsColors.Error)
}

/**
 * Calm matte status indicator dot + >=16sp label for live cockpit and map HUD.
 */
@Composable
fun RetroJewelLamp(
    label: String,
    isActive: Boolean,
    color: JewelColor,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    dotSize: Dp = 10.dp,
    shouldBlink: Boolean = false
) {
    val blinkAlpha = if (shouldBlink && isActive) {
        val infiniteTransition = rememberInfiniteTransition(label = "status_blink")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 600),
                repeatMode = RepeatMode.Reverse
            ),
            label = "status_alpha"
        )
        alpha
    } else {
        1f
    }

    val dotColor = if (isActive) {
        color.activeColor.copy(alpha = blinkAlpha)
    } else {
        themeColors.mutedText.copy(alpha = 0.28f)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            color = if (isActive) themeColors.onSurface else themeColors.mutedText,
            style = MotoLogTelemetryTypography.midRideLabel,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Shared tonal 48dp+ Moving/Overall toggle strip paired cleanly with HorizontalPager swipe.
 */
@Composable
fun MovingOverallModeToggle(
    showOverallStats: Boolean,
    onSelectMode: (Boolean) -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(themeColors.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val options = listOf(false to "Moving", true to "Overall")
        options.forEach { (overall, title) ->
            val selected = showOverallStats == overall
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) themeColors.accentContainer else Color.Transparent
                    )
                    .clickable { onSelectMode(overall) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    color = if (selected) themeColors.onAccentContainer else themeColors.mutedText,
                    style = MotoLogTelemetryTypography.midRideAction,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Active ride controls row with tonal Pause/Resume button and 2-second Hold-to-Stop button.
 */
@Composable
fun ThemedCockpitControlsRow(
    isPaused: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    pauseLabel: String = "Pause",
    resumeLabel: String = "Resume",
    stopLabel: String = "Hold to stop",
    cornerRadius: Dp = 12.dp
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val pauseContainer = if (isPaused) {
            themeColors.accent
        } else {
            themeColors.surfaceVariant
        }
        val pauseTextColor = if (isPaused) {
            themeColors.onAccent
        } else {
            themeColors.onSurface
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(cornerRadius))
                .background(pauseContainer)
                .clickable {
                    if (isPaused) onResumeClick() else onPauseClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isPaused) resumeLabel else pauseLabel,
                color = pauseTextColor,
                style = MotoLogTelemetryTypography.midRideAction,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        ThemedHoldToStopButton(
            onStopConfirmed = onStopConfirmed,
            label = stopLabel,
            containerColor = if (themeColors.isLight) {
                themeColors.gpsError.copy(alpha = 0.16f)
            } else {
                themeColors.gpsError.copy(alpha = 0.24f)
            },
            fillColor = themeColors.gpsError,
            textColor = themeColors.onSurface,
            cornerRadius = cornerRadius,
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
        )
    }
}
