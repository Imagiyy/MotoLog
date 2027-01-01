package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator.STAGE_1_DAY
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator.STAGE_30_DAYS
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator.STAGE_7_DAYS
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator.STAGE_EXPIRY_DAY
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator.STAGE_NONE
import com.abrar.motolog.shared.domain.model.DocumentType
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentExpiryCalculatorTest {

    private fun day(y: Int, m: Int, d: Int): Long = LocalDate(y, m, d).toEpochDays().toLong()

    private val today = day(2027, 1, 1)

    // ---------- Status text ----------

    @Test
    fun noExpiryDate() {
        val s = DocumentExpiryCalculator.status(null, today)
        assertEquals(DocumentExpiryState.NO_EXPIRY, s.state)
        assertNull(s.daysLeft)
        assertEquals("No expiry date", s.text)
    }

    @Test
    fun farAwayExpiryShowsDate() {
        val s = DocumentExpiryCalculator.status(day(2027, 3, 12), today)
        assertEquals(DocumentExpiryState.VALID, s.state)
        assertEquals("Valid till 12 Mar 2027", s.text)
    }

    @Test
    fun withinThirtyDaysShowsCountdownInWarningState() {
        val s = DocumentExpiryCalculator.status(today + 12, today)
        assertEquals(DocumentExpiryState.EXPIRING_SOON, s.state)
        assertEquals(12L, s.daysLeft)
        assertEquals("Expires in 12 days", s.text)

        assertEquals("Expires in 30 days", DocumentExpiryCalculator.status(today + 30, today).text)
        assertEquals(DocumentExpiryState.VALID, DocumentExpiryCalculator.status(today + 31, today).state)
    }

    @Test
    fun tomorrowTodayAndExpired() {
        assertEquals("Expires tomorrow", DocumentExpiryCalculator.status(today + 1, today).text)
        val todayStatus = DocumentExpiryCalculator.status(today, today)
        assertEquals("Expires today", todayStatus.text)
        assertEquals(DocumentExpiryState.EXPIRING_SOON, todayStatus.state)

        val yesterday = DocumentExpiryCalculator.status(today - 1, today)
        assertEquals("Expired yesterday", yesterday.text)
        assertEquals(DocumentExpiryState.EXPIRED, yesterday.state)

        val threeDays = DocumentExpiryCalculator.status(today - 3, today)
        assertEquals("Expired 3 days ago", threeDays.text)
        assertEquals(-3L, threeDays.daysLeft)
    }

    @Test
    fun formatDateAcrossLeapYearAndMonths() {
        assertEquals("29 Feb 2028", DocumentExpiryCalculator.formatDate(day(2028, 2, 29)))
        assertEquals("1 Jan 1970", DocumentExpiryCalculator.formatDate(0))
        assertEquals("31 Dec 2041", DocumentExpiryCalculator.formatDate(day(2041, 12, 31)))
    }

    // ---------- Reminder stages ----------

    @Test
    fun stageBoundaries() {
        assertEquals(STAGE_NONE, DocumentExpiryCalculator.stageFor(31))
        assertEquals(STAGE_30_DAYS, DocumentExpiryCalculator.stageFor(30))
        assertEquals(STAGE_30_DAYS, DocumentExpiryCalculator.stageFor(8))
        assertEquals(STAGE_7_DAYS, DocumentExpiryCalculator.stageFor(7))
        assertEquals(STAGE_7_DAYS, DocumentExpiryCalculator.stageFor(2))
        assertEquals(STAGE_1_DAY, DocumentExpiryCalculator.stageFor(1))
        assertEquals(STAGE_EXPIRY_DAY, DocumentExpiryCalculator.stageFor(0))
        assertEquals(STAGE_EXPIRY_DAY, DocumentExpiryCalculator.stageFor(-5))
    }

    @Test
    fun noExpiryNeverNotifies() {
        val d = DocumentExpiryCalculator.reminderDecision(null, today, STAGE_NONE)
        assertFalse(d.notify)
        assertEquals(STAGE_NONE, d.newStage)
    }

    @Test
    fun farFromExpiryDoesNothing() {
        val d = DocumentExpiryCalculator.reminderDecision(today + 45, today, STAGE_NONE)
        assertFalse(d.notify)
        assertEquals(STAGE_NONE, d.newStage)
    }

    @Test
    fun dailyChecksNotifyOncePerStage() {
        val expiry = today + 40
        var stage = STAGE_NONE
        val notifiedOn = mutableListOf<Long>()
        // Run the daily check every day from 40 days before expiry until 10 days after.
        for (offset in 0..50) {
            val checkDay = today + offset
            val d = DocumentExpiryCalculator.reminderDecision(expiry, checkDay, stage)
            if (d.notify) notifiedOn += expiry - checkDay
            stage = d.newStage
        }
        assertEquals(listOf(30L, 7L, 1L, 0L), notifiedOn)
        assertEquals(STAGE_EXPIRY_DAY, stage)
    }

    @Test
    fun sameDayRepeatDoesNotNotifyTwice() {
        val expiry = today + 7
        val first = DocumentExpiryCalculator.reminderDecision(expiry, today, STAGE_30_DAYS)
        assertTrue(first.notify)
        assertEquals(STAGE_7_DAYS, first.newStage)
        val second = DocumentExpiryCalculator.reminderDecision(expiry, today, first.newStage)
        assertFalse(second.notify)
        assertEquals(STAGE_7_DAYS, second.newStage)
    }

    @Test
    fun missedChecksJumpToLatestStageWithOneNotification() {
        // Phone was off from 30 days out until 5 days out: only the 7-day reminder shows.
        val d = DocumentExpiryCalculator.reminderDecision(today + 5, today, STAGE_NONE)
        assertTrue(d.notify)
        assertEquals(STAGE_7_DAYS, d.newStage)
    }

    @Test
    fun recentlyExpiredAndNeverToldStillNotifies() {
        val d = DocumentExpiryCalculator.reminderDecision(today - 3, today, STAGE_1_DAY)
        assertTrue(d.notify)
        assertEquals(STAGE_EXPIRY_DAY, d.newStage)
    }

    @Test
    fun longExpiredIsRecordedButNotAnnounced() {
        val d = DocumentExpiryCalculator.reminderDecision(today - 200, today, STAGE_NONE)
        assertFalse(d.notify)
        assertEquals(STAGE_EXPIRY_DAY, d.newStage)
        // And it stays quiet afterwards.
        val later = DocumentExpiryCalculator.reminderDecision(today - 200, today + 1, d.newStage)
        assertFalse(later.notify)
    }

    @Test
    fun expiredAfterFinalStageStaysQuiet() {
        val d = DocumentExpiryCalculator.reminderDecision(today - 2, today, STAGE_EXPIRY_DAY)
        assertFalse(d.notify)
        assertEquals(STAGE_EXPIRY_DAY, d.newStage)
    }

    @Test
    fun renewedDocumentStartsOverFromStageNone() {
        // After renewal the stored stage is reset, so the new expiry gets its reminders again.
        val renewedExpiry = today + 365
        assertFalse(DocumentExpiryCalculator.reminderDecision(renewedExpiry, today, STAGE_NONE).notify)
        val monthBefore = DocumentExpiryCalculator.reminderDecision(renewedExpiry, renewedExpiry - 30, STAGE_NONE)
        assertTrue(monthBefore.notify)
        assertEquals(STAGE_30_DAYS, monthBefore.newStage)
    }

    // ---------- Notification wording ----------

    @Test
    fun reminderWording() {
        assertEquals("Insurance expires in 7 days", DocumentExpiryCalculator.reminderTitle("Insurance", today + 7, today))
        assertEquals("PUC expires tomorrow", DocumentExpiryCalculator.reminderTitle("PUC", today + 1, today))
        assertEquals("Licence expires today", DocumentExpiryCalculator.reminderTitle("Licence", today, today))
        assertEquals("RC expired 2 days ago", DocumentExpiryCalculator.reminderTitle("RC", today - 2, today))
        assertEquals(
            "Pulsar · Valid till 8 Jan 2027",
            DocumentExpiryCalculator.reminderText("Pulsar", today + 7, today)
        )
        assertEquals("Expired on 31 Dec 2026", DocumentExpiryCalculator.reminderText(null, today - 1, today))
    }

    @Test
    fun documentTypeLabels() {
        assertEquals("Licence", DocumentType.LICENCE.labelFor(null))
        assertFalse(DocumentType.LICENCE.belongsToBike)
        assertTrue(DocumentType.INSURANCE.belongsToBike)
        assertEquals("Toll tag", DocumentType.OTHER.labelFor("  Toll tag "))
        assertEquals("Other", DocumentType.OTHER.labelFor(" "))
        assertEquals(DocumentType.OTHER, DocumentType.fromName("SOMETHING_NEW"))
        assertEquals(DocumentType.PUC, DocumentType.fromName("PUC"))
    }
}
