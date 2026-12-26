package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.GpsPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GapBridgeAndDopplerDistanceTest {

    private val lat0 = 12.0
    private val lon0 = 77.0
    private val latPerMeter = 1.0 / 111_195.0

    private fun at(tMs: Long, northMeters: Double, speedMps: Float?, accuracy: Float = 5f, isPaused: Boolean = false) =
        GpsPoint(tMs, lat0 + northMeters * latPerMeter, lon0, speedMps, accuracy, isPaused = isPaused)

    /** Rides north at [speed] m/s for [seconds] fixes starting at (t, s); returns end (t, s). */
    private fun ride(calc: RideCalculator, t0: Long, s0: Double, speed: Double, seconds: Int): Pair<Long, Double> {
        var t = t0
        var s = s0
        repeat(seconds) {
            t += 1_000L
            s += speed
            calc.process(at(t, s, speed.toFloat()))
        }
        return t to s
    }

    @Test
    fun twelveSecondDropoutAt75Kmh_creditsChordInsteadOfLosingIt() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 20.8f))
        val (t, s) = ride(calc, 0L, 0.0, 20.8, 30)
        // 12 s with no fix (> 10 s gap threshold), rider keeps going
        val res = calc.process(at(t + 12_000L, s + 12 * 20.8, 20.8f))
        assertTrue(res is PointFilterResult.Accepted && res.isGap)
        assertEquals(249.6, res.distanceIncrementMeters, 1.0)
        assertEquals(42 * 20.8, calc.stats.totalDistanceMeters, 2.0)
        assertEquals(42_000.0, calc.stats.movingTimeMs.toDouble(), 500.0)
    }

    @Test
    fun implausiblyFarExitFix_isNotBridged() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 15f))
        val (t, s) = ride(calc, 0L, 0.0, 15.0, 10)
        // 45 s gap but reappears 3 km away: 240 km/h vs 54 km/h either side
        val res = calc.process(at(t + 45_000L, s + 3_000.0, 15f)) as PointFilterResult.Accepted
        assertTrue(res.isGap)
        assertEquals(0.0, res.distanceIncrementMeters, 0.001)
        assertEquals(0, calc.stats.bridgedGapCount)
    }

    @Test
    fun stoppedOnBothSides_isNotBridgedEvenIfFixesWander() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 0f))
        calc.process(at(1_000L, 0.0, 0f))
        val res = calc.process(at(31_000L, 12.0, 0.2f)) as PointFilterResult.Accepted
        assertTrue(res.isGap)
        assertEquals(0.0, calc.stats.totalDistanceMeters, 0.001)
    }

    @Test
    fun chordShorterThanCombinedAccuracy_isNotBridged() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 2f))
        calc.process(at(1_000L, 2.0, 2f))
        // 11 s gap, 8 m further: below the 10 m combined accuracy, could be jitter
        val res = calc.process(at(12_000L, 10.0, 2f)) as PointFilterResult.Accepted
        assertTrue(res.isGap)
        assertEquals(0.0, res.distanceIncrementMeters, 0.001)
    }

    @Test
    fun gapLongerThanBridgeLimit_isNotBridged() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 20f))
        val (t, s) = ride(calc, 0L, 0.0, 20.0, 5)
        val res = calc.process(at(t + 180_000L, s + 3_600.0, 20f)) as PointFilterResult.Accepted
        assertTrue(res.isGap)
        assertEquals(0.0, res.distanceIncrementMeters, 0.001)
    }

    @Test
    fun manualPauseDuringGap_preventsBridge() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 20f))
        val (t, s) = ride(calc, 0L, 0.0, 20.0, 5)
        calc.manualPause()
        calc.manualResume(t + 10_000L)
        val res = calc.process(at(t + 20_000L, s + 400.0, 20f)) as PointFilterResult.Accepted
        assertEquals(0.0, res.distanceIncrementMeters, 0.001)
    }

    @Test
    fun pausedBeforeGap_isNotBridged_liveAndReplayAgree() {
        // Live: auto-paused at a light, GPS lost, then rider rides away
        val live = RideCalculator(autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = true))
        live.process(at(0L, 0.0, 10f))
        ride(live, 0L, 0.0, 10.0, 5)
        for (i in 1..10) live.process(at(5_000L + i * 1_000L, 50.0, 0f))
        val res = live.process(at(30_000L, 250.0, 15f)) as PointFilterResult.Accepted
        assertEquals(0.0, res.distanceIncrementMeters, 0.001)
    }

    @Test
    fun crawlingJitter_isNotCountedAsDistance() {
        // 1.2 m/s crawl for 120 s, fixes wobble +/- 3 m sideways every second
        val calc = RideCalculator()
        var s = 0.0
        for (i in 0..120) {
            val east = if (i % 2 == 0) 3.0 else -3.0
            val p = GpsPoint(
                i * 1_000L, lat0 + s * latPerMeter, lon0 + east / 108_800.0, 1.2f, 5f
            )
            calc.process(p)
            s += 1.2
        }
        // True path 144 m; raw fix-to-fix would be ~ 121 * 6.1 m = 740 m
        assertEquals(144.0, calc.stats.totalDistanceMeters, 10.0)
    }

    @Test
    fun staleDoppler_disagreeingWithPositions_isClampedToPositions() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 20f))
        // Positions say 5 m/s, Doppler stuck at 20 m/s: credit stays within accuracy of the positions
        calc.process(at(1_000L, 5.0, 20f))
        calc.process(at(2_000L, 10.0, 20f))
        assertTrue(calc.stats.totalDistanceMeters <= 20.0 + 0.001, "was ${calc.stats.totalDistanceMeters}")
    }

    @Test
    fun positionOutlierUnderSpeedLimit_isRejected_butCannotLockOut() {
        val calc = RideCalculator()
        calc.process(at(0L, 0.0, 20f))
        calc.process(at(3_000L, 60.0, 20f))
        // 150 m jump in 3 s (= 180 km/h, under the 250 km/h gate) while Doppler says 60 m
        val outlier = calc.process(at(6_000L, 270.0, 20f))
        assertTrue(outlier is PointFilterResult.Rejected)
        calc.process(at(9_000L, 180.0, 20f))
        assertEquals(180.0, calc.stats.totalDistanceMeters, 1.0)

        // A genuine permanent correction is accepted after two rejections
        val c2 = RideCalculator()
        c2.process(at(0L, 0.0, 10f))
        // 1 s: 360 km/h implied -> speed gate. 2 s and 3 s: under 250 km/h but far beyond Doppler -> jump rejections.
        assertTrue(c2.process(at(1_000L, 100.0, 10f)) is PointFilterResult.Rejected)
        assertTrue(c2.process(at(2_000L, 110.0, 10f)) is PointFilterResult.Rejected)
        assertTrue(c2.process(at(3_000L, 120.0, 10f)) is PointFilterResult.Rejected)
        // Third consecutive disagreement: accepted, the engine follows the corrected position
        assertTrue(c2.process(at(4_000L, 130.0, 10f)) is PointFilterResult.Accepted)
        assertTrue(c2.process(at(5_000L, 140.0, 10f)) is PointFilterResult.Accepted)
    }
}
