package com.abrar.motolog.ui.stats

import com.abrar.motolog.shared.domain.stats.DateRange
import com.abrar.motolog.shared.domain.stats.StatsPeriod
import com.abrar.motolog.shared.domain.stats.StatsPeriodType
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toJavaLocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Plain-English labels for periods and chart bars. */
internal object StatsLabels {

    fun periodLabel(period: StatsPeriod, today: LocalDate, locale: Locale = Locale.getDefault()): String =
        when (period.type) {
            StatsPeriodType.WEEK -> {
                val thisWeek = StatsPeriod.containing(StatsPeriodType.WEEK, today)
                when (period) {
                    thisWeek -> "This week"
                    thisWeek.previous() -> "Last week"
                    else -> rangeLabel(period.start, period.endExclusive.minus(1, DateTimeUnit.DAY), today, locale)
                }
            }
            StatsPeriodType.MONTH -> period.start.toJavaLocalDate()
                .format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            StatsPeriodType.YEAR -> period.start.year.toString()
            StatsPeriodType.ALL_TIME -> "All time"
        }

    fun barLabels(period: StatsPeriod, range: DateRange, barCount: Int, locale: Locale = Locale.getDefault()): Pair<String, String> {
        val start = range.start.toJavaLocalDate()
        val last = range.endExclusive.minus(1, DateTimeUnit.DAY).toJavaLocalDate()
        return when (period.type) {
            StatsPeriodType.WEEK -> {
                val day = start.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                day to "$day ${start.format(DateTimeFormatter.ofPattern("d MMM", locale))}"
            }
            StatsPeriodType.MONTH -> {
                val month = start.format(DateTimeFormatter.ofPattern("MMM", locale))
                val short = if (start == last) "${start.dayOfMonth}" else "${start.dayOfMonth}–${last.dayOfMonth}"
                short to "$short $month"
            }
            StatsPeriodType.YEAR -> {
                val narrow = start.month.getDisplayName(TextStyle.NARROW, locale)
                narrow to start.month.getDisplayName(TextStyle.FULL, locale)
            }
            StatsPeriodType.ALL_TIME -> {
                val year = start.year.toString()
                (if (barCount > 6) "'${year.takeLast(2)}" else year) to year
            }
        }
    }

    /** "21–27 Dec", "28 Dec – 3 Jan", with the year added when it is not [today]'s year. */
    private fun rangeLabel(first: LocalDate, last: LocalDate, today: LocalDate, locale: Locale): String {
        val a = first.toJavaLocalDate()
        val b = last.toJavaLocalDate()
        val dayMonth = DateTimeFormatter.ofPattern("d MMM", locale)
        val base = if (a.month == b.month && a.year == b.year) {
            "${a.dayOfMonth}–${b.format(dayMonth)}"
        } else {
            "${a.format(dayMonth)} – ${b.format(dayMonth)}"
        }
        return if (b.year != today.year) "$base ${b.year}" else base
    }
}
