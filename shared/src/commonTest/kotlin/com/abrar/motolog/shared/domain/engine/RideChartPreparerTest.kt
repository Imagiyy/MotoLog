package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.GpsPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RideChartPreparerTest {

    @Test
    fun prepare_emptyOrSinglePoint_returnsEmptySeries() {
        assertTrue(RideChartPreparer.prepare(emptyList()).points.isEmpty())
        val single = listOf(GpsPoint(1000L, 12.0, 77.0, 10f, 5f))
        assertTrue(RideChartPreparer.prepare(single).points.isEmpty())
    }

    @Test
    fun prepare_filtersPoorAccuracyAndGaps_andDownsamplesCleanly() {
        val points = (0 until 200).map { i ->
            GpsPoint(
                timestampEpochMs = 1_000L + i * 1_000L,
                latitude = 12.0 + i * 0.0001,
                longitude = 77.0,
                speedMps = if (i % 50 == 0) 200f else 15f, // 200 m/s = 720 km/h spike filtered
                accuracyMeters = if (i == 5) 45f else 5f,    // >25m filtered
                altitudeMeters = 900.0 + i * 0.5,
                isGap = i == 10
            )
        }

        val series = RideChartPreparer.prepare(points, maxSamples = 50)
        assertTrue(series.points.size <= 50)
        assertTrue(series.points.size >= 40)
        assertTrue(series.hasElevation)
        assertEquals(0L, series.points.first().elapsedSeconds)
        assertTrue(series.points.all { it.speedKmh <= 250.0 })
    }

    @Test
    fun prepare_zeroedAltitude_marksHasElevationFalse() {
        val points = listOf(
            GpsPoint(1_000L, 12.0, 77.0, 10f, 5f, altitudeMeters = 0.0),
            GpsPoint(2_000L, 12.001, 77.0, 12f, 5f, altitudeMeters = 0.0),
            GpsPoint(3_000L, 12.002, 77.0, 14f, 5f, altitudeMeters = 0.0)
        )
        val series = RideChartPreparer.prepare(points)
        assertEquals(3, series.points.size)
        assertFalse(series.hasElevation)
    }
}

