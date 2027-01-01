package com.abrar.motolog.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class WeekMathTest {

    private val zone = ZoneId.of("Europe/Berlin")

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    // Friday 1 Jan 2027.
    private val now = millis(2027, 1, 1, 18)

    @Test
    fun `week starts Monday midnight in a Monday-first locale`() {
        assertEquals(millis(2026, 12, 28, 0), WeekMath.startOfWeekMillis(now, zone, Locale.UK))
    }

    @Test
    fun `week starts Sunday midnight in a Sunday-first locale`() {
        assertEquals(millis(2026, 12, 27, 0), WeekMath.startOfWeekMillis(now, zone, Locale.US))
    }

    @Test
    fun `on the first day of the week the week starts that morning`() {
        val monday = millis(2026, 12, 28, 0, 5)
        assertEquals(millis(2026, 12, 28, 0), WeekMath.startOfWeekMillis(monday, zone, Locale.UK))
    }

    @Test
    fun `week start across a daylight saving change`() {
        // Clocks go forward in Berlin on Sunday 28 March 2027.
        val tuesday = millis(2027, 3, 30, 9)
        assertEquals(millis(2027, 3, 29, 0), WeekMath.startOfWeekMillis(tuesday, zone, Locale.UK))
        assertEquals(millis(2027, 3, 28, 0), WeekMath.startOfWeekMillis(tuesday, zone, Locale.US))
    }

    @Test
    fun `totals count only rides from this week`() {
        val weekStart = WeekMath.startOfWeekMillis(now, zone, Locale.UK)
        val rides = listOf(
            WeekRide(millis(2026, 12, 27, 23, 59), 99_000.0), // Sunday before: last week
            WeekRide(weekStart, 10_000.0), // exactly Monday 00:00
            WeekRide(millis(2026, 12, 30), 42_300.0),
            WeekRide(millis(2027, 1, 1, 8), 76_100.0)
        )
        val totals = WeekMath.totals(rides, weekStart, now)
        assertEquals(3, totals.rideCount)
        assertEquals(128_400.0, totals.distanceMeters, 0.001)
    }

    @Test
    fun `totals ignore future rides and bad distances`() {
        val weekStart = WeekMath.startOfWeekMillis(now, zone, Locale.UK)
        val rides = listOf(
            WeekRide(millis(2027, 1, 2), 50_000.0), // clock skew: in the future
            WeekRide(millis(2026, 12, 29), Double.NaN),
            WeekRide(millis(2026, 12, 29), -20.0),
            WeekRide(millis(2026, 12, 29), 1_000.0)
        )
        val totals = WeekMath.totals(rides, weekStart, now)
        assertEquals(3, totals.rideCount)
        assertEquals(1_000.0, totals.distanceMeters, 0.001)
    }

    @Test
    fun `no rides gives zero`() {
        assertEquals(WeekTotals(0.0, 0), WeekMath.totals(emptyList(), 0L, now))
    }
}
