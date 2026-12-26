package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.withSimplifiedGeometry
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Deterministic replays of a realistic ~42 km highway route (city road → NH44 → village road),
 * checking the upcoming maneuver, distance-to-maneuver and remaining distance at every fix.
 */
class RouteReplayTest {

    private class Fixture(
        val route: PlannedRoute,
        /** Along-route distance (from the fixture's own geometry) of each instruction. */
        val maneuverDistances: List<Double>,
        val cumulative: DoubleArray
    ) {
        val length: Double get() = cumulative.last()
    }

    private fun offset(origin: LocationPoint, northMeters: Double, eastMeters: Double): LocationPoint {
        val dLat = northMeters / 111_320.0
        val dLon = eastMeters / (111_320.0 * cos(origin.latitude * PI / 180.0))
        return LocationPoint(latitude = origin.latitude + dLat, longitude = origin.longitude + dLon)
    }

    /**
     * 1.2 km east on Old Airport Road (60 m spacing), left onto NH44 north for 40 km
     * (250 m spacing, gentle S-curves), keep right at 25 km, then right onto Kothur Village Road
     * for 900 m (45 m spacing).
     */
    private fun buildHighwayFixture(providerDistanceScale: Double = 1.0): Fixture {
        val start = LocationPoint(latitude = 17.2400, longitude = 78.4300)
        val pts = mutableListOf(start)
        repeat(20) { pts += offset(pts.last(), 0.0, 60.0) }
        val turnOntoNh44 = pts.lastIndex
        val nh44Start = pts.last()
        var keepRightIdx = -1
        for (i in 1..160) {
            val north = i * 250.0
            val east = 40.0 * sin(north / 3_000.0)
            pts += offset(nh44Start, north, east)
            if (i == 100) keepRightIdx = pts.lastIndex
        }
        val turnOntoVillage = pts.lastIndex
        repeat(20) { pts += offset(pts.last(), 0.0, 45.0) }

        val cumulative = DoubleArray(pts.size)
        for (i in 1 until pts.size) {
            cumulative[i] = cumulative[i - 1] + RideCalculator.haversineDistanceMeters(
                pts[i - 1].latitude, pts[i - 1].longitude, pts[i].latitude, pts[i].longitude
            )
        }

        fun stepDur(from: Int, to: Int, kmh: Double) = ((cumulative[to] - cumulative[from]) / (kmh / 3.6)).toLong()
        val last = pts.lastIndex
        val instructions = listOf(
            RouteInstruction(ManeuverType.DEPART, "Old Airport Road", cumulative[turnOntoNh44], stepDur(0, turnOntoNh44, 30.0), "Depart onto Old Airport Road", 0),
            RouteInstruction(ManeuverType.TURN_LEFT, "NH44", cumulative[keepRightIdx] - cumulative[turnOntoNh44], stepDur(turnOntoNh44, keepRightIdx, 60.0), "Turn left onto NH44", turnOntoNh44),
            RouteInstruction(ManeuverType.FORK, "NH44", cumulative[turnOntoVillage] - cumulative[keepRightIdx], stepDur(keepRightIdx, turnOntoVillage, 60.0), "Keep right to stay on NH44", keepRightIdx),
            RouteInstruction(ManeuverType.TURN_RIGHT, "Kothur Village Road", cumulative[last] - cumulative[turnOntoVillage], stepDur(turnOntoVillage, last, 25.0), "Turn right onto Kothur Village Road", turnOntoVillage),
            RouteInstruction(ManeuverType.ARRIVE, null, 0.0, 0L, "Arrive at destination", last)
        )
        val route = PlannedRoute(
            id = "highway_fixture",
            geometry = pts,
            totalDistanceMeters = cumulative.last() * providerDistanceScale,
            expectedDurationSeconds = instructions.sumOf { it.durationSeconds },
            instructions = instructions,
            calculatedAtTimestamp = 0L
        )
        return Fixture(route, instructions.map { cumulative[it.pointIndex] }, cumulative)
    }

    /** Position at [along] meters on [fixture]'s geometry, shifted [lateral] meters east. */
    private fun positionAt(fixture: Fixture, along: Double, lateral: Double = 0.0): LocationPoint {
        val geometry = fixture.route.geometry
        val cum = fixture.cumulative
        var i = 0
        while (i < cum.size - 2 && cum[i + 1] < along) i++
        val segLen = cum[i + 1] - cum[i]
        val t = if (segLen > 0) ((along - cum[i]) / segLen).coerceIn(0.0, 1.0) else 0.0
        val a = geometry[i]
        val b = geometry[i + 1]
        val p = LocationPoint(
            latitude = a.latitude + t * (b.latitude - a.latitude),
            longitude = a.longitude + t * (b.longitude - a.longitude)
        )
        return if (lateral == 0.0) p else offset(p, 0.0, lateral)
    }

    private fun fix(p: LocationPoint, tMs: Long, speedMps: Float) = p.copy(
        speedMps = speedMps,
        accuracyMeters = 6f,
        timestamp = tMs,
        elapsedTimestampMs = tMs
    )

    private fun expectedUpcoming(fixture: Fixture, along: Double): Int =
        fixture.maneuverDistances.indexOfFirst { it > along + 1.0 }.let { if (it < 0) fixture.maneuverDistances.lastIndex else it }

    private fun replay(
        fixture: Fixture,
        engineRoute: PlannedRoute = fixture.route,
        stepMeters: Double = 20.5,
        stepMs: Long = 1_000L,
        distanceTolerance: Double = 12.0,
        checkDistances: Boolean = true
    ) {
        val engine = RouteProgressEngine()
        engine.setRoute(engineRoute)
        val scale = fixture.route.totalDistanceMeters / fixture.length
        var along = 0.0
        var t = 0L
        var n = 0
        while (along + stepMeters < fixture.length - 60.0) {
            along += stepMeters
            t += stepMs
            n++
            val lateral = 4.0 * sin(n * 0.7) // deterministic GPS wobble
            val progress = engine.onLocationUpdate(fix(positionAt(fixture, along, lateral), t, (stepMeters * 1000.0 / stepMs).toFloat()))
            assertEquals(NavigationStatus.ON_ROUTE, progress.status, "status at $along m")

            val nearManeuver = fixture.maneuverDistances.any { abs(it - along) < 20.0 }
            if (nearManeuver) continue
            val expectedIdx = expectedUpcoming(fixture, along)
            val actualIdx = progress.currentInstructionIndex
            assertEquals(
                engineRoute.instructions[expectedIdx].instructionText,
                actualIdx?.let { engineRoute.instructions[it].instructionText },
                "upcoming instruction at $along m"
            )
            if (checkDistances) {
                val expectedToManeuver = (fixture.maneuverDistances[expectedIdx] - along) * scale
                assertTrue(
                    abs(engine.getDistanceToInstruction(actualIdx!!) - expectedToManeuver) < distanceTolerance,
                    "distance to maneuver at $along m: ${engine.getDistanceToInstruction(actualIdx)} vs $expectedToManeuver"
                )
                val expectedRemaining = (fixture.length - along) * scale
                assertTrue(
                    abs(progress.remainingDistanceMeters - expectedRemaining) < distanceTolerance,
                    "remaining at $along m: ${progress.remainingDistanceMeters} vs $expectedRemaining"
                )
            }
        }
    }

    @Test
    fun replayAt74KmhReportsUpcomingManeuverDistanceAndRemainingAtEveryFix() {
        replay(buildHighwayFixture())
    }

    @Test
    fun replayWithProviderDistanceLongerThanPolylineScalesRemainingToProviderTotal() {
        val fixture = buildHighwayFixture(providerDistanceScale = 1.012)
        replay(fixture, distanceTolerance = 15.0)
    }

    @Test
    fun midHighwayNextManeuverIsTheNextRealManeuverNotArrive() {
        val fixture = buildHighwayFixture()
        val engine = RouteProgressEngine()
        engine.setRoute(fixture.route)
        // Ride onto NH44 and stop 6 km into the route (~36 km to go, upcoming fork 20 km away).
        var t = 0L
        var along = 0.0
        val target = 6_000.0
        while (along < target) {
            along = minOf(target, along + 20.5)
            t += 1_000L
            engine.onLocationUpdate(fix(positionAt(fixture, along), t, 20.5f))
        }
        val progress = engine.lastProgress!!
        assertEquals(fixture.length - target, progress.remainingDistanceMeters, 10.0)
        val upcoming = fixture.route.instructions[progress.currentInstructionIndex!!]
        assertEquals("Keep right to stay on NH44", upcoming.instructionText)
        assertEquals("NH44", fixture.route.instructions[engine.getCurrentStepIndex()!!].streetName)
    }

    @Test
    fun replayOnSimplifiedGeometryKeepsInstructionMapping() {
        val fixture = buildHighwayFixture()
        val simplified = fixture.route.withSimplifiedGeometry(maxPoints = 40)
        assertTrue(simplified.geometry.size < fixture.route.geometry.size)
        // Maneuver vertices are preserved exactly.
        simplified.instructions.zip(fixture.route.instructions).forEach { (s, o) ->
            assertEquals(fixture.route.geometry[o.pointIndex], simplified.geometry[s.pointIndex])
        }
        // Thinning shortcuts the S-curves by a few metres; instruction identity must still be exact.
        replay(fixture, engineRoute = simplified, distanceTolerance = 60.0)
    }

    @Test
    fun outOfRangeInstructionIndexDoesNotSkipToArrive() {
        val fixture = buildHighwayFixture()
        // A corrupted index on the first instruction used to be compared raw against segment indices.
        val broken = fixture.route.copy(
            instructions = fixture.route.instructions.mapIndexed { i, ins ->
                if (i == 0) ins.copy(pointIndex = -5) else ins
            }
        )
        replay(fixture, engineRoute = broken)
    }

    @Test
    fun sparseFixesAtHighwaySpeedOnDenseGeometryKeepUp() {
        // Densify the fixture geometry to one vertex every ~10 m, then feed one fix every 5 s at 100 km/h.
        val fixture = buildHighwayFixture()
        val dense = mutableListOf<LocationPoint>()
        val g = fixture.route.geometry
        val newIndex = IntArray(g.size)
        for (i in 0 until g.size - 1) {
            newIndex[i] = dense.size
            val segLen = fixture.cumulative[i + 1] - fixture.cumulative[i]
            val parts = (segLen / 10.0).toInt().coerceAtLeast(1)
            for (k in 0 until parts) {
                val t = k.toDouble() / parts
                dense += LocationPoint(
                    latitude = g[i].latitude + t * (g[i + 1].latitude - g[i].latitude),
                    longitude = g[i].longitude + t * (g[i + 1].longitude - g[i].longitude)
                )
            }
        }
        newIndex[g.lastIndex] = dense.size
        dense += g.last()
        val denseRoute = fixture.route.copy(
            geometry = dense,
            instructions = fixture.route.instructions.map { it.copy(pointIndex = newIndex[it.pointIndex]) }
        )
        replay(fixture, engineRoute = denseRoute, stepMeters = 139.0, stepMs = 5_000L, distanceTolerance = 15.0)
    }

    @Test
    fun freshEngineMidRouteSnapsToCorrectSegmentOnFirstFix() {
        // Simulates the ViewModel being recreated mid-ride (process death, activity recreation).
        val fixture = buildHighwayFixture()
        val engine = RouteProgressEngine()
        engine.setRoute(fixture.route)
        val along = 18_000.0
        val progress = engine.onLocationUpdate(fix(positionAt(fixture, along), 1_000L, 20.5f))
        assertEquals(NavigationStatus.ON_ROUTE, progress.status)
        assertEquals(fixture.length - along, progress.remainingDistanceMeters, 5.0)
        assertEquals("Keep right to stay on NH44", fixture.route.instructions[progress.currentInstructionIndex!!].instructionText)
    }

    @Test
    fun parallelServiceRoadAt25mDoesNotTriggerOffRoute() {
        val fixture = buildHighwayFixture()
        val engine = RouteProgressEngine()
        engine.setRoute(fixture.route)
        var t = 0L
        var along = 2_000.0
        repeat(120) {
            along += 20.5
            t += 1_000L
            val p = engine.onLocationUpdate(fix(positionAt(fixture, along, lateral = 25.0), t, 20.5f))
            assertEquals(NavigationStatus.ON_ROUTE, p.status)
        }
    }

    @Test
    fun missedExitAtHighwaySpeedReroutesOnceThenRespectsCooldown() {
        val fixture = buildHighwayFixture()
        val engine = RouteProgressEngine()
        engine.setRoute(fixture.route)
        var t = 0L
        var along = 2_000.0
        // On route for a while.
        repeat(10) {
            along += 27.0
            t += 1_000L
            engine.onLocationUpdate(fix(positionAt(fixture, along), t, 27f))
        }
        // Rider drifts onto a road diverging east at ~30 m per second for 40 s.
        val divergeAlong = along
        val rerouteTimes = mutableListOf<Long>()
        for (s in 1..40) {
            t += 1_000L
            val p = engine.onLocationUpdate(fix(positionAt(fixture, divergeAlong + s * 10.0, lateral = s * 30.0), t, 27f))
            if (p.status == NavigationStatus.OFF_ROUTE_REROUTE_NEEDED) {
                rerouteTimes += t
                engine.markRerouteTriggered(t) // what the ViewModel does when dispatching
            }
        }
        assertTrue(rerouteTimes.isNotEmpty(), "reroute expected after sustained deviation")
        // 80 m crossed at s=3, sustained 10 s => first reroute around s=13.
        assertTrue(rerouteTimes.first() - (t - 40_000L) in 11_000L..15_000L, "first reroute at ${rerouteTimes.first()}")
        rerouteTimes.zipWithNext().forEach { (a, b) ->
            assertTrue(b - a >= 20_000L, "reroutes must respect the 20 s cooldown: $rerouteTimes")
        }
    }

    @Test
    fun twoStepReroutedRouteReportsArriveAsUpcomingWithCurrentRoad() {
        // A reroute computed from mid-NH44 often has only DEPART + ARRIVE.
        val fixture = buildHighwayFixture()
        val g = fixture.route.geometry
        val fromIdx = 60
        val geometry = g.subList(fromIdx, g.size)
        val route = PlannedRoute(
            id = "reroute",
            geometry = geometry,
            totalDistanceMeters = fixture.length - fixture.cumulative[fromIdx],
            expectedDurationSeconds = 2_460L,
            instructions = listOf(
                RouteInstruction(ManeuverType.DEPART, "NH44", 0.0, 2_460L, "Depart onto NH44", 0),
                RouteInstruction(ManeuverType.ARRIVE, null, 0.0, 0L, "Arrive at destination", geometry.lastIndex)
            )
        )
        val engine = RouteProgressEngine()
        engine.setRoute(route, isReroute = true)
        assertEquals(1, engine.lastProgress!!.currentInstructionIndex)
        val p = engine.onLocationUpdate(fix(geometry[1], 1_000L, 20.5f))
        assertEquals(1, p.currentInstructionIndex)
        assertEquals(0, engine.getCurrentStepIndex())
        assertEquals(p.remainingDistanceMeters, engine.getDistanceToInstruction(1), 1.0)
        // Time model: at ~1/150th of the way the model still predicts close to 2460 s.
        assertTrue(engine.getRemainingModelDurationSeconds() in 2_300L..2_460L)
    }

    @Test
    fun remainingModelDurationFollowsPerStepDurations() {
        val fixture = buildHighwayFixture()
        val engine = RouteProgressEngine()
        engine.setRoute(fixture.route)
        val total = fixture.route.expectedDurationSeconds
        assertEquals(total, engine.getRemainingModelDurationSeconds())
        // Halfway along the first NH44 step: remaining = half that step + every later step.
        val ins = fixture.route.instructions
        val along = (fixture.maneuverDistances[1] + fixture.maneuverDistances[2]) / 2.0
        var t = 0L
        var a = 0.0
        while (a < along) {
            a = minOf(along, a + 20.5)
            t += 1_000L
            engine.onLocationUpdate(fix(positionAt(fixture, a), t, 20.5f))
        }
        val expected = ins[1].durationSeconds / 2.0 + ins[2].durationSeconds + ins[3].durationSeconds
        assertEquals(expected, engine.getRemainingModelDurationSeconds().toDouble(), 5.0)
    }
}
