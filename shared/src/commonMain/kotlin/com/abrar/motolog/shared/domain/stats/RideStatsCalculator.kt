package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Totals for a set of rides. */
data class PeriodTotals(
    val rideCount: Int = 0,
    val distanceMeters: Double = 0.0,
    val movingTimeMs: Long = 0L,
    /** Total distance over total moving time, in m/s. */
    val avgMovingSpeedMps: Double = 0.0,
    val topSpeedMps: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val deepestLeanDeg: Float = 0f
)

/** One chart bar: the distance ridden in [range]. */
data class DistanceBucket(
    val range: DateRange,
    val distanceMeters: Double,
    val rideCount: Int
)

/** A record and the ride that holds it. */
data class RideRecord(
    val rideId: Long,
    val startEpochMs: Long,
    /** Metres, milliseconds, m/s or degrees depending on the record. */
    val value: Double
)

data class RideRecords(
    val longestRide: RideRecord? = null,
    val topSpeed: RideRecord? = null,
    val longestMovingTime: RideRecord? = null,
    /** Highest moving average among rides longer than [RideStatsCalculator.MIN_AVG_SPEED_RECORD_METERS]. */
    val highestAvgSpeed: RideRecord? = null,
    val deepestLean: RideRecord? = null
) {
    val isEmpty: Boolean
        get() = longestRide == null && topSpeed == null && longestMovingTime == null &&
            highestAvgSpeed == null && deepestLean == null
}

/**
 * Weekly riding streaks: consecutive Monday-start calendar weeks with at least one ride.
 * The current streak is still alive while this week has no ride yet, as long as last week had one.
 */
data class RidingStreaks(
    val currentWeeks: Int = 0,
    val bestWeeks: Int = 0,
    val rodeThisWeek: Boolean = false
)

data class BikeTotals(
    /** Null for rides with no bike assigned. */
    val bikeId: Long?,
    val rideCount: Int,
    val distanceMeters: Double,
    val movingTimeMs: Long
)

/**
 * Pure calculations for the Stats screen. Every function that depends on calendar dates takes
 * the rider's [TimeZone] so results are deterministic in tests.
 */
object RideStatsCalculator {

    /** Rides shorter than this are left out of the highest-average-speed record. */
    const val MIN_AVG_SPEED_RECORD_METERS = 10_000.0

    fun ridesIn(rides: List<RideSummary>, period: StatsPeriod, timeZone: TimeZone): List<RideSummary> =
        if (period.type == StatsPeriodType.ALL_TIME) rides
        else rides.filter { period.contains(it.startDate(timeZone)) }

    fun totals(rides: List<RideSummary>): PeriodTotals {
        if (rides.isEmpty()) return PeriodTotals()
        val distance = rides.sumOf { it.distanceMeters }
        val moving = rides.sumOf { it.movingTimeMs }
        return PeriodTotals(
            rideCount = rides.size,
            distanceMeters = distance,
            movingTimeMs = moving,
            avgMovingSpeedMps = if (moving > 0L) distance / (moving / 1000.0) else 0.0,
            topSpeedMps = rides.maxOf { it.maxSpeedMps },
            elevationGainMeters = rides.sumOf { it.elevationGainMeters },
            deepestLeanDeg = rides.maxOf { it.deepestLeanDeg }
        )
    }

    /** Distance per bucket of [period] (see [StatsPeriod.buckets]); a ride counts on its start date. */
    fun distanceBuckets(rides: List<RideSummary>, period: StatsPeriod, timeZone: TimeZone): List<DistanceBucket> {
        val buckets = period.buckets()
        if (buckets.isEmpty()) return emptyList()
        val distances = DoubleArray(buckets.size)
        val counts = IntArray(buckets.size)
        for (ride in rides) {
            val date = ride.startDate(timeZone)
            val index = bucketIndex(buckets, date)
            if (index >= 0) {
                distances[index] += ride.distanceMeters
                counts[index]++
            }
        }
        return buckets.mapIndexed { i, range -> DistanceBucket(range, distances[i], counts[i]) }
    }

    private fun bucketIndex(buckets: List<DateRange>, date: LocalDate): Int {
        // Buckets are sorted and contiguous, so a binary search finds the right one.
        var lo = 0
        var hi = buckets.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val range = buckets[mid]
            when {
                date < range.start -> hi = mid - 1
                date >= range.endExclusive -> lo = mid + 1
                else -> return mid
            }
        }
        return -1
    }

    /** Records across [rides]. On a tie the earlier ride keeps the record. */
    fun records(rides: List<RideSummary>): RideRecords {
        val ordered = rides.chronological()
        return RideRecords(
            longestRide = bestOf(ordered) { it.distanceMeters },
            topSpeed = bestOf(ordered) { it.maxSpeedMps },
            longestMovingTime = bestOf(ordered) { it.movingTimeMs.toDouble() },
            highestAvgSpeed = bestOf(ordered.filter { it.distanceMeters > MIN_AVG_SPEED_RECORD_METERS }) {
                it.avgMovingSpeedMps
            },
            deepestLean = bestOf(ordered) { it.deepestLeanDeg.toDouble() }
        )
    }

    private inline fun bestOf(ordered: List<RideSummary>, value: (RideSummary) -> Double): RideRecord? {
        var best: RideSummary? = null
        var bestValue = 0.0
        for (ride in ordered) {
            val v = value(ride)
            if (v > bestValue) {
                best = ride
                bestValue = v
            }
        }
        return best?.let { RideRecord(it.id, it.startEpochMs, bestValue) }
    }

    fun weeklyStreaks(rides: List<RideSummary>, timeZone: TimeZone, today: LocalDate): RidingStreaks {
        val thisWeek = weekNumber(today)
        val sortedWeeks = rides.asSequence()
            .map { weekNumber(it.startDate(timeZone)) }
            .filter { it <= thisWeek }
            .distinct()
            .sorted()
            .toList()
        if (sortedWeeks.isEmpty()) return RidingStreaks()
        val weeks = sortedWeeks.toHashSet()

        val best = longestRun(sortedWeeks)
        val rodeThisWeek = thisWeek in weeks
        val anchor = when {
            rodeThisWeek -> thisWeek
            (thisWeek - 1) in weeks -> thisWeek - 1
            else -> null
        }
        var current = 0
        if (anchor != null) {
            var w = anchor
            while (w in weeks) {
                current++
                w--
            }
        }
        return RidingStreaks(currentWeeks = current, bestWeeks = best, rodeThisWeek = rodeThisWeek)
    }

    /** Longest run of consecutive days with at least one ride. */
    fun longestDailyRun(rides: List<RideSummary>, timeZone: TimeZone): Int =
        longestRun(rides.map { it.startDate(timeZone).toEpochDays().toLong() }.distinct().sorted())

    /** Per-bike totals, largest distance first; rides with no bike are grouped under a null id. */
    fun perBike(rides: List<RideSummary>): List<BikeTotals> =
        rides.groupBy { it.bikeId }
            .map { (bikeId, list) ->
                BikeTotals(
                    bikeId = bikeId,
                    rideCount = list.size,
                    distanceMeters = list.sumOf { it.distanceMeters },
                    movingTimeMs = list.sumOf { it.movingTimeMs }
                )
            }
            .sortedWith(compareByDescending<BikeTotals> { it.distanceMeters }.thenBy { it.bikeId ?: Long.MAX_VALUE })

    /** Consecutive-week index: Monday-start weeks counted from the epoch. */
    internal fun weekNumber(date: LocalDate): Long =
        StatsPeriod.weekStartOf(date).toEpochDays().toLong().floorDiv(7L)

    /** Longest run of consecutive values in a sorted list without duplicates. */
    private fun longestRun(sorted: List<Long>): Int {
        var best = 0
        var run = 0
        var previous: Long? = null
        for (value in sorted) {
            run = if (previous != null && value == previous + 1) run + 1 else 1
            if (run > best) best = run
            previous = value
        }
        return best
    }
}
