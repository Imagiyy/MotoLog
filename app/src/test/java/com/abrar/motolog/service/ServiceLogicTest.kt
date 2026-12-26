package com.abrar.motolog.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtteranceFocusTrackerTest {

    @Test
    fun focusHeldUntilLastQueuedUtteranceFinishes() {
        val t = UtteranceFocusTracker()
        assertTrue("first enqueue requests focus", t.onEnqueue("a", flush = false))
        assertFalse("second enqueue reuses focus", t.onEnqueue("b", flush = false))
        assertFalse("first onDone must not release while b is queued", t.onFinished("a"))
        assertTrue("last onDone releases", t.onFinished("b"))
    }

    @Test
    fun stopAndErrorCallbacksCountAsFinished() {
        val t = UtteranceFocusTracker()
        t.onEnqueue("a", false)
        t.onEnqueue("b", false)
        assertFalse(t.onFinished("a")) // onError
        assertTrue(t.onFinished("b")) // onStop
        assertEquals(0, t.pendingCount())
    }

    @Test
    fun flushDropsQueueAndIgnoresLateCallbacksForFlushedIds() {
        val t = UtteranceFocusTracker()
        t.onEnqueue("a", false)
        t.onEnqueue("b", false)
        assertFalse("focus already held, flush does not re-request", t.onEnqueue("urgent", flush = true))
        // onStop for the flushed utterances arrives after the flush: must not release focus.
        assertFalse(t.onFinished("a"))
        assertFalse(t.onFinished("b"))
        assertTrue(t.onFinished("urgent"))
    }

    @Test
    fun flushOnEmptyQueueRequestsFocus() {
        val t = UtteranceFocusTracker()
        assertTrue(t.onEnqueue("x", flush = true))
    }

    @Test
    fun unknownOrNullIdsAreIgnoredAndStopAllReportsHeldFocus() {
        val t = UtteranceFocusTracker()
        assertFalse(t.onFinished(null))
        assertFalse(t.onFinished("nope"))
        assertFalse(t.onStopAll())
        t.onEnqueue("a", false)
        assertTrue(t.onStopAll())
        assertFalse(t.onFinished("a"))
        assertTrue("after stopAll the next enqueue requests focus again", t.onEnqueue("c", false))
    }
}

class TrackingCommandPolicyTest {

    @Test
    fun actionsMapToCommands() {
        assertEquals(ServiceCommand.STICKY_RESTART, TrackingCommandPolicy.fromAction(null))
        assertEquals(ServiceCommand.START, TrackingCommandPolicy.fromAction(TrackingService.ACTION_START))
        assertEquals(ServiceCommand.CONTINUE_RIDE, TrackingCommandPolicy.fromAction(TrackingService.ACTION_CONTINUE_RIDE))
        assertEquals(ServiceCommand.PAUSE, TrackingCommandPolicy.fromAction(TrackingService.ACTION_PAUSE))
        assertEquals(ServiceCommand.RESUME, TrackingCommandPolicy.fromAction(TrackingService.ACTION_RESUME))
        assertEquals(ServiceCommand.STOP, TrackingCommandPolicy.fromAction(TrackingService.ACTION_STOP))
        assertNull(TrackingCommandPolicy.fromAction("bogus"))
    }

    @Test
    fun startAndContinueAlwaysPromoteImmediately() {
        assertTrue(TrackingCommandPolicy.needsImmediateForeground(ServiceCommand.START))
        assertTrue(TrackingCommandPolicy.needsImmediateForeground(ServiceCommand.CONTINUE_RIDE))
        assertFalse(TrackingCommandPolicy.needsImmediateForeground(ServiceCommand.STOP))
        assertFalse(TrackingCommandPolicy.needsImmediateForeground(ServiceCommand.PAUSE))
        assertFalse(TrackingCommandPolicy.needsImmediateForeground(ServiceCommand.STICKY_RESTART))
    }

    @Test
    fun idleServiceStopsItselfAfterACommand() {
        assertTrue(TrackingCommandPolicy.shouldStopAfter(isIdle = true))
        assertFalse(TrackingCommandPolicy.shouldStopAfter(isIdle = false))
    }

    @Test
    fun startIdTrackerKeepsLatestId() {
        val t = StartIdTracker()
        t.record(1)
        t.record(3)
        t.record(2) // out-of-order delivery never lowers it
        assertEquals(3, t.latestStartId)
    }

    @Test
    fun autoResumeOnlyForRecentRecordedSession() {
        val now = 10_000_000L
        assertTrue(TrackingCommandPolicy.shouldAutoResume(5L, now - 60_000L, now))
        assertFalse("no recorded ride", TrackingCommandPolicy.shouldAutoResume(0L, now - 60_000L, now))
        assertFalse("no heartbeat", TrackingCommandPolicy.shouldAutoResume(5L, 0L, now))
        assertFalse(
            "dead longer than the limit",
            TrackingCommandPolicy.shouldAutoResume(5L, now - TrackingCommandPolicy.MAX_AUTO_RESUME_GAP_MS - 1, now)
        )
        assertFalse("clock went backwards", TrackingCommandPolicy.shouldAutoResume(5L, now + 60_000L, now))
    }
}

class TrackingServiceStatusTest {

    @Test
    fun interruptedRideAndErrorsLifecycle() {
        val status = TrackingServiceStatus()
        status.setLocationIssue(LocationIssue.LOCATION_DISABLED)
        status.markInterrupted(42L)
        assertEquals(42L, status.health.value.interruptedRideId)
        assertEquals("interruption clears the live location issue", LocationIssue.NONE, status.health.value.locationIssue)

        status.clearInterrupted(7L)
        assertEquals("other ride id does not clear", 42L, status.health.value.interruptedRideId)
        status.clearInterrupted(42L)
        assertNull(status.health.value.interruptedRideId)

        status.reportError("boom")
        status.onSessionStarted()
        assertEquals(TrackingServiceHealth(), status.health.value)
    }

    @Test
    fun blockingIssues() {
        assertTrue(LocationIssue.LOCATION_DISABLED.isBlocking)
        assertTrue(LocationIssue.BATTERY_SAVER_GPS_OFF.isBlocking)
        assertFalse(LocationIssue.BATTERY_SAVER_THROTTLED.isBlocking)
        assertNull(LocationIssue.NONE.message)
    }
}

class AltitudeSourceSelectorTest {

    @Test
    fun noBarometerUsesGps() {
        val s = AltitudeSourceSelector(barometerAvailable = false, sessionStartMs = 0L)
        assertEquals(120.0, s.select(120.0, 1_000L)!!, 0.0)
        assertFalse(s.usesBarometer)
    }

    @Test
    fun withBarometerNoGpsAltitudeIsRecordedBeforeFirstSample() {
        val s = AltitudeSourceSelector(barometerAvailable = true, sessionStartMs = 0L, firstSampleWaitMs = 20_000L)
        assertNull("GPS altitude must not be mixed in while waiting for the barometer", s.select(120.0, 2_000L))
        s.onBarometerSample(35.0, 5_000L)
        assertEquals(35.0, s.select(120.0, 5_500L)!!, 0.0)
        assertTrue(s.usesBarometer)
    }

    @Test
    fun staleBarometerReadingIsDroppedNotReplacedByGps() {
        val s = AltitudeSourceSelector(barometerAvailable = true, sessionStartMs = 0L, staleAfterMs = 15_000L)
        s.onBarometerSample(35.0, 1_000L)
        assertEquals(35.0, s.select(120.0, 10_000L)!!, 0.0)
        assertNull(s.select(120.0, 16_001L))
        s.onBarometerSample(36.0, 17_000L)
        assertEquals(36.0, s.select(120.0, 17_100L)!!, 0.0)
    }

    @Test
    fun barometerThatNeverReportsFallsBackToGpsForTheWholeRide() {
        val s = AltitudeSourceSelector(barometerAvailable = true, sessionStartMs = 0L, firstSampleWaitMs = 20_000L)
        assertNull(s.select(100.0, 19_000L))
        assertEquals(101.0, s.select(101.0, 20_000L)!!, 0.0)
        // A late barometer sample must not switch the ride to the barometer mid-way.
        s.onBarometerSample(30.0, 25_000L)
        assertEquals(102.0, s.select(102.0, 25_100L)!!, 0.0)
        assertFalse(s.usesBarometer)
    }
}
