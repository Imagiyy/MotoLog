package com.abrar.motolog.ui.settings

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class ColorRole(
    val shortLabel: String,
    val title: String,
    val description: String,
    val palette: List<Long>
) {
    TEXT(
        shortLabel = "Text",
        title = "Primary Text & Speed Digits",
        description = "Live speedometer numerals, headings, telemetry values, and labels",
        palette = listOf(
            0xFFFFFFFFL,
            0xFFF0F6FFL,
            0xFF00E5FFL,
            0xFF00E676L,
            0xFFFFE600L,
            0xFFFFB300L,
            0xFFFF9100L,
            0xFFFF5252L,
            0xFF82B1FFL,
            0xFF111318L
        )
    ),
    ACCENT(
        shortLabel = "Accent",
        title = "Accent & Highlight",
        description = "Gauge arc sweep, active tabs, buttons, progress rings, and highlights",
        palette = listOf(
            0xFF00D4E5L,
            0xFF00E676L,
            0xFF2979FFL,
            0xFFFF9100L,
            0xFFFF1744L,
            0xFFFFD600L,
            0xFFD500F9L,
            0xFF1DE9B6L,
            0xFF0066CCL,
            0xFFFFFFFFL
        )
    ),
    BACKGROUND(
        shortLabel = "Background",
        title = "Screen & Canvas Background",
        description = "Base background for the cockpit, lists, maps, and navigation chrome",
        palette = listOf(
            0xFF000000L,
            0xFF030508L,
            0xFF080C14L,
            0xFF040B07L,
            0xFF0A0406L,
            0xFF0A0704L,
            0xFF121316L,
            0xFF1A1E24L,
            0xFFECEFF4L,
            0xFFF4F6F9L
        )
    ),
    SURFACE(
        shortLabel = "Surface",
        title = "Cards & Containers",
        description = "Telemetry cards, metric tiles, sheets, and dialog surfaces",
        palette = listOf(
            0xFF000000L,
            0xFF0D0F14L,
            0xFF141720L,
            0xFF0C1A12L,
            0xFF170B0FL,
            0xFF17120BL,
            0xFF1C2028L,
            0xFF242933L,
            0xFFE2E6EEL,
            0xFFFFFFFFL
        )
    )
}

data class DashboardThemePreset(
    val id: String,
    val name: String,
    val textColor: Long,
    val backgroundColor: Long,
    val accentColor: Long,
    val componentColor: Long
)

object DashboardThemePresets {
    val all: List<DashboardThemePreset> = listOf(
        DashboardThemePreset(
            id = "racing_tft",
            name = "Racing TFT",
            textColor = 0xFFFFFFFFL,
            backgroundColor = 0xFF030508L,
            accentColor = 0xFF00D4E5L,
            componentColor = 0xFF0D0F14L
        ),
        DashboardThemePreset(
            id = "amoled_stealth",
            name = "AMOLED Stealth",
            textColor = 0xFFF5F7FAL,
            backgroundColor = 0xFF000000L,
            accentColor = 0xFF00E5FFL,
            componentColor = 0xFF0B0D11L
        ),
        DashboardThemePreset(
            id = "kawasaki_lime",
            name = "Track Lime",
            textColor = 0xFFF2FFF5L,
            backgroundColor = 0xFF040B07L,
            accentColor = 0xFF00E676L,
            componentColor = 0xFF0C1A12L
        ),
        DashboardThemePreset(
            id = "ducati_corsa",
            name = "Corsa Red",
            textColor = 0xFFFFFFFFL,
            backgroundColor = 0xFF0A0406L,
            accentColor = 0xFFFF1744L,
            componentColor = 0xFF170B0FL
        ),
        DashboardThemePreset(
            id = "ktm_rally",
            name = "Rally Orange",
            textColor = 0xFFFFF8F0L,
            backgroundColor = 0xFF0A0704L,
            accentColor = 0xFFFF9100L,
            componentColor = 0xFF17120BL
        ),
        DashboardThemePreset(
            id = "hi_vis_day",
            name = "Hi-Vis Yellow",
            textColor = 0xFFFFE600L,
            backgroundColor = 0xFF000000L,
            accentColor = 0xFF00E5FFL,
            componentColor = 0xFF101218L
        ),
        DashboardThemePreset(
            id = "yamaha_blue",
            name = "GP Blue",
            textColor = 0xFFF0F6FFL,
            backgroundColor = 0xFF040812L,
            accentColor = 0xFF2979FFL,
            componentColor = 0xFF0C1426L
        ),
        DashboardThemePreset(
            id = "daylight_mono",
            name = "Daylight Clean",
            textColor = 0xFF111318L,
            backgroundColor = 0xFFF4F6F9L,
            accentColor = 0xFF0066CCL,
            componentColor = 0xFFFFFFFFL
        )
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorCustomizerCard(
    textColor: Long,
    bgColor: Long,
    accentColor: Long,
    componentColor: Long,
    onSelectTextColor: (Long) -> Unit,
    onSelectBgColor: (Long) -> Unit,
    onSelectAccentColor: (Long) -> Unit,
    onSelectComponentColor: (Long) -> Unit,
    onApplyPreset: (DashboardThemePreset) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeRole by remember { mutableStateOf(ColorRole.ACCENT) }
    var showFineTuner by remember { mutableStateOf(false) }

    val persistedRoleColor = when (activeRole) {
        ColorRole.TEXT -> textColor
        ColorRole.ACCENT -> accentColor
        ColorRole.BACKGROUND -> bgColor
        ColorRole.SURFACE -> componentColor
    }

    // Local draft tracks live HSV dragging at 60fps and persists on release.
    var draftRoleColor by remember(activeRole, persistedRoleColor) {
        mutableStateOf(persistedRoleColor)
    }

    val previewTextColor = if (activeRole == ColorRole.TEXT) draftRoleColor else textColor
    val previewBgColor = if (activeRole == ColorRole.BACKGROUND) draftRoleColor else bgColor
    val previewAccentColor = if (activeRole == ColorRole.ACCENT) draftRoleColor else accentColor
    val previewComponentColor = if (activeRole == ColorRole.SURFACE) draftRoleColor else componentColor

    val commitRoleColor: (ColorRole, Long) -> Unit = { role, color ->
        when (role) {
            ColorRole.TEXT -> onSelectTextColor(color)
            ColorRole.ACCENT -> onSelectAccentColor(color)
            ColorRole.BACKGROUND -> onSelectBgColor(color)
            ColorRole.SURFACE -> onSelectComponentColor(color)
        }
    }

    val minContrastRatio = remember(previewTextColor, previewBgColor, previewComponentColor) {
        min(
            wcagContrastRatio(previewTextColor, previewBgColor),
            wcagContrastRatio(previewTextColor, previewComponentColor)
        )
    }

    val matchingPresetId = remember(previewTextColor, previewBgColor, previewAccentColor, previewComponentColor) {
        DashboardThemePresets.all.firstOrNull { preset ->
            sameRgb(preset.textColor, previewTextColor) &&
                sameRgb(preset.backgroundColor, previewBgColor) &&
                sameRgb(preset.accentColor, previewAccentColor) &&
                sameRgb(preset.componentColor, previewComponentColor)
        }?.id
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Card Header + Readability Badge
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
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "App Theme & Colors",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pick a quick theme or customize each element",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                ContrastStatusPill(
                    contrastRatio = minContrastRatio,
                    onAutoFix = if (minContrastRatio < 4.5f) {
                        {
                            val lightText = 0xFFF5F5F7L
                            val darkText = 0xFF101318L
                            val lightRatio = min(
                                wcagContrastRatio(lightText, previewBgColor),
                                wcagContrastRatio(lightText, previewComponentColor)
                            )
                            val darkRatio = min(
                                wcagContrastRatio(darkText, previewBgColor),
                                wcagContrastRatio(darkText, previewComponentColor)
                            )
                            val bestText = if (lightRatio >= darkRatio) lightText else darkText
                            onSelectTextColor(bestText)
                            if (activeRole == ColorRole.TEXT) {
                                draftRoleColor = bestText
                            }
                        }
                    } else null
                )
            }

            // Live Mini Cockpit Preview
            LiveCockpitPreview(
                textColor = previewTextColor,
                bgColor = previewBgColor,
                accentColor = previewAccentColor,
                componentColor = previewComponentColor
            )

            // 1-Tap Ride Presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Quick Themes",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DashboardThemePresets.all.forEach { preset ->
                        PresetThemeChip(
                            preset = preset,
                            selected = preset.id == matchingPresetId,
                            onClick = { onApplyPreset(preset) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            // Inline Role Selector Tabs
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Customize Element",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ColorRole.entries.forEach { role ->
                        val isSelected = role == activeRole
                        val roleColor = when (role) {
                            ColorRole.TEXT -> previewTextColor
                            ColorRole.ACCENT -> previewAccentColor
                            ColorRole.BACKGROUND -> previewBgColor
                            ColorRole.SURFACE -> previewComponentColor
                        }
                        Surface(
                            onClick = { activeRole = role },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(7.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(Color(roleColor))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                                            CircleShape
                                        )
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = role.shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Active Role Header + Fine Tune Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeRole.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = activeRole.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { showFineTuner = !showFineTuner },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp),
                        colors = if (showFineTuner) {
                            ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            )
                        } else {
                            ButtonDefaults.outlinedButtonColors()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (showFineTuner) "Done" else "Custom",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Multi-column Wrap Swatches (no awkward horizontal scrolling)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    activeRole.palette.forEach { swatchColor ->
                        val isSelected = sameRgb(draftRoleColor, swatchColor)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(swatchColor))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                    },
                                    shape = CircleShape
                                )
                                .clickable {
                                    draftRoleColor = swatchColor
                                    commitRoleColor(activeRole, swatchColor)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = if (Color(swatchColor).luminance() > 0.5f) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Inline Smooth HSV Sliders + Hex Editor
                if (showFineTuner) {
                    InlineHsvColorTuner(
                        draftColor = draftRoleColor,
                        onDraftChange = { draftRoleColor = it },
                        onCommitColor = { committed ->
                            draftRoleColor = committed
                            commitRoleColor(activeRole, committed)
                        }
                    )
                }
            }

            // Reset Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onResetDefaults) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset to Defaults")
                }
            }
        }
    }
}

@Composable
private fun ContrastStatusPill(
    contrastRatio: Float,
    onAutoFix: (() -> Unit)? = null
) {
    val isLowContrast = contrastRatio < 4.5f
    val gradeLabel = when {
        contrastRatio >= 7.0f -> "AAA ${String.format(Locale.US, "%.1f", contrastRatio)}:1"
        contrastRatio >= 4.5f -> "AA ${String.format(Locale.US, "%.1f", contrastRatio)}:1"
        else -> "Low ${String.format(Locale.US, "%.1f", contrastRatio)}:1"
    }
    val pillBg = if (isLowContrast) {
        Color(0x33FFA726)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    }
    val pillFg = if (isLowContrast) {
        Color(0xFFFFB74D)
    } else {
        MaterialTheme.colorScheme.primary
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = pillBg
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isLowContrast) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = pillFg,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Text(
                    text = gradeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = pillFg
                )
            }
        }
        if (isLowContrast && onAutoFix != null) {
            Surface(
                onClick = onAutoFix,
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "Fix",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveCockpitPreview(
    textColor: Long,
    bgColor: Long,
    accentColor: Long,
    componentColor: Long
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(bgColor))
            .border(1.5.dp, Color(accentColor), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "86",
                    color = Color(textColor),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 30.sp
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "KM/H",
                    color = Color(accentColor),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(componentColor))
                    .border(
                        width = 0.8.dp,
                        color = Color(accentColor).copy(alpha = 0.35f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(vertical = 6.dp, horizontal = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Text(
                        text = "42.5 KM",
                        color = Color(textColor),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "TIME 38:12",
                        color = Color(textColor).copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "AVG 67",
                        color = Color(accentColor),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetThemeChip(
    preset: DashboardThemePreset,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
        },
        border = androidx.compose.foundation.BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Two-tone swatch badge (background + accent)
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(preset.backgroundColor))
                    .border(2.dp, Color(preset.accentColor), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Color(preset.textColor))
                )
            }
            Text(
                text = preset.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun InlineHsvColorTuner(
    draftColor: Long,
    onDraftChange: (Long) -> Unit,
    onCommitColor: (Long) -> Unit
) {
    val initialHsv = remember(draftColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(draftColor.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember { mutableFloatStateOf(initialHsv[2]) }

    // Keep HSV sliders synced when user taps a swatch or preset externally.
    LaunchedEffect(draftColor) {
        val currentComputed = hsvToLong(hue, saturation, brightness)
        if (!sameRgb(currentComputed, draftColor)) {
            val next = FloatArray(3)
            AndroidColor.colorToHSV(draftColor.toInt(), next)
            hue = next[0]
            saturation = next[1]
            brightness = next[2]
        }
    }

    val currentHex = String.format(Locale.US, "%06X", draftColor and 0xFFFFFFL)
    var hexInput by remember(currentHex) { mutableStateOf(currentHex) }
    val focusManager = LocalFocusManager.current

    val parsedHex: Long? = remember(hexInput) {
        val clean = hexInput.removePrefix("#").trim()
        if (clean.length == 6) {
            clean.toLongOrNull(16)?.let { 0xFF000000L or it }
        } else {
            null
        }
    }

    val hueSpectrum = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }

    val satZeroColor = Color(hsvToLong(hue, 0f, brightness))
    val satFullColor = Color(hsvToLong(hue, 1f, brightness))
    val valZeroColor = Color.Black
    val valFullColor = Color(hsvToLong(hue, saturation, 1f))

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GradientColorBar(
                label = "Hue",
                fraction = (hue / 360f).coerceIn(0f, 1f),
                colors = hueSpectrum,
                onFractionChange = { frac ->
                    hue = frac * 360f
                    onDraftChange(hsvToLong(hue, saturation, brightness))
                },
                onRelease = {
                    onCommitColor(hsvToLong(hue, saturation, brightness))
                }
            )

            GradientColorBar(
                label = "Saturation",
                fraction = saturation.coerceIn(0f, 1f),
                colors = listOf(satZeroColor, satFullColor),
                onFractionChange = { frac ->
                    saturation = frac
                    onDraftChange(hsvToLong(hue, saturation, brightness))
                },
                onRelease = {
                    onCommitColor(hsvToLong(hue, saturation, brightness))
                }
            )

            GradientColorBar(
                label = "Brightness",
                fraction = brightness.coerceIn(0f, 1f),
                colors = listOf(valZeroColor, valFullColor),
                onFractionChange = { frac ->
                    brightness = frac
                    onDraftChange(hsvToLong(hue, saturation, brightness))
                },
                onRelease = {
                    onCommitColor(hsvToLong(hue, saturation, brightness))
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(draftColor))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val filtered = raw.uppercase(Locale.US).filter { it in "0123456789ABCDEF#" }.take(7)
                        hexInput = filtered
                    },
                    singleLine = true,
                    prefix = { Text("#") },
                    label = { Text("HEX") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            parsedHex?.let(onCommitColor)
                            focusManager.clearFocus()
                        }
                    ),
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        parsedHex?.let(onCommitColor)
                        focusManager.clearFocus()
                    },
                    enabled = parsedHex != null && !sameRgb(parsedHex, draftColor),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Apply")
                }
            }
        }
    }
}

@Composable
private fun GradientColorBar(
    label: String,
    fraction: Float,
    colors: List<Color>,
    onFractionChange: (Float) -> Unit,
    onRelease: () -> Unit
) {
    val latestOnFractionChange by rememberUpdatedState(onFractionChange)
    val latestOnRelease by rememberUpdatedState(onRelease)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        latestOnFractionChange((offset.x / width).coerceIn(0f, 1f))
                        latestOnRelease()
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { latestOnRelease() },
                        onDragCancel = { latestOnRelease() }
                    ) { change, _ ->
                        change.consume()
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        latestOnFractionChange((change.position.x / width).coerceIn(0f, 1f))
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(colors = colors),
                    size = size
                )
                val thumbX = (fraction * size.width).coerceIn(10.dp.toPx(), size.width - 10.dp.toPx())
                val center = Offset(thumbX, size.height / 2f)
                drawCircle(
                    color = Color.White,
                    radius = 9.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = Color(0xAA000000),
                    radius = 9.dp.toPx(),
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

private fun hsvToLong(hue: Float, saturation: Float, value: Float): Long {
    val rgb = AndroidColor.HSVToColor(
        floatArrayOf(
            hue.coerceIn(0f, 360f),
            saturation.coerceIn(0f, 1f),
            value.coerceIn(0f, 1f)
        )
    )
    return 0xFF000000L or (rgb.toLong() and 0xFFFFFFL)
}

private fun sameRgb(a: Long, b: Long): Boolean = (a and 0xFFFFFFL) == (b and 0xFFFFFFL)

private fun wcagContrastRatio(foregroundArgb: Long, backgroundArgb: Long): Float {
    val l1 = Color(foregroundArgb).luminance()
    val l2 = Color(backgroundArgb).luminance()
    val bright = max(l1, l2)
    val dark = min(l1, l2)
    return (bright + 0.05f) / (dark + 0.05f)
}

