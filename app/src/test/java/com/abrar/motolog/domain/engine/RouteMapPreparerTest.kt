package com.abrar.motolog.domain.engine

import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.shared.domain.model.LocationPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteMapPreparerTest {
    private fun point(index: Int, speedMs: Double, paused: Boolean = false, gap: Boolean = false) =
        RidePointEntity(
            rideId = 1L,
            timestamp = index * 1_000L,
            latitude = 12.0 + index * 0.001,
            longitude = 77.0 + index * 0.001,
            speedMs = speedMs,
            accuracyMeters = 5f,
            altitudeMeters = 100.0,
            isPaused = paused,
            isGap = gap
        )

    @Test
    fun `route preserves endpoints and breaks at pauses`() {
        val route = RouteMapPreparer.prepare(
            listOf(
                point(0, 5.0),
                point(1, 10.0),
                point(2, 15.0, paused = true),
                point(3, 20.0, gap = true),
                point(4, 25.0)
            )
        )

        assertEquals(12.0, route.start!!.latitude, 0.0)
        assertEquals(12.004, route.end!!.latitude, 0.0)
        assertTrue(route.segments.isNotEmpty())
        assertTrue(route.segments.all { it.points.size >= 2 })
    }

    @Test
    fun `route keeps speed scale bounded against noisy maximum`() {
        val points = (0..20).map { index ->
            point(index, if (index == 10) 300.0 else 20.0)
        }
        val route = RouteMapPreparer.prepare(points)

        assertTrue(route.maxSpeedKmh < 1_100.0)
        assertTrue(route.maxSpeedKmh >= route.minSpeedKmh)
    }

    /** 36 km/h riding, one fix a second, 0.0001 deg (~11 m) apart along a meridian. */
    private fun ride(index: Int, timeS: Long, gap: Boolean = false, paused: Boolean = false, speedMs: Double = 10.0) =
        RidePointEntity(
            rideId = 1L,
            timestamp = timeS * 1_000L,
            latitude = 12.0 + index * 0.0001,
            longitude = 77.0,
            speedMs = speedMs,
            accuracyMeters = 5f,
            altitudeMeters = 100.0,
            isPaused = paused,
            isGap = gap
        )

    @Test
    fun `a signal gap is bridged at the average speed across it`() {
        // Fixes 0..4, then nothing for 60 s while the bike covers ~567 m (34 km/h), then 5..9.
        val points = (0..4).map { ride(it, it.toLong()) } +
            listOf(ride(55, 64, gap = true)) +
            (56..59).map { ride(it, (it + 9).toLong()) }
        val gaps = RouteMapPreparer.findGaps(points)
        assertEquals(1, gaps.size)
        assertEquals(4_000L, gaps[0].fromTimeMs)
        assertEquals(64_000L, gaps[0].toTimeMs)

        val route = RouteMapPreparer.prepare(points)
        val bridge = route.segments.single { seg ->
            seg.points.first().latitude == 12.0004 && seg.points.last().latitude == 12.0055
        }
        assertEquals(34.0, bridge.points.first().speedKmh, 0.5)
    }

    @Test
    fun `a road path replaces the straight bridge and sets its distance`() {
        val points = (0..4).map { ride(it, it.toLong()) } + listOf(ride(55, 64, gap = true), ride(56, 65))
        val gap = RouteMapPreparer.findGaps(points).single()
        val detour = listOf(LocationPoint(12.003, 77.003))
        val route = RouteMapPreparer.prepare(points, roadPaths = mapOf(gap.key to detour))
        val bridge = route.segments.single { seg -> seg.points.any { it.longitude == 77.003 } }
        assertEquals(3, bridge.points.size)
        // Longer path, same time: a higher average than the straight line's 34 km/h.
        assertTrue(bridge.points.first().speedKmh > 40.0)
    }

    @Test
    fun `an impossible jump across a gap is not bridged`() {
        // ~5.5 km in 10 s = ~2000 km/h: a bad fix, not riding.
        val points = (0..4).map { ride(it, it.toLong()) } + listOf(ride(500, 14, gap = true), ride(501, 15))
        assertNull(RouteMapPreparer.bridge(RouteMapPreparer.findGaps(points).single(), null))
        val route = RouteMapPreparer.prepare(points)
        assertTrue(route.segments.none { seg -> seg.points.first().latitude == 12.0004 && seg.points.last().latitude == 12.05 })
    }

    @Test
    fun `pauses are not bridged`() {
        val points = (0..4).map { ride(it, it.toLong()) } +
            listOf(ride(5, 5, paused = true, speedMs = 0.0)) +
            (50..54).map { ride(it, (it + 100).toLong(), gap = it == 50) }
        assertTrue(RouteMapPreparer.findGaps(points).isEmpty())
    }
}
