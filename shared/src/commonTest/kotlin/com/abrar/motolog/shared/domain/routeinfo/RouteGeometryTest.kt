package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteGeometryTest {

    /** A straight line due north from (11.0, 77.0), one vertex every ~111 m, [n] vertices. */
    private fun northLine(n: Int) = (0 until n).map { Coordinates(11.0 + it * 0.001, 77.0) }

    @Test
    fun cumulativeDistancesGrowByHaversineSteps() {
        val c = RouteGeometry.cumulativeDistances(northLine(11))
        assertEquals(0.0, c[0])
        assertTrue(abs(c[10] - 1112.0) < 5.0, "was ${c[10]}")
    }

    @Test
    fun simplifyingAStraightLineKeepsOnlyTheEnds() {
        val line = northLine(200)
        val kept = RouteGeometry.simplifyIndices(line, toleranceMeters = 10.0)
        assertEquals(listOf(0, 199), kept)
    }

    @Test
    fun simplifyKeepsACornerAndRespectsTheLimit() {
        val north = northLine(100)
        val east = (1 until 100).map { Coordinates(north.last().latitude, 77.0 + it * 0.001) }
        val route = north + east
        val kept = RouteGeometry.simplifyIndices(route, toleranceMeters = 10.0)
        assertEquals(listOf(0, 99, route.lastIndex), kept)

        val wiggly = (0 until 1000).map { Coordinates(11.0 + it * 0.001, 77.0 + if (it % 2 == 0) 0.0 else 0.002) }
        val limited = RouteGeometry.simplify(wiggly, maxPoints = 150)
        assertTrue(limited.size <= 150)
        assertEquals(wiggly.first(), limited.first())
        assertEquals(wiggly.last(), limited.last())
    }

    @Test
    fun projectGivesDistanceAlongAndOffset() {
        val line = northLine(101) // ~11.1 km
        // A point ~5.5 km up the road and ~200 m to the east.
        val p = Coordinates(11.05, 77.0 + 200.0 / (111_320.0 * kotlin.math.cos(11.05 / 180 * kotlin.math.PI)))
        val proj = assertNotNull(RouteGeometry.project(p, line))
        assertTrue(abs(proj.alongMeters - 5560.0) < 20.0, "along ${proj.alongMeters}")
        assertTrue(abs(proj.offsetMeters - 200.0) < 5.0, "offset ${proj.offsetMeters}")
    }

    @Test
    fun projectBeforeTheStartClampsToZero() {
        val proj = assertNotNull(RouteGeometry.project(Coordinates(10.99, 77.0), northLine(10)))
        assertEquals(0.0, proj.alongMeters)
        assertTrue(abs(proj.offsetMeters - 1112.0) < 5.0)
        assertNull(RouteGeometry.project(Coordinates(0.0, 0.0), emptyList()))
    }

    @Test
    fun pointAtDistanceInterpolatesAndClamps() {
        val line = northLine(11)
        val c = RouteGeometry.cumulativeDistances(line)
        val mid = assertNotNull(RouteGeometry.pointAtDistance(line, c.last() / 2, c))
        assertTrue(abs(mid.latitude - 11.005) < 1e-6)
        assertEquals(line.first(), RouteGeometry.pointAtDistance(line, -5.0, c))
        assertEquals(line.last(), RouteGeometry.pointAtDistance(line, 1e9, c))
    }
}
