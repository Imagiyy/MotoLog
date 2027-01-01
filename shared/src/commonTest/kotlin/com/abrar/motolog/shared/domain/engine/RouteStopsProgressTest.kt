package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteLeg
import com.abrar.motolog.shared.domain.model.RouteStop
import com.abrar.motolog.shared.domain.model.legEndIndices
import com.abrar.motolog.shared.domain.model.withSimplifiedGeometry
import com.abrar.motolog.shared.domain.model.withStops
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Multi-stop routes: which stop is next, arriving at stops, skipping, and the destination. */
class RouteStopsProgressTest {

    private var clock = 1_000L

    private fun fix(lat: Double, lon: Double = 77.5, speedMps: Float = 10f): LocationPoint {
        clock += 2_000L
        return LocationPoint(
            latitude = lat, longitude = lon, speedMps = speedMps, accuracyMeters = 5f,
            timestamp = clock, elapsedTimestampMs = clock
        )
    }

    /**
     * Straight north along lon 77.5: start 12.000, Stop 1 at 12.010 (vertex 10), Stop 2 at 12.020
     * (vertex 20), destination 12.030 (vertex 30). ~111 m between vertices.
     */
    private fun threeLegRoute(): PlannedRoute {
        val geometry = (0..30).map { LocationPoint(12.0 + it * 0.001, 77.5) }
        val instructions = listOf(
            RouteInstruction(ManeuverType.DEPART, instructionText = "Depart", pointIndex = 0, durationSeconds = 60),
            RouteInstruction(ManeuverType.TURN_RIGHT, instructionText = "Turn right", pointIndex = 5, durationSeconds = 60),
            RouteInstruction(ManeuverType.ARRIVE, instructionText = "Arrive at Stop 1", pointIndex = 10, stopIndex = 0),
            RouteInstruction(ManeuverType.DEPART, instructionText = "Depart", pointIndex = 10, durationSeconds = 120),
            RouteInstruction(ManeuverType.ARRIVE, instructionText = "Arrive at Stop 2", pointIndex = 20, stopIndex = 1),
            RouteInstruction(ManeuverType.DEPART, instructionText = "Depart", pointIndex = 20, durationSeconds = 60),
            RouteInstruction(ManeuverType.TURN_LEFT, instructionText = "Turn left", pointIndex = 25, durationSeconds = 60),
            RouteInstruction(ManeuverType.ARRIVE, instructionText = "Arrive at destination", pointIndex = 30)
        )
        return PlannedRoute(
            id = "multi",
            geometry = geometry,
            totalDistanceMeters = 0.0,
            expectedDurationSeconds = 360,
            instructions = instructions,
            legs = listOf(
                RouteLeg(1_100.0, 120, 10),
                RouteLeg(1_100.0, 120, 20),
                RouteLeg(1_100.0, 120, 30)
            )
        ).withStops(
            listOf(
                RouteStop(1, "Cafe", 12.010, 77.5),
                RouteStop(2, "Fuel", 12.020, 77.5)
            )
        )
    }

    @Test
    fun reachingStopOneMovesGuidanceToTheNextLeg() {
        val engine = RouteProgressEngine()
        engine.setRoute(threeLegRoute())
        assertEquals(2, engine.stopCount)
        assertEquals(0, engine.nextStopIndex)

        val before = engine.onLocationUpdate(fix(12.007))
        assertEquals(0, before.passedStopCount)
        assertEquals(2, before.currentInstructionIndex, "Arrive at Stop 1 is next")
        assertTrue(engine.getDistanceToNextStop()!! in 250.0..420.0)

        // Rider parks 20 m short of the stop: reached, and the banner moves past its arrival and depart.
        val atStop = engine.onLocationUpdate(fix(11.9998 + 0.010, speedMps = 0f))
        assertEquals(1, atStop.passedStopCount)
        assertEquals(1, engine.nextStopIndex)
        assertEquals(4, atStop.currentInstructionIndex, "next is Arrive at Stop 2")
        assertEquals(NavigationStatus.ON_ROUTE, atStop.status)
    }

    @Test
    fun ridingPastAStopWithoutSlowingCountsAsReached() {
        val engine = RouteProgressEngine()
        engine.setRoute(threeLegRoute())
        engine.onLocationUpdate(fix(12.008))
        // Sparse fixes: no fix within 40 m of the stop, but the rider is now beyond it on the route.
        val after = engine.onLocationUpdate(fix(12.0108))
        assertEquals(1, after.passedStopCount)
    }

    @Test
    fun destinationIsNotReachedBeforeEveryStop() {
        // Round trip: the destination is the start. Standing at the start must not "arrive".
        val out = (0..10).map { LocationPoint(12.0 + it * 0.001, 77.5) }
        val geometry = out + out.reversed().drop(1)
        val route = PlannedRoute(
            id = "loop",
            geometry = geometry,
            totalDistanceMeters = 0.0,
            expectedDurationSeconds = 300,
            instructions = listOf(
                RouteInstruction(ManeuverType.DEPART, pointIndex = 0),
                RouteInstruction(ManeuverType.ARRIVE, pointIndex = 10, stopIndex = 0),
                RouteInstruction(ManeuverType.DEPART, pointIndex = 10),
                RouteInstruction(ManeuverType.ARRIVE, pointIndex = 20)
            ),
            legs = listOf(RouteLeg(1_100.0, 150, 10), RouteLeg(1_100.0, 150, 20))
        ).withStops(listOf(RouteStop(1, "Viewpoint", 12.010, 77.5)))

        val engine = RouteProgressEngine()
        engine.setRoute(route)
        assertNotEquals(NavigationStatus.ARRIVED, engine.onLocationUpdate(fix(12.0, speedMps = 0f)).status)
        assertEquals(1, engine.onLocationUpdate(fix(12.010, speedMps = 0f)).passedStopCount)
        engine.onLocationUpdate(fix(12.005))
        assertEquals(NavigationStatus.ARRIVED, engine.onLocationUpdate(fix(12.0, speedMps = 0f)).status)
    }

    @Test
    fun skippingAStopLeavesOnlyTheRemainingStops() {
        val engine = RouteProgressEngine()
        val route = threeLegRoute()
        engine.setRoute(route)
        engine.onLocationUpdate(fix(12.003))

        val skipped = engine.skipNextStop()
        assertEquals(1, skipped!!.passedStopCount)
        assertEquals(listOf(2), route.stops.drop(engine.passedStopCount).map { it.number })
        assertEquals(4, skipped.currentInstructionIndex, "guidance goes on to Stop 2")
    }

    @Test
    fun restoredSessionKeepsStopsAlreadyReached() {
        val engine = RouteProgressEngine()
        engine.setRoute(threeLegRoute(), passedStops = 1)
        assertEquals(1, engine.nextStopIndex)
        assertEquals(1, engine.lastProgress!!.passedStopCount)
        // Riding on the second leg does not announce Stop 1 again.
        assertEquals(1, engine.onLocationUpdate(fix(12.013)).passedStopCount)
    }

    @Test
    fun timeAndDistanceToNextStop() {
        val engine = RouteProgressEngine()
        engine.setRoute(threeLegRoute())
        engine.onLocationUpdate(fix(12.0))
        val toStop = engine.getModelDurationToNextStopSeconds()!!
        assertEquals(120L, toStop, "two 60 s steps before Stop 1")
        assertTrue(engine.getRemainingModelDurationSeconds() > toStop)

        engine.skipNextStop()
        engine.skipNextStop()
        assertNull(engine.nextStopIndex)
        assertNull(engine.getDistanceToNextStop())
    }

    @Test
    fun stopsWithoutLegsArePlacedOnTheLine() {
        val route = threeLegRoute().copy(legs = emptyList())
        val engine = RouteProgressEngine()
        engine.setRoute(route)
        engine.onLocationUpdate(fix(12.009))
        assertEquals(1, engine.onLocationUpdate(fix(12.0101)).passedStopCount)
    }

    @Test
    fun withStopsNamesStopArrivalsByTheirNumber() {
        val route = threeLegRoute().withStops(
            listOf(RouteStop(2, "Fuel", 12.010, 77.5), RouteStop(3, "Hotel", 12.020, 77.5))
        )
        assertEquals("Arrive at Stop 2", route.instructions[2].instructionText)
        assertEquals("Arrive at Stop 3", route.instructions[4].instructionText)
        assertEquals("Arrive at destination", route.instructions.last().instructionText)
    }

    @Test
    fun legEndIndicesSearchForwardOnARouteThatComesBack() {
        val out = (0..10).map { LocationPoint(12.0 + it * 0.001, 77.5) }
        val geometry = out + out.reversed().drop(1)
        // Both stops at the same place: the second one is on the way back.
        val stops = listOf(LocationPoint(12.010, 77.5), LocationPoint(12.002, 77.5))
        assertEquals(listOf(10, 18), legEndIndices(geometry, stops))
    }

    @Test
    fun simplifiedGeometryKeepsLegEnds() {
        val route = threeLegRoute()
        val thin = route.withSimplifiedGeometry(8)
        thin.legs.forEachIndexed { i, leg ->
            val original = route.geometry[route.legs[i].endPointIndex]
            assertEquals(original, thin.geometry[leg.endPointIndex])
        }
        assertNotNull(thin.instructions.firstOrNull { it.stopIndex == 1 })
    }
}
