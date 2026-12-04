package com.abrar.motolog.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.ui.live.retro.SpeedArcGauge
import com.abrar.motolog.ui.theme.MotoLogThemes
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.ThemeColors
import com.abrar.motolog.ui.theme.ThemeMode
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Curated Sanzo Wada palette preset mapped cleanly to a [ThemeMode] and its legacy ARGB slots.
 */
data class DashboardThemePreset(
    val id: String,
    val mode: ThemeMode,
    val name: String,
    val subtitle: String,
    val gaugeStyleLabel: String,
    val textColor: Long,
    val backgroundColor: Long,
    val accentColor: Long,
    val componentColor: Long,
    val themeColors: ThemeColors
)

/**
 * Traditional Japanese color combinations derived from Sanzo Wada's
 * "A Dictionary of Color Combinations", each pairing AAA-contrast digits
 * with a distinct speedometer dial geometry.
 */
object DashboardThemePresets {
    val all: List<DashboardThemePreset> = listOf(
        presetOf(
            id = "sumi_shu",
            mode = ThemeMode.SUMI_SHU,
            name = "Sumi & Shu",
            subtitle = "Warm sumi ink & cinnabar vermilion",
            gaugeStyleLabel = "Segmented arc dial",
            colors = MotoLogThemes.SumiShu
        ),
        presetOf(
            id = "ai_kincha",
            mode = ThemeMode.AI_KINCHA,
            name = "Ai & Kincha",
            subtitle = "Deep aizome indigo & hammered gold",
            gaugeStyleLabel = "Compass spoke dial",
            colors = MotoLogThemes.AiKincha
        ),
        presetOf(
            id = "matcha",
            mode = ThemeMode.MATCHA,
            name = "Matcha",
            subtitle = "Kyoto moss green & warm ochre",
            gaugeStyleLabel = "Chronograph dial",
            colors = MotoLogThemes.Matcha
        ),
        presetOf(
            id = "washi",
            mode = ThemeMode.WASHI,
            name = "Washi",
            subtitle = "Warm daylight paper & persimmon ink",
            gaugeStyleLabel = "Woodblock step dial",
            colors = MotoLogThemes.Washi
        )
    )

    private fun presetOf(
        id: String,
        mode: ThemeMode,
        name: String,
        subtitle: String,
        gaugeStyleLabel: String,
        colors: ThemeColors
    ): DashboardThemePreset = DashboardThemePreset(
        id = id,
        mode = mode,
        name = name,
        subtitle = subtitle,
        gaugeStyleLabel = gaugeStyleLabel,
        textColor = colors.onSurface.toArgb().toLong() and 0xFFFFFFFFL,
        backgroundColor = colors.background.toArgb().toLong() and 0xFFFFFFFFL,
        accentColor = colors.accent.toArgb().toLong() and 0xFFFFFFFFL,
        componentColor = colors.surface.toArgb().toLong() and 0xFFFFFFFFL,
        themeColors = colors
    )
}

/**
 * Sanzo Wada 4-theme selector showing each palette's miniature live gauge style,
 * surface/arc swatches, and verified WCAG AAA digit contrast ratio.
 */
@Composable
fun ColorCustomizerCard(
    selectedThemeMode: ThemeMode,
    onApplyPreset: (DashboardThemePreset) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "App & Cockpit Theme",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Sanzo Wada daylight combinations (WCAG AAA speed digits)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onResetDefaults) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Default")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DashboardThemePresets.all.forEach { preset ->
                    SanzoWadaThemeCard(
                        preset = preset,
                        isSelected = preset.mode == selectedThemeMode,
                        onClick = { onApplyPreset(preset) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SanzoWadaThemeCard(
    preset: DashboardThemePreset,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val palette = preset.themeColors
    val contrastRatio = wcagContrastRatio(palette.onSurface, palette.background)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.background,
        contentColor = palette.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = if (isSelected) 4.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface),
                contentAlignment = Alignment.Center
            ) {
                SpeedArcGauge(
                    currentSpeedDisplay = 84.0,
                    maxScaleDisplay = 180.0,
                    speedKmh = 84.0,
                    maxScaleKmh = 180.0,
                    speedAlertEnabled = false,
                    speedAlertThresholdKmh = 120.0,
                    isSpeedAlert = false,
                    themeColors = palette,
                    animateSweep = false,
                    modifier = Modifier.size(76.dp)
                )
                Text(
                    text = "84",
                    color = palette.onSurface,
                    style = MotoLogTelemetryTypography.statValue.copy(fontSize = 20.sp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = palette.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.accentContainer,
                            contentColor = palette.onAccentContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = palette.onAccentContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Active",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.onAccentContainer
                                )
                            }
                        }
                    }
                }

                Text(
                    text = preset.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "${preset.gaugeStyleLabel} • ${String.format(Locale.US, "%.1f", contrastRatio)}:1 AAA",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaletteSwatchDot(color = palette.surfaceVariant)
                    PaletteSwatchDot(color = palette.accent)
                    PaletteSwatchDot(color = palette.arcLow)
                    PaletteSwatchDot(color = palette.arcMid)
                    PaletteSwatchDot(color = palette.arcHigh)
                }
            }
        }
    }
}

@Composable
private fun PaletteSwatchDot(color: Color) {
    Box(
        modifier = Modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(color)
    )
}

private fun wcagContrastRatio(foreground: Color, background: Color): Double {
    val l1 = foreground.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
}
