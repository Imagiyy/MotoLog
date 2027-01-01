package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.max

/**
 * The summary columns of one finished ride: everything stats and achievements need,
 * without the ride's GPS points.
 */
data class RideSummary(
    val id: Long,
    val bikeId: Long? = null,
    val startEpochMs: Long,
    /** Epoch millis when the ride ended; 0 when unknown. */
    val endEpochMs: Long = 0L,
    val elapsedTimeMs: Long = 0L,
    val distanceMeters: Double = 0.0,
    val movingTimeMs: Long = 0L,
    val maxSpeedMps: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val maxLeanLeftDeg: Float = 0f,
    val maxLeanRightDeg: Float = 0f
) {
    /** Deepest lean either way, in degrees (0 when the ride had no lean data). */
    val deepestLeanDeg: Float get() = max(maxLeanLeftDeg, maxLeanRightDeg)

    /** Average speed while moving, in m/s. */
    val avgMovingSpeedMps: Double
        get() = if (movingTimeMs > 0L) distanceMeters / (movingTimeMs / 1000.0) else 0.0

    /** End time, falling back to start + elapsed time for rides without a stored end. */
    val effectiveEndEpochMs: Long
        get() = if (endEpochMs > 0L) endEpochMs else startEpochMs + elapsedTimeMs

    fun startDateTime(timeZone: TimeZone): LocalDateTime =
        Instant.fromEpochMilliseconds(startEpochMs).toLocalDateTime(timeZone)

    fun startDate(timeZone: TimeZone): LocalDate = startDateTime(timeZone).date

    fun endDateTime(timeZone: TimeZone): LocalDateTime =
        Instant.fromEpochMilliseconds(effectiveEndEpochMs).toLocalDateTime(timeZone)
}

/** Rides in the order they happened; ties broken by id so results are stable. */
internal fun List<RideSummary>.chronological(): List<RideSummary> =
    sortedWith(compareBy<RideSummary> { it.startEpochMs }.thenBy { it.id })
