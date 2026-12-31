package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.test.SyntheticRide
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The GPS request now asks for 2 Hz and accepts up to 5 Hz. More fixes per second mean more
 * fix-to-fix segments for position jitter to lengthen, so this replays the same 16 km ride at
 * 2 Hz and 5 Hz and checks the distance stays as accurate as at 1 Hz.
 */
class HighRateDistanceReplayTest {

    private val route = SyntheticRide.curvyRoute()

    private fun errorPer16km(sampleIntervalMs: Long, degradation: SyntheticRide.Degradation): Pair<Double, RideStats> {
        val truth = SyntheticRide.simulate(route, sampleIntervalMs = sampleIntervalMs)
        val points = SyntheticRide.observe(route, truth, degradation)
        val calculator = RideCalculator(autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = true))
        val stats = RideCalculator.processAll(points, calculator)
        val truthMeters = SyntheticRide.truthDistance(truth, points)
        return (stats.totalDistanceMeters - truthMeters) / truthMeters * 16_000.0 to stats
    }

    @Test
    fun noisyRide_atOneTwoAndFiveHz_staysWithin150mPer16km() {
        val noisy = SyntheticRide.Degradation()
        for (interval in listOf(1_000L, 500L, 200L)) {
            val (err, stats) = errorPer16km(interval, noisy)
            println("interval=${interval}ms err=${err.toInt()} m per 16 km, accepted=${stats.acceptedPointCount} rejected=${stats.rejectedPointCount}")
            assertTrue(abs(err) < 150.0, "interval $interval ms: error $err m per 16 km")
        }
    }

    @Test
    fun fullDegradation_atFiveHz_staysWithin120mPer16km() {
        val full = SyntheticRide.Degradation(
            dropouts = listOf(120 to 5, 300 to 12, 600 to 20),
            poorAccuracyRuns = listOf(200 to 4, 450 to 12),
            outliers = listOf(150, 700),
            missingSpeedProbability = 0.05
        )
        val (err, stats) = errorPer16km(200L, full)
        println("5 Hz full: err=${err.toInt()} m per 16 km, gaps=${stats.gapCount} rejected=${stats.rejectedPointCount}")
        assertTrue(abs(err) < 120.0, "5 Hz full scenario: error $err m per 16 km")
    }
}
