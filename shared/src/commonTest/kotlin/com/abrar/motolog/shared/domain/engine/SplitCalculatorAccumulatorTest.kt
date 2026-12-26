package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.GpsPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SplitCalculatorAccumulatorTest {

    private fun ride(): List<GpsPoint> {
        var t = 1_000L
        return (0 until 3_000).map { i ->
            // Pause every 400 points and a 30 s signal gap every 700 points.
            t += if (i % 700 == 0 && i > 0) 30_000L else 1_000L
            GpsPoint(
                timestampEpochMs = t,
                latitude = 12.0 + i * (18.0 / 111_320.0),
                longitude = 77.0,
                speedMps = if (i % 400 in 0..20) 0f else 18f,
                accuracyMeters = 5f,
                isPaused = i % 400 in 0..20
            )
        }
    }

    @Test
    fun accumulatorFedInPages_matchesComputeSplits() {
        val points = ride()
        for (distance in listOf(1_000.0, 1_609.344, 10_000.0)) {
            val accumulator = SplitCalculator.Accumulator(splitDistanceMeters = distance)
            points.chunked(137).forEach { page -> page.forEach(accumulator::add) }
            assertEquals(SplitCalculator.computeSplits(points, splitDistanceMeters = distance), accumulator.result())
        }
    }

    @Test
    fun accumulator_invalidDistance_returnsNoSplits() {
        val accumulator = SplitCalculator.Accumulator(splitDistanceMeters = 0.0)
        ride().forEach(accumulator::add)
        assertTrue(accumulator.result().isEmpty())
    }
}
