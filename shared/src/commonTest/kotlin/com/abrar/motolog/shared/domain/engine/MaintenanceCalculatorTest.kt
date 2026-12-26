package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.MaintenanceStatus
import com.abrar.motolog.shared.domain.model.MaintenanceTask
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MaintenanceCalculatorTest {

    private val oneDayMs = 24L * 60 * 60 * 1000

    @Test
    fun evaluationByKmOnly() {
        val item = MaintenanceTask(
            id = 1,
            bikeId = 1,
            name = "Engine Oil",
            intervalKm = 5_000.0,
            intervalDays = null,
            lastDoneOdometerKm = 10_000.0,
            lastDoneDateEpochMs = 0L
        )

        // 1. Current odo 14_000 -> 1000 km remaining -> OK (> 100 km)
        val okEval = MaintenanceCalculator.evaluate(item, 14_000.0, 0L)
        assertEquals(MaintenanceStatus.OK, okEval.status)
        assertEquals(1000.0, okEval.remainingKm!!, 0.001)

        // 2. Current odo 14_950 -> 50 km remaining -> DUE_SOON (<= 100 km)
        val dueSoonEval = MaintenanceCalculator.evaluate(item, 14_950.0, 0L)
        assertEquals(MaintenanceStatus.DUE_SOON, dueSoonEval.status)
        assertEquals(50.0, dueSoonEval.remainingKm!!, 0.001)

        // 3. Current odo 15_010 -> -10 km remaining -> OVERDUE
        val overdueEval = MaintenanceCalculator.evaluate(item, 15_010.0, 0L)
        assertEquals(MaintenanceStatus.OVERDUE, overdueEval.status)
        assertEquals(-10.0, overdueEval.remainingKm!!, 0.001)
    }

    @Test
    fun evaluationByDaysOnly() {
        val lastDoneMs = 1_000_000_000L
        val item = MaintenanceTask(
            id = 2,
            bikeId = 1,
            name = "Brake Fluid",
            intervalKm = null,
            intervalDays = 365,
            lastDoneOdometerKm = 0.0,
            lastDoneDateEpochMs = lastDoneMs
        )

        // 1. 200 days elapsed -> 165 days remaining -> OK (> 7 days)
        val okEval = MaintenanceCalculator.evaluate(item, 0.0, lastDoneMs + (200 * oneDayMs))
        assertEquals(MaintenanceStatus.OK, okEval.status)
        assertEquals(165, okEval.remainingDays)

        // 2. 360 days elapsed -> 5 days remaining -> DUE_SOON (<= 7 days)
        val dueSoonEval = MaintenanceCalculator.evaluate(item, 0.0, lastDoneMs + (360 * oneDayMs))
        assertEquals(MaintenanceStatus.DUE_SOON, dueSoonEval.status)
        assertEquals(5, dueSoonEval.remainingDays)

        // 3. 370 days elapsed -> -5 days remaining -> OVERDUE
        val overdueEval = MaintenanceCalculator.evaluate(item, 0.0, lastDoneMs + (370 * oneDayMs))
        assertEquals(MaintenanceStatus.OVERDUE, overdueEval.status)
        assertEquals(-5, overdueEval.remainingDays)
    }

    @Test
    fun evaluationByWhicheverComesFirst_kmTriggersFirst() {
        val lastDoneMs = 1_000_000_000L
        val item = MaintenanceTask(
            id = 3,
            bikeId = 1,
            name = "General Service",
            intervalKm = 6_000.0,
            intervalDays = 180,
            lastDoneOdometerKm = 10_000.0,
            lastDoneDateEpochMs = lastDoneMs
        )

        // Only 30 days elapsed (days OK), but km is 15_950 (50 km remaining -> due soon)
        val eval = MaintenanceCalculator.evaluate(item, 15_950.0, lastDoneMs + (30 * oneDayMs))
        assertEquals(MaintenanceStatus.DUE_SOON, eval.status)
        assertEquals(50.0, eval.remainingKm!!, 0.001)
        assertEquals(150, eval.remainingDays)
    }

    @Test
    fun evaluationByWhicheverComesFirst_daysTriggersFirst() {
        val lastDoneMs = 1_000_000_000L
        val item = MaintenanceTask(
            id = 4,
            bikeId = 1,
            name = "General Service",
            intervalKm = 6_000.0,
            intervalDays = 180,
            lastDoneOdometerKm = 10_000.0,
            lastDoneDateEpochMs = lastDoneMs
        )

        // Only 500 km ridden (km OK), but 178 days elapsed (2 days remaining -> due soon)
        val eval = MaintenanceCalculator.evaluate(item, 10_500.0, lastDoneMs + (178 * oneDayMs))
        assertEquals(MaintenanceStatus.DUE_SOON, eval.status)
        assertEquals(5500.0, eval.remainingKm!!, 0.001)
        assertEquals(2, eval.remainingDays)
    }

    @Test
    fun reminderDeduplicationLogic() {
        val now = 2_000_000_000L
        val sixDaysAgo = now - (6 * oneDayMs)
        val eightDaysAgo = now - (8 * oneDayMs)
        val antiSpamDurationMs = 7 * oneDayMs

        val baseItem = MaintenanceTask(
            id = 5,
            bikeId = 1,
            name = "Chain Lube",
            intervalKm = 500.0,
            intervalDays = 30,
            lastDoneOdometerKm = 1000.0,
            lastDoneDateEpochMs = now - (40 * oneDayMs),
            lastNotifiedDueEpochMs = null
        )

        // Case 1: Status is OK -> Never notify
        assertFalse(MaintenanceCalculator.shouldNotify(baseItem, MaintenanceStatus.OK, now, antiSpamDurationMs))

        // Case 2: Never notified -> Should notify for DUE_SOON and OVERDUE
        assertTrue(MaintenanceCalculator.shouldNotify(baseItem, MaintenanceStatus.DUE_SOON, now, antiSpamDurationMs))
        assertTrue(MaintenanceCalculator.shouldNotify(baseItem, MaintenanceStatus.OVERDUE, now, antiSpamDurationMs))

        // Case 3: Notified 6 days ago -> Suppress notification
        val notifiedRecently = baseItem.copy(lastNotifiedDueEpochMs = sixDaysAgo)
        assertFalse(MaintenanceCalculator.shouldNotify(notifiedRecently, MaintenanceStatus.DUE_SOON, now, antiSpamDurationMs))

        // Case 4: Notified 8 days ago -> Notify again (weekly reminder)
        val notifiedLongAgo = baseItem.copy(lastNotifiedDueEpochMs = eightDaysAgo)
        assertTrue(MaintenanceCalculator.shouldNotify(notifiedLongAgo, MaintenanceStatus.DUE_SOON, now, antiSpamDurationMs))

        // Case 5: Serviced after last notification -> Always notify for new due event
        val servicedAfterNotified = baseItem.copy(
            lastNotifiedDueEpochMs = sixDaysAgo,
            lastDoneDateEpochMs = sixDaysAgo + 1000L
        )
        assertTrue(MaintenanceCalculator.shouldNotify(servicedAfterNotified, MaintenanceStatus.OVERDUE, now, antiSpamDurationMs))
    }
}

class MaintenanceCalculatorUnitsAndDatesTest {

    private val oneHourMs = 60L * 60 * 1000
    private val oneDayMs = 24 * oneHourMs

    private fun kmItem(lastDoneKm: Double = 10_000.0) = MaintenanceTask(
        id = 1, bikeId = 1, name = "Oil", intervalKm = 5_000.0, intervalDays = null,
        lastDoneOdometerKm = lastDoneKm, lastDoneDateEpochMs = 0L
    )

    @Test
    fun summaryUsesMilesWhenImperial() {
        // 1,609.344 km left -> exactly 1,000 mi
        val ok = MaintenanceCalculator.evaluate(kmItem(), 10_000.0 + 5_000.0 - 1_609.344, 0L, isMetric = false, timeZone = TimeZone.UTC)
        assertEquals("1,000 mi left", ok.summary)
        assertEquals(1_609.344, ok.remainingKm!!, 0.001) // numeric field stays in km

        val overdue = MaintenanceCalculator.evaluate(kmItem(), 15_000.0 + 160.9344, 0L, isMetric = false, timeZone = TimeZone.UTC)
        assertEquals("100 mi overdue", overdue.summary)

        val metric = MaintenanceCalculator.evaluate(kmItem(), 15_000.0 + 160.9344, 0L, timeZone = TimeZone.UTC)
        assertEquals("161 km overdue", metric.summary)
    }

    @Test
    fun summaryForRerendersRepositoryEvaluationInUserUnits() {
        val eval = MaintenanceCalculator.evaluate(kmItem(), 14_950.0, 0L, timeZone = TimeZone.UTC)
        assertEquals("Due soon: 50 km remaining", eval.summary)
        assertEquals("Due soon: 31 mi remaining", MaintenanceCalculator.summaryFor(eval, isMetric = false))
        assertEquals(eval.summary, MaintenanceCalculator.summaryFor(eval, isMetric = true))
    }

    @Test
    fun customDueSoonThresholdStillProducesASummaryPart() {
        // Before, the summary re-checked the default 100 km threshold, so a 300 km threshold
        // with 250 km left rendered as "Due soon: " with nothing after it.
        val eval = MaintenanceCalculator.evaluate(kmItem(), 14_750.0, 0L, dueSoonKmThreshold = 300.0, timeZone = TimeZone.UTC)
        assertEquals(MaintenanceStatus.DUE_SOON, eval.status)
        assertEquals("Due soon: 250 km remaining", eval.summary)
    }

    @Test
    fun dayIntervalsCountLocalCalendarDaysNotElapsed24HourBlocks() {
        // Done at 23:00 UTC on day 0; checked at 09:00 on day 30 (29 days 10 hours later).
        val doneAt = 1_700_000_000_000L - (1_700_000_000_000L % oneDayMs) + 23 * oneHourMs
        val checkAt = doneAt + 29 * oneDayMs + 10 * oneHourMs
        val item = MaintenanceTask(
            id = 2, bikeId = 1, name = "Chain", intervalKm = null, intervalDays = 30,
            lastDoneOdometerKm = 0.0, lastDoneDateEpochMs = doneAt
        )
        val eval = MaintenanceCalculator.evaluate(item, 0.0, checkAt, timeZone = TimeZone.UTC)
        // 24h blocks gave 29 elapsed -> "1 days remaining"; it is the 30th calendar day: due today.
        assertEquals(0, eval.remainingDays)
        assertEquals(MaintenanceStatus.OVERDUE, eval.status)
        assertEquals("Due today", eval.summary)

        // The same instants in a UTC+6 zone fall on different local dates (05:00 day 1 -> 15:00 day 30).
        val dhaka = MaintenanceCalculator.evaluate(item, 0.0, checkAt, timeZone = TimeZone.of("Asia/Dhaka"))
        assertEquals(1, dhaka.remainingDays)
        assertEquals("Due soon: 1 day remaining", dhaka.summary)
    }

    @Test
    fun calendarDaysNeverNegativeForFutureLastDone() {
        assertEquals(0, MaintenanceCalculator.calendarDaysBetween(10 * oneDayMs, 0L, TimeZone.UTC))
    }
}
