package com.abrar.motolog.data.routing.offline

import com.abrar.motolog.shared.domain.engine.RouteProgressEngine
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parses real BRouter 1.7.11 output (car-fast profile, vmax 80, turn-instruction mode 9) for a
 * 22 km ride from Ettimadai to Gandhipuram, Coimbatore, produced on a PC from the E75_N10 data.
 */
class BRouterRouteParserTest {

    private val geoJson = requireNotNull(javaClass.getResource("/brouter/coimbatore_22km.geojson")).readText()
    private val route = BRouterRouteParser.parse(geoJson, routeId = "r1", nowMs = 42L)

    @Test
    fun totalsAndGeometryComeFromTheTrack() {
        assertEquals(22151.0, route.totalDistanceMeters, 0.5)
        assertEquals(2118L, route.expectedDurationSeconds)
        assertEquals(416, route.geometry.size)
        assertEquals(10.903859, route.geometry.first().latitude, 1e-6)
        assertEquals(76.900555, route.geometry.first().longitude, 1e-6)
        assertEquals(42L, route.calculatedAtTimestamp)
        val b = route.bounds!!
        assertTrue(b.minLatitude < 10.91 && b.maxLatitude > 11.01)
    }

    @Test
    fun straightOnHintsAreDroppedAndManeuversKept() {
        val types = route.instructions.map { it.maneuverType }
        assertEquals(ManeuverType.DEPART, types.first())
        assertEquals(ManeuverType.ARRIVE, types.last())
        assertFalse(ManeuverType.CONTINUE in types)
        // 20 hints, 5 of them "continue straight": 15 maneuvers between depart and arrive.
        assertEquals(17, route.instructions.size)
        // Hint 3: turn right ("command 5") at point 3.
        assertEquals(ManeuverType.TURN_RIGHT, route.instructions[1].maneuverType)
        assertEquals(3, route.instructions[1].pointIndex)
    }

    @Test
    fun leftHandRoundaboutNamesTheExit() {
        val roundabout = route.instructions.single { it.maneuverType == ManeuverType.ROUNDABOUT }
        assertEquals(363, roundabout.pointIndex)
        assertEquals("At the roundabout, take the 2nd exit", roundabout.instructionText)
    }

    @Test
    fun instructionsAreOrderedAndLegsAddUpToTheRoute() {
        val indices = route.instructions.map { it.pointIndex }
        assertEquals(indices.sorted(), indices)
        assertEquals(indices.distinct(), indices)
        val sum = route.instructions.sumOf { it.distanceMeters }
        assertEquals(route.totalDistanceMeters, sum, route.totalDistanceMeters * 0.01)
    }

    @Test
    fun progressEngineFollowsTheRoute() {
        val engine = RouteProgressEngine()
        engine.setRoute(route)
        // Ride the route's own vertices, one per second: the rider stays on route and the
        // upcoming maneuver only ever moves forward.
        var lastInstruction = -1
        route.geometry.forEachIndexed { i, p ->
            if (i == 0 || i == route.geometry.lastIndex) return@forEachIndexed
            val t = 1_000L * i
            val progress = engine.onLocationUpdate(
                p.copy(speedMps = 12f, accuracyMeters = 5f, timestamp = t, elapsedTimestampMs = t)
            )
            assertEquals("status at vertex $i", NavigationStatus.ON_ROUTE, progress.status)
            val next = progress.currentInstructionIndex ?: route.instructions.lastIndex
            assertTrue("upcoming maneuver went back at vertex $i", next >= lastInstruction)
            lastInstruction = next
        }
        assertTrue(lastInstruction >= route.instructions.lastIndex - 1)
    }

    @Test
    fun commandCodesMapToManeuvers() {
        assertEquals(ManeuverType.TURN_LEFT, BRouterRouteParser.maneuverFor(2))
        assertEquals(ManeuverType.TURN_SHARP_RIGHT, BRouterRouteParser.maneuverFor(7))
        assertEquals(ManeuverType.U_TURN, BRouterRouteParser.maneuverFor(15))
        assertEquals(ManeuverType.RAMP, BRouterRouteParser.maneuverFor(18))
        assertEquals(null, BRouterRouteParser.maneuverFor(100))
        assertEquals("Keep right", BRouterRouteParser.textFor(9, 0))
        assertEquals("At the roundabout, take the 3rd exit", BRouterRouteParser.textFor(13, 3))
    }

    @Test
    fun areaNamesFollowBRoutersFiveDegreeGrid() {
        assertEquals("E75_N10", RoadDataStore.areaName(RoadDataStore.floorTo5(10.9), RoadDataStore.floorTo5(76.9)))
        assertEquals("E75_N5", RoadDataStore.areaName(RoadDataStore.floorTo5(8.08), RoadDataStore.floorTo5(77.5)))
        assertEquals("W5_S5", RoadDataStore.areaName(RoadDataStore.floorTo5(-0.1), RoadDataStore.floorTo5(-0.1)))
        assertEquals("E0_N50", RoadDataStore.areaName(RoadDataStore.floorTo5(51.5), RoadDataStore.floorTo5(0.0)))
    }

    // ============================================================
    // Stops
    // ============================================================

    @Test
    fun lonLatsListsStartStopsAndDestinationSeparatedByBars() {
        val request = com.abrar.motolog.shared.domain.model.RouteRequest(
            origin = com.abrar.motolog.shared.domain.model.LocationPoint(10.9, 76.9),
            destination = com.abrar.motolog.shared.domain.model.LocationPoint(11.0, 76.96),
            waypoints = listOf(
                com.abrar.motolog.shared.domain.model.LocationPoint(10.95, 76.92),
                com.abrar.motolog.shared.domain.model.LocationPoint(10.97, 76.94)
            )
        )
        assertEquals("76.9,10.9|76.92,10.95|76.94,10.97|76.96,11.0", BRouterRouteParser.lonLats(request))
    }

    @Test
    fun aStopOnTheTrackSplitsItIntoTwoLegsWithAnArrival() {
        val stopPoint = route.geometry[200]
        val withStop = BRouterRouteParser.parse(geoJson, routeId = "r2", nowMs = 42L, stops = listOf(stopPoint))

        val arrival = withStop.instructions.single { it.stopIndex == 0 }
        assertEquals(ManeuverType.ARRIVE, arrival.maneuverType)
        assertEquals(200, arrival.pointIndex)
        assertEquals("Arrive at Stop 1", arrival.instructionText)
        assertEquals("Arrive at destination", withStop.instructions.last().instructionText)

        assertEquals(listOf(200, route.geometry.lastIndex), withStop.legs.map { it.endPointIndex })
        assertEquals(route.totalDistanceMeters, withStop.legs.sumOf { it.distanceMeters }, 1.0)
        // Instructions stay in order along the track, and their distances still add up.
        val indices = withStop.instructions.map { it.pointIndex }
        assertEquals(indices.sorted(), indices)
        assertEquals(route.totalDistanceMeters, withStop.instructions.sumOf { it.distanceMeters }, route.totalDistanceMeters * 0.01)
        assertEquals(route.instructions.size + 1, withStop.instructions.size)

        // The progress engine finds the stop on the route.
        val engine = RouteProgressEngine()
        engine.setRoute(withStop)
        assertEquals(1, engine.stopCount)
    }

    @Test
    fun withoutStopsThereAreNoLegs() {
        assertTrue(route.legs.isEmpty())
        assertTrue(route.instructions.none { it.stopIndex != null })
    }
}
