package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RideStatsCalculatorTest {

    private fun assertNear(expected: Double, actual: Double, tolerance: Double = 1e-6) {
        assertTrue(kotlin.math.abs(expected - actual) <= tolerance, "expected $expected but was $actual")
    }

    // ---- Totals ----

    @Test
    fun totals_emptyIsZero() {
        assertEquals(PeriodTotals(), RideStatsCalculator.totals(emptyList()))
    }

    @Test
    fun totals_sumAndMaxAcrossRides() {
        val rides = listOf(
            ride(2027, 1, 1, km = 30.0, minutes = 30, maxSpeedKmh = 90.0, elevationGain = 100.0, leanLeft = 25f),
            ride(2027, 1, 2, km = 90.0, minutes = 90, maxSpeedKmh = 110.0, elevationGain = 250.0, leanRight = 33f)
        )
        val totals = RideStatsCalculator.totals(rides)
        assertEquals(2, totals.rideCount)
        assertNear(120_000.0, totals.distanceMeters)
        assertEquals(120 * 60_000L, totals.movingTimeMs)
        // 120 km in 2 h = 60 km/h, weighted by time rather than averaging the two rides.
        assertNear(60.0 / 3.6, totals.avgMovingSpeedMps)
        assertNear(110.0 / 3.6, totals.topSpeedMps)
        assertNear(350.0, totals.elevationGainMeters)
        assertEquals(33f, totals.deepestLeanDeg)
    }

    @Test
    fun totals_zeroMovingTimeGivesZeroAverage() {
        val r = ride(2027, 1, 1).copy(movingTimeMs = 0L)
        assertEquals(0.0, RideStatsCalculator.totals(listOf(r)).avgMovingSpeedMps)
    }

    @Test
    fun ridesIn_filtersToPeriod() {
        val inWeek = ride(2026, 12, 28, hour = 0, minute = 5)
        val beforeWeek = ride(2026, 12, 27, hour = 23, minute = 55)
        val afterWeek = ride(2027, 1, 4, hour = 0, minute = 0)
        val week = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        val result = RideStatsCalculator.ridesIn(listOf(inWeek, beforeWeek, afterWeek), week, IST)
        assertEquals(listOf(inWeek), result)
    }

    @Test
    fun ridesIn_allTimeKeepsEverything() {
        val rides = listOf(ride(2020, 1, 1), ride(2027, 1, 1))
        val period = StatsPeriod.allTime(LocalDate(2020, 1, 1), LocalDate(2027, 1, 1))
        assertEquals(2, RideStatsCalculator.ridesIn(rides, period, IST).size)
    }

    // ---- Chart buckets ----

    @Test
    fun distanceBuckets_week() {
        val week = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        val rides = listOf(
            ride(2026, 12, 28, km = 10.0),
            ride(2026, 12, 28, hour = 18, km = 5.0),
            ride(2027, 1, 1, km = 40.0),
            ride(2027, 1, 10, km = 999.0) // outside
        )
        val buckets = RideStatsCalculator.distanceBuckets(rides, week, IST)
        assertEquals(7, buckets.size)
        assertNear(15_000.0, buckets[0].distanceMeters)
        assertEquals(2, buckets[0].rideCount)
        assertNear(40_000.0, buckets[4].distanceMeters)
        assertEquals(0.0, buckets[6].distanceMeters)
        assertNear(55_000.0, buckets.sumOf { it.distanceMeters })
    }

    @Test
    fun distanceBuckets_monthByWeek() {
        val jan = StatsPeriod.containing(StatsPeriodType.MONTH, LocalDate(2027, 1, 1))
        val rides = listOf(
            ride(2027, 1, 3, km = 10.0),  // clipped first week (1-3 Jan)
            ride(2027, 1, 4, km = 20.0),  // second week
            ride(2027, 1, 31, km = 30.0), // last week
            ride(2026, 12, 31, km = 99.0) // previous month, same calendar week as 1-3 Jan
        )
        val buckets = RideStatsCalculator.distanceBuckets(rides, jan, IST)
        assertEquals(listOf(10_000.0, 20_000.0, 0.0, 0.0, 30_000.0), buckets.map { it.distanceMeters })
    }

    @Test
    fun distanceBuckets_yearByMonth() {
        val year = StatsPeriod.containing(StatsPeriodType.YEAR, LocalDate(2026, 5, 1))
        val rides = listOf(
            ride(2026, 1, 31, hour = 23, minute = 59, km = 5.0),
            ride(2026, 2, 1, hour = 0, minute = 0, km = 7.0),
            ride(2026, 12, 31, km = 11.0)
        )
        val buckets = RideStatsCalculator.distanceBuckets(rides, year, IST)
        assertEquals(12, buckets.size)
        assertNear(5_000.0, buckets[0].distanceMeters)
        assertNear(7_000.0, buckets[1].distanceMeters)
        assertNear(11_000.0, buckets[11].distanceMeters)
    }

    @Test
    fun distanceBuckets_allTimeByYear() {
        val rides = listOf(ride(2024, 6, 1, km = 1.0), ride(2026, 6, 1, km = 2.0), ride(2026, 7, 1, km = 3.0))
        val period = StatsPeriod.allTime(LocalDate(2024, 6, 1), LocalDate(2027, 1, 1))
        val buckets = RideStatsCalculator.distanceBuckets(rides, period, IST)
        assertEquals(listOf(1_000.0, 0.0, 5_000.0, 0.0), buckets.map { it.distanceMeters })
    }

    // ---- Records ----

    @Test
    fun records_emptyHasNoRecords() {
        assertTrue(RideStatsCalculator.records(emptyList()).isEmpty)
    }

    @Test
    fun records_pickBestRides() {
        val long = ride(2026, 3, 1, km = 250.0, minutes = 300, id = 1, maxSpeedKmh = 95.0)
        val fast = ride(2026, 3, 2, km = 50.0, minutes = 40, id = 2, maxSpeedKmh = 140.0, leanRight = 38f)
        val slowLong = ride(2026, 3, 3, km = 100.0, minutes = 400, id = 3)
        val records = RideStatsCalculator.records(listOf(slowLong, fast, long))
        assertEquals(1L, records.longestRide?.rideId)
        assertNear(250_000.0, records.longestRide!!.value)
        assertEquals(2L, records.topSpeed?.rideId)
        assertEquals(3L, records.longestMovingTime?.rideId)
        assertEquals(2L, records.highestAvgSpeed?.rideId) // 75 km/h
        assertEquals(2L, records.deepestLean?.rideId)
        assertNear(38.0, records.deepestLean!!.value)
    }

    @Test
    fun records_highestAverageIgnoresShortRides() {
        val shortFast = ride(2026, 3, 1, km = 8.0, minutes = 4, id = 1)   // 120 km/h but only 8 km
        val exactlyTen = ride(2026, 3, 2, km = 10.0, minutes = 5, id = 2) // 120 km/h, not over 10 km
        val longer = ride(2026, 3, 3, km = 30.0, minutes = 30, id = 3)    // 60 km/h
        val records = RideStatsCalculator.records(listOf(shortFast, exactlyTen, longer))
        assertEquals(3L, records.highestAvgSpeed?.rideId)
    }

    @Test
    fun records_highestAverageNullWhenNoRideOverTenKm() {
        val records = RideStatsCalculator.records(listOf(ride(2026, 3, 1, km = 5.0)))
        assertNull(records.highestAvgSpeed)
        assertEquals(1, listOfNotNull(records.longestRide).size)
    }

    @Test
    fun records_tieGoesToEarlierRide() {
        val later = ride(2026, 5, 2, km = 100.0, id = 10)
        val earlier = ride(2026, 5, 1, km = 100.0, id = 20)
        assertEquals(20L, RideStatsCalculator.records(listOf(later, earlier)).longestRide?.rideId)
    }

    @Test
    fun records_noLeanDataMeansNoLeanRecord() {
        assertNull(RideStatsCalculator.records(listOf(ride(2026, 5, 1))).deepestLean)
    }

    // ---- Streaks ----

    @Test
    fun streaks_noRides() {
        assertEquals(RidingStreaks(), RideStatsCalculator.weeklyStreaks(emptyList(), IST, LocalDate(2027, 1, 1)))
    }

    @Test
    fun streaks_currentIncludesThisWeek() {
        val rides = listOf(
            ride(2026, 12, 14), // week of 14 Dec
            ride(2026, 12, 23), // week of 21 Dec
            ride(2026, 12, 29)  // this week (28 Dec)
        )
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 1))
        assertEquals(3, s.currentWeeks)
        assertEquals(3, s.bestWeeks)
        assertTrue(s.rodeThisWeek)
    }

    @Test
    fun streaks_currentStaysAliveUntilThisWeekEnds() {
        val rides = listOf(ride(2026, 12, 14), ride(2026, 12, 21))
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 1))
        assertEquals(2, s.currentWeeks)
        assertFalse(s.rodeThisWeek)
    }

    @Test
    fun streaks_brokenWhenLastWeekMissed() {
        val rides = listOf(ride(2026, 12, 7), ride(2026, 12, 14))
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 1))
        assertEquals(0, s.currentWeeks)
        assertEquals(2, s.bestWeeks)
    }

    @Test
    fun streaks_bestIsLongestRunAnywhere() {
        val rides = listOf(
            // five weeks in a row in March 2026 (Mondays 2, 9, 16, 23, 30)
            ride(2026, 3, 2), ride(2026, 3, 11), ride(2026, 3, 22), ride(2026, 3, 23), ride(2026, 4, 5),
            // gap, then two weeks
            ride(2026, 12, 22), ride(2026, 12, 28)
        )
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 1))
        assertEquals(5, s.bestWeeks)
        assertEquals(2, s.currentWeeks)
    }

    @Test
    fun streaks_severalRidesInOneWeekCountOnce() {
        val rides = listOf(ride(2026, 12, 28), ride(2026, 12, 29), ride(2026, 12, 30))
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 1))
        assertEquals(1, s.bestWeeks)
        assertEquals(1, s.currentWeeks)
    }

    @Test
    fun streaks_acrossYearBoundary() {
        val rides = listOf(ride(2026, 12, 27), ride(2027, 1, 3), ride(2027, 1, 4))
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 6))
        assertEquals(3, s.currentWeeks)
    }

    @Test
    fun streaks_futureRidesIgnored() {
        val rides = listOf(ride(2026, 12, 28), ride(2027, 2, 1))
        val s = RideStatsCalculator.weeklyStreaks(rides, IST, LocalDate(2027, 1, 1))
        assertEquals(1, s.currentWeeks)
        assertEquals(1, s.bestWeeks)
    }

    @Test
    fun streaks_weekUsesLocalTimeZone() {
        // Sunday 21:00 UTC is Monday 02:30 IST, so in India these two rides are in consecutive weeks.
        val a = ride(2026, 12, 21, hour = 9)
        val b = ride(2026, 12, 27, hour = 21, timeZone = kotlinx.datetime.TimeZone.UTC)
        assertEquals(2, RideStatsCalculator.weeklyStreaks(listOf(a, b), IST, LocalDate(2027, 1, 1)).bestWeeks)
        assertEquals(1, RideStatsCalculator.weeklyStreaks(listOf(a, b), kotlinx.datetime.TimeZone.UTC, LocalDate(2027, 1, 1)).bestWeeks)
    }

    @Test
    fun longestDailyRun_countsConsecutiveDays() {
        val rides = listOf(
            ride(2026, 12, 30), ride(2026, 12, 31), ride(2027, 1, 1), ride(2027, 1, 1, hour = 18),
            ride(2027, 1, 3)
        )
        assertEquals(3, RideStatsCalculator.longestDailyRun(rides, IST))
        assertEquals(0, RideStatsCalculator.longestDailyRun(emptyList(), IST))
    }

    // ---- Per bike ----

    @Test
    fun perBike_groupsAndSortsByDistance() {
        val rides = listOf(
            ride(2026, 1, 1, km = 10.0, bikeId = 1),
            ride(2026, 1, 2, km = 50.0, bikeId = 2),
            ride(2026, 1, 3, km = 15.0, bikeId = 1),
            ride(2026, 1, 4, km = 5.0, bikeId = null)
        )
        val result = RideStatsCalculator.perBike(rides)
        assertEquals(listOf(2L, 1L, null), result.map { it.bikeId })
        assertEquals(2, result[1].rideCount)
        assertNear(25_000.0, result[1].distanceMeters)
        assertEquals(80 * 60_000L, result[1].movingTimeMs)
    }
}
