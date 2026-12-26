package com.abrar.motolog.ui.navigation

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.routing.HighwayRouteFixture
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * End-to-end replays through [NavigationViewModel] on the ~42 km NH44 fixture at 74 km/h,
 * covering the banner contents, ETA stability and rerouting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NavigationReplayViewModelTest {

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
    private val fx = HighwayRouteFixture

    private val texts = fx.instructionTexts
    private val route: PlannedRoute by lazy {
        val idx = fx.maneuverIndices
        val streets = listOf("Old Airport Road", "NH44", "NH44", "Kothur Village Road", null)
        val types = listOf(ManeuverType.DEPART, ManeuverType.TURN_LEFT, ManeuverType.FORK, ManeuverType.TURN_RIGHT, ManeuverType.ARRIVE)
        val kmh = listOf(30.0, 60.0, 60.0, 25.0)
        PlannedRoute(
            id = "nh44_route",
            geometry = fx.points,
            totalDistanceMeters = fx.lengthMeters,
            expectedDurationSeconds = fx.expectedDurationSeconds.toLong(),
            instructions = (0..4).map { k ->
                val dist = if (k < 4) fx.cumulative[idx[k + 1]] - fx.cumulative[idx[k]] else 0.0
                RouteInstruction(
                    maneuverType = types[k],
                    streetName = streets[k],
                    distanceMeters = dist,
                    durationSeconds = if (k < 4) (dist / (kmh[k] / 3.6)).toLong() else 0L,
                    instructionText = texts[k],
                    pointIndex = idx[k]
                )
            }
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        navSessionRepo = FakeNavigationSessionRepository()
        trackingRepo = FakeTrackingRepository()
        routingRepo = FakeRoutingRepository()
        clock = NavigationViewModelTest.FakeClock(0L)
        voice = NavigationViewModelTest.FakeVoiceAnnouncer()
        val store = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("nav_replay.preferences_pb") }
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

    private fun state() = viewModel.uiState.value as NavigationUiState.Navigating

    private fun emit(p: LocationPoint, speedKmh: Double) {
        trackingRepo.emitSessionState(
            TrackingSessionState.Tracking(
                rideId = 1L,
                stats = RideStats(currentSpeedKmh = speedKmh),
                pauseState = PauseState.RECORDING,
                accuracyMeters = 5f,
                latitude = p.latitude,
                longitude = p.longitude
            )
        )
    }

    /** Ride along the fixture from [from] to [to] meters at 74 km/h, one fix per second. */
    private fun kotlinx.coroutines.test.TestScope.ride(from: Double, to: Double) {
        var along = from
        while (along < to) {
            along = minOf(to, along + 20.5)
            clock.time += 1_000L
            emit(fx.positionAt(along), 74.0)
            advanceUntilIdle()
        }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.start() {
        navSessionRepo.saveActiveSession(
            NavigationSession(sessionId = "s1", plannedRouteId = route.id, status = NavigationStatus.ON_ROUTE, startedAtTimestamp = 0L),
            route
        )
        advanceUntilIdle()
    }

    @Test
    fun atStartBannerShowsFirstRealManeuverNotDepart() = runTest {
        start()
        val s = state()
        assertEquals("Turn left onto NH44", s.currentInstruction?.instructionText)
        assertEquals("Old Airport Road", s.currentRoadName)
        assertEquals(fx.maneuverDistance(1), s.distanceToNextManeuverMeters, 2.0)
        // Per-step durations are whole seconds, so the model total can differ by a couple of seconds.
        assertEquals(route.expectedDurationSeconds.toDouble(), s.remainingDurationSeconds.toDouble(), 5.0)
    }

    @Test
    fun midHighwayBannerShowsContinueOnNh44ThenTheRealNextManeuver() = runTest {
        start()
        ride(0.0, 6_000.0)
        val s = state()
        assertTrue(s.isContinueStretch)
        assertEquals(ManeuverType.CONTINUE, s.currentInstruction?.maneuverType)
        assertEquals("NH44", s.currentInstruction?.streetName)
        assertEquals("NH44", s.currentRoadName)
        assertEquals("Continue on NH44", s.primaryInstructionText)
        assertEquals("Keep right to stay on NH44", s.nextInstruction?.instructionText)
        assertEquals("Keep right to stay on NH44", s.upcomingManeuver?.instructionText)
        assertEquals(fx.maneuverDistance(2) - 6_000.0, s.distanceToNextManeuverMeters, 12.0)
        assertEquals(fx.lengthMeters - 6_000.0, s.remainingDistanceMeters, 12.0)

        // Close to the fork the real maneuver takes over the banner.
        ride(6_000.0, fx.maneuverDistance(2) - 1_500.0)
        val near = state()
        assertFalse(near.isContinueStretch)
        assertEquals("Keep right to stay on NH44", near.currentInstruction?.instructionText)
        assertEquals("Turn right onto Kothur Village Road", near.nextInstruction?.instructionText)

        // Past the fork, on the last NH44 stretch, the upcoming maneuver is the village turn, not arrival.
        ride(fx.maneuverDistance(2) - 1_500.0, fx.maneuverDistance(2) + 3_000.0)
        val after = state()
        assertEquals("Turn right onto Kothur Village Road", after.upcomingManeuver?.instructionText)
        assertEquals("Turn right onto Kothur Village Road", after.nextInstruction?.instructionText)
    }

    @Test
    fun etaUsesRouteTimeModelAndSurvivesSessionReEmissions() = runTest {
        start()
        ride(0.0, 6_000.0)
        val s = state()
        // Model (60 km/h on NH44) vs observed 74 km/h: the blend must sit between the two.
        val remaining = s.remainingDistanceMeters
        val speedBased = remaining / (74.0 / 3.6)
        val modelUpper = remaining / (60.0 / 3.6) + 300.0 // + village road at 25 km/h
        assertTrue("eta ${s.remainingDurationSeconds}s", s.remainingDurationSeconds.toDouble() in (speedBased - 30.0)..modelUpper)
        assertNotEquals(route.expectedDurationSeconds, s.remainingDurationSeconds)

        // A Room re-emission of the same session (every checkpoint) must not reset ETA or guidance.
        navSessionRepo.checkpointProgress("s1", s.progress)
        advanceUntilIdle()
        val after = state()
        assertEquals(s.remainingDurationSeconds, after.remainingDurationSeconds)
        assertEquals(s.etaTimestampEpochMs, after.etaTimestampEpochMs)
        assertEquals(s.currentInstruction, after.currentInstruction)
    }

    @Test
    fun rerouteMidHighwayShowsContinueAndUpdatesRemainingWithoutStorm() = runTest {
        start()
        ride(0.0, 10_000.0)

        // Two-step reroute (typical OSRM answer from the middle of NH44): DEPART onto NH44, ARRIVE.
        val rejoinIdx = fx.cumulative.indexOfFirst { it > 10_600.0 }
        val reroutedGeometry = listOf(fx.positionAt(10_300.0, lateralEastMeters = 150.0)) +
            fx.points.subList(rejoinIdx, fx.points.size)
        val reroutedLength = (1 until reroutedGeometry.size).sumOf { i ->
            com.abrar.motolog.shared.domain.engine.RideCalculator.haversineDistanceMeters(
                reroutedGeometry[i - 1].latitude, reroutedGeometry[i - 1].longitude,
                reroutedGeometry[i].latitude, reroutedGeometry[i].longitude
            )
        }
        val rerouted = PlannedRoute(
            id = "rerouted",
            geometry = reroutedGeometry,
            totalDistanceMeters = reroutedLength,
            expectedDurationSeconds = (reroutedLength / (60.0 / 3.6)).toLong(),
            instructions = listOf(
                RouteInstruction(ManeuverType.DEPART, "NH44", reroutedLength, (reroutedLength / (60.0 / 3.6)).toLong(), "Depart onto NH44", 0),
                RouteInstruction(ManeuverType.ARRIVE, null, 0.0, 0L, "Arrive at destination", reroutedGeometry.lastIndex)
            )
        )
        routingRepo.routeToReturn = Result.success(listOf(rerouted))

        // Rider takes a slip road: 150 m east of the route for 12 s.
        repeat(12) { k ->
            clock.time += 1_000L
            // Slightly different fixes each second (StateFlow drops identical emissions).
            emit(fx.positionAt(10_300.0 + k, lateralEastMeters = 150.0), 60.0)
            advanceUntilIdle()
        }
        assertEquals(1, routingRepo.calculateCallCount)
        val s = state()
        assertEquals("rerouted", s.route.id)
        assertFalse(s.isRerouting)
        assertTrue(s.isContinueStretch)
        assertEquals("Continue on NH44", s.primaryInstructionText)
        assertEquals("Arrive at destination", s.nextInstruction?.instructionText)
        assertEquals(reroutedLength, s.remainingDistanceMeters, 15.0)
        assertEquals(navSessionRepo.activeRoute?.id, "rerouted")

        // Ride the new route for a minute: still exactly one routing request.
        var along = 0.0
        val cum = DoubleArray(reroutedGeometry.size).also { c ->
            for (i in 1 until reroutedGeometry.size) {
                c[i] = c[i - 1] + com.abrar.motolog.shared.domain.engine.RideCalculator.haversineDistanceMeters(
                    reroutedGeometry[i - 1].latitude, reroutedGeometry[i - 1].longitude,
                    reroutedGeometry[i].latitude, reroutedGeometry[i].longitude
                )
            }
        }
        repeat(60) {
            along += 20.5
            var i = 0
            while (i < cum.size - 2 && cum[i + 1] < along) i++
            val t = ((along - cum[i]) / (cum[i + 1] - cum[i])).coerceIn(0.0, 1.0)
            val a = reroutedGeometry[i]
            val b = reroutedGeometry[i + 1]
            clock.time += 1_000L
            emit(LocationPoint(a.latitude + t * (b.latitude - a.latitude), a.longitude + t * (b.longitude - a.longitude)), 74.0)
            advanceUntilIdle()
        }
        assertEquals(1, routingRepo.calculateCallCount)
        val later = state()
        assertEquals(NavigationStatus.ON_ROUTE, later.status)
        assertEquals("rerouted", later.route.id)
        assertEquals(reroutedLength - along, later.remainingDistanceMeters, 20.0)
    }

    @Test
    fun voiceSaysContinueOnNh44AfterTurningOntoTheHighway() = runTest {
        start()
        ride(0.0, fx.maneuverDistance(1) + 200.0)
        assertTrue(voice.spokenTexts.toString(), voice.spokenTexts.any { it.startsWith("Continue on NH44 for") })
        assertTrue(voice.spokenTexts.none { it.contains("arrive", ignoreCase = true) })
    }
}
