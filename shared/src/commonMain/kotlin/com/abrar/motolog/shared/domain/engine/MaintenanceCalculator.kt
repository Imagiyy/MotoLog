package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.MaintenanceEvaluation
import com.abrar.motolog.shared.domain.model.MaintenanceStatus
import com.abrar.motolog.shared.domain.model.MaintenanceTask
import com.abrar.motolog.shared.domain.util.PlatformFormatter
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure Kotlin calculator evaluating maintenance item due status.
 *
 * Supports distance-only, time-only, or "whichever comes first" dual intervals.
 * Free of Android framework dependencies.
 */
object MaintenanceCalculator {

    /**
     * @param isMetric only affects the human-readable [MaintenanceEvaluation.summary]
     *   (km vs mi); all numeric fields stay in km.
     * @param timeZone day intervals are counted in local calendar days, so a 30-day service
     *   done at 23:00 on the 1st is due on the 31st regardless of the hour.
     */
    fun evaluate(
        item: MaintenanceTask,
        currentOdometerKm: Double,
        currentEpochMs: Long,
        dueSoonKmThreshold: Double = TrackingConstants.DUE_SOON_KM_THRESHOLD,
        dueSoonDaysThreshold: Int = TrackingConstants.DUE_SOON_DAYS_THRESHOLD,
        isMetric: Boolean = true,
        timeZone: TimeZone = TimeZone.currentSystemDefault()
    ): MaintenanceEvaluation {
        val hasKm = item.intervalKm != null && item.intervalKm > 0.0
        val hasDays = item.intervalDays != null && item.intervalDays > 0

        if (!hasKm && !hasDays) {
            return MaintenanceEvaluation(
                item = item,
                status = MaintenanceStatus.OK,
                remainingKm = null,
                remainingDays = null,
                progress = 0f,
                summary = "No interval set"
            )
        }

        var remainingKm: Double? = null
        var kmProgress = 0f
        var isKmOverdue = false
        var isKmDueSoon = false

        if (hasKm) {
            val intervalKm = item.intervalKm
            val distSinceService = (currentOdometerKm - item.lastDoneOdometerKm).coerceAtLeast(0.0)
            val rem = intervalKm - distSinceService
            remainingKm = rem
            kmProgress = (distSinceService / intervalKm).toFloat()
            isKmOverdue = rem <= 0.0
            isKmDueSoon = rem <= dueSoonKmThreshold
        }

        var remainingDays: Int? = null
        var daysProgress = 0f
        var isDaysOverdue = false
        var isDaysDueSoon = false

        if (hasDays) {
            val intervalDays = item.intervalDays
            val daysElapsed = calendarDaysBetween(item.lastDoneDateEpochMs, currentEpochMs, timeZone)
            val rem = intervalDays - daysElapsed
            remainingDays = rem
            daysProgress = (daysElapsed.toFloat() / intervalDays.toFloat())
            isDaysOverdue = rem <= 0
            isDaysDueSoon = rem <= dueSoonDaysThreshold
        }

        val status = when {
            isKmOverdue || isDaysOverdue -> MaintenanceStatus.OVERDUE
            isKmDueSoon || isDaysDueSoon -> MaintenanceStatus.DUE_SOON
            else -> MaintenanceStatus.OK
        }

        val progress = max(kmProgress, daysProgress).coerceAtLeast(0f)

        val summary = buildSummary(
            status = status,
            remainingKm = remainingKm,
            remainingDays = remainingDays,
            isMetric = isMetric,
            dueSoonKmThreshold = dueSoonKmThreshold,
            dueSoonDaysThreshold = dueSoonDaysThreshold
        )

        return MaintenanceEvaluation(
            item = item,
            status = status,
            remainingKm = remainingKm,
            remainingDays = remainingDays,
            progress = progress,
            summary = summary
        )
    }

    /**
     * Determine if a notification should be posted for a maintenance item.
     * Prevents spamming: notifies once per due event, suppressing repeat notifications
     * within [antiSpamDurationMs] (default 7 days) unless marked done and due again.
     */
    fun shouldNotify(
        item: MaintenanceTask,
        status: MaintenanceStatus,
        currentEpochMs: Long,
        antiSpamDurationMs: Long = 7L * 24 * 60 * 60 * 1000 // 7 days
    ): Boolean {
        if (status == MaintenanceStatus.OK) return false
        val lastNotified = item.lastNotifiedDueEpochMs ?: return true
        if (item.lastDoneDateEpochMs > lastNotified) return true
        return (currentEpochMs - lastNotified) >= antiSpamDurationMs
    }

    /**
     * Re-renders [evaluation]'s summary in the user's distance unit. Lets callers that receive
     * evaluations computed elsewhere (e.g. a repository flow) honour the km/mi setting.
     */
    fun summaryFor(
        evaluation: MaintenanceEvaluation,
        isMetric: Boolean,
        dueSoonKmThreshold: Double = TrackingConstants.DUE_SOON_KM_THRESHOLD,
        dueSoonDaysThreshold: Int = TrackingConstants.DUE_SOON_DAYS_THRESHOLD
    ): String {
        val hasKm = evaluation.item.intervalKm != null && evaluation.item.intervalKm > 0.0
        val hasDays = evaluation.item.intervalDays != null && evaluation.item.intervalDays > 0
        if (!hasKm && !hasDays) return evaluation.summary
        return buildSummary(
            status = evaluation.status,
            remainingKm = evaluation.remainingKm,
            remainingDays = evaluation.remainingDays,
            isMetric = isMetric,
            dueSoonKmThreshold = dueSoonKmThreshold,
            dueSoonDaysThreshold = dueSoonDaysThreshold
        )
    }

    /** Whole local calendar days from [fromEpochMs] to [toEpochMs], never negative. */
    internal fun calendarDaysBetween(fromEpochMs: Long, toEpochMs: Long, timeZone: TimeZone): Int {
        if (toEpochMs <= fromEpochMs) return 0
        val from = Instant.fromEpochMilliseconds(fromEpochMs).toLocalDateTime(timeZone).date
        val to = Instant.fromEpochMilliseconds(toEpochMs).toLocalDateTime(timeZone).date
        return from.daysUntil(to).coerceAtLeast(0)
    }

    private fun formatDistance(km: Double, isMetric: Boolean): String =
        "${PlatformFormatter.formatThousands(UnitConverter.kmToUserDistance(km, isMetric))} ${UnitConverter.distanceUnit(isMetric)}"

    private fun days(count: Int): String = if (count == 1) "1 day" else "$count days"

    private fun buildSummary(
        status: MaintenanceStatus,
        remainingKm: Double?,
        remainingDays: Int?,
        isMetric: Boolean,
        dueSoonKmThreshold: Double,
        dueSoonDaysThreshold: Int
    ): String {
        return when (status) {
            MaintenanceStatus.OVERDUE -> {
                val parts = mutableListOf<String>()
                if (remainingKm != null && remainingKm <= 0.0) {
                    parts.add("${formatDistance(abs(remainingKm), isMetric)} overdue")
                }
                if (remainingDays != null && remainingDays < 0) {
                    parts.add("${days(abs(remainingDays))} overdue")
                } else if (remainingDays == 0) {
                    parts.add("due today")
                }
                parts.joinToString(", ").ifEmpty { "Service overdue" }
                    .replaceFirstChar { it.uppercaseChar() }
            }
            MaintenanceStatus.DUE_SOON -> {
                val parts = mutableListOf<String>()
                if (remainingKm != null && remainingKm <= dueSoonKmThreshold) {
                    parts.add("${formatDistance(remainingKm, isMetric)} remaining")
                }
                if (remainingDays != null && remainingDays <= dueSoonDaysThreshold) {
                    parts.add("${days(remainingDays)} remaining")
                }
                if (parts.isEmpty()) "Due soon" else "Due soon: ${parts.joinToString(", ")}"
            }
            MaintenanceStatus.OK -> {
                val parts = mutableListOf<String>()
                if (remainingKm != null) {
                    parts.add("${formatDistance(remainingKm, isMetric)} left")
                }
                if (remainingDays != null) {
                    parts.add("${days(remainingDays)} left")
                }
                parts.joinToString(", ").ifEmpty { "Service up to date" }
            }
        }
    }
}
