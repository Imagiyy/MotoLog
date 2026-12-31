package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin calculation engine for motorcycle ride tracking.
 *
 * Implements strict GPS point filtering, Haversine distance computation,
 * stationary jitter elimination, signal gap handling, robust speed smoothing,
 * and auto-pause state machine integration.
 *
 * Completely free of Android framework dependencies, making it directly multiplatform.
 */
class RideCalculator(
    private val minAccuracyMeters: Double = TrackingConstants.MIN_GPS_ACCURACY_METERS,
    private val stationarySpeedThresholdKmh: Double = TrackingConstants.STATIONARY_SPEED_THRESHOLD_KMH,
    private val lowSpeedDistanceThresholdKmh: Double = TrackingConstants.LOW_SPEED_DISTANCE_THRESHOLD_KMH,
    private val maxPlausibleSpeedKmh: Double = TrackingConstants.MAX_PLAUSIBLE_SPEED_KMH,
    private val maxAccelerationMs2: Double = TrackingConstants.MAX_ACCELERATION_MS2,
    private val gapThresholdMs: Long = TrackingConstants.GAP_THRESHOLD_MS,
    private val startConfirmationDistanceMeters: Double = TrackingConstants.START_CONFIRMATION_DISTANCE_METERS,
    private val gapBridgeMaxMs: Long = TrackingConstants.GAP_BRIDGE_MAX_MS,
    val autoPauseStateMachine: AutoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = false)
) {

    private var firstPointTimestampMs: Long? = null
    private var originPoint: GpsPoint? = null
    private var isConfirmed: Boolean = startConfirmationDistanceMeters <= 0.0
    private var pendingDistanceMeters: Double = 0.0
    private var pendingMovingTimeMs: Long = 0L

    private var lastAcceptedPoint: GpsPoint? = null
    private var lastAcceptedSpeedKmh: Double = 0.0
    private var previousPotentialMaxSpeedKmh: Double = 0.0

    private var totalDistanceMeters: Double = 0.0
    private var movingTimeMs: Long = 0L
    private var currentSpeedKmh: Double = 0.0
    private var maxSpeedKmh: Double = 0.0
    private var gapCount: Int = 0
    private var acceptedPointCount: Int = 0
    private var rejectedPointCount: Int = 0
    private var latestTimestampMs: Long = 0L
    private var bridgedGapCount: Int = 0
    private var bridgedGapDistanceMeters: Double = 0.0

    /** Set when the rider pauses or resumes manually; prevents bridging a gap that spans the command. */
    private var manualCommandSinceLastPoint: Boolean = false
    private var consecutiveJumpRejections: Int = 0
    private var firstJumpRejectionTimestampMs: Long? = null

    /**
     * Current immutable statistics snapshot.
     */
    val stats: RideStats
        get() {
            val elapsed = if (isConfirmed && firstPointTimestampMs != null) {
                max(0L, latestTimestampMs - firstPointTimestampMs!!)
            } else 0L

            val stopped = max(0L, elapsed - movingTimeMs)
            val movingHours = movingTimeMs / 3_600_000.0
            val elapsedHours = elapsed / 3_600_000.0

            val avgMoving = when {
                movingTimeMs < 5_000L -> {
                    // For the first 5 seconds of movement, raw (distance / time) is volatile
                    // due to single-meter GPS discretization noise.
                    // Smooth by returning current speed (if moving) or 0.0.
                    if (currentSpeedKmh >= stationarySpeedThresholdKmh) currentSpeedKmh else 0.0
                }
                movingHours > 0.0 -> (totalDistanceMeters / 1000.0) / movingHours
                else -> 0.0
            }

            val avgOverall = when {
                elapsed < 5_000L -> {
                    if (currentSpeedKmh >= stationarySpeedThresholdKmh) currentSpeedKmh else 0.0
                }
                elapsedHours > 0.0 -> (totalDistanceMeters / 1000.0) / elapsedHours
                else -> 0.0
            }

            return RideStats(
                totalDistanceMeters = totalDistanceMeters,
                elapsedTimeMs = elapsed,
                movingTimeMs = movingTimeMs,
                stoppedTimeMs = stopped,
                currentSpeedKmh = currentSpeedKmh,
                maxSpeedKmh = maxSpeedKmh,
                avgMovingSpeedKmh = avgMoving,
                avgOverallSpeedKmh = avgOverall,
                gapCount = gapCount,
                acceptedPointCount = acceptedPointCount,
                rejectedPointCount = rejectedPointCount,
                bridgedGapCount = bridgedGapCount,
                bridgedGapDistanceMeters = bridgedGapDistanceMeters
            )
        }

    /**
     * Process a single GPS point in real time.
     */
    fun process(point: GpsPoint): PointFilterResult {
        if (point.latitude.isNaN() || point.latitude.isInfinite() || point.latitude < -90.0 || point.latitude > 90.0 ||
            point.longitude.isNaN() || point.longitude.isInfinite() || point.longitude < -180.0 || point.longitude > 180.0 ||
            point.accuracyMeters.isNaN() || point.accuracyMeters.isInfinite() || point.accuracyMeters < 0.0f ||
            (point.speedMps != null && (point.speedMps.isNaN() || point.speedMps.isInfinite() || point.speedMps < 0.0f)) ||
            (point.altitudeMeters != null && (point.altitudeMeters.isNaN() || point.altitudeMeters.isInfinite()))
        ) {
            rejectedPointCount++
            return PointFilterResult.Rejected(RejectionReason.INVALID_COORDINATES)
        }

        // 1. Accuracy Check
        if (point.accuracyMeters > minAccuracyMeters) {
            rejectedPointCount++
            return PointFilterResult.Rejected(RejectionReason.POOR_ACCURACY)
        }

        val last = lastAcceptedPoint
        if (last == null) {
            // First accepted point
            firstPointTimestampMs = point.timestampEpochMs
            latestTimestampMs = point.timestampEpochMs
            lastAcceptedPoint = point
            originPoint = point
            acceptedPointCount++
            manualCommandSinceLastPoint = false

            val speed = determineSpeed(point, 0.0, 0.0)
            lastAcceptedPoint = withEffectiveSpeed(point, speed)
            lastAcceptedSpeedKmh = speed
            val pauseState = if (point.isPaused) {
                autoPauseStateMachine.manualPause()
            } else {
                autoPauseStateMachine.onSpeedUpdate(speed, point.timestampEpochMs)
            }
            if (isConfirmed) {
                currentSpeedKmh = if (pauseState.isPaused) 0.0 else speed
                updateMaxSpeed(speed, point.speedAccuracyMps)
            }
            return PointFilterResult.Accepted(
                distanceIncrementMeters = 0.0,
                speedKmh = if (isConfirmed && !pauseState.isPaused) speed else 0.0,
                isGap = false,
                pauseState = pauseState,
                measuredSpeedKmh = speed
            )
        }

        // 2. Monotonic Timestamp Check
        val deltaMs = point.timestampEpochMs - last.timestampEpochMs
        if (deltaMs <= 0L) {
            rejectedPointCount++
            return PointFilterResult.Rejected(RejectionReason.NON_MONOTONIC_TIMESTAMP)
        }

        val deltaSec = deltaMs / 1000.0
        val segmentDistance = haversineDistanceMeters(
            last.latitude, last.longitude,
            point.latitude, point.longitude
        )

        // 3. Signal Gap Check
        val isGap = deltaMs > gapThresholdMs || point.isGap
        if (isGap) {
            gapCount++
            autoPauseStateMachine.onGpsGap()

            if (!isConfirmed) {
                originPoint = point
                pendingDistanceMeters = 0.0
                pendingMovingTimeMs = 0L
            }
        }

        // 4. Speed Spike Check (Implied distance / time) - skip across gaps
        if (!isGap) {
            val impliedSpeedKmh = (segmentDistance / deltaSec) * 3.6
            if (impliedSpeedKmh > maxPlausibleSpeedKmh) {
                rejectedPointCount++
                return PointFilterResult.Rejected(RejectionReason.SPIKE_SPEED)
            }
        }

        // 5. Current Speed Calculation
        val calculatedSpeedKmh = if (isGap) {
            determineSpeed(point, 0.0, 0.0)
        } else {
            determineSpeed(point, segmentDistance, deltaSec, lastAcceptedSpeedKmh)
        }

        // 6. Acceleration Spike Check - skip across gaps; floor denominator at 1.0s
        // so sub-second FusedLocation bursts do not amplify minor jitter into false spikes.
        if (!isGap) {
            val lastSpeedMps = lastAcceptedSpeedKmh / 3.6
            val currentSpeedMps = calculatedSpeedKmh / 3.6
            val accelDeltaSec = max(deltaSec, 1.0)
            val impliedAccelMs2 = abs(currentSpeedMps - lastSpeedMps) / accelDeltaSec
            if (impliedAccelMs2 > maxAccelerationMs2) {
                rejectedPointCount++
                return PointFilterResult.Rejected(RejectionReason.SPIKE_ACCELERATION)
            }
        }

        // 7. Position jump check against Doppler - skip across gaps.
        // A fix that lands far beyond where both Doppler speeds say the bike could be is a position
        // outlier, even when its implied speed stays under 250 km/h (easy with 3 s sampling: a 150 m
        // jump over 3 s is "only" 180 km/h). Rejecting it keeps the anchor in place, so no distance is
        // lost. After MAX_JUMP_REJECTION_WINDOW_MS the fix is accepted anyway so a genuine position
        // correction can never lock the engine out.
        val effectivePoint = withEffectiveSpeed(point, calculatedSpeedKmh)
        if (!isGap && last.speedMps != null && effectivePoint.speedMps != null) {
            val dopplerDistance = ((last.speedMps + effectivePoint.speedMps) / 2.0) * deltaSec
            val jumpMargin = max(
                TrackingConstants.POSITION_JUMP_MIN_EXCESS_METERS,
                2.0 * (last.accuracyMeters + point.accuracyMeters)
            )
            // The lock-out is time based, not count based: at 5 Hz a one-second multipath outlier is
            // five fixes long, and a count of 2 let the third one through (crediting the whole jump).
            val firstRejection = firstJumpRejectionTimestampMs
            val withinLockout = firstRejection == null ||
                point.timestampEpochMs - firstRejection < MAX_JUMP_REJECTION_WINDOW_MS
            if (segmentDistance - dopplerDistance > jumpMargin && withinLockout) {
                if (firstRejection == null) firstJumpRejectionTimestampMs = point.timestampEpochMs
                consecutiveJumpRejections++
                rejectedPointCount++
                return PointFilterResult.Rejected(RejectionReason.SPIKE_SPEED)
            }
        }
        consecutiveJumpRejections = 0
        firstJumpRejectionTimestampMs = null

        val wasPausedBefore = autoPauseStateMachine.pauseState.isPaused
        val pauseState = if (point.isPaused) {
            autoPauseStateMachine.manualPause()
        } else {
            // Only resume if transitioning from a point that was recorded as paused
            if (last.isPaused && autoPauseStateMachine.pauseState == PauseState.MANUALLY_PAUSED) {
                autoPauseStateMachine.manualResume(point.timestampEpochMs)
            }
            autoPauseStateMachine.onSpeedUpdate(calculatedSpeedKmh, point.timestampEpochMs)
        }

        // 8. Distance & Stationary Noise Filtering
        // Gap rule: fix-to-fix distance is never accumulated across a gap. The only thing credited is
        // the straight-line distance between the two good fixes, and only when the ride was recording
        // on both sides and the implied speed is consistent with the speeds around the gap. The chord is
        // a lower bound of the real path, so this does not invent distance; it stops 10-20 s dropouts
        // (tunnels, flyovers, runs of poor-accuracy fixes) from silently erasing 200-400 m each.
        // Before start confirmation a gap resets the origin instead (continuity is broken), so no bridge.
        val bridgedGapMeters = if (isGap && isConfirmed && !pauseState.isPaused && !wasPausedBefore && !manualCommandSinceLastPoint) {
            gapBridgeDistance(last, point, segmentDistance, deltaMs, lastAcceptedSpeedKmh, calculatedSpeedKmh)
        } else 0.0

        val distanceToAdd = when {
            pauseState.isPaused -> 0.0
            isGap -> bridgedGapMeters
            calculatedSpeedKmh < stationarySpeedThresholdKmh -> {
                // When stationary (speed < 1.5 km/h), zero distance added to prevent drift inflation
                0.0
            }
            calculatedSpeedKmh < lowSpeedDistanceThresholdKmh && segmentDistance < point.accuracyMeters -> {
                // Segment shorter than accuracy radius while speed under 3 km/h: the fix-to-fix
                // distance is jitter. If Doppler on both fixes confirms real crawling (>= 1.5 km/h),
                // credit the Doppler distance instead, which carries no position jitter.
                lowSpeedDopplerDistance(last, effectivePoint, deltaSec)
            }
            else -> dopplerConsistentDistance(last, effectivePoint, segmentDistance, deltaSec)
        }

        // 9. Time Accumulation
        val movingDeltaMs = if (isGap) {
            if (bridgedGapMeters > 0.0) {
                // Estimate time spent moving from the mean speed around the gap (capped at the gap length)
                val meanEndSpeedMps = ((lastAcceptedSpeedKmh + calculatedSpeedKmh) / 2.0) / 3.6
                if (meanEndSpeedMps > 0.0) {
                    minOf(deltaMs, (bridgedGapMeters / meanEndSpeedMps * 1000.0).toLong())
                } else 0L
            } else 0L
        } else if (!pauseState.isPaused && calculatedSpeedKmh >= stationarySpeedThresholdKmh && distanceToAdd > 0.0) {
            deltaMs
        } else {
            0L
        }
        if (bridgedGapMeters > 0.0 && distanceToAdd > 0.0) {
            bridgedGapCount++
            bridgedGapDistanceMeters += bridgedGapMeters
        }

        latestTimestampMs = point.timestampEpochMs
        lastAcceptedPoint = effectivePoint
        lastAcceptedSpeedKmh = calculatedSpeedKmh
        acceptedPointCount++
        manualCommandSinceLastPoint = false

        val displaySpeedKmh = if (pauseState.isPaused) 0.0 else calculatedSpeedKmh

        if (!isConfirmed) {
            pendingDistanceMeters += distanceToAdd
            pendingMovingTimeMs += movingDeltaMs

            val origin = originPoint ?: point
            val displacement = haversineDistanceMeters(
                origin.latitude, origin.longitude,
                point.latitude, point.longitude
            )

            if (displacement >= startConfirmationDistanceMeters || pendingDistanceMeters >= startConfirmationDistanceMeters) {
                // 100m threshold reached: confirm ride and credit all initial distance and moving time
                isConfirmed = true
                totalDistanceMeters += pendingDistanceMeters
                movingTimeMs += pendingMovingTimeMs
                currentSpeedKmh = displaySpeedKmh
                if (!pauseState.isPaused) {
                    updateMaxSpeed(calculatedSpeedKmh, point.speedAccuracyMps)
                }

                return PointFilterResult.Accepted(
                    distanceIncrementMeters = pendingDistanceMeters,
                    speedKmh = displaySpeedKmh,
                    isGap = isGap,
                    pauseState = pauseState,
                    measuredSpeedKmh = calculatedSpeedKmh
                )
            } else {
                // Before reaching 100m: keep display at zero to eliminate mounting/driveway drift
                currentSpeedKmh = 0.0
                return PointFilterResult.Accepted(
                    distanceIncrementMeters = 0.0,
                    speedKmh = 0.0,
                    isGap = isGap,
                    pauseState = pauseState,
                    measuredSpeedKmh = calculatedSpeedKmh
                )
            }
        } else {
            // Already confirmed: accumulate normally
            totalDistanceMeters += distanceToAdd
            movingTimeMs += movingDeltaMs
            currentSpeedKmh = displaySpeedKmh
            if (!pauseState.isPaused) {
                updateMaxSpeed(calculatedSpeedKmh, point.speedAccuracyMps)
            }

            return PointFilterResult.Accepted(
                distanceIncrementMeters = distanceToAdd,
                speedKmh = displaySpeedKmh,
                isGap = isGap,
                pauseState = pauseState,
                measuredSpeedKmh = calculatedSpeedKmh
            )
        }
    }

    /**
     * Explicitly pause calculation via manual rider action.
     */
    fun manualPause(): PauseState {
        manualCommandSinceLastPoint = true
        return autoPauseStateMachine.manualPause()
    }

    /**
     * Explicitly resume calculation via manual rider action.
     */
    fun manualResume(timestampMs: Long? = null): PauseState {
        manualCommandSinceLastPoint = true
        return autoPauseStateMachine.manualResume(timestampMs)
    }

    /**
     * Distance credited for a normal (non-gap) segment.
     *
     * Fix-to-fix distance at 1 Hz accumulates position jitter: each fix carries a few metres of error,
     * and the error component perpendicular to travel always lengthens the segment. At highway speed
     * that is ~1 %, but at crawling speed the jitter is as large as the movement itself. When both
     * fixes carry a Doppler speed, the trapezoid (v1 + v2) / 2 * dt measures the travelled distance
     * without that bias (and follows the road through corners instead of cutting the chord). It is
     * only trusted when it agrees with the fix-to-fix distance within the fixes' own accuracy; if the
     * two disagree beyond position noise (stale or bogus Doppler), the measured positions win.
     */
    private fun dopplerConsistentDistance(last: GpsPoint, point: GpsPoint, segmentDistance: Double, deltaSec: Double): Double {
        // With Doppler on only one side, assume the speed held for this one interval.
        val v1 = last.speedMps ?: point.speedMps ?: return segmentDistance
        val v2 = point.speedMps ?: v1
        val dopplerDistance = ((v1 + v2) / 2.0) * deltaSec
        val tolerance = max(
            TrackingConstants.DOPPLER_DISTANCE_MIN_TOLERANCE_METERS,
            (last.accuracyMeters + point.accuracyMeters) / 2.0
        )
        return dopplerDistance.coerceIn(max(0.0, segmentDistance - tolerance), segmentDistance + tolerance)
    }

    /**
     * A fix without Doppler takes the speed the engine computed for it (distance / time), which is also
     * the speed TrackingService persists, so live processing and replay of stored points agree.
     */
    private fun withEffectiveSpeed(point: GpsPoint, speedKmh: Double): GpsPoint =
        if (point.speedMps != null) point else point.copy(speedMps = (speedKmh / 3.6).toFloat())

    /**
     * Doppler-integrated distance for a crawling segment, or 0.0 unless both fixes report a Doppler
     * speed at or above the stationary threshold.
     */
    private fun lowSpeedDopplerDistance(last: GpsPoint, point: GpsPoint, deltaSec: Double): Double {
        val v1 = last.speedMps ?: return 0.0
        val v2 = point.speedMps ?: return 0.0
        val minMps = stationarySpeedThresholdKmh / 3.6
        if (v1 < minMps || v2 < minMps) return 0.0
        return ((v1 + v2) / 2.0) * deltaSec
    }

    /**
     * Straight-line distance credited across a signal gap, or 0.0 when the gap cannot be bridged safely.
     *
     * Requirements: the gap is at most [gapBridgeMaxMs]; the rider was moving on at least one side
     * (>= GAP_BRIDGE_MIN_END_SPEED_KMH); the chord is longer than the combined accuracy of the two
     * fixes (so it is real displacement, not jitter); and the implied chord speed is plausible and no
     * faster than the speeds around the gap allow.
     */
    private fun gapBridgeDistance(
        last: GpsPoint,
        point: GpsPoint,
        chordMeters: Double,
        deltaMs: Long,
        speedBeforeKmh: Double,
        speedAfterKmh: Double
    ): Double {
        if (deltaMs > gapBridgeMaxMs || deltaMs <= 0L) return 0.0
        val maxEndSpeedKmh = max(speedBeforeKmh, speedAfterKmh)
        if (maxEndSpeedKmh < TrackingConstants.GAP_BRIDGE_MIN_END_SPEED_KMH) return 0.0
        if (chordMeters <= (last.accuracyMeters + point.accuracyMeters).toDouble()) return 0.0
        val chordSpeedKmh = chordMeters / (deltaMs / 1000.0) * 3.6
        val allowedKmh = minOf(
            maxPlausibleSpeedKmh,
            maxEndSpeedKmh * TrackingConstants.GAP_BRIDGE_SPEED_FACTOR + TrackingConstants.GAP_BRIDGE_SPEED_SLACK_KMH
        )
        return if (chordSpeedKmh <= allowedKmh) chordMeters else 0.0
    }

    /**
     * Determine point speed, preferring GPS Doppler speed when available,
     * falling back to distance / time, and zeroing stationary noise (< 1.5 km/h).
     */
    private fun determineSpeed(
        point: GpsPoint,
        segmentDistance: Double,
        deltaSec: Double,
        previousSpeedKmh: Double? = null
    ): Double {
        val rawSpeedKmh = if (point.speedMps != null && point.speedMps >= 0f) {
            point.speedMps * 3.6
        } else if (deltaSec > 0.0) {
            val derived = (segmentDistance / deltaSec) * 3.6
            if (previousSpeedKmh != null && deltaSec < 1.0) {
                // Sub-second fixes without Doppler: distance / 0.2 s turns 1.5 m of jitter into
                // +/-27 km/h. Low-pass over ~1 s so one fix cannot fake a speed (or a distance).
                previousSpeedKmh + (derived - previousSpeedKmh) * deltaSec
            } else {
                derived
            }
        } else {
            0.0
        }

        return if (rawSpeedKmh < stationarySpeedThresholdKmh) {
            0.0
        } else {
            rawSpeedKmh
        }
    }

    /**
     * Updates max speed robustly.
     * Prevents single noisy GPS glitches from claiming unrealistic top speeds:
     * - If speedAccuracyMps is available and <= 1.5 m/s, accept immediately.
     * - Otherwise, require confirmation across 2 consecutive points within 15% tolerance.
     */
    private fun updateMaxSpeed(speedKmh: Double, speedAccuracyMps: Float?) {
        if (!speedKmh.isFinite() || speedKmh <= maxSpeedKmh) return

        val isHighConfidenceGps = speedAccuracyMps != null &&
            speedAccuracyMps.isFinite() &&
            speedAccuracyMps >= 0f &&
            speedAccuracyMps <= 1.5f
        val isConsecutiveConfirmed = previousPotentialMaxSpeedKmh > 0.0 &&
                abs(speedKmh - previousPotentialMaxSpeedKmh) <= (speedKmh * 0.15)

        if (isHighConfidenceGps || isConsecutiveConfirmed) {
            maxSpeedKmh = speedKmh
            previousPotentialMaxSpeedKmh = 0.0
        } else {
            previousPotentialMaxSpeedKmh = speedKmh
        }
    }

    /**
     * Reset calculator state.
     */
    fun reset() {
        firstPointTimestampMs = null
        originPoint = null
        isConfirmed = startConfirmationDistanceMeters <= 0.0
        pendingDistanceMeters = 0.0
        pendingMovingTimeMs = 0L
        lastAcceptedPoint = null
        lastAcceptedSpeedKmh = 0.0
        previousPotentialMaxSpeedKmh = 0.0
        totalDistanceMeters = 0.0
        movingTimeMs = 0L
        currentSpeedKmh = 0.0
        maxSpeedKmh = 0.0
        gapCount = 0
        acceptedPointCount = 0
        rejectedPointCount = 0
        latestTimestampMs = 0L
        bridgedGapCount = 0
        bridgedGapDistanceMeters = 0.0
        manualCommandSinceLastPoint = false
        consecutiveJumpRejections = 0
        firstJumpRejectionTimestampMs = null
        autoPauseStateMachine.reset()
    }

    companion object {
        private const val EARTH_RADIUS_METERS = 6_371_000.0
        /**
         * Position-jump outliers are rejected for at most this long (from the first rejected fix), then
         * the fix is accepted so a genuine position correction can never lock the engine out. At 1 Hz
         * this is the previous "2 rejections in a row"; at higher rates it covers the same time span.
         */
        private const val MAX_JUMP_REJECTION_WINDOW_MS = 2_000L

        private fun toRadians(deg: Double): Double = deg / 180.0 * PI

        /**
         * Calculate great-circle distance between two coordinates using the Haversine formula.
         */
        fun haversineDistanceMeters(
            lat1: Double, lon1: Double,
            lat2: Double, lon2: Double
        ): Double {
            val dLat = toRadians(lat2 - lat1)
            val dLon = toRadians(lon2 - lon1)
            val rLat1 = toRadians(lat1)
            val rLat2 = toRadians(lat2)

            val a = (sin(dLat / 2.0) * sin(dLat / 2.0) +
                    cos(rLat1) * cos(rLat2) * sin(dLon / 2.0) * sin(dLon / 2.0)).coerceIn(0.0, 1.0)
            val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
            return EARTH_RADIUS_METERS * c
        }

        /**
         * Process a full list of GPS points in batch mode.
         */
        fun processAll(
            points: List<GpsPoint>,
            calculator: RideCalculator = RideCalculator()
        ): RideStats {
            calculator.reset()
            for (point in points) {
                calculator.process(point)
            }
            return calculator.stats
        }
    }
}
