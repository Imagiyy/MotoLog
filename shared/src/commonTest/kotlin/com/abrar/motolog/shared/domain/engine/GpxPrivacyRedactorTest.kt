package com.abrar.motolog.shared.domain.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GpxPrivacyRedactorTest {

    // 1 degree of latitude is ~111,195 m
    private fun pointNorthMeters(meters: Double): Pair<Double, Double> =
        11.0 + (meters / 111_195.0) to 76.95

    @Test
    fun zeroOrNegativeRadius_keepsAllPoints() {
        val pts = listOf(pointNorthMeters(0.0), pointNorthMeters(150.0), pointNorthMeters(300.0))
        assertEquals(0..2, GpxPrivacyRedactor.computeKeptRange(pts, 0.0))
        assertEquals(pts, GpxPrivacyRedactor.trimEndpoints(pts, -100.0, { it.first }, { it.second }))
    }

    @Test
    fun emptyOrAllInsideRadius_returnsEmpty() {
        assertNull(GpxPrivacyRedactor.computeKeptRange(emptyList(), 500.0))

        val shortRide = listOf(pointNorthMeters(0.0), pointNorthMeters(200.0), pointNorthMeters(400.0))
        assertNull(GpxPrivacyRedactor.computeKeptRange(shortRide, 500.0))
        assertTrue(GpxPrivacyRedactor.trimEndpoints(shortRide, 500.0, { it.first }, { it.second }).isEmpty())
    }

    @Test
    fun trimsDepartureAndArrivalCorridorsWhileKeepingMiddle() {
        val distances = listOf(0.0, 200.0, 450.0, 600.0, 1000.0, 1400.0, 1600.0, 1850.0, 2000.0)
        val pts = distances.map { pointNorthMeters(it) }

        val kept = GpxPrivacyRedactor.trimEndpoints(pts, 500.0, { it.first }, { it.second })

        // Start = 0m -> drops 0, 200, 450; End = 2000m -> drops 1600, 1850, 2000; keeps 600, 1000, 1400
        assertEquals(listOf(pts[3], pts[4], pts[5]), kept)
    }

    @Test
    fun roundTripPreservesMidRideLoopEvenNearStartEnd() {
        // Out to 2000m and back to start (0m)
        val distances = listOf(0.0, 300.0, 700.0, 1500.0, 2000.0, 1400.0, 700.0, 350.0, 50.0)
        val pts = distances.map { pointNorthMeters(it) }

        val kept = GpxPrivacyRedactor.trimEndpoints(pts, 500.0, { it.first }, { it.second })

        // Drops departure <=500m from 0m (idx 0,1) and arrival <=500m from 50m (idx 7,8)
        assertEquals(pts.subList(2, 7), kept)
    }
}

