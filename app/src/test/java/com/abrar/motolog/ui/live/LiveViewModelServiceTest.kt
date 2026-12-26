package com.abrar.motolog.ui.live

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.fake.FakeTrackingRepository
import com.abrar.motolog.service.LocationIssue
import com.abrar.motolog.service.TrackingServiceStatus
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModelServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)
    private lateinit var fakeRepository: FakeTrackingRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var status: TrackingServiceStatus
    private lateinit var viewModel: LiveViewModel
    private var clockMs = 1_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepository = FakeTrackingRepository()
        settingsRepository = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = testScope, produceFile = { tempFolder.newFile("s.preferences_pb") })
        )
        status = TrackingServiceStatus()
        viewModel = LiveViewModel(
            trackingRepository = fakeRepository,
            settingsRepository = settingsRepository,
            serviceStatus = status
        )
        viewModel.ioDispatcher = testDispatcher
        viewModel.computeDispatcher = testDispatcher
        viewModel.nowMs = { clockMs }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Zig-zag longitude so Douglas-Peucker keeps every point.
    private fun tracking(lat: Double, distance: Double, pause: PauseState = PauseState.RECORDING) =
        trackingAt(lat, if (Math.round((lat - 12.0) * 1000) % 2 == 0L) 77.0 else 77.001, distance, pause)

    private fun trackingAt(lat: Double, lon: Double, distance: Double, pause: PauseState) =
        TrackingSessionState.Tracking(
            rideId = 1L,
            pauseState = pause,
            stats = RideStats(totalDistanceMeters = distance),
            accuracyMeters = 5f,
            latitude = lat,
            longitude = lon
        )

    @Test
    fun locationIssueFromServiceIsFoldedIntoLiveState() = runTest(testDispatcher) {
        fakeRepository.updateState(tracking(12.0, 0.0))
        advanceUntilIdle()
        status.setLocationIssue(LocationIssue.LOCATION_DISABLED)
        advanceUntilIdle()
        assertEquals(LocationIssue.LOCATION_DISABLED, (viewModel.uiState.value as LiveUiState.Tracking).locationIssue)
    }

    @Test
    fun interruptedRideFromServiceShowsRecoveryPrompt() = runTest(testDispatcher) {
        advanceUntilIdle()
        fakeRepository.activeRideToReturn = RideEntity(id = 7L, startTime = 1L, status = RideStatus.ACTIVE)
        status.markInterrupted(7L)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertTrue("got $state", state is LiveUiState.RecoveryPrompt)
        assertEquals(7L, (state as LiveUiState.RecoveryPrompt).activeRide.id)

        viewModel.discardRide(state.activeRide)
        advanceUntilIdle()
        assertEquals(null, status.health.value.interruptedRideId)
    }

    @Test
    fun polylinePublishesAreRateLimitedAndSkippedWhileMapHidden() = runTest(testDispatcher) {
        fakeRepository.updateState(tracking(12.0000, 0.0))
        advanceUntilIdle()
        assertEquals("first point publishes", 1, (viewModel.uiState.value as LiveUiState.Tracking).routeCoordinates.size)

        clockMs += 1_000
        fakeRepository.updateState(tracking(12.0010, 100.0))
        advanceUntilIdle()
        assertEquals("100 m in 1 s is not published yet", 1, (viewModel.uiState.value as LiveUiState.Tracking).routeCoordinates.size)

        clockMs += 5_000
        fakeRepository.updateState(tracking(12.0020, 200.0))
        advanceUntilIdle()
        assertEquals(3, (viewModel.uiState.value as LiveUiState.Tracking).routeCoordinates.size)

        viewModel.setRouteMapVisible(false)
        clockMs += 20_000
        fakeRepository.updateState(tracking(12.0030, 300.0, PauseState.AUTO_PAUSED))
        advanceUntilIdle()
        assertEquals("hidden map: no publish", 3, (viewModel.uiState.value as LiveUiState.Tracking).routeCoordinates.size)

        viewModel.setRouteMapVisible(true)
        advanceUntilIdle()
        assertEquals("published as soon as the map is visible", 4, (viewModel.uiState.value as LiveUiState.Tracking).routeCoordinates.size)
    }

    @Test
    fun stoppedRideGetsFullPolylineEvenIfNotPublished() = runTest(testDispatcher) {
        fakeRepository.updateState(tracking(12.0000, 0.0))
        advanceUntilIdle()
        clockMs += 1_000
        fakeRepository.updateState(tracking(12.0010, 100.0))
        advanceUntilIdle()
        fakeRepository.updateState(TrackingSessionState.Stopped(RideStats(totalDistanceMeters = 100.0), 1L))
        advanceUntilIdle()
        val stopped = viewModel.uiState.value as LiveUiState.Stopped
        assertEquals(2, stopped.routeCoordinates.size)
    }
}
