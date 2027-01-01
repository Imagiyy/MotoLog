package com.abrar.motolog.ui.navigation

import com.abrar.motolog.shared.domain.model.NavigationSession
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteProgress
import com.abrar.motolog.shared.domain.model.RouteStop

/**
 * Camera follow and orientation mode for the live navigation map.
 */
enum class CameraFollowMode {
    /** Map rotates dynamically with the motorcycle's bearing with 3D perspective pitch. */
    FOLLOW_HEAD_UP,

    /** Map is oriented North-up, centered dynamically on current rider position. */
    FOLLOW_NORTH_UP,

    /** Free pan/zoom by user (auto-centering paused until 'Recenter' is tapped). */
    FREE
}

/**
 * UI state for real-time destination route tracking and navigation.
 */
sealed interface NavigationUiState {

    /** No navigation session is currently active. */
    data object Idle : NavigationUiState

    /** Active route navigation with live telemetry, turn-by-turn guidance, and progress tracking. */
    data class Navigating(
        val session: NavigationSession,
        val route: PlannedRoute,
        val progress: RouteProgress,
        val destinationName: String,
        val destinationLatitude: Double,
        val destinationLongitude: Double,
        val originLatitude: Double? = null,
        val originLongitude: Double? = null,
        /**
         * What the banner should show as "now". Normally the upcoming maneuver. On a long stretch
         * (upcoming maneuver more than [NavigationViewModel.CONTINUE_STRETCH_METERS] away) this is a
         * synthetic CONTINUE instruction for the road being ridden ("NH44"), so the banner reads
         * "40.9 km · NH44" with a straight arrow instead of announcing a far-away maneuver.
         */
        val currentInstruction: RouteInstruction? = null,
        /** The maneuver after [currentInstruction] ("Then: …"). On a long stretch this is the real upcoming maneuver. */
        val nextInstruction: RouteInstruction? = null,
        /** The real next maneuver on the route, never synthetic. Distance to it is [distanceToNextManeuverMeters]. */
        val upcomingManeuver: RouteInstruction? = null,
        /** Road the rider is on right now (street name or ref of the current step), if known. */
        val currentRoadName: String? = null,
        /** Ready-to-render main banner text, e.g. "Continue on NH44" or "Turn right onto MG Road". */
        val primaryInstructionText: String = "",
        /** True when [currentInstruction] is the synthetic long-stretch CONTINUE instruction. */
        val isContinueStretch: Boolean = false,
        val distanceToNextManeuverMeters: Double = 0.0,
        val remainingDistanceMeters: Double = 0.0,
        val remainingDurationSeconds: Long = 0L,
        val etaTimestampEpochMs: Long = 0L,
        val status: NavigationStatus = NavigationStatus.ON_ROUTE,
        val isArrived: Boolean = false,
        val cameraFollowMode: CameraFollowMode = CameraFollowMode.FOLLOW_HEAD_UP,
        val isOffRouteWarning: Boolean = false,
        val isRerouting: Boolean = false,
        val isGpsLost: Boolean = false,
        val rerouteErrorMessage: String? = null,
        val isMuted: Boolean = false,
        /** Next maneuvers in order (the upcoming one first), each with its distance from the rider. */
        val upcomingSteps: List<UpcomingStep> = emptyList(),
        /** The next stop on a multi-stop route, or null when every stop is behind the rider (or there are none). */
        val nextStop: RouteStop? = null,
        /** Highest stop number of the trip, for "Stop 1 of 3". 0 without stops. */
        val totalStops: Int = 0,
        val distanceToNextStopMeters: Double? = null,
        val durationToNextStopSeconds: Long? = null,
        /** "You've reached Stop 1", shown in the banner for a short while after a stop. */
        val stopReachedMessage: String? = null
    ) : NavigationUiState
}

/** One upcoming turn-by-turn step and how far ahead of the rider it is (meters along the route). */
data class UpcomingStep(
    val instruction: RouteInstruction,
    val distanceFromRiderMeters: Double
)
