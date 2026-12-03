package com.abrar.motolog.ui.startup

import com.abrar.motolog.shared.domain.TrackingConstants

/**
 * Pure timing and readiness policy for the cold-start loading overlay.
 * Enforces a consistent minimum display time while keeping the overlay visible
 * whenever startup initialization takes longer than that floor.
 */
object StartupLoadingPolicy {

    /**
     * Computes remaining wait time so the loading screen stays visible for at least
     * [minDurationMs], even across configuration changes mid-launch.
     */
    fun remainingMinDisplayMs(
        startedElapsedMs: Long,
        nowElapsedMs: Long,
        minDurationMs: Long = TrackingConstants.STARTUP_MIN_LOADING_DURATION_MS
    ): Long {
        val elapsedMs = (nowElapsedMs - startedElapsedMs).coerceAtLeast(0L)
        return (minDurationMs - elapsedMs).coerceAtLeast(0L)
    }

    /**
     * Keeps the loading overlay shown until both the minimum display window has elapsed
     * and app startup initialization has finished loading.
     */
    fun shouldShowLoadingOverlay(
        isMinDurationElapsed: Boolean,
        isStartupReady: Boolean
    ): Boolean = !isMinDurationElapsed || !isStartupReady
}

