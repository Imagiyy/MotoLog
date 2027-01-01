package com.abrar.motolog.shared.domain.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Motorcycle lean angle from a phone on the bike, whichever way it is mounted.
 *
 * The phone cannot read lean from gravity: in a steady corner the bike's lean exactly balances
 * the sideways pull, so the "down" the accelerometer feels stays along the bike. Instead it uses
 * physics of a balanced turn: lean = atan(v * turnRate / g). The gyroscope's rotation about the
 * felt "up" axis is the turn rate scaled by cos(lean), which makes it sin(lean) = v * r / g.
 *
 * Sign: positive = leaning right, negative = left. Below [MIN_SPEED_KMH] the answer is 0
 * (balance, feet down and slow turns make it meaningless).
 */
class LeanAngleEstimator(
    private val smoothingSeconds: Double = 0.35
) {
    /** Latest smoothed lean in degrees. */
    var leanDegrees: Double = 0.0
        private set

    private var lastNanos = 0L

    /**
     * @param gyro rotation rate around the phone's x, y, z axes (rad/s)
     * @param up the gravity sensor's vector (points up from the phone, m/s^2)
     * @param speedMps current ground speed (GPS)
     * @param timestampNanos sensor time
     */
    fun update(gyro: FloatArray, up: FloatArray, speedMps: Double, timestampNanos: Long): Double {
        val raw = instantLean(gyro, up, speedMps)
        val dt = if (lastNanos == 0L) 0.0 else (timestampNanos - lastNanos) / 1e9
        lastNanos = timestampNanos
        if (dt <= 0.0 || dt > 1.0) {
            leanDegrees = raw
        } else {
            val alpha = 1.0 - exp(-dt / smoothingSeconds)
            leanDegrees += alpha * (raw - leanDegrees)
        }
        return leanDegrees
    }

    fun reset() {
        leanDegrees = 0.0
        lastNanos = 0L
    }

    companion object {
        const val MIN_SPEED_KMH: Double = 15.0
        const val MAX_LEAN_DEGREES: Double = 65.0
        private const val G = 9.80665

        /** Unsmoothed lean for one sample. */
        fun instantLean(gyro: FloatArray, up: FloatArray, speedMps: Double): Double {
            if (speedMps * 3.6 < MIN_SPEED_KMH) return 0.0
            val norm = sqrt((up[0] * up[0] + up[1] * up[1] + up[2] * up[2]).toDouble())
            if (norm < 1.0) return 0.0
            // Rotation about "up": positive = turning left (counter-clockwise seen from above).
            val turnRate = (gyro[0] * up[0] + gyro[1] * up[1] + gyro[2] * up[2]) / norm
            val s = (speedMps * turnRate / G).coerceIn(-1.0, 1.0)
            val leanRight = -asin(s) * 180.0 / PI
            return leanRight.coerceIn(-MAX_LEAN_DEGREES, MAX_LEAN_DEGREES)
        }
    }
}

/**
 * Lean from GPS alone, for phones without a gyroscope: the turn rate is how fast the GPS
 * heading changes between fixes, then the same balanced-turn physics as [LeanAngleEstimator]
 * (lean = atan(v * turnRate / g)). Coarser (one update per fix, a little behind the corner) but
 * needs no sensors.
 */
class GpsLeanEstimator {
    private var lastBearing: Double? = null
    private var lastTimeMs = 0L
    private var lastRate = 0.0

    var leanDegrees: Double = 0.0
        private set

    /** @param bearingDegrees GPS course over ground (0 = north, clockwise); null when unknown. */
    fun update(bearingDegrees: Float?, speedMps: Double, timeMs: Long): Double {
        val previous = lastBearing
        val dtS = (timeMs - lastTimeMs) / 1000.0
        val fresh = bearingDegrees?.toDouble()?.takeIf { it.isFinite() && speedMps * 3.6 >= LeanAngleEstimator.MIN_SPEED_KMH }
        lastBearing = fresh
        lastTimeMs = timeMs
        if (fresh == null || previous == null || dtS < 0.2 || dtS > 3.0) {
            lastRate = 0.0
            leanDegrees = 0.0
            return leanDegrees
        }
        var delta = fresh - previous
        while (delta > 180.0) delta -= 360.0
        while (delta < -180.0) delta += 360.0
        val rate = delta * PI / 180.0 / dtS // rad/s, + = turning right
        // Average with the previous rate: one fix of heading noise should not swing the needle.
        val smoothed = (rate + lastRate) / 2.0
        lastRate = rate
        val lean = atan(speedMps * smoothed / G) * 180.0 / PI
        leanDegrees = lean.coerceIn(-LeanAngleEstimator.MAX_LEAN_DEGREES, LeanAngleEstimator.MAX_LEAN_DEGREES)
        return leanDegrees
    }

    fun reset() {
        lastBearing = null
        lastTimeMs = 0L
        lastRate = 0.0
        leanDegrees = 0.0
    }

    private companion object {
        const val G = 9.80665
    }
}

/**
 * The ride's deepest lean each way. A lean only counts once it has been held for
 * [holdMs] (a bump or a wobble can spike the gyro for a moment).
 */
class MaxLeanTracker(private val holdMs: Long = 1_000L) {
    var maxLeftDegrees: Double = 0.0
        private set
    var maxRightDegrees: Double = 0.0
        private set

    private val samples = ArrayDeque<Pair<Long, Double>>()

    fun add(leanDegrees: Double, atMs: Long) {
        samples.addLast(atMs to leanDegrees)
        while (samples.size > 1 && atMs - samples.first().first > holdMs) samples.removeFirst()
        if (atMs - samples.first().first < holdMs * 0.8) return // not a full window yet
        // The lean held throughout the window is the smallest one in it, on one side.
        val right = samples.minOf { it.second }.takeIf { it > 0.0 } ?: 0.0
        val left = samples.maxOf { it.second }.takeIf { it < 0.0 }?.let { abs(it) } ?: 0.0
        if (right > maxRightDegrees) maxRightDegrees = right
        if (left > maxLeftDegrees) maxLeftDegrees = left
    }

    fun restore(maxLeft: Double, maxRight: Double) {
        maxLeftDegrees = maxLeft
        maxRightDegrees = maxRight
    }

    fun reset() {
        samples.clear()
        maxLeftDegrees = 0.0
        maxRightDegrees = 0.0
    }
}
