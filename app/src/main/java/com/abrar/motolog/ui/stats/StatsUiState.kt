package com.abrar.motolog.ui.stats

import com.abrar.motolog.shared.domain.stats.AchievementStatus
import com.abrar.motolog.shared.domain.stats.BikeTotals
import com.abrar.motolog.shared.domain.stats.PeriodTotals
import com.abrar.motolog.shared.domain.stats.RideRecords
import com.abrar.motolog.shared.domain.stats.RidingStreaks
import com.abrar.motolog.shared.domain.stats.StatsPeriod
import com.abrar.motolog.shared.domain.stats.StatsPeriodType

/** One bar of the distance chart. */
data class StatsChartBar(
    /** Short axis label, e.g. "Mon", "4–10", "J". */
    val label: String,
    /** Longer label shown when the bar is tapped, e.g. "Mon 28 Dec". */
    val detailLabel: String,
    val distanceMeters: Double,
    val rideCount: Int,
    /** The bar that contains today. */
    val isCurrent: Boolean
)

data class BikeBreakdownRow(
    val bikeId: Long?,
    val name: String,
    val totals: BikeTotals
)

/** UI state for the Stats screen. */
data class StatsUiState(
    val isLoading: Boolean = true,
    val hasAnyRides: Boolean = false,
    val useMetricUnits: Boolean = true,
    val periodType: StatsPeriodType = StatsPeriodType.WEEK,
    val period: StatsPeriod? = null,
    val periodLabel: String = "",
    val canGoPrevious: Boolean = false,
    val canGoNext: Boolean = false,
    /** Totals for the selected period. */
    val totals: PeriodTotals = PeriodTotals(),
    val chart: List<StatsChartBar> = emptyList(),
    /** Records across all rides. */
    val records: RideRecords = RideRecords(),
    val streaks: RidingStreaks = RidingStreaks(),
    /** Per-bike totals for the selected period; empty unless the rider has ridden more than one bike. */
    val bikeBreakdown: List<BikeBreakdownRow> = emptyList(),
    val achievements: List<AchievementStatus> = emptyList()
) {
    val unlockedCount: Int get() = achievements.count { it.isUnlocked }
}
