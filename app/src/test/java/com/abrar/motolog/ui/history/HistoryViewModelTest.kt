package com.abrar.motolog.ui.history

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.repository.FakeRideRepository
import com.abrar.motolog.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var fakeRepository: FakeRideRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var viewModel: HistoryViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepository = FakeRideRepository()
        val testDataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_history_settings.preferences_pb") }
        )
        settingsRepository = SettingsRepository(testDataStore)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_loadsOnlyCompletedAndRecoveredRides() = runTest(testDispatcher) {
        val ride1 = RideEntity(id = 1, name = "Morning ride", startTime = 1000L, status = RideStatus.COMPLETED)
        val ride2 = RideEntity(id = 2, name = "Active ride", startTime = 2000L, status = RideStatus.ACTIVE)
        val ride3 = RideEntity(id = 3, name = "Recovered ride", startTime = 3000L, status = RideStatus.RECOVERED)

        fakeRepository.seedRides(listOf(ride1, ride2, ride3))
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.rides.size)
        // Sorted newest first
        assertEquals(3L, state.rides[0].id)
        assertEquals(1L, state.rides[1].id)
    }

    @Test
    fun deleteRide_immediatelyHidesRideAndSetsRecentlyDeleted() = runTest(testDispatcher) {
        val ride1 = RideEntity(id = 1, name = "Morning ride", startTime = 1000L, status = RideStatus.COMPLETED)
        val ride2 = RideEntity(id = 2, name = "Evening ride", startTime = 2000L, status = RideStatus.COMPLETED)

        fakeRepository.seedRides(listOf(ride1, ride2))
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)

        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.rides.size)

        viewModel.deleteRide(ride1)
        runCurrent()

        val state = viewModel.uiState.value
        assertEquals(1, state.rides.size)
        assertEquals(2L, state.rides[0].id)
        assertEquals(ride1, state.recentlyDeletedRide)
    }

    @Test
    fun undoDelete_restoresRideImmediately() = runTest(testDispatcher) {
        val ride1 = RideEntity(id = 1, name = "Morning ride", startTime = 1000L, status = RideStatus.COMPLETED)

        fakeRepository.seedRides(listOf(ride1))
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)

        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.rides.size)

        viewModel.deleteRide(ride1)
        runCurrent()

        assertTrue(viewModel.uiState.value.rides.isEmpty())
        assertEquals(ride1, viewModel.uiState.value.recentlyDeletedRide)

        viewModel.undoDelete()
        runCurrent()

        assertEquals(1, viewModel.uiState.value.rides.size)
        assertEquals(1L, viewModel.uiState.value.rides[0].id)
        assertNull(viewModel.uiState.value.recentlyDeletedRide)
    }

    @Test
    fun deleteRide_afterTimeout_commitsDeletionToDatabase() = runTest(testDispatcher) {
        val ride1 = RideEntity(id = 1, name = "Morning ride", startTime = 1000L, status = RideStatus.COMPLETED)

        fakeRepository.seedRides(listOf(ride1))
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)

        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.rides.size)

        viewModel.deleteRide(ride1)
        runCurrent()
        assertEquals(ride1, viewModel.uiState.value.recentlyDeletedRide)

        // Advance time past 5000ms undo window
        advanceTimeBy(5001L)
        runCurrent()

        assertTrue(fakeRepository.ridesFlow.value.isEmpty())
        assertNull(viewModel.uiState.value.recentlyDeletedRide)
    }

    @Test
    fun loadMore_handlesLargeHistoryInPages() = runTest(testDispatcher) {
        fakeRepository.seedRides(
            (0 until 205).map { index ->
                RideEntity(
                    id = index.toLong(),
                    name = "Ride $index",
                    startTime = index.toLong(),
                    status = RideStatus.COMPLETED
                )
            }
        )

        viewModel = HistoryViewModel(fakeRepository, settingsRepository)
        advanceUntilIdle()
        assertEquals(100, viewModel.uiState.value.rides.size)
        assertTrue(viewModel.uiState.value.canLoadMore)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(200, viewModel.uiState.value.rides.size)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(205, viewModel.uiState.value.rides.size)
        assertTrue(!viewModel.uiState.value.canLoadMore)
    }

    @Test
    fun searchFilterAndSort_updatesFilteredRidesCorrectly() = runTest(testDispatcher) {
        val ride1 = RideEntity(
            id = 1L,
            bikeId = 10L,
            name = "Canyon Dawn",
            startTime = 1_000L,
            distanceMeters = 50_000.0,
            movingTimeMs = 2_400_000L,
            maxSpeedMs = 30.0,
            status = RideStatus.COMPLETED
        )
        val ride2 = RideEntity(
            id = 2L,
            bikeId = 20L,
            name = "City Commute",
            startTime = 3_000L,
            distanceMeters = 12_000.0,
            movingTimeMs = 1_200_000L,
            maxSpeedMs = 18.0,
            status = RideStatus.COMPLETED
        )
        val ride3 = RideEntity(
            id = 3L,
            bikeId = 10L,
            name = "Highway Sprint",
            startTime = 2_000L,
            distanceMeters = 80_000.0,
            movingTimeMs = 3_000_000L,
            maxSpeedMs = 40.0,
            status = RideStatus.COMPLETED
        )

        fakeRepository.seedRides(listOf(ride1, ride2, ride3))
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)
        advanceUntilIdle()

        // Default RECENT order: ride2 (3000), ride3 (2000), ride1 (1000)
        assertEquals(listOf(2L, 3L, 1L), viewModel.uiState.value.filteredRides.map { it.id })

        // Sort LONGEST: ride3 (80km), ride1 (50km), ride2 (12km)
        viewModel.onSelectSortOption(HistorySortOption.LONGEST)
        advanceUntilIdle()
        assertEquals(listOf(3L, 1L, 2L), viewModel.uiState.value.filteredRides.map { it.id })

        // Bike filter (bikeId = 10L): ride3, ride1
        viewModel.onSelectBikeFilter(10L)
        advanceUntilIdle()
        assertEquals(listOf(3L, 1L), viewModel.uiState.value.filteredRides.map { it.id })

        // Search query narrows further
        viewModel.onSearchQueryChanged("canyon")
        advanceUntilIdle()
        assertEquals(listOf(1L), viewModel.uiState.value.filteredRides.map { it.id })

        // Clearing search & tapping same bike toggles filter off
        viewModel.onSearchQueryChanged("")
        viewModel.onSelectBikeFilter(10L)
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.filteredRides.size)
    }

    @Test
    fun searchAndSort_coverRidesBeyondFirstPage() = runTest(testDispatcher) {
        // 150 rides: newest first puts ride 0 (oldest, longest, fastest) on the second page.
        fakeRepository.seedRides(
            (0 until 150).map { index ->
                RideEntity(
                    id = index.toLong(),
                    name = if (index == 0) "Coastal Epic" else "Commute $index",
                    startTime = 10_000L + index,
                    distanceMeters = if (index == 0) 500_000.0 else 1_000.0 + index,
                    maxSpeedMs = if (index == 0) 60.0 else 10.0,
                    status = RideStatus.COMPLETED
                )
            }
        )
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)
        advanceUntilIdle()
        assertEquals(100, viewModel.uiState.value.rides.size)
        assertTrue(viewModel.uiState.value.rides.none { it.id == 0L })

        viewModel.onSearchQueryChanged("coastal")
        advanceUntilIdle()
        assertEquals(listOf(0L), viewModel.uiState.value.filteredRides.map { it.id })
        assertTrue(viewModel.uiState.value.hasAnyRides)

        viewModel.onSearchQueryChanged("")
        viewModel.onSelectSortOption(HistorySortOption.LONGEST)
        advanceUntilIdle()
        assertEquals(0L, viewModel.uiState.value.filteredRides.first().id)

        viewModel.onSelectSortOption(HistorySortOption.FASTEST)
        advanceUntilIdle()
        assertEquals(0L, viewModel.uiState.value.filteredRides.first().id)
    }

    @Test
    fun changingQuery_resetsPagingAndNoMatchesKeepsHasAnyRides() = runTest(testDispatcher) {
        fakeRepository.seedRides(
            (0 until 250).map { index ->
                RideEntity(id = index.toLong(), name = "Ride $index", startTime = index.toLong(), status = RideStatus.COMPLETED)
            }
        )
        viewModel = HistoryViewModel(fakeRepository, settingsRepository)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(200, viewModel.uiState.value.rides.size)

        viewModel.onSelectSortOption(HistorySortOption.DURATION)
        advanceUntilIdle()
        assertEquals(100, viewModel.uiState.value.rides.size)
        assertTrue(viewModel.uiState.value.canLoadMore)

        viewModel.onSearchQueryChanged("no such ride")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.filteredRides.isEmpty())
        assertTrue("empty search must not look like an empty history", viewModel.uiState.value.hasAnyRides)
    }
}
