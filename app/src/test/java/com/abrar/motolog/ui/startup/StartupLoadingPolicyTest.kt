package com.abrar.motolog.ui.startup

import com.abrar.motolog.shared.domain.TrackingConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupLoadingPolicyTest {

    @Test
    fun remainingMinDisplayMs_atLaunchStart_returnsFullOneSecondFloor() {
        val remaining = StartupLoadingPolicy.remainingMinDisplayMs(
            startedElapsedMs = 10_000L,
            nowElapsedMs = 10_000L
        )
        assertEquals(TrackingConstants.STARTUP_MIN_LOADING_DURATION_MS, remaining)
        assertEquals(1_000L, remaining)
    }

    @Test
    fun remainingMinDisplayMs_midSplashRecreation_returnsOnlyRemainingTime() {
        val remaining = StartupLoadingPolicy.remainingMinDisplayMs(
            startedElapsedMs = 10_000L,
            nowElapsedMs = 10_350L
        )
        assertEquals(650L, remaining)
    }

    @Test
    fun remainingMinDisplayMs_whenPastFloorOrClockSkewed_clampsSafely() {
        assertEquals(
            0L,
            StartupLoadingPolicy.remainingMinDisplayMs(
                startedElapsedMs = 10_000L,
                nowElapsedMs = 11_450L
            )
        )
        assertEquals(
            1_000L,
            StartupLoadingPolicy.remainingMinDisplayMs(
                startedElapsedMs = 10_000L,
                nowElapsedMs = 9_900L
            )
        )
    }

    @Test
    fun shouldShowLoadingOverlay_requiresBothMinTimeAndReadiness() {
        // Fast load (<1s): stays visible until 1s elapses
        assertTrue(
            StartupLoadingPolicy.shouldShowLoadingOverlay(
                isMinDurationElapsed = false,
                isStartupReady = true
            )
        )
        // Slow load (>1s): stays visible past 1s while still loading
        assertTrue(
            StartupLoadingPolicy.shouldShowLoadingOverlay(
                isMinDurationElapsed = true,
                isStartupReady = false
            )
        )
        // Initial state
        assertTrue(
            StartupLoadingPolicy.shouldShowLoadingOverlay(
                isMinDurationElapsed = false,
                isStartupReady = false
            )
        )
        // Ready only when both conditions hold
        assertFalse(
            StartupLoadingPolicy.shouldShowLoadingOverlay(
                isMinDurationElapsed = true,
                isStartupReady = true
            )
        )
    }
}

