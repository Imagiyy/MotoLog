package com.abrar.motolog.shared.domain.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeanAngleEstimatorTest {
    private val g = 9.80665

    /**
     * A balanced turn at [speedKmh] with turn rate [yawRate] (rad/s, + = left), phone mounted
     * upright facing the rider (y up, z toward rider) and then the bike leaned accordingly.
     */
    private fun turn(speedKmh: Double, yawRate: Double): Pair<FloatArray, FloatArray> {
        val v = speedKmh / 3.6
        val lean = atan(v * yawRate / g) // + = leaning left here
        // The felt "up" stays along the bike; its magnitude grows with the turn.
        val felt = g / cos(lean)
        val up = floatArrayOf(0f, felt.toFloat(), 0f)
        // World-vertical turn rate seen in the leaned phone frame (roll about the z axis).
        val gyro = floatArrayOf((yawRate * sin(lean)).toFloat(), (yawRate * cos(lean)).toFloat(), 0f)
        return gyro to up
    }

    @Test
    fun aBalancedLeftTurnReadsItsTrueLean() {
        // 60 km/h, 0.5 rad/s: atan(16.67 * 0.5 / 9.81) = 40.4 deg, to the left.
        val (gyro, up) = turn(60.0, 0.5)
        val lean = LeanAngleEstimator.instantLean(gyro, up, 60.0 / 3.6)
        assertEquals(-40.4, lean, 0.5)
    }

    @Test
    fun rightTurnsArePositiveAndTheMountDoesNotMatter() {
        val (gyro, up) = turn(80.0, -0.2)
        // Phone in landscape: swap x/y axes. Same answer.
        val lean = LeanAngleEstimator.instantLean(
            floatArrayOf(gyro[1], -gyro[0], 0f), floatArrayOf(up[1], -up[0], 0f), 80.0 / 3.6
        )
        assertEquals(atan(80.0 / 3.6 * 0.2 / g) * 180 / PI, lean, 0.5)
    }

    @Test
    fun slowAndStraightReadZero() {
        val (gyro, up) = turn(10.0, 0.5)
        assertEquals(0.0, LeanAngleEstimator.instantLean(gyro, up, 10.0 / 3.6))
        val (g2, u2) = turn(90.0, 0.0)
        assertTrue(abs(LeanAngleEstimator.instantLean(g2, u2, 25.0)) < 0.01)
    }

    @Test
    fun maxLeanNeedsToBeHeld() {
        val tracker = MaxLeanTracker(holdMs = 1_000)
        // A 0.2 s spike to 50 deg right, otherwise 10 deg.
        (0..30).forEach { i -> tracker.add(if (i in 10..11) 50.0 else 10.0, i * 100L) }
        assertEquals(10.0, tracker.maxRightDegrees, 0.01)
        // A held 35 deg left corner.
        (31..60).forEach { i -> tracker.add(-35.0, i * 100L) }
        assertEquals(35.0, tracker.maxLeftDegrees, 0.01)
    }

    @Test
    fun gpsHeadingChangeGivesTheLeanWithoutAGyroscope() {
        val gps = GpsLeanEstimator()
        // 60 km/h, heading turning right 20 deg per second (0.35 rad/s): atan(16.67*0.349/9.81) = 30.6 deg.
        var lean = 0.0
        (0..5).forEach { i -> lean = gps.update((100f + 20f * i) % 360f, 60.0 / 3.6, i * 1000L) }
        assertEquals(30.6, lean, 0.5)
        // Across north (350 -> 10) is +20, not -340.
        val wrap = GpsLeanEstimator()
        wrap.update(350f, 60.0 / 3.6, 0L)
        wrap.update(10f, 60.0 / 3.6, 1000L)
        assertTrue(wrap.update(30f, 60.0 / 3.6, 2000L) > 25.0)
        // Slow: nothing.
        assertEquals(0.0, GpsLeanEstimator().also { it.update(0f, 2.0, 0) }.update(40f, 2.0, 1000))
    }
}
