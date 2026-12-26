package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.model.RideSplit

/**
 * Pure Kotlin calculator for distance-based splits (e.g., per-kilometre or per-mile).
 *
 * Designed to be unit-agnostic: by default [splitDistanceMeters] is 1000.0 m (1 kilometre).
 * For imperial miles, 1609.344 m can be passed without altering domain logic.
 *
 * Respects pauses and signal gaps: paused and gap time do not inflate split duration or distance.
 * Free of Android framework dependencies, fully multiplatform.
 */
object SplitCalculator {

    /**
     * Computes distance splits from a chronological sequence of [GpsPoint]s.
     *
     * @param points Chronological list of GPS points recorded during the ride.
     * @param splitDistanceMeters Distance per split in meters (defaults to 1000.0 m for 1 km).
     * @param minAccuracyMeters Max allowed accuracy in meters (points with worse accuracy are ignored).
     * @param stationarySpeedThresholdKmh Speed below which movement is treated as stationary noise (1.5 km/h).
     * @param gapThresholdMs Time threshold for detecting GPS signal blackout gaps (10,000 ms).
     * @return List of completed and partial [RideSplit]s. Returns empty list if no valid movement occurred.
     */
    fun computeSplits(
        points: List<GpsPoint>,
        splitDistanceMeters: Double = 1000.0,
        minAccuracyMeters: Double = TrackingConstants.MIN_GPS_ACCURACY_METERS,
        stationarySpeedThresholdKmh: Double = TrackingConstants.STATIONARY_SPEED_THRESHOLD_KMH,
        gapThresholdMs: Long = TrackingConstants.GAP_THRESHOLD_MS
    ): List<RideSplit> {
        if (points.size < 2 || !splitDistanceMeters.isFinite() || splitDistanceMeters <= 0.0) {
            return emptyList()
        }

        val splits = mutableListOf<RideSplit>()
        var currentSplitDist = 0.0
        var currentSplitDurationMs = 0L

        // Per-segment distance and moving time come from the same engine that produced the stored
        // ride total, so the splits add up to the distance shown in history and the summary.
        // Stored isPaused/isGap flags are authoritative, so auto-pause is not re-evaluated here.
        val calculator = RideCalculator(
            minAccuracyMeters = minAccuracyMeters,
            stationarySpeedThresholdKmh = stationarySpeedThresholdKmh,
            gapThresholdMs = gapThresholdMs,
            startConfirmationDistanceMeters = 0.0,
            autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = false)
        )

        for (point in points) {
            val movingBefore = calculator.stats.movingTimeMs
            val result = calculator.process(point)
            if (result !is PointFilterResult.Accepted) continue

            var segDist = result.distanceIncrementMeters
            var segDuration = calculator.stats.movingTimeMs - movingBefore

            // 5. Accumulate into splits with boundary interpolation
            while (segDist > 0.0 && currentSplitDist + segDist >= splitDistanceMeters) {
                val neededDist = splitDistanceMeters - currentSplitDist
                val fraction = if (segDist > 0.0) (neededDist / segDist).coerceIn(0.0, 1.0) else 0.0
                val fractionDurationMs = (segDuration * fraction).toLong()

                val completedDist = splitDistanceMeters
                val completedDurationMs = currentSplitDurationMs + fractionDurationMs

                val avgSpeedKmh = if (completedDurationMs > 0L) {
                    (completedDist / 1000.0) / (completedDurationMs / 3_600_000.0)
                } else 0.0

                splits.add(
                    RideSplit(
                        splitNumber = splits.size + 1,
                        distanceMeters = completedDist,
                        durationMs = completedDurationMs,
                        avgSpeedKmh = avgSpeedKmh,
                        isPartial = false
                    )
                )

                // Reset active split accumulator
                currentSplitDist = 0.0
                currentSplitDurationMs = 0L

                // Subtract consumed portion
                segDist -= neededDist
                segDuration -= fractionDurationMs
            }

            if (segDist > 0.0 || (segDuration > 0L && currentSplitDist > 0.0)) {
                currentSplitDist += segDist
                currentSplitDurationMs += segDuration
            }
        }

        // 6. Handle final partial split if remaining distance >= 1 meter
        if (currentSplitDist >= 1.0) {
            val avgSpeedKmh = if (currentSplitDurationMs > 0L) {
                (currentSplitDist / 1000.0) / (currentSplitDurationMs / 3_600_000.0)
            } else 0.0

            splits.add(
                RideSplit(
                    splitNumber = splits.size + 1,
                    distanceMeters = currentSplitDist,
                    durationMs = currentSplitDurationMs,
                    avgSpeedKmh = avgSpeedKmh,
                    isPartial = true
                )
            )
        }

        return splits
    }
}
