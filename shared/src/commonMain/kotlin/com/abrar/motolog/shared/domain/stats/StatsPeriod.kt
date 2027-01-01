package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

enum class StatsPeriodType { WEEK, MONTH, YEAR, ALL_TIME }

/**
 * A calendar period in the rider's local time: `[start, endExclusive)`.
 * Weeks start on Monday. For [StatsPeriodType.ALL_TIME] the bounds span whole years from the
 * first ride to today and only matter for the chart; [contains] accepts every date.
 */
data class StatsPeriod(
    val type: StatsPeriodType,
    val start: LocalDate,
    val endExclusive: LocalDate
) {
    fun contains(date: LocalDate): Boolean =
        type == StatsPeriodType.ALL_TIME || (date >= start && date < endExclusive)

    /** The period before this one; all time has no neighbours and returns itself. */
    fun previous(): StatsPeriod = shift(-1)

    /** The period after this one; all time has no neighbours and returns itself. */
    fun next(): StatsPeriod = shift(1)

    private fun shift(steps: Int): StatsPeriod = when (type) {
        StatsPeriodType.WEEK -> containing(type, start.plus(steps * 7, DateTimeUnit.DAY))
        StatsPeriodType.MONTH -> containing(type, start.plus(steps, DateTimeUnit.MONTH))
        StatsPeriodType.YEAR -> containing(type, start.plus(steps, DateTimeUnit.YEAR))
        StatsPeriodType.ALL_TIME -> this
    }

    /**
     * Chart buckets for this period: days of the week, Monday-start weeks of the month (the
     * first and last clipped to the month), months of the year, or years for all time.
     */
    fun buckets(): List<DateRange> = when (type) {
        StatsPeriodType.WEEK -> (0 until 7).map { i ->
            val day = start.plus(i, DateTimeUnit.DAY)
            DateRange(day, day.plus(1, DateTimeUnit.DAY))
        }
        StatsPeriodType.MONTH -> buildList {
            var weekStart = weekStartOf(start)
            while (weekStart < endExclusive) {
                val weekEnd = weekStart.plus(7, DateTimeUnit.DAY)
                add(DateRange(maxOf(weekStart, start), minOf(weekEnd, endExclusive)))
                weekStart = weekEnd
            }
        }
        StatsPeriodType.YEAR -> (0 until 12).map { i ->
            val month = start.plus(i, DateTimeUnit.MONTH)
            DateRange(month, month.plus(1, DateTimeUnit.MONTH))
        }
        StatsPeriodType.ALL_TIME -> (start.year until endExclusive.year).map { year ->
            DateRange(LocalDate(year, 1, 1), LocalDate(year + 1, 1, 1))
        }
    }

    companion object {
        /** The week, month or year containing [date]. Use [allTime] for all time. */
        fun containing(type: StatsPeriodType, date: LocalDate): StatsPeriod = when (type) {
            StatsPeriodType.WEEK -> {
                val start = weekStartOf(date)
                StatsPeriod(type, start, start.plus(7, DateTimeUnit.DAY))
            }
            StatsPeriodType.MONTH -> {
                val start = LocalDate(date.year, date.month, 1)
                StatsPeriod(type, start, start.plus(DatePeriod(months = 1)))
            }
            StatsPeriodType.YEAR -> StatsPeriod(type, LocalDate(date.year, 1, 1), LocalDate(date.year + 1, 1, 1))
            StatsPeriodType.ALL_TIME -> allTime(firstRideDate = date, today = date)
        }

        /** Whole years from the year of [firstRideDate] (or today, if earlier) through today. */
        fun allTime(firstRideDate: LocalDate?, today: LocalDate): StatsPeriod {
            val firstYear = minOf(firstRideDate?.year ?: today.year, today.year)
            return StatsPeriod(StatsPeriodType.ALL_TIME, LocalDate(firstYear, 1, 1), LocalDate(today.year + 1, 1, 1))
        }

        /** Monday of the week containing [date]. */
        fun weekStartOf(date: LocalDate): LocalDate =
            date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    }
}

/** A run of local dates, `[start, endExclusive)`. */
data class DateRange(val start: LocalDate, val endExclusive: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = date >= start && date < endExclusive
}
