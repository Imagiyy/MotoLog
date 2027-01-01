package com.abrar.motolog.widget

import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Everything the home-screen widget shows, already turned into text. Built by [WidgetFormatter]
 * so the wording can be unit-tested without Glance or a device.
 */
sealed interface WidgetModel {

    data class Idle(
        /** This week's distance, e.g. "128.4 km". */
        val weekDistance: String,
        /** e.g. "This week · 3 rides". */
        val weekSummary: String,
        /** Name of the most recent finished ride, or null when there are none. */
        val lastRideName: String?,
        /** e.g. "Yesterday · 42.3 km", or null when there are no rides. */
        val lastRideDetail: String?
    ) : WidgetModel

    data class Recording(
        /** "Recording", "Paused" or "Waiting for GPS". */
        val status: String,
        val distance: String,
        val movingTime: String,
        /** Current speed ("45 km/h") or "Paused". */
        val speed: String,
        val isPaused: Boolean,
        /** Only a manual pause is undone with Resume; an auto-pause ends by itself when riding on. */
        val isManuallyPaused: Boolean,
        /** False while waiting for the first GPS fix: there is nothing to pause yet. */
        val canPause: Boolean
    ) : WidgetModel
}

/** The numbers behind the idle view, read from the ride database. */
data class WidgetRideSummary(
    val weekDistanceMeters: Double,
    val weekRideCount: Int,
    val lastRide: LastRide?
) {
    data class LastRide(val name: String, val startTime: Long, val distanceMeters: Double)

    companion object {
        val EMPTY = WidgetRideSummary(0.0, 0, null)
    }
}

/** A finished ride as far as the week total cares. */
data class WeekRide(val startTime: Long, val distanceMeters: Double)

data class WeekTotals(val distanceMeters: Double, val rideCount: Int)

object WeekMath {

    /**
     * Epoch millis of the start of the current week (midnight on the locale's first day of the
     * week, Monday in most of the world, Sunday in the US).
     */
    fun startOfWeekMillis(nowMillis: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): Long {
        val firstDay = WeekFields.of(locale).firstDayOfWeek
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(firstDay))
        return weekStart.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /** Sums rides that started at or after [weekStartMillis] and not in the future. */
    fun totals(rides: List<WeekRide>, weekStartMillis: Long, nowMillis: Long): WeekTotals {
        val inWeek = rides.filter { it.startTime in weekStartMillis..nowMillis }
        return WeekTotals(
            distanceMeters = inWeek.sumOf { it.distanceMeters.takeIf { d -> d.isFinite() && d > 0 } ?: 0.0 },
            rideCount = inWeek.size
        )
    }
}

object WidgetFormatter {

    private const val METERS_PER_MILE = 1609.344
    private const val KMH_PER_MPH = 1.609344

    fun idle(
        summary: WidgetRideSummary,
        metric: Boolean,
        nowMillis: Long,
        zone: ZoneId,
        locale: Locale = Locale.getDefault()
    ): WidgetModel.Idle {
        val rides = summary.weekRideCount
        val ridesText = when (rides) {
            0 -> "No rides"
            1 -> "1 ride"
            else -> "$rides rides"
        }
        val last = summary.lastRide
        return WidgetModel.Idle(
            weekDistance = distance(summary.weekDistanceMeters, metric),
            weekSummary = "This week · $ridesText",
            lastRideName = last?.let { it.name.trim().ifEmpty { "Ride" } },
            lastRideDetail = last?.let {
                "${relativeDay(it.startTime, nowMillis, zone, locale)} · ${distance(it.distanceMeters, metric)}"
            }
        )
    }

    /** Returns null for states the widget shows as idle (Idle, Stopped). */
    fun recording(state: TrackingSessionState, metric: Boolean): WidgetModel.Recording? = when (state) {
        is TrackingSessionState.WaitingForGps -> WidgetModel.Recording(
            status = "Waiting for GPS",
            distance = distance(0.0, metric),
            movingTime = duration(0L),
            speed = speed(0.0, metric),
            isPaused = false,
            isManuallyPaused = false,
            canPause = false
        )
        is TrackingSessionState.Tracking -> {
            val paused = state.isPaused || state.pauseState.isPaused
            val manual = state.pauseState == PauseState.MANUALLY_PAUSED ||
                (state.isPaused && state.pauseState != PauseState.AUTO_PAUSED)
            WidgetModel.Recording(
                status = when {
                    manual -> "Paused"
                    paused -> "Auto-paused"
                    else -> "Recording"
                },
                distance = distance(state.stats.totalDistanceMeters, metric),
                movingTime = duration(state.stats.movingTimeMs),
                speed = if (paused) "Paused" else speed(state.stats.currentSpeedKmh, metric),
                isPaused = paused,
                isManuallyPaused = manual,
                canPause = true
            )
        }
        TrackingSessionState.Idle, is TrackingSessionState.Stopped -> null
    }

    /** "42.3 km" or "26.3 mi", one decimal. */
    fun distance(meters: Double, metric: Boolean): String {
        val safe = if (meters.isFinite() && meters > 0) meters else 0.0
        return if (metric) {
            String.format(Locale.US, "%.1f km", safe / 1000.0)
        } else {
            String.format(Locale.US, "%.1f mi", safe / METERS_PER_MILE)
        }
    }

    /** "45 km/h" or "28 mph", whole numbers. */
    fun speed(kmh: Double, metric: Boolean): String {
        val safe = if (kmh.isFinite() && kmh > 0) kmh else 0.0
        return if (metric) {
            String.format(Locale.US, "%.0f km/h", safe)
        } else {
            String.format(Locale.US, "%.0f mph", safe / KMH_PER_MPH)
        }
    }

    /** "1 h 24 min" or "24 min". The widget refreshes every ~20 s, so seconds would only jump. */
    fun duration(ms: Long): String {
        val totalMinutes = (ms.coerceAtLeast(0L) / 60_000L)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "$hours h $minutes min" else "$minutes min"
    }

    /** "Today", "Yesterday", a weekday for the last week, then a date ("Mar 4", or "Mar 4, 2025"). */
    fun relativeDay(epochMillis: Long, nowMillis: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val day: LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val daysAgo = today.toEpochDay() - day.toEpochDay()
        return when {
            daysAgo == 0L -> "Today"
            daysAgo == 1L -> "Yesterday"
            daysAgo in 2L..6L -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            day.year == today.year -> DateTimeFormatter.ofPattern("MMM d", locale).format(day)
            else -> DateTimeFormatter.ofPattern("MMM d, yyyy", locale).format(day)
        }
    }
}
