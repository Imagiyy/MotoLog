package com.abrar.motolog.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.domain.repository.RideRepository
import com.abrar.motolog.shared.domain.stats.AchievementEngine
import com.abrar.motolog.shared.domain.stats.BikeTotals
import com.abrar.motolog.shared.domain.stats.RideStatsCalculator
import com.abrar.motolog.shared.domain.stats.RideSummary
import com.abrar.motolog.shared.domain.stats.StatsPeriod
import com.abrar.motolog.shared.domain.stats.StatsPeriodType
import com.abrar.motolog.shared.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.util.Locale
import javax.inject.Inject

/**
 * The period the rider is looking at. A null [anchor] means "the current one", so the screen
 * follows today when it is left open past midnight.
 */
internal data class StatsSelection(
    val type: StatsPeriodType = StatsPeriodType.WEEK,
    val anchor: LocalDate? = null
)

/**
 * ViewModel for the Stats screen. Reads ride summaries only (no GPS points) and recomputes
 * everything off the main thread whenever rides, units, bikes or the selected period change.
 */
@HiltViewModel
class StatsViewModel internal constructor(
    rideRepository: RideRepository,
    settingsRepository: SettingsRepository?,
    garageRepository: GarageRepository?,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val computeDispatcher: CoroutineDispatcher,
    private val locale: Locale = Locale.getDefault()
) : ViewModel() {

    @Inject
    constructor(
        rideRepository: RideRepository,
        settingsRepository: SettingsRepository,
        garageRepository: GarageRepository,
        clock: Clock
    ) : this(
        rideRepository,
        settingsRepository,
        garageRepository,
        clock,
        TimeZone.currentSystemDefault(),
        Dispatchers.Default
    )

    private val selection = MutableStateFlow(StatsSelection())

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()

    init {
        val metric: Flow<Boolean> = settingsRepository?.useMetricUnits ?: flowOf(true)
        val bikes: Flow<List<BikeEntity>> = garageRepository?.let { repo ->
            combine(repo.activeBikes, repo.archivedBikes) { active, archived -> active + archived }
        } ?: flowOf(emptyList())

        viewModelScope.launch {
            combine(rideRepository.observeRideSummaries(), metric, bikes, selection) { rides, isMetric, bikeList, sel ->
                Inputs(rides, isMetric, bikeList, sel)
            }.collectLatest { inputs ->
                val state = withContext(computeDispatcher) { compute(inputs) }
                _uiState.value = state
            }
        }
    }

    fun selectPeriodType(type: StatsPeriodType) {
        selection.update { if (it.type == type) it else StatsSelection(type = type) }
    }

    fun showPreviousPeriod() {
        if (!_uiState.value.canGoPrevious) return
        selection.update { it.copy(anchor = periodFor(it, today()).previous().start) }
    }

    fun showNextPeriod() {
        if (!_uiState.value.canGoNext) return
        val today = today()
        selection.update { sel ->
            val next = periodFor(sel, today).next()
            sel.copy(anchor = if (next.contains(today)) null else next.start)
        }
    }

    private data class Inputs(
        val rides: List<RideSummary>,
        val isMetric: Boolean,
        val bikes: List<BikeEntity>,
        val selection: StatsSelection
    )

    private fun today(): LocalDate =
        Instant.fromEpochMilliseconds(clock.currentTimeMillis()).toLocalDateTime(timeZone).date

    private fun periodFor(sel: StatsSelection, today: LocalDate, firstRideDate: LocalDate? = null): StatsPeriod =
        if (sel.type == StatsPeriodType.ALL_TIME) StatsPeriod.allTime(firstRideDate, today)
        else StatsPeriod.containing(sel.type, sel.anchor ?: today)

    private fun compute(inputs: Inputs): StatsUiState {
        val rides = inputs.rides
        val today = today()
        val firstRideDate = rides.minByOrNull { it.startEpochMs }?.startDate(timeZone)
        val period = periodFor(inputs.selection, today, firstRideDate)
        val periodRides = RideStatsCalculator.ridesIn(rides, period, timeZone)

        val buckets = RideStatsCalculator.distanceBuckets(periodRides, period, timeZone)
        val chart = buckets.map { bucket ->
            val (label, detail) = StatsLabels.barLabels(period, bucket.range, buckets.size, locale)
            StatsChartBar(
                label = label,
                detailLabel = detail,
                distanceMeters = bucket.distanceMeters,
                rideCount = bucket.rideCount,
                isCurrent = today in bucket.range
            )
        }

        val ridesPerBike = rides.mapNotNullTo(HashSet()) { it.bikeId }
        val bikeNames = inputs.bikes.associate { it.id to it.name }
        val breakdown = if (ridesPerBike.size > 1) {
            RideStatsCalculator.perBike(periodRides).map { totals: BikeTotals ->
                BikeBreakdownRow(
                    bikeId = totals.bikeId,
                    name = totals.bikeId?.let { bikeNames[it] ?: "Bike" } ?: "No bike",
                    totals = totals
                )
            }
        } else {
            emptyList()
        }

        val isAllTime = period.type == StatsPeriodType.ALL_TIME
        return StatsUiState(
            isLoading = false,
            hasAnyRides = rides.isNotEmpty(),
            useMetricUnits = inputs.isMetric,
            periodType = period.type,
            period = period,
            periodLabel = StatsLabels.periodLabel(period, today, locale),
            canGoPrevious = !isAllTime && firstRideDate != null && period.start > firstRideDate,
            canGoNext = !isAllTime && period.endExclusive <= today,
            totals = RideStatsCalculator.totals(periodRides),
            chart = chart,
            records = RideStatsCalculator.records(rides),
            streaks = RideStatsCalculator.weeklyStreaks(rides, timeZone, today),
            bikeBreakdown = breakdown,
            achievements = AchievementEngine.evaluate(rides, timeZone, inputs.isMetric)
        )
    }
}
