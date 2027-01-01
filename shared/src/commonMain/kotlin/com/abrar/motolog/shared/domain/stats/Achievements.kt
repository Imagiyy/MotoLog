package com.abrar.motolog.shared.domain.stats

import com.abrar.motolog.shared.domain.engine.UnitConverter
import kotlinx.datetime.TimeZone

/** What an achievement measures, which decides how its progress is shown. */
enum class AchievementMetric {
    /** Number of rides. */
    RIDES,
    /** A distance; target and progress are in metres. */
    DISTANCE,
    /** Lean angle in degrees. */
    DEGREES,
    /** Consecutive weeks with a ride. */
    WEEKS,
    /** Consecutive days with a ride. */
    DAYS,
    /** Done or not done. */
    ONCE
}

/** How a [AchievementMetric.DISTANCE] achievement adds up distance. */
enum class DistanceScope { TOTAL, SINGLE_RIDE, CALENDAR_MONTH }

/**
 * The achievements a rider can unlock. Distance thresholds are in the rider's unit
 * (km, or miles with imperial units), so a "1,000 km" goal becomes "1,000 mi" in imperial.
 */
enum class Achievement(
    val metric: AchievementMetric,
    /** Rides, user distance units, degrees, weeks or days; 1 for [AchievementMetric.ONCE]. */
    val threshold: Int,
    val distanceScope: DistanceScope = DistanceScope.TOTAL
) {
    FIRST_RIDE(AchievementMetric.RIDES, 1),
    RIDES_10(AchievementMetric.RIDES, 10),
    RIDES_50(AchievementMetric.RIDES, 50),
    RIDES_100(AchievementMetric.RIDES, 100),
    TOTAL_100(AchievementMetric.DISTANCE, 100),
    TOTAL_500(AchievementMetric.DISTANCE, 500),
    TOTAL_1000(AchievementMetric.DISTANCE, 1_000),
    TOTAL_5000(AchievementMetric.DISTANCE, 5_000),
    TOTAL_10000(AchievementMetric.DISTANCE, 10_000),
    SINGLE_100(AchievementMetric.DISTANCE, 100, DistanceScope.SINGLE_RIDE),
    SINGLE_300(AchievementMetric.DISTANCE, 300, DistanceScope.SINGLE_RIDE),
    SINGLE_500(AchievementMetric.DISTANCE, 500, DistanceScope.SINGLE_RIDE),
    MONTH_1000(AchievementMetric.DISTANCE, 1_000, DistanceScope.CALENDAR_MONTH),
    EARLY_START(AchievementMetric.ONCE, 1),
    NIGHT_RIDE(AchievementMetric.ONCE, 1),
    LEAN_30(AchievementMetric.DEGREES, 30),
    LEAN_40(AchievementMetric.DEGREES, 40),
    STREAK_4_WEEKS(AchievementMetric.WEEKS, 4),
    STREAK_12_WEEKS(AchievementMetric.WEEKS, 12),
    SEVEN_DAYS(AchievementMetric.DAYS, 7);

    fun title(isMetric: Boolean): String {
        val unit = UnitConverter.distanceUnit(isMetric)
        val n = groupThousands(threshold)
        return when (this) {
            FIRST_RIDE -> "First ride"
            RIDES_10, RIDES_50, RIDES_100 -> "$n rides"
            TOTAL_100, TOTAL_500, TOTAL_1000, TOTAL_5000, TOTAL_10000 -> "$n $unit in total"
            SINGLE_100, SINGLE_300, SINGLE_500 -> "$n $unit in one ride"
            MONTH_1000 -> "$n $unit in a month"
            EARLY_START -> "Early start"
            NIGHT_RIDE -> "Night ride"
            LEAN_30, LEAN_40 -> "$n° lean"
            STREAK_4_WEEKS, STREAK_12_WEEKS -> "$n-week streak"
            SEVEN_DAYS -> "Every day for a week"
        }
    }

    fun description(isMetric: Boolean): String {
        val unit = UnitConverter.distanceUnit(isMetric)
        val n = groupThousands(threshold)
        return when (this) {
            FIRST_RIDE -> "Record your first ride"
            RIDES_10, RIDES_50, RIDES_100 -> "Finish $n rides"
            TOTAL_100, TOTAL_500, TOTAL_1000, TOTAL_5000, TOTAL_10000 -> "Ride $n $unit across all rides"
            SINGLE_100, SINGLE_300, SINGLE_500 -> "Ride $n $unit in a single ride"
            MONTH_1000 -> "Ride $n $unit in one calendar month"
            EARLY_START -> "Start a ride between 4 and 6 am"
            NIGHT_RIDE -> "Finish a ride after 10 pm"
            LEAN_30, LEAN_40 -> "Hold a $n° lean for a second"
            STREAK_4_WEEKS, STREAK_12_WEEKS -> "Ride at least once a week for $n weeks in a row"
            SEVEN_DAYS -> "Ride on 7 days in a row"
        }
    }

    /** Target in the unit progress is measured in: metres for distance, otherwise [threshold]. */
    fun target(isMetric: Boolean): Double =
        if (metric == AchievementMetric.DISTANCE) UnitConverter.userDistanceToMeters(threshold.toDouble(), isMetric)
        else threshold.toDouble()
}

/** Whether an achievement is unlocked, by which ride, and how close the rider is. */
data class AchievementStatus(
    val achievement: Achievement,
    /** Start time of the ride that first reached the target; null while locked. */
    val unlockedAtEpochMs: Long?,
    val unlockedByRideId: Long?,
    /** Best value so far, in the same unit as [target]. */
    val progress: Double,
    val target: Double
) {
    val isUnlocked: Boolean get() = unlockedByRideId != null

    /** Progress towards the target, 0 to 1. */
    val fraction: Float
        get() = if (target <= 0.0) 0f else (progress / target).coerceIn(0.0, 1.0).toFloat()
}

/**
 * Works out achievements from ride history alone. Rides are replayed in the order they started;
 * an achievement unlocks on the first ride that takes it past its target, and that ride's start
 * time is the unlock date. Nothing is stored, so deleting or importing rides updates the result.
 */
object AchievementEngine {

    /** Early start: the ride starts at or after this hour and before [EARLY_START_END_HOUR]. */
    const val EARLY_START_FROM_HOUR = 4
    const val EARLY_START_END_HOUR = 6

    /** Night ride: the ride ends at or after this hour, or after midnight before [NIGHT_END_BEFORE_HOUR]. */
    const val NIGHT_FROM_HOUR = 22
    const val NIGHT_END_BEFORE_HOUR = 4

    fun evaluate(
        rides: List<RideSummary>,
        timeZone: TimeZone,
        isMetric: Boolean = true
    ): List<AchievementStatus> {
        val all = Achievement.entries
        val targets = all.associateWith { it.target(isMetric) }
        val progress = HashMap<Achievement, Double>()
        val unlockedBy = HashMap<Achievement, RideSummary>()

        var rideCount = 0
        var totalMeters = 0.0
        var bestSingleMeters = 0.0
        var bestMonthMeters = 0.0
        val monthMeters = HashMap<Int, Double>()
        var deepestLean = 0.0
        val weeks = HashSet<Long>()
        var bestWeekRun = 0
        val days = HashSet<Long>()
        var bestDayRun = 0
        var earlyStart = false
        var nightRide = false

        for (ride in rides.chronological()) {
            val start = ride.startDateTime(timeZone)
            rideCount++
            totalMeters += ride.distanceMeters
            bestSingleMeters = maxOf(bestSingleMeters, ride.distanceMeters)

            val monthKey = start.year * 12 + start.monthNumber
            val monthTotal = (monthMeters[monthKey] ?: 0.0) + ride.distanceMeters
            monthMeters[monthKey] = monthTotal
            bestMonthMeters = maxOf(bestMonthMeters, monthTotal)

            deepestLean = maxOf(deepestLean, ride.deepestLeanDeg.toDouble())

            val week = RideStatsCalculator.weekNumber(start.date)
            if (weeks.add(week)) bestWeekRun = maxOf(bestWeekRun, runThrough(weeks, week))
            val day = start.date.toEpochDays().toLong()
            if (days.add(day)) bestDayRun = maxOf(bestDayRun, runThrough(days, day))

            if (start.hour in EARLY_START_FROM_HOUR until EARLY_START_END_HOUR) earlyStart = true
            val endHour = ride.endDateTime(timeZone).hour
            if (ride.effectiveEndEpochMs > ride.startEpochMs &&
                (endHour >= NIGHT_FROM_HOUR || endHour < NIGHT_END_BEFORE_HOUR)
            ) {
                nightRide = true
            }

            for (achievement in all) {
                val value = when (achievement.metric) {
                    AchievementMetric.RIDES -> rideCount.toDouble()
                    AchievementMetric.DISTANCE -> when (achievement.distanceScope) {
                        DistanceScope.TOTAL -> totalMeters
                        DistanceScope.SINGLE_RIDE -> bestSingleMeters
                        DistanceScope.CALENDAR_MONTH -> bestMonthMeters
                    }
                    AchievementMetric.DEGREES -> deepestLean
                    AchievementMetric.WEEKS -> bestWeekRun.toDouble()
                    AchievementMetric.DAYS -> bestDayRun.toDouble()
                    AchievementMetric.ONCE -> when (achievement) {
                        Achievement.EARLY_START -> if (earlyStart) 1.0 else 0.0
                        Achievement.NIGHT_RIDE -> if (nightRide) 1.0 else 0.0
                        else -> 0.0
                    }
                }
                progress[achievement] = value
                if (achievement !in unlockedBy && value >= targets.getValue(achievement)) {
                    unlockedBy[achievement] = ride
                }
            }
        }

        return all.map { achievement ->
            val ride = unlockedBy[achievement]
            AchievementStatus(
                achievement = achievement,
                unlockedAtEpochMs = ride?.startEpochMs,
                unlockedByRideId = ride?.id,
                progress = progress[achievement] ?: 0.0,
                target = targets.getValue(achievement)
            )
        }
    }

    /** Achievements that [rideId] unlocked, in catalogue order. */
    fun unlockedByRide(
        rideId: Long,
        rides: List<RideSummary>,
        timeZone: TimeZone,
        isMetric: Boolean = true
    ): List<AchievementStatus> =
        evaluate(rides, timeZone, isMetric).filter { it.unlockedByRideId == rideId }

    /** Length of the run of consecutive values in [set] that includes [value]. */
    private fun runThrough(set: Set<Long>, value: Long): Int {
        var run = 1
        var v = value - 1
        while (v in set) { run++; v-- }
        v = value + 1
        while (v in set) { run++; v++ }
        return run
    }
}

/** 1000 -> "1,000". Thresholds are small positive integers. */
internal fun groupThousands(value: Int): String {
    val digits = value.toString()
    val out = StringBuilder()
    for ((i, c) in digits.withIndex()) {
        if (i > 0 && (digits.length - i) % 3 == 0) out.append(',')
        out.append(c)
    }
    return out.toString()
}
