package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.test.FixturePoints
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RideCalculatorTest {

    // ============================================================
    // Fixture 1: 5-Minute Stationary Jitter Test
    // Requirement from AGENTS.md: a stationary phone for 5 minutes adds under 10 m of distance.
    // ============================================================

    @Test
    fun stationaryJitter_fiveMinutesAddsUnderTenMeters() {
        val points = FixturePoints.stationaryJitter()
        assertEquals(300, points.size)

        val stats = RideCalculator.processAll(points)

        // AGENTS.md requirement: stationary phone for 5 minutes adds under 10 m
        assertTrue(
            stats.totalDistanceMeters < 10.0,
            "Stationary drift must add under 10 m, but was ${stats.totalDistanceMeters} m"
        )
        // Analytical expectation: 0 moving time
        assertEquals(0L, stats.movingTimeMs)
        assertEquals(0.0, stats.maxSpeedKmh, 0.001)
        assertEquals(0.0, stats.avgMovingSpeedKmh, 0.001)
    }

    // ============================================================
    // Fixture 2: 20-Minute Highway Ride Test
    // ============================================================

    @Test
    fun highwayRide_sustainedSpeedComputesExpectedDistanceAndAverages() {
        val points = FixturePoints.highwayRide()
        assertEquals(1200, points.size)

        val stats = RideCalculator.processAll(points)

        // Analytical ground truth: 25.0 m/s * 1199 s = ~29,975m (approx 30 km within 0.5%)
        assertEquals(30_000.0, stats.totalDistanceMeters, 200.0)
        assertEquals(1199_000L, stats.movingTimeMs)
        assertEquals(90.0, stats.maxSpeedKmh, 0.5)
        assertEquals(90.0, stats.avgMovingSpeedKmh, 0.5)
        assertEquals(90.0, stats.avgOverallSpeedKmh, 0.5)
        assertEquals(0, stats.gapCount)
    }

    // ============================================================
    // Fixture 3: Stop-and-Go Ride Test
    // ============================================================

    @Test
    fun stopAndGo_correctlySeparatesMovingVsStoppedTime() {
        val points = FixturePoints.stopAndGo()
        assertEquals(600, points.size)

        val stats = RideCalculator.processAll(points)

        // Analytical ground truth: 3,000m distance, 300s moving, 299s stopped
        assertEquals(3_000.0, stats.totalDistanceMeters, 50.0)
        assertTrue(
            stats.movingTimeMs in 290_000L..310_000L,
            "Moving time must be approx 300s (was ${stats.movingTimeMs}ms)"
        )
        assertTrue(
            stats.stoppedTimeMs in 290_000L..310_000L,
            "Stopped time must be approx 300s (was ${stats.stoppedTimeMs}ms)"
        )

        // Moving avg speed ~ 36 km/h, Overall avg speed ~ 18 km/h
        assertEquals(36.0, stats.avgMovingSpeedKmh, 1.0)
        assertEquals(18.0, stats.avgOverallSpeedKmh, 1.0)
    }

    // ============================================================
    // Fixture 4: Tunnel Gap Test
    // ============================================================

    @Test
    fun tunnelGap_creditsOnlyStraightLineLowerBoundAcrossSignalBlackout() {
        val points = FixturePoints.tunnelGap()
        assertEquals(600, points.size)

        val stats = RideCalculator.processAll(points)

        // Must still identify the 46 s gap (map/GPX segments break there)
        assertEquals(1, stats.gapCount)
        // The old expectation (~15,000 m) encoded a 1,150 m (7 %) loss: the fixture places the exit fix
        // 1,150 m down a straight tunnel at a steady 25 m/s, so the true ride is 16,100 m. The engine now
        // credits the straight-line distance between the two good fixes (a lower bound of the real path)
        // because the implied 90 km/h matches the speeds on both sides. Fix-to-fix distance is still
        // never accumulated inside the gap.
        assertEquals(16_100.0, stats.totalDistanceMeters, 50.0)
        assertEquals(1, stats.bridgedGapCount)
        assertEquals(1_150.0, stats.bridgedGapDistanceMeters, 5.0)
        assertEquals(644_000L, stats.elapsedTimeMs)
        // Moving time across the bridge is estimated from the speeds around it (1,150 m / 25 m/s = 46 s)
        assertTrue(
            stats.movingTimeMs in 640_000L..646_000L,
            "Moving time should be approx 644s, was ${stats.movingTimeMs}ms"
        )
    }

    // ============================================================
    // Fixture 5: City Ride Test
    // ============================================================

    @Test
    fun cityRide_urbanRouteWithTrafficLightsCalculatesAccurately() {
        val points = FixturePoints.cityRide()
        assertEquals(900, points.size)

        val stats = RideCalculator.processAll(points)

        // 765s moving at 15 m/s (54 km/h) = ~11,475m
        assertEquals(11_475.0, stats.totalDistanceMeters, 150.0)
        assertTrue(
            stats.movingTimeMs in 755_000L..775_000L,
            "Moving time must be approx 765s (was ${stats.movingTimeMs}ms)"
        )
        assertTrue(
            stats.stoppedTimeMs in 125_000L..145_000L,
            "Stopped time must be approx 135s (was ${stats.stoppedTimeMs}ms)"
        )
        assertEquals(54.0, stats.maxSpeedKmh, 1.0)
    }

    // ============================================================
    // Edge Cases & Filtering Unit Tests
    // ============================================================

    @Test
    fun filtering_rejectsPoorAccuracyPoints() {
        val calculator = RideCalculator()

        val good = GpsPoint(1000L, 12.9716, 77.5946, 10f, 15f)
        val bad = GpsPoint(2000L, 12.9726, 77.5946, 10f, 35f) // 35m > 25m threshold

        val res1 = calculator.process(good)
        val res2 = calculator.process(bad)

        assertTrue(res1 is PointFilterResult.Accepted)
        assertTrue(res2 is PointFilterResult.Rejected)
        assertEquals(RejectionReason.POOR_ACCURACY, (res2 as PointFilterResult.Rejected).reason)
        assertEquals(1, calculator.stats.acceptedPointCount)
        assertEquals(1, calculator.stats.rejectedPointCount)
    }

    @Test
    fun filtering_rejectsNonMonotonicTimestamps() {
        val calculator = RideCalculator()

        calculator.process(GpsPoint(5000L, 12.9716, 77.5946, 10f, 10f))
        // Duplicate timestamp
        val dup = calculator.process(GpsPoint(5000L, 12.9720, 77.5946, 10f, 10f))
        // Out of order timestamp
        val backInTime = calculator.process(GpsPoint(4000L, 12.9720, 77.5946, 10f, 10f))

        assertTrue(dup is PointFilterResult.Rejected)
        assertEquals(RejectionReason.NON_MONOTONIC_TIMESTAMP, (dup as PointFilterResult.Rejected).reason)
        assertTrue(backInTime is PointFilterResult.Rejected)
        assertEquals(RejectionReason.NON_MONOTONIC_TIMESTAMP, (backInTime as PointFilterResult.Rejected).reason)
    }

    @Test
    fun filtering_rejectsSpeedSpikesAbove250Kmh() {
        val calculator = RideCalculator()

        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 20f, 5f))
        // Jump 500 meters in 1 second -> 500 m/s = 1800 km/h (teleportation spike)
        val spike = calculator.process(GpsPoint(2000L, 12.0045, 77.0000, 20f, 5f))

        assertTrue(spike is PointFilterResult.Rejected)
        assertEquals(RejectionReason.SPIKE_SPEED, (spike as PointFilterResult.Rejected).reason)
    }

    @Test
    fun filtering_rejectsAccelerationSpikesAbove15Ms2() {
        val calculator = RideCalculator()

        // Point 1 at 36 km/h (10 m/s)
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 10f, 5f))
        // Point 2 1s later claiming 144 km/h (40 m/s): acceleration = (40 - 10) / 1s = 30 m/s^2 > 15 m/s^2
        val spike = calculator.process(GpsPoint(2000L, 12.0002, 77.0000, 40f, 5f))

        assertTrue(spike is PointFilterResult.Rejected)
        assertEquals(RejectionReason.SPIKE_ACCELERATION, (spike as PointFilterResult.Rejected).reason)
    }

    @Test
    fun speed_fallsBackToDistanceOverTimeWhenMissing() {
        val calculator = RideCalculator(startConfirmationDistanceMeters = 0.0)

        // Missing speed on first point
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, null, 5f))
        // 12 meters in 1 second = 12 m/s = 43.2 km/h (within 15 m/s^2 acceleration limit)
        val dLat = 12.0 / 111_139.0
        val res = calculator.process(GpsPoint(2000L, 12.0000 + dLat, 77.0000, null, 5f))

        assertTrue(res is PointFilterResult.Accepted)
        assertEquals(43.2, (res as PointFilterResult.Accepted).speedKmh, 0.5)
        assertEquals(43.2, calculator.stats.currentSpeedKmh, 0.5)
    }

    @Test
    fun maxSpeed_unconfirmedNoisySpikeDoesNotSetMaxSpeed() {
        val calculator = RideCalculator(startConfirmationDistanceMeters = 0.0)

        // Normal driving at 60 km/h (16.67 m/s)
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 16.67f, 5f))
        val step = 16.67 / 111_139.0
        calculator.process(GpsPoint(2000L, 12.0000 + step, 77.0000, 16.67f, 5f))
        assertEquals(60.0, calculator.stats.maxSpeedKmh, 0.5)

        // A single noisy reading claiming 100 km/h (27.78 m/s, delta v = 11.11 m/s in 1s -> 11.11 m/s^2 <= 15 m/s^2)
        // with poor speed accuracy (3.0 m/s)
        calculator.process(GpsPoint(3000L, 12.0000 + (step * 2), 77.0000, 27.78f, 5f, speedAccuracyMps = 3.0f))

        // Must NOT set max speed on unconfirmed noisy reading!
        assertEquals(60.0, calculator.stats.maxSpeedKmh, 0.5, "Single unconfirmed noisy point must not set max speed")

        // When confirmed on the next reading:
        calculator.process(GpsPoint(4000L, 12.0000 + (step * 3), 77.0000, 27.78f, 5f, speedAccuracyMps = 3.0f))
        assertEquals(100.0, calculator.stats.maxSpeedKmh, 0.5, "Confirmed speed across 2 readings should update max speed")
    }

    @Test
    fun stationaryDrift_zeroSpeedDoesNotAddDistanceEvenIfDisplacementExceedsAccuracy() {
        val calculator = RideCalculator()

        // Initial point stationary (0 speed, 5m accuracy)
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 0f, 5f))

        // GPS jumps 8 meters (greater than 5m accuracy), but speed is 0 m/s
        val dLat = 8.0 / 111_139.0
        val res = calculator.process(GpsPoint(2000L, 12.0000 + dLat, 77.0000, 0f, 5f))

        assertTrue(res is PointFilterResult.Accepted)
        // Distance added must strictly be 0.0 because speed is stationary (< 1.5 km/h)
        assertEquals(0.0, (res as PointFilterResult.Accepted).distanceIncrementMeters, 0.001)
        assertEquals(0.0, calculator.stats.totalDistanceMeters, 0.001)
        assertEquals(0L, calculator.stats.movingTimeMs)
        assertEquals(0.0, calculator.stats.avgMovingSpeedKmh, 0.001)
    }

    @Test
    fun avgMovingSpeed_doesNotIncreaseWhileStoppedAtTrafficLight() {
        val calculator = RideCalculator()

        // Ride for 10 seconds at 36 km/h (10 m/s = 100 meters)
        var time = 1000L
        var lat = 12.0000
        val step = 10.0 / 111_139.0
        for (i in 0..10) {
            calculator.process(GpsPoint(time, lat, 77.0000, 10f, 3f))
            time += 1000L
            lat += step
        }

        val movingAvgBeforeStop = calculator.stats.avgMovingSpeedKmh
        assertEquals(36.0, movingAvgBeforeStop, 0.5)

        // Now stopped at a red light for 30 seconds with GPS coordinate drift
        for (i in 0..30) {
            // Drift coordinate slightly
            val driftLat = lat + ((i % 3) * 2.0 / 111_139.0)
            calculator.process(GpsPoint(time, driftLat, 77.0000, 0f, 3f))
            time += 1000L
        }

        val movingAvgAfterStop = calculator.stats.avgMovingSpeedKmh
        // Moving average speed must remain unchanged while stopped; it must NEVER inflate!
        assertEquals(movingAvgBeforeStop, movingAvgAfterStop, 0.01, "Moving average speed must not increase while stopped")
        // Overall average speed decreases as elapsed time accumulates while stopped
        assertTrue(calculator.stats.avgOverallSpeedKmh < movingAvgBeforeStop)
    }

    @Test
    fun startConfirmation_suppressesSpeedAndDistanceUnder100mAndCreditsOnCrossingThreshold() {
        // Standard RideCalculator with 100m start confirmation gate
        val calculator = RideCalculator(startConfirmationDistanceMeters = 100.0)

        // Point 1: At home / driveway (0m)
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 0f, 5f))
        assertEquals(0.0, calculator.stats.totalDistanceMeters, 0.001)
        assertEquals(0.0, calculator.stats.currentSpeedKmh, 0.001)

        // Points moving: 20m, 50m, 80m from origin (< 100m)
        // Bike is starting to roll at 25 km/h (6.94 m/s)
        var lat = 12.0000
        var time = 2000L

        // Step 1: 30m north (displacement = 30m < 100m)
        lat += 30.0 / 111_139.0
        val p1 = calculator.process(GpsPoint(time, lat, 77.0000, 6.94f, 5f))
        assertTrue(p1 is PointFilterResult.Accepted)
        assertEquals(0.0, calculator.stats.currentSpeedKmh, 0.001, "Speed must remain 0 under 100m gate")
        assertEquals(0.0, calculator.stats.totalDistanceMeters, 0.001, "Distance must remain 0 under 100m gate")
        assertEquals(0L, calculator.stats.movingTimeMs)

        // Step 2: Another 40m north (total displacement = 70m < 100m)
        time += 5000L
        lat += 40.0 / 111_139.0
        calculator.process(GpsPoint(time, lat, 77.0000, 8.0f, 5f))
        assertEquals(0.0, calculator.stats.currentSpeedKmh, 0.001, "Speed must remain 0 under 100m gate")
        assertEquals(0.0, calculator.stats.totalDistanceMeters, 0.001, "Distance must remain 0 under 100m gate")
        assertEquals(0L, calculator.stats.movingTimeMs)

        // Step 3: Another 40m north (total displacement = 110m >= 100m threshold!)
        time += 5000L
        lat += 40.0 / 111_139.0
        val p3 = calculator.process(GpsPoint(time, lat, 77.0000, 8.0f, 5f))
        assertTrue(p3 is PointFilterResult.Accepted)

        // Threshold reached: everything accumulated under the gate must now be credited.
        // Step 1 claims 30 m in 1 s while Doppler goes 0 -> 6.94 m/s (3.5 m of travel). Segment distance
        // is now the Doppler distance clamped to within the fixes' 5 m accuracy, so step 1 credits 25 m;
        // steps 2 and 3 credit 37.4 m and 40 m. (Before, the raw 30 + 40 + 40 = 110 m was credited.)
        assertEquals(102.4, calculator.stats.totalDistanceMeters, 1.0, "Accumulated distance must be credited once threshold is reached")
        assertEquals(28.8, calculator.stats.currentSpeedKmh, 0.5) // 8.0 m/s = 28.8 km/h
        assertTrue(calculator.stats.movingTimeMs > 0L, "Moving time must be credited")

        // Step 4: Next point continues tracking normally from 110m
        time += 1000L
        lat += 10.0 / 111_139.0
        calculator.process(GpsPoint(time, lat, 77.0000, 10.0f, 5f))
        // 10 m measured, Doppler (8 + 10) / 2 * 1 s = 9 m agrees within accuracy -> 9 m credited
        assertEquals(111.4, calculator.stats.totalDistanceMeters, 1.0)
        assertEquals(36.0, calculator.stats.currentSpeedKmh, 0.5)
    }

    @Test
    fun invalidNonFiniteCoordinates_rejected() {
        val calculator = RideCalculator()
        val nanPoint = GpsPoint(1000L, Double.NaN, 77.0000, 10f, 5f)
        val resNan = calculator.process(nanPoint)
        assertTrue(resNan is PointFilterResult.Rejected)
        assertEquals(RejectionReason.INVALID_COORDINATES, (resNan as PointFilterResult.Rejected).reason)

        val outOfBounds = GpsPoint(2000L, 95.0, 77.0000, 10f, 5f)
        val resBounds = calculator.process(outOfBounds)
        assertTrue(resBounds is PointFilterResult.Rejected)
        assertEquals(RejectionReason.INVALID_COORDINATES, (resBounds as PointFilterResult.Rejected).reason)

        val infPoint = GpsPoint(3000L, 12.0000, Double.POSITIVE_INFINITY, 10f, 5f)
        val resInf = calculator.process(infPoint)
        assertTrue(resInf is PointFilterResult.Rejected)
        assertEquals(RejectionReason.INVALID_COORDINATES, (resInf as PointFilterResult.Rejected).reason)
    }

    @Test
    fun signalGap_resetsAutoPauseDelayCountdown() {
        val stateMachine = AutoPauseStateMachine(autoPauseEnabled = true)
        val calculator = RideCalculator(autoPauseStateMachine = stateMachine)

        // Point 1: Moving
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 10f, 3f))
        // Point 2: Stationary (2s later)
        calculator.process(GpsPoint(3000L, 12.0001, 77.0000, 0f, 3f))

        // Signal gap of 30 seconds occurs!
        val gapPoint = GpsPoint(33_000L, 12.0001, 77.0000, 0f, 3f)
        val res = calculator.process(gapPoint)

        assertTrue(res is PointFilterResult.Accepted)
        // Must NOT have auto-paused based on time elapsed during the signal blackout!
        assertEquals(com.abrar.motolog.shared.domain.model.PauseState.RECORDING, (res as PointFilterResult.Accepted).pauseState)
    }

    @Test
    fun signalGap_beforeStartConfirmation_resetsOrigin() {
        val calculator = RideCalculator(startConfirmationDistanceMeters = 100.0)
        // Point 1 at origin
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 5f, 3f))

        // Signal gap: phone reappears 500m away after a 60-second gap
        val farLat = 12.0000 + (500.0 / 111_139.0)
        val p2 = calculator.process(GpsPoint(61_000L, farLat, 77.0000, 5f, 3f))

        assertTrue(p2 is PointFilterResult.Accepted)
        // Since continuity was broken by a signal gap before 100m confirmation,
        // it must NOT confirm start and claim 500m across the blackout!
        assertEquals(0.0, calculator.stats.totalDistanceMeters, 0.001)
    }

    @Test
    fun manualPause_isNotOverwrittenBySubsequentNormalGpsFixes() {
        val calculator = RideCalculator()
        calculator.process(GpsPoint(1000L, 12.0000, 77.0000, 10f, 3f))

        // User manually pauses
        val pauseState = calculator.manualPause()
        assertEquals(com.abrar.motolog.shared.domain.model.PauseState.MANUALLY_PAUSED, pauseState)

        // Next normal GPS fix arrives with isPaused = false
        val p2 = calculator.process(GpsPoint(2000L, 12.0001, 77.0000, 10f, 3f, isPaused = false))
        assertTrue(p2 is PointFilterResult.Accepted)
        // Must remain MANUALLY_PAUSED!
        assertEquals(com.abrar.motolog.shared.domain.model.PauseState.MANUALLY_PAUSED, (p2 as PointFilterResult.Accepted).pauseState)
    }

    @Test
    fun defaultCalculator_countsDistanceImmediatelyWithout100mBlackout() {
        val calculator = RideCalculator()
        val stepLat = 10.0 / 111_139.0

        calculator.process(GpsPoint(1_000L, 12.0000, 77.0000, 10f, 5f))
        for (i in 1..4) {
            val res = calculator.process(
                GpsPoint(1_000L + i * 1_000L, 12.0000 + i * stepLat, 77.0000, 10f, 5f)
            )
            assertTrue(res is PointFilterResult.Accepted)
        }

        assertEquals(40.0, calculator.stats.totalDistanceMeters, 2.0)
        assertEquals(36.0, calculator.stats.currentSpeedKmh, 0.5)
        assertEquals(4_000L, calculator.stats.movingTimeMs)
    }

    @Test
    fun subSecondBatchedFixes_doNotFalseTriggerAccelerationSpike() {
        val calculator = RideCalculator()
        val dLat = 3.6 / 111_139.0

        calculator.process(GpsPoint(1_000L, 12.0000, 77.0000, 15.0f, 5f))
        // 200ms later, modest +3.5 m/s delta -> without 1.0s denominator floor this was 17.5 m/s^2 (>15)
        val burst = calculator.process(
            GpsPoint(1_200L, 12.0000 + dLat, 77.0000, 18.5f, 5f)
        )

        assertTrue(burst is PointFilterResult.Accepted)
        assertEquals(0, calculator.stats.rejectedPointCount)
        assertTrue(calculator.stats.totalDistanceMeters > 3.0)
    }
}
