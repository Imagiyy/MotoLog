package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.PauseState

/**
 * Decides when a ride has ended on its own: the bike has not moved for [stopAfterMs] (parked
 * at home, at the office, for lunch). A manual pause never ends the ride; the rider chose it.
 *
 * Times are wall-clock milliseconds (the same clock as GPS point timestamps).
 */
class AutoStopPolicy(
    var enabled: Boolean = true,
    var stopAfterMs: Long = DEFAULT_STOP_AFTER_MS
) {
    /** When the bike last moved; the ride can be trimmed back to here when it ends. */
    var lastMovingAtMs: Long = 0L
        private set

    fun onRideStarted(nowMs: Long) {
        lastMovingAtMs = nowMs
    }

    /** Call for every GPS fix with its speed. */
    fun onSpeed(speedKmh: Double, atMs: Long) {
        if (speedKmh >= MOVING_SPEED_KMH && atMs > lastMovingAtMs) lastMovingAtMs = atMs
    }

    /** Resuming after a manual pause restarts the clock. */
    fun onResumed(nowMs: Long) {
        if (nowMs > lastMovingAtMs) lastMovingAtMs = nowMs
    }

    fun shouldStop(nowMs: Long, pauseState: PauseState): Boolean {
        if (!enabled || lastMovingAtMs <= 0L) return false
        if (pauseState == PauseState.MANUALLY_PAUSED) return false
        return nowMs - lastMovingAtMs >= stopAfterMs
    }

    companion object {
        /** Walking pace and GPS drift stay under this; riding does not. */
        const val MOVING_SPEED_KMH: Double = 6.0
        const val DEFAULT_STOP_AFTER_MS: Long = 15 * 60_000L
        val STOP_AFTER_MINUTES_OPTIONS: List<Int> = listOf(5, 10, 15, 30)
    }
}
