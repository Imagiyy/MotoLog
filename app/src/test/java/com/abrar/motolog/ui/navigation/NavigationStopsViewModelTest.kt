package com.abrar.motolog.ui.navigation

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.fake.FakeNavigationSessionRepository
import com.abrar.motolog.fake.FakeRoutingRepository
import com.abrar.motolog.fake.FakeTrackingRepository
import com.abrar.motolog.shared.domain.engine.NavigationVoiceEngine
import com.abrar.motolog.shared.domain.engine.RouteProgressEngine
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationSession
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteLeg
import com.abrar.motolog.shared.domain.model.RouteProgress
import com.abrar.motolog.shared.domain.model.RouteStop
import com.abrar.motolog.shared.domain.model.withStops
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Multi-stop navigation: reaching stops, skipping, rerouting to the remaining stops, restoring. */
@OptIn(ExperimentalCoroutinesApi::class)
class NavigationStopsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var navSessionRepo: FakeNavigationSessionRepository
    private lateinit var trackingRepo: FakeTrackingRepository
    private lateinit var routingRepo: FakeRoutingRepository
    private lateinit var clock: NavigationViewModelTest.FakeClock
    private lateinit var voice: NavigationViewModelTest.FakeVoiceAnnouncer
    private lateinit var viewModel: NavigationViewModel

    private val stops = listOf(
        RouteStop(1, "Cafe Coffee Day, MG Road", 12.010, 77.5),
        RouteStop(2, "Fuel station", 12.020, 77.5)
    )

    /** North along lon 77.5: stops at vertices 10 and 20, destination at 30 (~111 m per vertex). */
    private fun multiStopRoute(id: String = "multi"): PlannedRoute {
        val geometry = (0..30).map { LocationPoint(12.0 + it * 0.001, 77.5) }
        return PlannedRoute(
            id = id,
            geometry = geometry,
            totalDistanceMeters = 3_330.0,
            expectedDurationSeconds = 400,
            instructions = listOf(
                RouteInstruction(ManeuverType.DEPART, pointIndex = 0, durationSeconds = 120),
                RouteInstruction(ManeuverType.ARRIVE, pointIndex = 10, stopIndex = 0),
                RouteInstruction(ManeuverType.DEPART, pointIndex = 10, durationSeconds = 120),
                RouteInstruction(ManeuverType.ARRIVE, pointIndex = 20, stopIndex = 1),
                RouteInstruction(ManeuverType.DEPART, pointIndex = 20, durationSeconds = 120),
                RouteInstruction(ManeuverType.ARRIVE, instructionText = "Arrive at destination", pointIndex = 30)
            ),
            legs = listOf(RouteLeg(1_110.0, 120, 10), RouteLeg(1_110.0, 120, 20), RouteLeg(1_110.0, 120, 30))
        ).withStops(stops)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        navSessionRepo = FakeNavigationSessionRepository()
        trackingRepo = FakeTrackingRepository()
        routingRepo = FakeRoutingRepository()
        clock = NavigationViewModelTest.FakeClock(1000L)
        voice = NavigationViewModelTest.FakeVoiceAnnouncer()
        val store = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("stops_nav.preferences_pb") }
        )
        viewModel = NavigationViewModel(
            navigationSessionRepository = navSessionRepo,
            trackingRepository = trackingRepo,
            settingsRepository = SettingsRepository(store),
            routingRepository = routingRepo,
            routeProgressEngine = RouteProgressEngine(),
            clock = clock,
            voiceEngine = NavigationVoiceEngine(),
            voiceAnnouncer = voice
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun startSession(route: PlannedRoute = multiStopRoute(), progress: RouteProgress? = null) {
        navSessionRepo.saveActiveSession(
            NavigationSession(
                sessionId = "s1",
                plannedRouteId = route.id,
                status = NavigationStatus.ON_ROUTE,
                startedAtTimestamp = 1000L,
                lastKnownProgress = progress
            ),
            route
        )
    }

    private fun emitFix(lat: Double, speedKmh: Double = 30.0) {
        clock.time += 2_000L
        trackingRepo.emitSessionState(
            TrackingSessionState.Tracking(
                rideId = 1L,
                stats = RideStats(currentSpeedKmh = speedKmh),
                pauseState = PauseState.RECORDING,
                accuracyMeters = 5f,
                latitude = lat,
                longitude = 77.5
            )
        )
    }

    private fun navigating() = viewModel.uiState.value as NavigationUiState.Navigating

    @Test
    fun hudShowsTheNextStopAndDistanceToIt() = runTest {
        startSession()
        advanceUntilIdle()
        emitFix(12.004)
        advanceUntilIdle()

        val state = navigating()
        assertEquals(1, state.nextStop!!.number)
        assertEquals(2, state.totalStops)
        assertEquals(666.0, state.distanceToNextStopMeters!!, 30.0)
        assertTrue(state.remainingDistanceMeters > state.distanceToNextStopMeters!!)
    }

    @Test
    fun reachingAStopAnnouncesItAndMovesOnToTheNextLeg() = runTest {
        startSession()
        advanceUntilIdle()
        emitFix(12.008)
        advanceUntilIdle()
        emitFix(12.0099, speedKmh = 3.0)
        advanceUntilIdle()

        val state = navigating()
        assertEquals("You've reached Stop 1", state.stopReachedMessage)
        assertEquals(2, state.nextStop!!.number)
        assertEquals("Arrive at Stop 2", state.upcomingManeuver!!.instructionText)
        assertTrue(voice.spokenTexts.any { it == "You've reached Stop 1, Cafe Coffee Day." })
        assertEquals(1, navSessionRepo.activeSession!!.lastKnownProgress!!.passedStopCount)
        assertEquals(NavigationStatus.ON_ROUTE, state.status)
    }

    @Test
    fun rerouteAfterAStopAsksOnlyForTheRemainingStops() = runTest {
        startSession()
        advanceUntilIdle()
        emitFix(12.009)
        advanceUntilIdle()
        emitFix(12.0102)
        advanceUntilIdle()
        assertEquals(2, navigating().nextStop!!.number)

        routingRepo.routeToReturn = Result.success(listOf(multiStopRoute("rerouted").copy(stops = emptyList())))
        viewModel.requestManualReroute()
        advanceUntilIdle()

        val request = routingRepo.lastCalculatedRequest!!
        assertEquals(listOf(12.020), request.waypoints.map { it.latitude })
        val state = navigating()
        // The new route keeps the stop's number and name.
        assertEquals(listOf(2), state.route.stops.map { it.number })
        assertEquals("Fuel station", state.nextStop!!.name)
        assertEquals(0, navSessionRepo.activeSession!!.lastKnownProgress!!.passedStopCount)
        assertEquals(listOf(2), navSessionRepo.activeRoute!!.stops.map { it.number })
    }

    @Test
    fun skipStopReroutesWithoutIt() = runTest {
        startSession()
        advanceUntilIdle()
        emitFix(12.002)
        advanceUntilIdle()

        routingRepo.routeToReturn = Result.success(listOf(multiStopRoute("after-skip").copy(stops = emptyList())))
        viewModel.skipNextStop()
        advanceUntilIdle()

        assertEquals(listOf(12.020), routingRepo.lastCalculatedRequest!!.waypoints.map { it.latitude })
        assertTrue(voice.spokenTexts.none { it.startsWith("You've reached") })
        assertEquals(2, navigating().nextStop!!.number)
    }

    @Test
    fun skippingTheLastStopLeavesNoStops() = runTest {
        startSession()
        advanceUntilIdle()
        emitFix(12.002)
        advanceUntilIdle()
        routingRepo.routeToReturn = Result.failure(IllegalStateException("offline"))
        viewModel.skipNextStop()
        advanceUntilIdle()
        viewModel.skipNextStop()
        advanceUntilIdle()

        assertTrue(routingRepo.lastCalculatedRequest!!.waypoints.isEmpty())
        assertNull(navigating().nextStop)
    }

    @Test
    fun restoredSessionKeepsItsRemainingStops() = runTest {
        // The app was killed after Stop 1; the saved progress says one stop is behind the rider.
        startSession(progress = RouteProgress(0, 0.0, 0.0, 0f, 0.0, NavigationStatus.ON_ROUTE, passedStopCount = 1))
        advanceUntilIdle()
        emitFix(12.013)
        advanceUntilIdle()

        val state = navigating()
        assertEquals(2, state.nextStop!!.number)
        assertNull(state.stopReachedMessage)
        assertTrue(voice.spokenTexts.none { it.startsWith("You've reached") })
    }
}
