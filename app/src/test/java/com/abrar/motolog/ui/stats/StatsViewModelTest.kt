package com.abrar.motolog.ui.stats

import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.repository.FakeRideRepository
import com.abrar.motolog.shared.domain.stats.Achievement
import com.abrar.motolog.shared.domain.stats.StatsPeriodType
import com.abrar.motolog.shared.domain.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val ist = TimeZone.of("Asia/Kolkata")
    private lateinit var repository: FakeRideRepository

    /** Friday 1 January 2027, noon in India. */
    private val now = at(2027, 1, 1, 12)
    private val clock = Clock { now }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0): Long =
        LocalDateTime(year, month, day, hour, minute).toInstant(ist).toEpochMilliseconds()

    private fun ride(
        id: Long,
        start: Long,
        km: Double,
        minutes: Int = 60,
        bikeId: Long? = null,
        status: RideStatus = RideStatus.COMPLETED,
        maxSpeedMs: Double = 20.0
    ) = RideEntity(
        id = id,
        bikeId = bikeId,
        startTime = start,
        endTime = start + minutes * 60_000L,
        elapsedTimeMs = minutes * 60_000L,
        movingTimeMs = minutes * 60_000L,
        distanceMeters = km * 1000.0,
        maxSpeedMs = maxSpeedMs,
        status = status
    )

    private fun viewModel() = StatsViewModel(
        rideRepository = repository,
        settingsRepository = null,
        garageRepository = null,
        clock = clock,
        timeZone = ist,
        computeDispatcher = testDispatcher,
        locale = Locale.UK
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeRideRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun noRides_showsEmptyState() = runTest(testDispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.hasAnyRides)
        assertEquals(0, state.unlockedCount)
        assertFalse(state.canGoPrevious)
        assertFalse(state.canGoNext)
    }

    @Test
    fun thisWeek_totalsChartAndLabels() = runTest(testDispatcher) {
        repository.seedRides(
            listOf(
                ride(1, at(2026, 12, 28), km = 30.0, minutes = 30, maxSpeedMs = 25.0), // Monday
                ride(2, at(2027, 1, 1, 7), km = 60.0, minutes = 90),                   // Friday (today)
                ride(3, at(2026, 12, 20), km = 100.0)                                   // previous week
            )
        )
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value

        assertTrue(state.hasAnyRides)
        assertEquals(StatsPeriodType.WEEK, state.periodType)
        assertEquals("This week", state.periodLabel)
        assertEquals(LocalDate(2026, 12, 28), state.period?.start)
        assertEquals(2, state.totals.rideCount)
        assertEquals(90_000.0, state.totals.distanceMeters, 1e-6)
        assertEquals(120 * 60_000L, state.totals.movingTimeMs)
        assertEquals(12.5, state.totals.avgMovingSpeedMps, 1e-6) // 90 km in 2 h
        assertEquals(25.0, state.totals.topSpeedMps, 1e-6)

        assertEquals(7, state.chart.size)
        assertEquals("Mon", state.chart[0].label)
        assertEquals(30_000.0, state.chart[0].distanceMeters, 1e-6)
        assertTrue(state.chart[4].isCurrent)
        assertEquals("Fri 1 Jan", state.chart[4].detailLabel)
        assertEquals(1, state.chart.count { it.isCurrent })

        assertTrue(state.canGoPrevious)
        assertFalse(state.canGoNext)
    }

    @Test
    fun previousAndNextWeek() = runTest(testDispatcher) {
        repository.seedRides(
            listOf(
                ride(1, at(2026, 12, 29), km = 10.0),
                ride(2, at(2026, 12, 22), km = 20.0),
                ride(3, at(2026, 12, 8), km = 40.0)
            )
        )
        val vm = viewModel()
        advanceUntilIdle()

        vm.showPreviousPeriod()
        advanceUntilIdle()
        var state = vm.uiState.value
        assertEquals("Last week", state.periodLabel)
        assertEquals(20_000.0, state.totals.distanceMeters, 1e-6)
        assertTrue(state.canGoNext)

        vm.showPreviousPeriod()
        vm.showPreviousPeriod()
        advanceUntilIdle()
        state = vm.uiState.value
        assertEquals("7–13 Dec 2026", state.periodLabel)
        assertEquals(40_000.0, state.totals.distanceMeters, 1e-6)
        // The first ride is in this week, so there is nothing earlier to show.
        assertFalse(state.canGoPrevious)

        vm.showPreviousPeriod() // ignored
        advanceUntilIdle()
        assertEquals("7–13 Dec 2026", vm.uiState.value.periodLabel)

        repeat(3) { vm.showNextPeriod(); advanceUntilIdle() }
        state = vm.uiState.value
        assertEquals("This week", state.periodLabel)
        assertFalse(state.canGoNext)
    }

    @Test
    fun monthYearAndAllTime() = runTest(testDispatcher) {
        repository.seedRides(
            listOf(
                ride(1, at(2027, 1, 1), km = 10.0),
                ride(2, at(2026, 12, 15), km = 20.0),
                ride(3, at(2025, 6, 1), km = 40.0)
            )
        )
        val vm = viewModel()
        advanceUntilIdle()

        vm.selectPeriodType(StatsPeriodType.MONTH)
        advanceUntilIdle()
        var state = vm.uiState.value
        assertEquals("January 2027", state.periodLabel)
        assertEquals(1, state.totals.rideCount)
        assertEquals(5, state.chart.size) // 1–3, 4–10, 11–17, 18–24, 25–31
        assertEquals("1–3", state.chart[0].label)

        vm.showPreviousPeriod()
        advanceUntilIdle()
        assertEquals("December 2026", vm.uiState.value.periodLabel)
        assertEquals(20_000.0, vm.uiState.value.totals.distanceMeters, 1e-6)

        vm.selectPeriodType(StatsPeriodType.YEAR)
        advanceUntilIdle()
        state = vm.uiState.value
        assertEquals("2027", state.periodLabel) // switching type goes back to the current period
        assertEquals(12, state.chart.size)
        assertEquals("J", state.chart[0].label)

        vm.selectPeriodType(StatsPeriodType.ALL_TIME)
        advanceUntilIdle()
        state = vm.uiState.value
        assertEquals("All time", state.periodLabel)
        assertEquals(3, state.totals.rideCount)
        assertEquals(70_000.0, state.totals.distanceMeters, 1e-6)
        assertEquals(listOf("2025", "2026", "2027"), state.chart.map { it.label })
        assertFalse(state.canGoPrevious)
        assertFalse(state.canGoNext)
    }

    @Test
    fun activeRidesAreLeftOutAndRecoveredRidesCount() = runTest(testDispatcher) {
        repository.seedRides(
            listOf(
                ride(1, at(2026, 12, 29), km = 10.0),
                ride(2, at(2026, 12, 30), km = 20.0, status = RideStatus.RECOVERED),
                ride(3, at(2027, 1, 1, 11), km = 500.0, status = RideStatus.ACTIVE)
            )
        )
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(2, state.totals.rideCount)
        assertEquals(30_000.0, state.totals.distanceMeters, 1e-6)
        assertEquals(2L, state.records.longestRide?.rideId)
    }

    @Test
    fun recordsStreaksAndAchievements() = runTest(testDispatcher) {
        repository.seedRides(
            listOf(
                ride(1, at(2026, 12, 14), km = 50.0),
                ride(2, at(2026, 12, 21), km = 120.0, maxSpeedMs = 30.0),
                ride(3, at(2026, 12, 28, 5), km = 40.0)
            )
        )
        val vm = viewModel()
        advanceUntilIdle()
        val state = vm.uiState.value

        assertEquals(2L, state.records.longestRide?.rideId)
        assertEquals(2L, state.records.topSpeed?.rideId)
        assertEquals(3, state.streaks.currentWeeks)
        assertEquals(3, state.streaks.bestWeeks)

        val byAchievement = state.achievements.associateBy { it.achievement }
        assertEquals(Achievement.entries.size, state.achievements.size)
        assertEquals(1L, byAchievement.getValue(Achievement.FIRST_RIDE).unlockedByRideId)
        assertEquals(2L, byAchievement.getValue(Achievement.TOTAL_100).unlockedByRideId)
        assertEquals(2L, byAchievement.getValue(Achievement.SINGLE_100).unlockedByRideId)
        assertEquals(3L, byAchievement.getValue(Achievement.EARLY_START).unlockedByRideId)
        assertFalse(byAchievement.getValue(Achievement.TOTAL_500).isUnlocked)
        assertEquals(4, state.unlockedCount)
    }

    @Test
    fun bikeBreakdownOnlyWithMoreThanOneBike() = runTest(testDispatcher) {
        repository.seedRides(
            listOf(
                ride(1, at(2026, 12, 29), km = 10.0, bikeId = 7),
                ride(2, at(2026, 12, 30), km = 20.0, bikeId = 7)
            )
        )
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.bikeBreakdown.isEmpty())

        repository.seedRides(
            repository.ridesFlow.value + listOf(
                ride(3, at(2026, 12, 31), km = 50.0, bikeId = 8),
                ride(4, at(2027, 1, 1, 8), km = 5.0, bikeId = null)
            )
        )
        advanceUntilIdle()
        val rows = vm.uiState.value.bikeBreakdown
        assertEquals(listOf(8L, 7L, null), rows.map { it.bikeId })
        assertEquals(2, rows[1].totals.rideCount)
        assertEquals("No bike", rows[2].name)
    }

    @Test
    fun deletedRideIsLeftOutDuringUndoWindow() = runTest(testDispatcher) {
        repository.seedRides(listOf(ride(1, at(2026, 12, 29), km = 10.0), ride(2, at(2026, 12, 30), km = 20.0)))
        val vm = viewModel()
        advanceUntilIdle()
        repository.markForDeletion(2)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.totals.rideCount)
    }
}
