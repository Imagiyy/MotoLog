package com.abrar.motolog.ui.live.retro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiderPoseAnimatorTest {

    private val ms = 1_000_000L

    @Test
    fun firstFixSnaps_thenNextFixGlidesLinearlyOverTheFixInterval() {
        val a = RiderPoseAnimator()
        a.onFix(12.0, 77.0, 0.0, 40.0, nowNanos = 1_000 * ms)
        assertEquals(12.0, a.pose!!.latitude, 0.0)

        // 0.0001 deg lat ~ 11 m north, one second later.
        a.onFix(12.0001, 77.0, 0.0, 40.0, nowNanos = 2_000 * ms)
        assertEquals(1_000L, a.glideDurationMs)
        assertTrue(a.onFrame(2_500 * ms))
        assertEquals(12.00005, a.pose!!.latitude, 1e-9)
        assertFalse(a.onFrame(3_000 * ms))
        assertEquals(12.0001, a.pose!!.latitude, 1e-12)
    }

    @Test
    fun newFixMidGlide_startsFromCurrentPosition_noJumpBack() {
        val a = RiderPoseAnimator()
        a.onFix(12.0, 77.0, 0.0, 40.0, 1)
        a.onFix(12.0001, 77.0, 0.0, 40.0, 1_000 * ms)
        a.onFrame(1_500 * ms)
        val mid = a.pose!!.latitude
        a.onFix(12.0002, 77.0, 0.0, 40.0, 1_600 * ms)
        a.onFrame(1_600 * ms)
        assertEquals(mid, a.pose!!.latitude, 1e-12)
        assertEquals(600L, a.glideDurationMs)
    }

    @Test
    fun headingIsHeldWhenSlowInsteadOfSnappingNorth() {
        val a = RiderPoseAnimator()
        a.onFix(12.0, 77.0, 135.0, 40.0, 1)
        a.onFix(12.00001, 77.00001, null, 1.0, 1_000 * ms)
        a.onFrame(2_000 * ms)
        assertEquals(135.0, a.pose!!.bearingDegrees!!, 1e-9)
    }

    @Test
    fun bearingInterpolatesTheShortWayThroughNorth() {
        assertEquals(0.0, RiderPoseAnimator.lerpBearing(350.0, 10.0, 0.5)!!, 1e-9)
        assertEquals(355.0, RiderPoseAnimator.lerpBearing(350.0, 10.0, 0.25)!!, 1e-9)
    }

    @Test
    fun farJumpSnapsInsteadOfSlidingAcrossTheMap() {
        val a = RiderPoseAnimator()
        a.onFix(12.0, 77.0, 0.0, 40.0, 1)
        a.onFix(12.01, 77.0, 0.0, 40.0, 1_000 * ms) // ~1.1 km
        assertEquals(12.01, a.pose!!.latitude, 0.0)
    }

    @Test
    fun navigationZoomZoomsOutWithSpeed() {
        assertTrue(RiderPoseAnimator.navigationZoomForSpeed(10.0) > RiderPoseAnimator.navigationZoomForSpeed(60.0))
        assertTrue(RiderPoseAnimator.navigationZoomForSpeed(60.0) > RiderPoseAnimator.navigationZoomForSpeed(120.0))
    }

    @Test
    fun projectionOntoSegmentIsClamped() {
        val (lat, lon) = projectOntoSegment(12.0005, 77.0005, 12.0, 77.0, 12.0, 77.001)
        assertEquals(12.0, lat, 1e-9)
        assertEquals(77.0005, lon, 1e-6)
    }
}
