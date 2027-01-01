package com.abrar.motolog.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.stats.Achievement
import com.abrar.motolog.shared.domain.stats.AchievementMetric
import com.abrar.motolog.shared.domain.stats.AchievementStatus
import com.abrar.motolog.shared.domain.stats.DistanceScope
import com.abrar.motolog.shared.domain.stats.RideRecord
import com.abrar.motolog.shared.domain.stats.RideRecords
import com.abrar.motolog.shared.domain.stats.RidingStreaks
import com.abrar.motolog.shared.domain.stats.StatsPeriodType
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.util.FormatUtils
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToRideDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Stats",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                !uiState.hasAnyRides -> EmptyStats()
                else -> StatsContent(
                    state = uiState,
                    onSelectPeriodType = viewModel::selectPeriodType,
                    onPrevious = viewModel::showPreviousPeriod,
                    onNext = viewModel::showNextPeriod,
                    onOpenRide = onNavigateToRideDetail
                )
            }
        }
    }
}

@Composable
private fun StatsContent(
    state: StatsUiState,
    onSelectPeriodType: (StatsPeriodType) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenRide: (Long) -> Unit
) {
    val metric = state.useMetricUnits
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "period") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(4.dp))
                PeriodSelector(selected = state.periodType, onSelect = onSelectPeriodType)
                if (state.periodType != StatsPeriodType.ALL_TIME) {
                    PeriodNavigator(
                        label = state.periodLabel,
                        canGoPrevious = state.canGoPrevious,
                        canGoNext = state.canGoNext,
                        onPrevious = onPrevious,
                        onNext = onNext
                    )
                }
            }
        }

        item(key = "totals") { TotalsCard(state) }

        if (state.chart.isNotEmpty()) {
            item(key = "chart") {
                DistanceChartCard(bars = state.chart, periodType = state.periodType, useMetricUnits = metric)
            }
        }

        if (state.bikeBreakdown.isNotEmpty()) {
            item(key = "bikes") { BikeBreakdownCard(state.bikeBreakdown, metric) }
        }

        item(key = "streaks") { StreaksCard(state.streaks) }

        if (!state.records.isEmpty) {
            item(key = "records") { RecordsCard(state.records, metric, onOpenRide) }
        }

        item(key = "achievements_header") {
            SectionTitle(
                title = "Achievements",
                trailing = "${state.unlockedCount} of ${state.achievements.size}"
            )
        }
        val rows = state.achievements.chunked(2)
        rows.forEachIndexed { index, pair ->
            item(key = "achievement_row_$index") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { status ->
                        AchievementTile(
                            status = status,
                            useMetricUnits = metric,
                            onOpenRide = onOpenRide,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        item(key = "footer") { Spacer(Modifier.height(24.dp)) }
    }
}

private val periodOptions = listOf(
    StatsPeriodType.WEEK to "Week",
    StatsPeriodType.MONTH to "Month",
    StatsPeriodType.YEAR to "Year",
    StatsPeriodType.ALL_TIME to "All time"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodSelector(selected: StatsPeriodType, onSelect: (StatsPeriodType) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        periodOptions.forEachIndexed { index, (type, label) ->
            SegmentedButton(
                selected = selected == type,
                onClick = { onSelect(type) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = periodOptions.size),
                label = { Text(label, maxLines = 1) }
            )
        }
    }
}

@Composable
private fun PeriodNavigator(
    label: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrevious, enabled = canGoPrevious) {
            Icon(Icons.Default.ChevronLeft, contentDescription = "Previous period")
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onNext, enabled = canGoNext) {
            Icon(Icons.Default.ChevronRight, contentDescription = "Next period")
        }
    }
}

@Composable
private fun StatsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) { content() }
    }
}

@Composable
private fun SectionTitle(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TotalsCard(state: StatsUiState) {
    val totals = state.totals
    val metric = state.useMetricUnits
    StatsCard {
        Text(
            text = "Distance",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = UnitConverter.formatDistanceWithUnit(totals.distanceMeters, metric),
            style = MotoLogTelemetryTypography.distanceHero,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (totals.rideCount == 0) {
            Text(
                text = "No rides in this period",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@StatsCard
        }
        Spacer(Modifier.height(12.dp))
        val cells = listOf(
            "Rides" to "${totals.rideCount}",
            "Riding time" to FormatUtils.formatDurationDescriptive(totals.movingTimeMs),
            "Avg speed" to UnitConverter.formatSpeedFromMsWithUnit(totals.avgMovingSpeedMps, metric),
            "Top speed" to UnitConverter.formatSpeedFromMsWithUnit(totals.topSpeedMps, metric),
            "Climbed" to if (totals.elevationGainMeters > 0.0) {
                UnitConverter.formatElevationWithUnit(totals.elevationGainMeters, metric)
            } else {
                "—"
            },
            "Deepest lean" to if (totals.deepestLeanDeg > 0f) "${totals.deepestLeanDeg.roundToInt()}°" else "—"
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            cells.chunked(3).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    row.forEach { (label, value) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = value,
                                style = MotoLogTelemetryTypography.statValue,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DistanceChartCard(bars: List<StatsChartBar>, periodType: StatsPeriodType, useMetricUnits: Boolean) {
    var selectedIndex by remember(bars) { mutableStateOf<Int?>(null) }
    val maxMeters = bars.maxOf { it.distanceMeters }
    val barColor = MaterialTheme.colorScheme.primary
    val selectedColor = MaterialTheme.colorScheme.primary
    val dimColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val emptyColor = MaterialTheme.colorScheme.outlineVariant
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)

    StatsCard {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when (periodType) {
                    StatsPeriodType.WEEK -> "Distance per day"
                    StatsPeriodType.MONTH -> "Distance per week"
                    StatsPeriodType.YEAR -> "Distance per month"
                    StatsPeriodType.ALL_TIME -> "Distance per year"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            val active = selectedIndex?.let { bars.getOrNull(it) }
            Text(
                text = if (active != null) {
                    "${active.detailLabel} · ${UnitConverter.formatDistanceWithUnit(active.distanceMeters, useMetricUnits)}"
                } else {
                    "Most ${UnitConverter.formatDistanceWithUnit(maxMeters, useMetricUnits)}"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(12.dp))
        val chartDescription = bars.joinToString {
            "${it.detailLabel} ${UnitConverter.formatDistanceWithUnit(it.distanceMeters, useMetricUnits)}"
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .semantics { contentDescription = chartDescription }
                .pointerInput(bars) {
                    detectTapGestures { offset ->
                        val slot = size.width / bars.size.toFloat()
                        val idx = (offset.x / slot).toInt().coerceIn(0, bars.lastIndex)
                        selectedIndex = if (selectedIndex == idx) null else idx
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            for (step in 0..2) {
                val y = h * step / 2f
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
            }
            val slot = w / bars.size
            val barWidth = (slot * 0.6f).coerceAtMost(28.dp.toPx())
            val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            val minBar = 2.dp.toPx()
            bars.forEachIndexed { i, bar ->
                val x = slot * i + (slot - barWidth) / 2f
                if (bar.distanceMeters <= 0.0 || maxMeters <= 0.0) {
                    drawRoundRect(emptyColor, Offset(x, h - minBar), Size(barWidth, minBar), radius)
                } else {
                    val barH = ((bar.distanceMeters / maxMeters).toFloat() * h).coerceAtLeast(minBar)
                    val color = when {
                        selectedIndex == i -> selectedColor
                        selectedIndex != null -> dimColor
                        else -> barColor
                    }
                    drawRoundRect(color, Offset(x, h - barH), Size(barWidth, barH), radius)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            bars.forEach { bar ->
                Text(
                    text = bar.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (bar.isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (bar.isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BikeBreakdownCard(rows: List<BikeBreakdownRow>, useMetricUnits: Boolean) {
    val maxMeters = rows.maxOf { it.totals.distanceMeters }.coerceAtLeast(1.0)
    StatsCard {
        SectionTitle("By bike")
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) return@StatsCard
        rows.forEachIndexed { index, row ->
            if (index > 0) Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.TwoWheeler,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${UnitConverter.formatDistanceWithUnit(row.totals.distanceMeters, useMetricUnits)} · " +
                        "${row.totals.rideCount} ${if (row.totals.rideCount == 1) "ride" else "rides"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { (row.totals.distanceMeters / maxMeters).toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {}
            )
        }
    }
}

@Composable
private fun StreaksCard(streaks: RidingStreaks) {
    StatsCard {
        SectionTitle("Weekly streak")
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Current", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(weeksText(streaks.currentWeeks), style = MotoLogTelemetryTypography.statValue)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Best", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(weeksText(streaks.bestWeeks), style = MotoLogTelemetryTypography.statValue)
            }
        }
        val hint = when {
            streaks.currentWeeks > 0 && !streaks.rodeThisWeek -> "Ride this week to keep it going."
            streaks.currentWeeks == 0 -> "Ride at least once in a week to start a streak."
            else -> null
        }
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun weeksText(weeks: Int) = if (weeks == 1) "1 week" else "$weeks weeks"

@Composable
private fun RecordsCard(records: RideRecords, useMetricUnits: Boolean, onOpenRide: (Long) -> Unit) {
    val rows = listOfNotNull(
        records.longestRide?.let { Triple("Longest ride", Icons.Default.Straighten, it to UnitConverter.formatDistanceWithUnit(it.value, useMetricUnits)) },
        records.topSpeed?.let { Triple("Top speed", Icons.Default.Speed, it to UnitConverter.formatSpeedFromMsWithUnit(it.value, useMetricUnits)) },
        records.longestMovingTime?.let { Triple("Longest riding time", Icons.Default.Timer, it to FormatUtils.formatDurationDescriptive(it.value.roundToLong())) },
        records.highestAvgSpeed?.let { Triple("Best average speed", Icons.AutoMirrored.Filled.TrendingUp, it to UnitConverter.formatSpeedFromMsWithUnit(it.value, useMetricUnits, decimals = 1)) },
        records.deepestLean?.let { Triple("Deepest lean", Icons.AutoMirrored.Filled.RotateRight, it to "${it.value.roundToInt()}°") }
    )
    StatsCard {
        SectionTitle("Records", trailing = "All time")
        Spacer(Modifier.height(4.dp))
        rows.forEachIndexed { index, (label, icon, recordAndValue) ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            RecordRow(label, icon, recordAndValue.first, recordAndValue.second, onOpenRide)
        }
    }
}

@Composable
private fun RecordRow(label: String, icon: ImageVector, record: RideRecord, value: String, onOpenRide: (Long) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onOpenRide(record.rideId) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                FormatUtils.formatDate(record.startEpochMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(value, style = MotoLogTelemetryTypography.statValue, color = MaterialTheme.colorScheme.onSurface)
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = "Open ride",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun AchievementTile(
    status: AchievementStatus,
    useMetricUnits: Boolean,
    onOpenRide: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val unlocked = status.isUnlocked
    val rideId = status.unlockedByRideId
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .then(if (rideId != null) Modifier.clickable { onOpenRide(rideId) } else Modifier),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        if (unlocked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = achievementIcon(status.achievement),
                    contentDescription = null,
                    tint = if (unlocked) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = status.achievement.title(useMetricUnits),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (unlocked) {
                Text(
                    text = FormatUtils.formatDate(status.unlockedAtEpochMs ?: 0L),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = progressText(status, useMetricUnits),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
                if (status.achievement.metric != AchievementMetric.ONCE) {
                    LinearProgressIndicator(
                        progress = { status.fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        drawStopIndicator = {}
                    )
                }
            }
        }
    }
}

/** "620 / 1,000 km", "3 / 10 rides", "27° / 30°", or the description for one-off achievements. */
internal fun progressText(status: AchievementStatus, useMetricUnits: Boolean): String {
    val a = status.achievement
    fun n(value: Double) = String.format(Locale.US, "%,d", value.toLong())
    return when (a.metric) {
        AchievementMetric.RIDES -> "${n(status.progress)} / ${n(status.target)} rides"
        AchievementMetric.DISTANCE -> {
            val unit = UnitConverter.distanceUnit(useMetricUnits)
            val done = UnitConverter.metersToUserDistance(status.progress, useMetricUnits)
            "${n(done)} / ${n(a.threshold.toDouble())} $unit"
        }
        AchievementMetric.DEGREES -> "${status.progress.toInt()}° / ${a.threshold}°"
        AchievementMetric.WEEKS -> "${n(status.progress)} / ${a.threshold} weeks"
        AchievementMetric.DAYS -> "${n(status.progress)} / ${a.threshold} days"
        AchievementMetric.ONCE -> a.description(useMetricUnits)
    }
}

private fun achievementIcon(achievement: Achievement): ImageVector = when (achievement.metric) {
    AchievementMetric.RIDES -> if (achievement == Achievement.FIRST_RIDE) Icons.Default.Flag else Icons.Default.TwoWheeler
    AchievementMetric.DISTANCE -> when (achievement.distanceScope) {
        DistanceScope.TOTAL -> Icons.Default.Route
        DistanceScope.SINGLE_RIDE -> Icons.Default.Straighten
        DistanceScope.CALENDAR_MONTH -> Icons.Default.CalendarMonth
    }
    AchievementMetric.DEGREES -> Icons.AutoMirrored.Filled.RotateRight
    AchievementMetric.WEEKS -> Icons.Default.DateRange
    AchievementMetric.DAYS -> Icons.Default.EventRepeat
    AchievementMetric.ONCE -> if (achievement == Achievement.EARLY_START) Icons.Default.WbTwilight else Icons.Default.NightsStay
}

@Composable
private fun EmptyStats() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.TwoWheeler,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(16.dp))
        Text("No rides yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Your totals, records and achievements show up here after your first ride.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
