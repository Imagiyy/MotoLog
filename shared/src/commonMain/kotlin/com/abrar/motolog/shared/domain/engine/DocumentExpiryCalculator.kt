package com.abrar.motolog.shared.domain.engine

import kotlinx.datetime.LocalDate

/** How a document stands against its expiry date, for colouring and sorting. */
enum class DocumentExpiryState {
    /** No expiry date saved (an RC, for example, is valid for about 15 years). */
    NO_EXPIRY,
    VALID,
    /** Within [DocumentExpiryCalculator.EXPIRING_SOON_DAYS] days of expiry, expiry day included. */
    EXPIRING_SOON,
    EXPIRED
}

data class DocumentExpiryStatus(
    val state: DocumentExpiryState,
    /** Days from today to expiry; negative once expired, null without an expiry date. */
    val daysLeft: Long?,
    /** Plain text such as "Valid till 12 Mar 2027" or "Expired 3 days ago". */
    val text: String
)

/** What the daily reminder check should do for one document. */
data class DocumentReminderDecision(
    /** True when a notification should be shown now. */
    val notify: Boolean,
    /** Stage to store as the document's last reminder stage (unchanged when nothing happened). */
    val newStage: Int
)

/**
 * Expiry status text and reminder stages for rider documents.
 *
 * Dates are whole days since 1970-01-01 (LocalDate epoch days) so there are no time-zone edges:
 * "today" is computed once in the phone's zone by the caller.
 *
 * Reminder stages, in order: [STAGE_NONE], [STAGE_30_DAYS], [STAGE_7_DAYS], [STAGE_1_DAY],
 * [STAGE_EXPIRY_DAY]. A document is notified at most once per stage, and when several stages
 * are due at once (a late check, or a document added close to expiry) only the latest one is
 * shown. When the rider saves a new or changed expiry date, the stored stage is set to
 * [stageFor] today's days left (they have just seen the date), so only later stages notify.
 */
object DocumentExpiryCalculator {
    const val STAGE_NONE = 0
    const val STAGE_30_DAYS = 1
    const val STAGE_7_DAYS = 2
    const val STAGE_1_DAY = 3
    const val STAGE_EXPIRY_DAY = 4

    /** Documents within this many days of expiry show in the warning colour. */
    const val EXPIRING_SOON_DAYS = 30

    /**
     * A document found already expired for longer than this is not announced: the rider has
     * either seen it in the app or added it knowing it had lapsed. Its stage is still recorded.
     */
    const val LATE_EXPIRY_NOTICE_DAYS = 7

    private val MONTHS = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    /** "12 Mar 2027". */
    fun formatDate(epochDay: Long): String {
        val date = LocalDate.fromEpochDays(epochDay.toInt())
        return "${date.dayOfMonth} ${MONTHS[date.monthNumber - 1]} ${date.year}"
    }

    fun status(expiryEpochDay: Long?, todayEpochDay: Long): DocumentExpiryStatus {
        if (expiryEpochDay == null) {
            return DocumentExpiryStatus(DocumentExpiryState.NO_EXPIRY, null, "No expiry date")
        }
        val daysLeft = expiryEpochDay - todayEpochDay
        val state = when {
            daysLeft < 0 -> DocumentExpiryState.EXPIRED
            daysLeft <= EXPIRING_SOON_DAYS -> DocumentExpiryState.EXPIRING_SOON
            else -> DocumentExpiryState.VALID
        }
        val text = when {
            daysLeft > EXPIRING_SOON_DAYS -> "Valid till ${formatDate(expiryEpochDay)}"
            daysLeft > 1 -> "Expires in $daysLeft days"
            daysLeft == 1L -> "Expires tomorrow"
            daysLeft == 0L -> "Expires today"
            daysLeft == -1L -> "Expired yesterday"
            else -> "Expired ${-daysLeft} days ago"
        }
        return DocumentExpiryStatus(state, daysLeft, text)
    }

    /** The latest stage whose moment has arrived for this many days left. */
    fun stageFor(daysLeft: Long): Int = when {
        daysLeft <= 0 -> STAGE_EXPIRY_DAY
        daysLeft <= 1 -> STAGE_1_DAY
        daysLeft <= 7 -> STAGE_7_DAYS
        daysLeft <= 30 -> STAGE_30_DAYS
        else -> STAGE_NONE
    }

    fun reminderDecision(
        expiryEpochDay: Long?,
        todayEpochDay: Long,
        lastNotifiedStage: Int
    ): DocumentReminderDecision {
        if (expiryEpochDay == null) return DocumentReminderDecision(false, lastNotifiedStage)
        val daysLeft = expiryEpochDay - todayEpochDay
        val due = stageFor(daysLeft)
        if (due <= lastNotifiedStage) return DocumentReminderDecision(false, lastNotifiedStage)
        val tooLate = daysLeft < -LATE_EXPIRY_NOTICE_DAYS
        return DocumentReminderDecision(notify = !tooLate, newStage = due)
    }

    /** Notification title, e.g. "Insurance expires in 7 days". */
    fun reminderTitle(label: String, expiryEpochDay: Long, todayEpochDay: Long): String {
        val daysLeft = expiryEpochDay - todayEpochDay
        return when {
            daysLeft > 1 -> "$label expires in $daysLeft days"
            daysLeft == 1L -> "$label expires tomorrow"
            daysLeft == 0L -> "$label expires today"
            daysLeft == -1L -> "$label expired yesterday"
            else -> "$label expired ${-daysLeft} days ago"
        }
    }

    /** Notification body, e.g. "Pulsar 150 · Valid till 12 Mar 2027". */
    fun reminderText(bikeName: String?, expiryEpochDay: Long, todayEpochDay: Long): String {
        val date = formatDate(expiryEpochDay)
        val datePart = if (expiryEpochDay < todayEpochDay) "Expired on $date" else "Valid till $date"
        return if (bikeName.isNullOrBlank()) datePart else "$bikeName · $datePart"
    }
}
