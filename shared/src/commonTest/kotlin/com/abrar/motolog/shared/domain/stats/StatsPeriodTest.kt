package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatsPeriodTest {

    @Test
    fun week_startsOnMonday() {
        // 1 Jan 2027 is a Friday.
        val week = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        assertEquals(LocalDate(2026, 12, 28), week.start)
        assertEquals(LocalDate(2027, 1, 4), week.endExclusive)
    }

    @Test
    fun week_mondayAndSundayBelongToSameWeek() {
        val monday = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2026, 6, 1))
        val sunday = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2026, 6, 7))
        assertEquals(monday, sunday)
        assertEquals(LocalDate(2026, 6, 1), monday.start)
    }

    @Test
    fun week_previousAndNext() {
        val week = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        assertEquals(LocalDate(2026, 12, 21), week.previous().start)
        assertEquals(LocalDate(2027, 1, 4), week.next().start)
        assertEquals(week, week.next().previous())
    }

    @Test
    fun week_bucketsAreSevenDays() {
        val buckets = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1)).buckets()
        assertEquals(7, buckets.size)
        assertEquals(LocalDate(2026, 12, 28), buckets.first().start)
        assertEquals(LocalDate(2027, 1, 3), buckets.last().start)
        assertEquals(LocalDate(2027, 1, 4), buckets.last().endExclusive)
    }

    @Test
    fun month_bounds() {
        val feb = StatsPeriod.containing(StatsPeriodType.MONTH, LocalDate(2028, 2, 15))
        assertEquals(LocalDate(2028, 2, 1), feb.start)
        assertEquals(LocalDate(2028, 3, 1), feb.endExclusive)
        assertEquals(LocalDate(2028, 1, 1), feb.previous().start)
        assertEquals(LocalDate(2028, 3, 1), feb.next().start)
    }

    @Test
    fun month_previousFromJanuaryWrapsYear() {
        val jan = StatsPeriod.containing(StatsPeriodType.MONTH, LocalDate(2027, 1, 20))
        assertEquals(LocalDate(2026, 12, 1), jan.previous().start)
        assertEquals(LocalDate(2027, 1, 1), jan.previous().endExclusive)
    }

    @Test
    fun month_bucketsAreMondayWeeksClippedToMonth() {
        // January 2027 starts on a Friday and ends on a Sunday.
        val buckets = StatsPeriod.containing(StatsPeriodType.MONTH, LocalDate(2027, 1, 1)).buckets()
        assertEquals(
            listOf(
                DateRange(LocalDate(2027, 1, 1), LocalDate(2027, 1, 4)),
                DateRange(LocalDate(2027, 1, 4), LocalDate(2027, 1, 11)),
                DateRange(LocalDate(2027, 1, 11), LocalDate(2027, 1, 18)),
                DateRange(LocalDate(2027, 1, 18), LocalDate(2027, 1, 25)),
                DateRange(LocalDate(2027, 1, 25), LocalDate(2027, 2, 1))
            ),
            buckets
        )
    }

    @Test
    fun month_startingOnMondayWithFourFullWeeks() {
        // February 2027 starts on a Monday and has 28 days.
        val buckets = StatsPeriod.containing(StatsPeriodType.MONTH, LocalDate(2027, 2, 10)).buckets()
        assertEquals(4, buckets.size)
        assertEquals(LocalDate(2027, 2, 1), buckets.first().start)
        assertEquals(LocalDate(2027, 3, 1), buckets.last().endExclusive)
    }

    @Test
    fun month_endingEarlyInWeekHasShortLastBucket() {
        // June 2026: Monday 1st to Tuesday 30th.
        val buckets = StatsPeriod.containing(StatsPeriodType.MONTH, LocalDate(2026, 6, 30)).buckets()
        assertEquals(5, buckets.size)
        assertEquals(DateRange(LocalDate(2026, 6, 29), LocalDate(2026, 7, 1)), buckets.last())
    }

    @Test
    fun year_bucketsAreTwelveMonths() {
        val year = StatsPeriod.containing(StatsPeriodType.YEAR, LocalDate(2026, 7, 4))
        assertEquals(LocalDate(2026, 1, 1), year.start)
        assertEquals(LocalDate(2027, 1, 1), year.endExclusive)
        val buckets = year.buckets()
        assertEquals(12, buckets.size)
        assertEquals(DateRange(LocalDate(2026, 2, 1), LocalDate(2026, 3, 1)), buckets[1])
        assertEquals(LocalDate(2025, 1, 1), year.previous().start)
    }

    @Test
    fun allTime_bucketsAreYearsFromFirstRide() {
        val period = StatsPeriod.allTime(firstRideDate = LocalDate(2024, 11, 3), today = LocalDate(2027, 1, 1))
        val buckets = period.buckets()
        assertEquals(listOf(2024, 2025, 2026, 2027), buckets.map { it.start.year })
        assertTrue(period.contains(LocalDate(1999, 1, 1)))
        assertEquals(period, period.previous())
        assertEquals(period, period.next())
    }

    @Test
    fun allTime_withoutRidesIsThisYear() {
        val period = StatsPeriod.allTime(firstRideDate = null, today = LocalDate(2027, 1, 1))
        assertEquals(1, period.buckets().size)
    }

    @Test
    fun contains_isHalfOpen() {
        val week = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        assertTrue(week.contains(LocalDate(2026, 12, 28)))
        assertTrue(week.contains(LocalDate(2027, 1, 3)))
        assertFalse(week.contains(LocalDate(2027, 1, 4)))
        assertFalse(week.contains(LocalDate(2026, 12, 27)))
    }

    @Test
    fun rideBucketedByLocalDateNotUtc() {
        // 20:00 UTC on Sunday 3 Jan is 01:30 on Monday 4 Jan in India: next week there.
        val utcEvening = ride(2027, 1, 3, hour = 20, timeZone = TimeZone.UTC)
        val thisWeek = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        assertEquals(0, RideStatsCalculator.ridesIn(listOf(utcEvening), thisWeek, IST).size)
        assertEquals(1, RideStatsCalculator.ridesIn(listOf(utcEvening), thisWeek, TimeZone.UTC).size)
        assertEquals(1, RideStatsCalculator.ridesIn(listOf(utcEvening), thisWeek.next(), IST).size)
    }

    @Test
    fun rideBucketedByStartDateEvenIfItEndsNextDay() {
        val lateRide = ride(2027, 1, 3, hour = 23, minutes = 120)
        val week = StatsPeriod.containing(StatsPeriodType.WEEK, LocalDate(2027, 1, 1))
        val buckets = RideStatsCalculator.distanceBuckets(listOf(lateRide), week, IST)
        assertEquals(20_000.0, buckets.last().distanceMeters)
    }
}
