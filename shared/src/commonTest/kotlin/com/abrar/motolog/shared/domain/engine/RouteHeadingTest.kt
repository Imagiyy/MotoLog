package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteInstruction
import kotlin.math.PI
import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RouteHeadingTest {

    private val origin = LocationPoint(12.9716, 77.5946)

    private fun offset(northMeters: Double, eastMeters: Double) = LocationPoint(
        latitude = origin.latitude + northMeters / 111_320.0,
        longitude = origin.longitude + eastMeters / (111_320.0 * cos(origin.latitude * PI / 180.0))
    )

    private fun route(id: String, vararg points: LocationPoint, instructions: List<RouteInstruction> = emptyList()) =
        PlannedRoute(id = id, geometry = points.toList(), totalDistanceMeters = 1000.0, expectedDurationSeconds = 60, instructions = instructions)

    @Test
    fun bearingAndAngleDifference() {
        assertEquals(0.0, RouteHeading.bearingDegrees(origin, offset(100.0, 0.0)), 0.5)
        assertEquals(90.0, RouteHeading.bearingDegrees(origin, offset(0.0, 100.0)), 0.5)
        assertEquals(20.0, RouteHeading.angleDifference(350.0, 10.0), 1e-9)
        assertEquals(180.0, RouteHeading.angleDifference(0.0, 180.0), 1e-9)
    }

    @Test
    fun picksTheCandidateThatContinuesForward() {
        // Riding north. First candidate turns around (heads south), second continues north.
        val uTurn = route("u", origin, offset(-60.0, 0.0), offset(-300.0, 50.0))
        val forward = route("f", origin, offset(60.0, 0.0), offset(400.0, 200.0))
        assertTrue(RouteHeading.turnsRiderAround(uTurn, 0.0))
        assertFalse(RouteHeading.turnsRiderAround(forward, 0.0))
        assertSame(forward, RouteHeading.pickRouteForHeading(listOf(uTurn, forward), 0.0))
    }

    @Test
    fun earlyUTurnInstructionCountsAsTurningAround() {
        val instructions = listOf(
            RouteInstruction(ManeuverType.DEPART, distanceMeters = 40.0),
            RouteInstruction(ManeuverType.U_TURN, distanceMeters = 500.0, pointIndex = 1)
        )
        val r = route("r", origin, offset(60.0, 0.0), offset(-400.0, 0.0), instructions = instructions)
        assertTrue(RouteHeading.turnsRiderAround(r, 0.0))
    }

    @Test
    fun fallsBackToFirstRouteWhenAllTurnAroundOrHeadingUnknown() {
        val a = route("a", origin, offset(-60.0, 0.0))
        val b = route("b", origin, offset(-50.0, 10.0))
        assertSame(a, RouteHeading.pickRouteForHeading(listOf(a, b), 0.0))
        assertSame(a, RouteHeading.pickRouteForHeading(listOf(a, b), null))
    }
}
