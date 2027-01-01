package com.abrar.motolog.widget

import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class WidgetFormatterTest {

    private val zone = ZoneId.of("Europe/London")
    private val locale = Locale.UK

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    // Friday 1 Jan 2027, noon.
    private val now = millis(2027, 1, 1)

    @Test
    fun `distance in km and miles with one decimal`() {
        assertEquals("42.3 km", WidgetFormatter.distance(42_300.0, metric = true))
        assertEquals("26.3 mi", WidgetFormatter.distance(42_300.0, metric = false))
        assertEquals("0.0 km", WidgetFormatter.distance(0.0, metric = true))
        assertEquals("0.0 km", WidgetFormatter.distance(Double.NaN, metric = true))
        assertEquals("0.0 mi", WidgetFormatter.distance(-5.0, metric = false))
    }

    @Test
    fun `speed in km per h and mph as whole numbers`() {
        assertEquals("45 km/h", WidgetFormatter.speed(45.4, metric = true))
        assertEquals("28 mph", WidgetFormatter.speed(45.0, metric = false))
        assertEquals("0 km/h", WidgetFormatter.speed(Double.POSITIVE_INFINITY, metric = true))
    }

    @Test
    fun `moving time in hours and minutes`() {
        assertEquals("0 min", WidgetFormatter.duration(59_000L))
        assertEquals("24 min", WidgetFormatter.duration(24 * 60_000L + 30_000L))
        assertEquals("1 h 24 min", WidgetFormatter.duration(84 * 60_000L))
        assertEquals("2 h 0 min", WidgetFormatter.duration(120 * 60_000L))
        assertEquals("0 min", WidgetFormatter.duration(-1L))
    }

    @Test
    fun `relative day labels`() {
        assertEquals("Today", WidgetFormatter.relativeDay(millis(2027, 1, 1, 7), now, zone, locale))
        assertEquals("Yesterday", WidgetFormatter.relativeDay(millis(2026, 12, 31, 23, 30), now, zone, locale))
        assertEquals("Tuesday", WidgetFormatter.relativeDay(millis(2026, 12, 29), now, zone, locale))
        assertEquals("Dec 20, 2026", WidgetFormatter.relativeDay(millis(2026, 12, 20), now, zone, Locale.US))
        val later = millis(2027, 3, 20)
        assertEquals("Mar 4", WidgetFormatter.relativeDay(millis(2027, 3, 4), later, zone, Locale.US))
    }

    @Test
    fun `idle text with rides`() {
        val summary = WidgetRideSummary(
            weekDistanceMeters = 128_400.0,
            weekRideCount = 3,
            lastRide = WidgetRideSummary.LastRide("Evening ride", millis(2026, 12, 31, 18), 42_300.0)
        )
        val model = WidgetFormatter.idle(summary, metric = true, nowMillis = now, zone = zone, locale = locale)
        assertEquals("128.4 km", model.weekDistance)
        assertEquals("This week · 3 rides", model.weekSummary)
        assertEquals("Evening ride", model.lastRideName)
        assertEquals("Yesterday · 42.3 km", model.lastRideDetail)
    }

    @Test
    fun `idle text in miles, one ride, blank name`() {
        val summary = WidgetRideSummary(
            weekDistanceMeters = 16_093.44,
            weekRideCount = 1,
            lastRide = WidgetRideSummary.LastRide("  ", millis(2027, 1, 1, 8), 16_093.44)
        )
        val model = WidgetFormatter.idle(summary, metric = false, nowMillis = now, zone = zone, locale = locale)
        assertEquals("10.0 mi", model.weekDistance)
        assertEquals("This week · 1 ride", model.weekSummary)
        assertEquals("Ride", model.lastRideName)
        assertEquals("Today · 10.0 mi", model.lastRideDetail)
    }

    @Test
    fun `idle text with no rides at all`() {
        val model = WidgetFormatter.idle(WidgetRideSummary.EMPTY, metric = true, nowMillis = now, zone = zone, locale = locale)
        assertEquals("0.0 km", model.weekDistance)
        assertEquals("This week · No rides", model.weekSummary)
        assertNull(model.lastRideName)
        assertNull(model.lastRideDetail)
    }

    @Test
    fun `idle and stopped states are not recording`() {
        assertNull(WidgetFormatter.recording(TrackingSessionState.Idle, metric = true))
        assertNull(WidgetFormatter.recording(TrackingSessionState.Stopped(), metric = true))
    }

    @Test
    fun `recording text shows live numbers`() {
        val state = TrackingSessionState.Tracking(
            rideId = 1L,
            stats = RideStats(totalDistanceMeters = 12_450.0, movingTimeMs = 24 * 60_000L, currentSpeedKmh = 52.6)
        )
        val model = WidgetFormatter.recording(state, metric = true)!!
        assertEquals("Recording", model.status)
        assertEquals("12.5 km", model.distance)
        assertEquals("24 min", model.movingTime)
        assertEquals("53 km/h", model.speed)
        assertFalse(model.isPaused)
        assertFalse(model.isManuallyPaused)
        assertTrue(model.canPause)
    }

    @Test
    fun `recording text in miles`() {
        val state = TrackingSessionState.Tracking(
            rideId = 1L,
            stats = RideStats(totalDistanceMeters = 16_093.44, movingTimeMs = 90 * 60_000L, currentSpeedKmh = 80.0)
        )
        val model = WidgetFormatter.recording(state, metric = false)!!
        assertEquals("10.0 mi", model.distance)
        assertEquals("1 h 30 min", model.movingTime)
        assertEquals("50 mph", model.speed)
    }

    @Test
    fun `manual pause shows Paused and offers Resume`() {
        val state = TrackingSessionState.Tracking(
            rideId = 1L,
            pauseState = PauseState.MANUALLY_PAUSED,
            stats = RideStats(totalDistanceMeters = 5_000.0, currentSpeedKmh = 0.0)
        )
        val model = WidgetFormatter.recording(state, metric = true)!!
        assertEquals("Paused", model.status)
        assertEquals("Paused", model.speed)
        assertTrue(model.isPaused)
        assertTrue(model.isManuallyPaused)
    }

    @Test
    fun `legacy isPaused constructor counts as a manual pause`() {
        val model = WidgetFormatter.recording(TrackingSessionState.Tracking(rideId = 1L, isPaused = true), metric = true)!!
        assertEquals("Paused", model.status)
        assertTrue(model.isManuallyPaused)
    }

    @Test
    fun `auto pause shows Paused speed but keeps the Pause button`() {
        val state = TrackingSessionState.Tracking(rideId = 1L, pauseState = PauseState.AUTO_PAUSED)
        val model = WidgetFormatter.recording(state, metric = true)!!
        assertEquals("Auto-paused", model.status)
        assertEquals("Paused", model.speed)
        assertTrue(model.isPaused)
        assertFalse(model.isManuallyPaused)
    }

    @Test
    fun `waiting for GPS cannot pause yet`() {
        val model = WidgetFormatter.recording(TrackingSessionState.WaitingForGps(30f), metric = false)!!
        assertEquals("Waiting for GPS", model.status)
        assertEquals("0.0 mi", model.distance)
        assertEquals("0 mph", model.speed)
        assertFalse(model.canPause)
    }
}
