package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.PauseState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoStopPolicyTest {
    private val min = 60_000L

    @Test
    fun stopsAfterStandingStillForTheSetTime() {
        val policy = AutoStopPolicy(stopAfterMs = 10 * min)
        policy.onRideStarted(0L)
        policy.onSpeed(40.0, 5 * min)
        policy.onSpeed(0.5, 6 * min) // parked, GPS drift
        assertFalse(policy.shouldStop(14 * min, PauseState.AUTO_PAUSED))
        assertTrue(policy.shouldStop(15 * min, PauseState.AUTO_PAUSED))
        assertEquals(5 * min, policy.lastMovingAtMs)
    }

    @Test
    fun slowTrafficKeepsTheRideGoing() {
        val policy = AutoStopPolicy(stopAfterMs = 10 * min)
        policy.onRideStarted(0L)
        (1..30).forEach { policy.onSpeed(8.0, it * min) }
        assertFalse(policy.shouldStop(31 * min, PauseState.RECORDING))
    }

    @Test
    fun aManualPauseNeverEndsTheRide() {
        val policy = AutoStopPolicy(stopAfterMs = 10 * min)
        policy.onRideStarted(0L)
        assertFalse(policy.shouldStop(60 * min, PauseState.MANUALLY_PAUSED))
        policy.onResumed(60 * min)
        assertFalse(policy.shouldStop(65 * min, PauseState.RECORDING))
        assertTrue(policy.shouldStop(70 * min, PauseState.RECORDING))
    }

    @Test
    fun offMeansNever() {
        val policy = AutoStopPolicy(enabled = false, stopAfterMs = min)
        policy.onRideStarted(0L)
        assertFalse(policy.shouldStop(600 * min, PauseState.AUTO_PAUSED))
    }
}
