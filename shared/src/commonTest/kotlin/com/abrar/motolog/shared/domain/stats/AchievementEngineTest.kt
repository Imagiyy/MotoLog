package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AchievementEngineTest {

    private fun evaluate(rides: List<RideSummary>, isMetric: Boolean = true, tz: TimeZone = IST) =
        AchievementEngine.evaluate(rides, tz, isMetric).associateBy { it.achievement }

    /** [count] daily rides starting 1 Jan 2026 (skipping nothing), each [km] long, ids 1..count. */
    private fun dailyRides(count: Int, km: Double = 10.0, startDay: Int = 0): List<RideSummary> {
        val base = localMs(2026, 1, 1)
        return (0 until count).map { i ->
            RideSummary(
                id = (i + 1).toLong(),
                startEpochMs = base + (startDay + i) * 86_400_000L,
                endEpochMs = base + (startDay + i) * 86_400_000L + 3_600_000L,
                elapsedTimeMs = 3_600_000L,
                distanceMeters = km * 1000.0,
                movingTimeMs = 3_600_000L
            )
        }
    }

    @Test
    fun noRides_nothingUnlockedAndProgressZero() {
        val result = AchievementEngine.evaluate(emptyList(), IST)
        assertEquals(Achievement.entries.size, result.size)
        assertTrue(result.none { it.isUnlocked })
        assertTrue(result.all { it.progress == 0.0 && it.fraction == 0f })
    }

    @Test
    fun catalogueOrderIsStable() {
        val result = AchievementEngine.evaluate(emptyList(), IST)
        assertEquals(Achievement.entries.toList(), result.map { it.achievement })
    }

    // ---- Ride counts ----

    @Test
    fun firstRide_unlocksOnEarliestRide() {
        val later = ride(2026, 5, 2, id = 7)
        val earlier = ride(2026, 5, 1, id = 9)
        val first = evaluate(listOf(later, earlier)).getValue(Achievement.FIRST_RIDE)
        assertEquals(9L, first.unlockedByRideId)
        assertEquals(earlier.startEpochMs, first.unlockedAtEpochMs)
    }

    @Test
    fun rideCounts_unlockOnNthRide() {
        val result = evaluate(dailyRides(50))
        assertEquals(10L, result.getValue(Achievement.RIDES_10).unlockedByRideId)
        assertEquals(50L, result.getValue(Achievement.RIDES_50).unlockedByRideId)
        val hundred = result.getValue(Achievement.RIDES_100)
        assertFalse(hundred.isUnlocked)
        assertEquals(50.0, hundred.progress)
        assertEquals(100.0, hundred.target)
        assertEquals(0.5f, hundred.fraction)
    }

    @Test
    fun rideCounts_hundred() {
        assertEquals(100L, evaluate(dailyRides(100, km = 1.0)).getValue(Achievement.RIDES_100).unlockedByRideId)
    }

    // ---- Total distance ----

    @Test
    fun totalDistance_unlocksOnRideThatCrossesThreshold() {
        // 40 + 40 = 80, then +40 = 120 km: the third ride crosses 100 km.
        val rides = listOf(
            ride(2026, 1, 1, km = 40.0, id = 1),
            ride(2026, 1, 2, km = 40.0, id = 2),
            ride(2026, 1, 3, km = 40.0, id = 3)
        )
        val result = evaluate(rides)
        assertEquals(3L, result.getValue(Achievement.TOTAL_100).unlockedByRideId)
        val fiveHundred = result.getValue(Achievement.TOTAL_500)
        assertFalse(fiveHundred.isUnlocked)
        assertEquals(120_000.0, fiveHundred.progress, 1e-6)
        assertEquals(500_000.0, fiveHundred.target, 1e-6)
    }

    @Test
    fun totalDistance_exactThresholdUnlocks() {
        val result = evaluate(listOf(ride(2026, 1, 1, km = 100.0, id = 1)))
        assertEquals(1L, result.getValue(Achievement.TOTAL_100).unlockedByRideId)
    }

    @Test
    fun totalDistance_allTiers() {
        val result = evaluate(dailyRides(100, km = 100.0)) // 100 rides x 100 km = 10,000 km
        assertEquals(1L, result.getValue(Achievement.TOTAL_100).unlockedByRideId)
        assertEquals(5L, result.getValue(Achievement.TOTAL_500).unlockedByRideId)
        assertEquals(10L, result.getValue(Achievement.TOTAL_1000).unlockedByRideId)
        assertEquals(50L, result.getValue(Achievement.TOTAL_5000).unlockedByRideId)
        assertEquals(100L, result.getValue(Achievement.TOTAL_10000).unlockedByRideId)
    }

    @Test
    fun totalDistance_imperialUsesMiles() {
        // 150 km is more than 100 km but less than 100 miles (160.9 km).
        val rides = listOf(ride(2026, 1, 1, km = 150.0, id = 1), ride(2026, 1, 2, km = 20.0, id = 2))
        assertEquals(1L, evaluate(rides, isMetric = true).getValue(Achievement.TOTAL_100).unlockedByRideId)
        val imperial = evaluate(rides, isMetric = false).getValue(Achievement.TOTAL_100)
        assertEquals(2L, imperial.unlockedByRideId)
        assertEquals(160_934.4, imperial.target, 1e-6)
    }

    // ---- Single ride ----

    @Test
    fun singleRide_needsOneLongRideNotATotal() {
        val rides = listOf(
            ride(2026, 1, 1, km = 90.0, id = 1),
            ride(2026, 1, 2, km = 90.0, id = 2),
            ride(2026, 1, 3, km = 310.0, id = 3)
        )
        val result = evaluate(rides)
        assertEquals(3L, result.getValue(Achievement.SINGLE_100).unlockedByRideId)
        assertEquals(3L, result.getValue(Achievement.SINGLE_300).unlockedByRideId)
        val five = result.getValue(Achievement.SINGLE_500)
        assertFalse(five.isUnlocked)
        assertEquals(310_000.0, five.progress, 1e-6)
    }

    @Test
    fun singleRide_progressIsBestRideNotLatest() {
        val rides = listOf(ride(2026, 1, 1, km = 80.0, id = 1), ride(2026, 1, 2, km = 20.0, id = 2))
        assertEquals(80_000.0, evaluate(rides).getValue(Achievement.SINGLE_100).progress, 1e-6)
    }

    // ---- Month ----

    @Test
    fun month_thousandInOneCalendarMonth() {
        // 600 km at the end of March and 600 km in April: never 1,000 in one month.
        val split = listOf(ride(2026, 3, 30, km = 600.0, id = 1), ride(2026, 4, 2, km = 600.0, id = 2))
        val splitResult = evaluate(split).getValue(Achievement.MONTH_1000)
        assertFalse(splitResult.isUnlocked)
        assertEquals(600_000.0, splitResult.progress, 1e-6)

        val sameMonth = split + ride(2026, 4, 20, km = 450.0, id = 3)
        assertEquals(3L, evaluate(sameMonth).getValue(Achievement.MONTH_1000).unlockedByRideId)
    }

    @Test
    fun month_sameMonthDifferentYearsDoNotAdd() {
        val rides = listOf(ride(2025, 4, 1, km = 600.0, id = 1), ride(2026, 4, 1, km = 600.0, id = 2))
        assertFalse(evaluate(rides).getValue(Achievement.MONTH_1000).isUnlocked)
    }

    @Test
    fun month_usesLocalDate() {
        // 20:00 UTC on 31 March is 01:30 on 1 April in India.
        val rides = listOf(
            ride(2026, 3, 31, hour = 20, km = 500.0, id = 1, timeZone = TimeZone.UTC),
            ride(2026, 4, 10, km = 500.0, id = 2)
        )
        assertEquals(2L, evaluate(rides, tz = IST).getValue(Achievement.MONTH_1000).unlockedByRideId)
        assertFalse(evaluate(rides, tz = TimeZone.UTC).getValue(Achievement.MONTH_1000).isUnlocked)
    }

    // ---- Early start / night ride ----

    @Test
    fun earlyStart_between4And6() {
        assertTrue(evaluate(listOf(ride(2026, 1, 1, hour = 5, minute = 59))).getValue(Achievement.EARLY_START).isUnlocked)
        assertTrue(evaluate(listOf(ride(2026, 1, 1, hour = 4, minute = 0))).getValue(Achievement.EARLY_START).isUnlocked)
        assertFalse(evaluate(listOf(ride(2026, 1, 1, hour = 6, minute = 0))).getValue(Achievement.EARLY_START).isUnlocked)
        // 3 am is the end of a late night, not an early start.
        assertFalse(evaluate(listOf(ride(2026, 1, 1, hour = 3, minute = 30))).getValue(Achievement.EARLY_START).isUnlocked)
    }

    @Test
    fun earlyStart_unlocksOnThatRide() {
        val rides = listOf(ride(2026, 1, 1, hour = 9, id = 1), ride(2026, 1, 2, hour = 5, id = 2))
        val status = evaluate(rides).getValue(Achievement.EARLY_START)
        assertEquals(2L, status.unlockedByRideId)
        assertEquals(1.0, status.progress)
    }

    @Test
    fun nightRide_endsAfter10pm() {
        // Starts 21:30, lasts 45 min: ends 22:15.
        assertTrue(evaluate(listOf(ride(2026, 1, 1, hour = 21, minute = 30, minutes = 45))).getValue(Achievement.NIGHT_RIDE).isUnlocked)
        // Starts 21:00, lasts 30 min: ends 21:30.
        assertFalse(evaluate(listOf(ride(2026, 1, 1, hour = 21, minute = 0, minutes = 30))).getValue(Achievement.NIGHT_RIDE).isUnlocked)
    }

    @Test
    fun nightRide_endingAfterMidnightCounts() {
        assertTrue(evaluate(listOf(ride(2026, 1, 1, hour = 23, minute = 30, minutes = 90))).getValue(Achievement.NIGHT_RIDE).isUnlocked)
    }

    @Test
    fun nightRide_fallsBackToElapsedTimeWithoutEndTime() {
        val r = ride(2026, 1, 1, hour = 21, minute = 50, minutes = 20).copy(endEpochMs = 0L)
        assertTrue(evaluate(listOf(r)).getValue(Achievement.NIGHT_RIDE).isUnlocked)
        val noTimes = r.copy(elapsedTimeMs = 0L)
        assertFalse(evaluate(listOf(noTimes)).getValue(Achievement.NIGHT_RIDE).isUnlocked)
    }

    // ---- Lean ----

    @Test
    fun lean_thresholdsEitherSide() {
        val rides = listOf(
            ride(2026, 1, 1, id = 1, leanLeft = 29.9f),
            ride(2026, 1, 2, id = 2, leanRight = 31f),
            ride(2026, 1, 3, id = 3, leanLeft = 41f, leanRight = 12f)
        )
        val result = evaluate(rides)
        assertEquals(2L, result.getValue(Achievement.LEAN_30).unlockedByRideId)
        assertEquals(3L, result.getValue(Achievement.LEAN_40).unlockedByRideId)
        assertEquals(41.0, result.getValue(Achievement.LEAN_40).progress, 1e-4)
    }

    @Test
    fun lean_noDataStaysLocked() {
        val lean = evaluate(dailyRides(5)).getValue(Achievement.LEAN_30)
        assertFalse(lean.isUnlocked)
        assertEquals(0.0, lean.progress)
    }

    // ---- Streaks ----

    @Test
    fun weekStreak_fourWeeks() {
        // Mondays 5, 12, 19 Jan; Sunday 1 Feb is in the week of 26 Jan.
        val rides = listOf(
            ride(2026, 1, 5, id = 1), ride(2026, 1, 14, id = 2), ride(2026, 1, 19, id = 3),
            ride(2026, 2, 1, id = 4), ride(2026, 2, 2, id = 5)
        )
        val result = evaluate(rides)
        assertEquals(4L, result.getValue(Achievement.STREAK_4_WEEKS).unlockedByRideId)
        val twelve = result.getValue(Achievement.STREAK_12_WEEKS)
        assertFalse(twelve.isUnlocked)
        assertEquals(5.0, twelve.progress)
    }

    @Test
    fun weekStreak_gapResetsRun() {
        val rides = listOf(
            ride(2026, 1, 5, id = 1), ride(2026, 1, 12, id = 2), ride(2026, 1, 19, id = 3),
            ride(2026, 2, 2, id = 4) // skipped week of 26 Jan
        )
        val status = evaluate(rides).getValue(Achievement.STREAK_4_WEEKS)
        assertFalse(status.isUnlocked)
        assertEquals(3.0, status.progress)
    }

    @Test
    fun weekStreak_twelveWeeks() {
        val rides = (0 until 12).map { w ->
            RideSummary(id = (w + 1).toLong(), startEpochMs = localMs(2026, 1, 5) + w * 7 * 86_400_000L, distanceMeters = 5_000.0)
        }
        assertEquals(12L, evaluate(rides).getValue(Achievement.STREAK_12_WEEKS).unlockedByRideId)
    }

    @Test
    fun weekStreak_importedOlderRideFillingGapUnlocksOnLaterRideInOrder() {
        // Replay is by start time, so a ride imported later but dated earlier is placed in order.
        val rides = listOf(
            ride(2026, 1, 5, id = 1), ride(2026, 1, 19, id = 2), ride(2026, 1, 26, id = 3),
            ride(2026, 1, 12, id = 99) // imported afterwards, fills the week of 12 Jan
        )
        assertEquals(3L, evaluate(rides).getValue(Achievement.STREAK_4_WEEKS).unlockedByRideId)
    }

    @Test
    fun sevenDays_needsSevenConsecutiveDays() {
        val six = evaluate(dailyRides(6)).getValue(Achievement.SEVEN_DAYS)
        assertFalse(six.isUnlocked)
        assertEquals(6.0, six.progress)
        assertEquals(7L, evaluate(dailyRides(7)).getValue(Achievement.SEVEN_DAYS).unlockedByRideId)
    }

    @Test
    fun sevenDays_twoRidesSameDayCountOnce() {
        val rides = dailyRides(6) + RideSummary(id = 50, startEpochMs = localMs(2026, 1, 6, 20), distanceMeters = 1_000.0)
        assertFalse(evaluate(rides).getValue(Achievement.SEVEN_DAYS).isUnlocked)
    }

    // ---- Per ride ----

    @Test
    fun unlockedByRide_listsOnlyThatRidesUnlocks() {
        val rides = listOf(
            ride(2026, 1, 1, km = 60.0, id = 1, hour = 9),
            ride(2026, 1, 2, km = 60.0, id = 2, hour = 5, leanLeft = 32f)
        )
        val first = AchievementEngine.unlockedByRide(1L, rides, IST).map { it.achievement }
        assertEquals(listOf(Achievement.FIRST_RIDE), first)
        val second = AchievementEngine.unlockedByRide(2L, rides, IST).map { it.achievement }
        assertEquals(listOf(Achievement.TOTAL_100, Achievement.EARLY_START, Achievement.LEAN_30), second)
        assertTrue(AchievementEngine.unlockedByRide(3L, rides, IST).isEmpty())
    }

    @Test
    fun deletingTheUnlockingRideMovesTheUnlock() {
        val rides = listOf(ride(2026, 1, 1, id = 1), ride(2026, 1, 2, id = 2))
        assertEquals(1L, evaluate(rides).getValue(Achievement.FIRST_RIDE).unlockedByRideId)
        assertEquals(2L, evaluate(rides.drop(1)).getValue(Achievement.FIRST_RIDE).unlockedByRideId)
    }

    // ---- Text ----

    @Test
    fun titlesUseRiderUnits() {
        assertEquals("1,000 km in total", Achievement.TOTAL_1000.title(isMetric = true))
        assertEquals("1,000 mi in total", Achievement.TOTAL_1000.title(isMetric = false))
        assertEquals("10,000 km in total", Achievement.TOTAL_10000.title(isMetric = true))
        assertEquals("300 km in one ride", Achievement.SINGLE_300.title(isMetric = true))
        assertEquals("40° lean", Achievement.LEAN_40.title(isMetric = true))
        assertEquals("12-week streak", Achievement.STREAK_12_WEEKS.title(isMetric = true))
        assertTrue(Achievement.entries.all { it.description(true).isNotBlank() })
    }

    @Test
    fun groupThousands_formats() {
        assertEquals("7", groupThousands(7))
        assertEquals("100", groupThousands(100))
        assertEquals("1,000", groupThousands(1000))
        assertEquals("10,000", groupThousands(10000))
        assertEquals("1,000,000", groupThousands(1_000_000))
    }

    @Test
    fun unlockedAchievementKeepsUnlockAfterMoreRides() {
        val status = evaluate(dailyRides(20)).getValue(Achievement.RIDES_10)
        assertEquals(10L, status.unlockedByRideId)
        assertEquals(20.0, status.progress)
        assertEquals(1f, status.fraction)
        assertNull(evaluate(dailyRides(9)).getValue(Achievement.RIDES_10).unlockedByRideId)
    }
}
