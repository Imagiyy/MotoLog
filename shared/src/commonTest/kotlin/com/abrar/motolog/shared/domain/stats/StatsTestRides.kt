package com.abrar.motolog.shared.domain.stats

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** India: UTC+5:30 with no daylight saving, so local times in tests are unambiguous. */
internal val IST: TimeZone = TimeZone.of("Asia/Kolkata")

internal fun localMs(
    year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0,
    timeZone: TimeZone = IST
): Long = LocalDateTime(year, month, day, hour, minute).toInstant(timeZone).toEpochMilliseconds()

private var nextId = 1L

/** A ride that starts at the given local time (IST by default) and lasts [minutes]. */
internal fun ride(
    year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0,
    km: Double = 20.0,
    minutes: Int = 40,
    id: Long = nextId++,
    bikeId: Long? = null,
    maxSpeedKmh: Double = 80.0,
    elevationGain: Double = 0.0,
    leanLeft: Float = 0f,
    leanRight: Float = 0f,
    timeZone: TimeZone = IST
): RideSummary {
    val start = localMs(year, month, day, hour, minute, timeZone)
    val durationMs = minutes * 60_000L
    return RideSummary(
        id = id,
        bikeId = bikeId,
        startEpochMs = start,
        endEpochMs = start + durationMs,
        elapsedTimeMs = durationMs,
        distanceMeters = km * 1000.0,
        movingTimeMs = durationMs,
        maxSpeedMps = maxSpeedKmh / 3.6,
        elevationGainMeters = elevationGain,
        maxLeanLeftDeg = leanLeft,
        maxLeanRightDeg = leanRight
    )
}
