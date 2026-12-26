package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.test.SyntheticRide
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Replays a realistic 16 km curvy ride (1 Hz, ~5 m correlated noise, a traffic light stop, slow
 * traffic at 2.5-6 km/h) through [RideCalculator] and compares the accumulated distance with the
 * true path length. Each scenario isolates one degradation so its effect can be measured.
 */
class DistanceAccuracyReplayTest {

    private val route = SyntheticRide.curvyRoute()
    private val truth1Hz = SyntheticRide.simulate(route)
    private val truth3s = SyntheticRide.simulate(route, sampleIntervalMs = 3_000L)

    private val dropouts = listOf(120 to 5, 300 to 12, 600 to 20)
    private val poorAccuracy = listOf(200 to 4, 450 to 12)
    private val outliers = listOf(150, 700)

    private data class Result(val name: String, val truth: Double, val stats: RideStats) {
        val errorMeters get() = stats.totalDistanceMeters - truth
        val errorPct get() = errorMeters / truth * 100.0
        val per16km get() = errorMeters / truth * 16_000.0
        override fun toString(): String =
            "${name.padEnd(34)} truth=${fmt(truth)} m  measured=${fmt(stats.totalDistanceMeters)} m  " +
                "err=${fmt(errorMeters)} m (${fmt(errorPct, 2)} %, ${fmt(per16km)} m per 16 km)  gaps=${stats.gapCount} rejected=${stats.rejectedPointCount}"
    }

    private fun run(
        name: String,
        degradation: SyntheticRide.Degradation,
        truth: List<SyntheticRide.TruthSample> = truth1Hz,
        gapThresholdMs: Long = TrackingConstants.GAP_THRESHOLD_MS,
        autoPause: Boolean = true
    ): Result {
        val points = SyntheticRide.observe(route, truth, degradation)
        val calculator = RideCalculator(
            gapThresholdMs = gapThresholdMs,
            autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = autoPause)
        )
        val stats = RideCalculator.processAll(points, calculator)
        return Result(name, SyntheticRide.truthDistance(truth, points), stats)
    }

    private fun allScenarios(): List<Result> {
        val clean = SyntheticRide.Degradation(noise = false)
        val noisy = SyntheticRide.Degradation()
        return listOf(
            run("clean (no noise)", clean),
            run("clean, auto-pause off", clean, autoPause = false),
            run("noise only", noisy),
            run("noise only, white sigma 0.5 m", noisy.copy(whiteSigmaMeters = 0.5)),
            run("noise only, white sigma 3 m", noisy.copy(whiteSigmaMeters = 3.0)),
            run("noise + dropouts 5/12/20 s", noisy.copy(dropouts = dropouts)),
            run("noise + poor-accuracy runs 4/12 s", noisy.copy(poorAccuracyRuns = poorAccuracy)),
            run("noise + 150 m outliers", noisy.copy(outliers = outliers)),
            run("noise + 5% missing Doppler", noisy.copy(missingSpeedProbability = 0.05)),
            run(
                "full (all of the above)",
                noisy.copy(
                    dropouts = dropouts,
                    poorAccuracyRuns = poorAccuracy,
                    outliers = outliers,
                    missingSpeedProbability = 0.05
                )
            ),
            run(
                "battery saver 3 s, clean",
                clean,
                truth = truth3s,
                gapThresholdMs = TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
            ),
            run(
                "battery saver 3 s, noise only",
                noisy,
                truth = truth3s,
                gapThresholdMs = TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
            ),
            run(
                "battery saver 3 s, full",
                noisy.copy(dropouts = dropouts, poorAccuracyRuns = poorAccuracy, outliers = outliers),
                truth = truth3s,
                gapThresholdMs = TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
            )
        )
    }

    @Test
    fun replayReport_printsErrorPerScenario() {
        val speedsAt = (dropouts.map { it.first } + poorAccuracy.map { it.first })
            .map { sec -> sec to truth1Hz.first { it.tMs == sec * 1000L }.speedMps * 3.6 }
        println("DISTANCE_REPLAY route=${fmt(route.length)} m duration=${truth1Hz.last().tMs / 1000} s speeds(km/h) at events=$speedsAt")
        allScenarios().forEach { println("DISTANCE_REPLAY $it") }
    }

    @Test
    fun cleanTrack_matchesTruthWithinHalfPercent() {
        val result = run("clean", SyntheticRide.Degradation(noise = false))
        assertTrue(abs(result.errorPct) < 0.5, result.toString())
    }

    @Test
    fun noisyTrack_matchesTruthWithinOnePercent() {
        val result = run("noise", SyntheticRide.Degradation())
        assertTrue(abs(result.errorPct) < 1.0, result.toString())
    }

    @Test
    fun dropoutsAndPoorAccuracyRuns_doNotLoseMoreThanOnePercent() {
        val result = run(
            "dropouts",
            SyntheticRide.Degradation(dropouts = dropouts, poorAccuracyRuns = poorAccuracy, outliers = outliers)
        )
        assertTrue(abs(result.errorPct) < 1.0, result.toString())
    }

    @Test
    fun fullScenario_staysWithinOnePercentOfTruth() {
        val result = allScenarios().first { it.name.startsWith("full") }
        assertTrue(abs(result.errorPct) < 1.0, result.toString())
    }

    @Test
    fun batterySaver_staysWithinTwoPercentOfTruth() {
        val result = allScenarios().first { it.name.startsWith("battery") }
        assertTrue(abs(result.errorPct) < 2.0, result.toString())
    }

    /** Mirrors what TrackingService stores per accepted fix (RidePointEntity). */
    private fun liveRideAndStoredPoints(): Pair<RideStats, List<GpsPoint>> {
        val points = SyntheticRide.observe(
            route, truth1Hz,
            SyntheticRide.Degradation(
                dropouts = dropouts, poorAccuracyRuns = poorAccuracy, outliers = outliers, missingSpeedProbability = 0.05
            )
        )
        val live = RideCalculator(autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = true))
        val stored = ArrayList<GpsPoint>()
        for (p in points) {
            val r = live.process(p)
            if (r is PointFilterResult.Accepted) {
                stored += p.copy(
                    speedMps = p.speedMps ?: (r.measuredSpeedKmh / 3.6).toFloat(),
                    speedAccuracyMps = null,
                    isPaused = r.pauseState.isPaused,
                    isGap = r.isGap
                )
            }
        }
        return live.stats to stored
    }

    @Test
    fun recoveryReplayOfStoredPoints_matchesLiveTotal() {
        val (live, stored) = liveRideAndStoredPoints()
        val replay = RideCalculator.processAll(
            stored, RideCalculator(autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = false))
        )
        val replayWithAutoPause = RideCalculator.processAll(
            stored, RideCalculator(autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = true))
        )
        println(
            "DISTANCE_REPLAY recovery: live=${fmt(live.totalDistanceMeters)} m / ${live.movingTimeMs} ms, " +
                "replay(flags only)=${fmt(replay.totalDistanceMeters)} m / ${replay.movingTimeMs} ms, " +
                "replay(+auto-pause)=${fmt(replayWithAutoPause.totalDistanceMeters)} m / ${replayWithAutoPause.movingTimeMs} ms"
        )
        assertEquals(live.totalDistanceMeters, replay.totalDistanceMeters, live.totalDistanceMeters * 0.002)
        assertEquals(live.movingTimeMs.toDouble(), replay.movingTimeMs.toDouble(), live.movingTimeMs * 0.005)
    }

    @Test
    fun splitsOfStoredPoints_addUpToLiveTotal() {
        val (live, stored) = liveRideAndStoredPoints()
        val splits = SplitCalculator.computeSplits(stored)
        val sum = splits.sumOf { it.distanceMeters }
        println("DISTANCE_REPLAY splits: live=${fmt(live.totalDistanceMeters)} m, sum of ${splits.size} splits=${fmt(sum)} m")
        assertEquals(live.totalDistanceMeters, sum, live.totalDistanceMeters * 0.002)
    }

    companion object {
        fun fmt(v: Double, decimals: Int = 1): String {
            var factor = 1.0
            repeat(decimals) { factor *= 10.0 }
            val rounded = kotlin.math.round(v * factor) / factor
            return rounded.toString()
        }
    }
}
