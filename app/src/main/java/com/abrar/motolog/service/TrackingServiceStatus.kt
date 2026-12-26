package com.abrar.motolog.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Why location fixes may not be arriving, as seen by the tracking service.
 */
enum class LocationIssue {
    NONE,

    /** The system location switch is off (or the GPS provider is disabled). */
    LOCATION_DISABLED,

    /** Battery Saver is on and its location mode turns GPS off (always, or while the screen is off). */
    BATTERY_SAVER_GPS_OFF,

    /** Battery Saver is on and its location mode throttles or restricts location to the foreground app. */
    BATTERY_SAVER_THROTTLED;

    val isBlocking: Boolean get() = this == LOCATION_DISABLED || this == BATTERY_SAVER_GPS_OFF

    /** Short rider-facing text for the notification and the live screen. */
    val message: String?
        get() = when (this) {
            NONE -> null
            LOCATION_DISABLED -> "Location is off. Turn it on to keep recording."
            BATTERY_SAVER_GPS_OFF -> "Battery Saver is turning GPS off. Disable it to keep recording."
            BATTERY_SAVER_THROTTLED -> "Battery Saver may delay GPS updates."
        }
}

/**
 * Service health that is not part of the ride math: location availability, start failures,
 * and rides left behind when the service died. Written by [TrackingService], read by the UI.
 */
data class TrackingServiceHealth(
    val locationIssue: LocationIssue = LocationIssue.NONE,
    /** Set when the service could not start or save a ride. Cleared by the UI once shown. */
    val errorMessage: String? = null,
    /** An ACTIVE ride the service could not keep recording (killed, failed restart, failed save). */
    val interruptedRideId: Long? = null
)

/**
 * Process-wide holder of [TrackingServiceHealth].
 */
@Singleton
class TrackingServiceStatus @Inject constructor() {

    private val _health = MutableStateFlow(TrackingServiceHealth())
    val health: StateFlow<TrackingServiceHealth> = _health.asStateFlow()

    fun setLocationIssue(issue: LocationIssue) {
        _health.update { it.copy(locationIssue = issue) }
    }

    fun reportError(message: String) {
        _health.update { it.copy(errorMessage = message) }
    }

    fun clearError() {
        _health.update { it.copy(errorMessage = null) }
    }

    fun markInterrupted(rideId: Long) {
        _health.update { it.copy(interruptedRideId = rideId, locationIssue = LocationIssue.NONE) }
    }

    fun clearInterrupted(rideId: Long? = null) {
        _health.update {
            if (rideId == null || it.interruptedRideId == rideId) it.copy(interruptedRideId = null) else it
        }
    }

    /** Called when a session starts: stale issues from a previous ride no longer apply. */
    fun onSessionStarted() {
        _health.update { TrackingServiceHealth() }
    }
}

/**
 * Pure bookkeeping for start ids and command ordering in [TrackingService].
 *
 * - Every onStartCommand records its startId; stopping uses the latest one captured at stop time so a
 *   command that arrived in between keeps the service alive (stopSelfResult returns false).
 * - Commands that do nothing while idle (pause/resume/stop with no ride) must stop the service again.
 */
class StartIdTracker {
    @Volatile
    var latestStartId: Int = 0
        private set

    @Synchronized
    fun record(startId: Int) {
        if (startId > latestStartId) latestStartId = startId
    }
}

enum class ServiceCommand { START, CONTINUE_RIDE, PAUSE, RESUME, STOP, STICKY_RESTART }

object TrackingCommandPolicy {

    /** Actions that need a synchronous startForeground() in onStartCommand, whatever the current state. */
    fun needsImmediateForeground(command: ServiceCommand): Boolean =
        command == ServiceCommand.START || command == ServiceCommand.CONTINUE_RIDE

    fun fromAction(action: String?): ServiceCommand? = when (action) {
        null -> ServiceCommand.STICKY_RESTART
        TrackingService.ACTION_START -> ServiceCommand.START
        TrackingService.ACTION_CONTINUE_RIDE -> ServiceCommand.CONTINUE_RIDE
        TrackingService.ACTION_PAUSE -> ServiceCommand.PAUSE
        TrackingService.ACTION_RESUME -> ServiceCommand.RESUME
        TrackingService.ACTION_STOP -> ServiceCommand.STOP
        else -> null
    }

    /**
     * After a command has been handled: should the service ask to be stopped with that command's startId?
     * True when nothing is running, so a pause/resume/stop that found no ride does not leave a
     * started-but-idle service behind. A newer queued command makes stopSelfResult a no-op.
     */
    fun shouldStopAfter(isIdle: Boolean): Boolean = isIdle

    /** Longest process-death gap after which a sticky restart still resumes the ride on its own. */
    const val MAX_AUTO_RESUME_GAP_MS: Long = 30 * 60 * 1000L

    /**
     * Whether a sticky restart (null intent) should resume [storedRideId] in place. The ride id comes
     * from the service's own record of the session it was running, never from "any ACTIVE ride", so an
     * old crashed ride the rider has not dealt with is not silently resumed. A long-dead session is
     * left to the recovery prompt instead.
     */
    fun shouldAutoResume(storedRideId: Long, lastHeartbeatWallMs: Long, nowWallMs: Long): Boolean {
        if (storedRideId <= 0L || lastHeartbeatWallMs <= 0L) return false
        val age = nowWallMs - lastHeartbeatWallMs
        return age in 0..MAX_AUTO_RESUME_GAP_MS
    }
}
