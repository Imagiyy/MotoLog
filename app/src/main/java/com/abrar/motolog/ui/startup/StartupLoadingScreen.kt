package com.abrar.motolog.ui.startup

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.R

/**
 * Branded cold-start loading screen displayed while settings and initial repository
 * state hydrate, preventing unstyled flashes and matching MotoLog's cockpit aesthetic.
 */
@Composable
fun StartupLoadingScreen(
    accentColor: Color = Color(0xFF00D4E5),
    backgroundColor: Color = Color(0xFF0B0E14),
    textColor: Color = Color(0xFFF5F5F7),
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "startup_loading")

    val arcSweep by infiniteTransition.animateFloat(
        initialValue = 30f,
        targetValue = 250f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "arc_sweep"
    )

    val sweepOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_offset"
    )

    val activeSegmentFloat by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "segment_bar"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.14f),
                        backgroundColor,
                        Color(0xFF05070B)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp)
        ) {
            Box(
                modifier = Modifier.size(144.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 3.dp.toPx()
                    drawCircle(
                        color = accentColor.copy(alpha = 0.16f),
                        style = Stroke(width = strokeWidth)
                    )
                    drawArc(
                        color = accentColor,
                        startAngle = sweepOffset - 90f,
                        sweepAngle = arcSweep,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                        size = size.copy(
                            width = size.width - strokeWidth,
                            height = size.height - strokeWidth
                        )
                    )
                }

                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_apex_gauge),
                    contentDescription = "MotoLog",
                    modifier = Modifier.size(118.dp)
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "MOTOLOG",
                color = textColor,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = 5.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "PRECISION TELEMETRY",
                color = accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 3.sp
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Racing TFT Segmented Shift-Bar Loading Indicator
            val activeIndex = activeSegmentFloat.toInt().coerceIn(0, 7)
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0 until 8) {
                    val isLit = i <= activeIndex
                    val barColor = when {
                        !isLit -> textColor.copy(alpha = 0.15f)
                        i >= 6 -> Color(0xFFFF3B30)
                        i >= 4 -> Color(0xFFFFEA00)
                        else -> accentColor
                    }
                    Box(
                        modifier = Modifier
                            .width(18.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Loading cockpit...",
                color = textColor.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

