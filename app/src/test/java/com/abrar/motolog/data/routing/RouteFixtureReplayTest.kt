package com.abrar.motolog.data.routing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.engine.RouteProgressEngine
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingMode
import com.abrar.motolog.shared.domain.model.withSimplifiedGeometry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.abs
import kotlin.math.sin

/**
 * Parses hand-built OSRM and GraphHopper responses for a ~42 km highway route through the real
 * repository mappers, then replays a 74 km/h ride through [RouteProgressEngine] and checks the
 * upcoming instruction, distance-to-maneuver and remaining distance at every fix.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RouteFixtureReplayTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = TestScope(UnconfinedTestDispatcher())
    private lateinit var settingsRepository: SettingsRepository
    private val transport = object : HttpTransport {
        var body: String = "{}"
        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse = HttpResponse(200, body)
    }
    private lateinit var repository: GraphHopperRoutingRepository
    private val fx = HighwayRouteFixture

    @Before
    fun setUp() {
        val store = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("replay_settings.preferences_pb") }
        )
        settingsRepository = SettingsRepository(store)
        repository = GraphHopperRoutingRepository(transport, settingsRepository)
    }

    private val request = RouteRequest(
        origin = LocationPoint(latitude = 17.24, longitude = 78.43),
        destination = LocationPoint(latitude = 17.60, longitude = 78.44)
    )

    private suspend fun parseOsrm(json: String): PlannedRoute {
        settingsRepository.setRoutingMode(RoutingMode.KEYLESS_GRAPH_HOPPER)
        settingsRepository.setRoutingSelfHostedUrl("http://localhost:8989")
        transport.body = json
        return repository.calculateRoute(request).getOrThrow().single()
    }

    private suspend fun parseGraphHopper(): PlannedRoute {
        settingsRepository.setRoutingMode(RoutingMode.GRAPH_HOPPER_CLOUD)
        settingsRepository.setRoutingApiKey("test_key")
        transport.body = fx.graphHopperJson()
        return repository.calculateRoute(request).getOrThrow().single()
    }

    private fun replay(route: PlannedRoute, distanceTolerance: Double = 12.0) {
        val engine = RouteProgressEngine()
        engine.setRoute(route)
        val maneuverDistances = (0..4).map { fx.maneuverDistance(it) }
        var along = 0.0
        var t = 0L
        var n = 0
        while (along + 20.5 < fx.lengthMeters - 60.0) {
            along += 20.5
            t += 1_000L
            n++
            val p = fx.positionAt(along, lateralEastMeters = 4.0 * sin(n * 0.7))
            val progress = engine.onLocationUpdate(
                p.copy(speedMps = 20.5f, accuracyMeters = 6f, timestamp = t, elapsedTimestampMs = t)
            )
            assertEquals("status at $along", NavigationStatus.ON_ROUTE, progress.status)
            if (maneuverDistances.any { abs(it - along) < 20.0 }) continue

            val expected = fx.expectedUpcoming(along)
            assertEquals("upcoming instruction at $along m", expected, progress.currentInstructionIndex)
            val toManeuver = engine.getDistanceToInstruction(expected)
            assertTrue(
                "distance to maneuver at $along m: $toManeuver",
                abs(toManeuver - (maneuverDistances[expected] - along)) < distanceTolerance
            )
            assertTrue(
                "remaining at $along m: ${progress.remainingDistanceMeters}",
                abs(progress.remainingDistanceMeters - (fx.lengthMeters - along)) < distanceTolerance
            )
            // The bug report: "Arrive at destination" announced with 40.9 km to go.
            if (fx.lengthMeters - along > 2_000.0) {
                assertTrue(
                    "Arrive reported as next maneuver at $along m",
                    route.instructions[progress.currentInstructionIndex!!].maneuverType != ManeuverType.ARRIVE
                )
            }
        }
    }

    @Test
    fun osrmStepsMapExactlyOntoOverviewPolyline() = runTest {
        val route = parseOsrm(fx.osrmJson())
        assertEquals(fx.points.size, route.geometry.size)
        assertEquals(fx.maneuverIndices, route.instructions.map { it.pointIndex })
        assertEquals("NH44", route.instructions[1].streetName)
        assertEquals("Turn left onto NH44", route.instructions[1].instructionText)
        assertEquals(ManeuverType.ARRIVE, route.instructions[4].maneuverType)
        assertTrue(route.instructions[1].durationSeconds > 1_000L)
    }

    @Test
    fun osrmWithoutStepGeometryFallsBackToManeuverLocations() = runTest {
        val route = parseOsrm(fx.osrmJson(includeStepGeometry = false))
        assertEquals(fx.maneuverIndices, route.instructions.map { it.pointIndex })
    }

    @Test
    fun osrmWithStepGeometryButNoLocationsUsesVertexCounting() = runTest {
        val route = parseOsrm(fx.osrmJson(includeLocations = false))
        assertEquals(fx.maneuverIndices, route.instructions.map { it.pointIndex })
    }

    @Test
    fun graphHopperIntervalsMapOntoPolylineAndBlankStreetBecomesNull() = runTest {
        val route = parseGraphHopper()
        assertEquals(fx.points.size, route.geometry.size)
        assertEquals(fx.maneuverIndices, route.instructions.map { it.pointIndex })
        assertNull("GraphHopper sends \"\" for the finish street", route.instructions[4].streetName)
    }

    @Test
    fun osrmRouteReplayAt74Kmh() = runTest {
        replay(parseOsrm(fx.osrmJson()))
    }

    @Test
    fun graphHopperRouteReplayAt74Kmh() = runTest {
        replay(parseGraphHopper())
    }

    @Test
    fun simplifiedOsrmRouteReplayKeepsInstructions() = runTest {
        val simplified = parseOsrm(fx.osrmJson()).withSimplifiedGeometry(maxPoints = 50)
        assertTrue(simplified.geometry.size < fx.points.size)
        // Shortcutting the S-curves shortens the polyline by a few metres; instruction identity stays exact.
        replay(simplified, distanceTolerance = 60.0)
    }

    @Test
    fun osrmIndicesStayOrderedWhenRouteRevisitsAManeuverPoint() {
        // Out-and-back: north 1 km, U-turn, back south over the same vertices, then east.
        val north = (0..10).map { LocationPoint(latitude = 17.0 + it * 0.0009, longitude = 78.0) }
        val south = (9 downTo 0).map { LocationPoint(latitude = 17.0 + it * 0.0009, longitude = 78.0) }
        val east = (1..5).map { LocationPoint(latitude = 17.0, longitude = 78.0 + it * 0.0009) }
        val pts = north + south + east
        fun step(type: String, idx: Int, geometryTo: Int?) = OsrmStepDto(
            name = "Road",
            geometry = geometryTo?.let { HighwayRouteFixture.encode(pts.subList(idx, it + 1)) },
            maneuver = OsrmManeuverDto(type = type, location = listOf(pts[idx].longitude, pts[idx].latitude))
        )
        // Steps: depart at 0, "new name" at 5 (passed again at index 15 on the way back),
        // U-turn at 10, turn at 20 (== base, also index 0), arrive at end.
        val steps = listOf(
            step("depart", 0, 5), step("new name", 5, 10), step("continue", 10, 20),
            step("turn", 20, pts.lastIndex), step("arrive", pts.lastIndex, null)
        )
        val indices = repository.resolveOsrmStepPointIndices(steps, pts).toList()
        assertEquals(listOf(0, 5, 10, 20, pts.lastIndex), indices)
        // Same without step geometry: forward search must take the first match, never go backwards.
        val noGeom = steps.map { it.copy(geometry = null) }
        assertEquals(listOf(0, 5, 10, 20, pts.lastIndex), repository.resolveOsrmStepPointIndices(noGeom, pts).toList())
    }
}
