package com.abrar.motolog.ui.live.retro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationSession
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteProgress
import com.abrar.motolog.ui.navigation.CameraFollowMode
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.ui.navigation.UpcomingStep
import com.abrar.motolog.ui.theme.MotoLogTheme
import com.abrar.motolog.ui.theme.motoColors

/** Sample navigation state matching the rider's bug-report screenshot (74 km/h, 40.9 km left). */
internal fun previewNavigatingState(
    cameraFollowMode: CameraFollowMode = CameraFollowMode.FREE
): NavigationUiState.Navigating = NavigationUiState.Navigating(
    session = NavigationSession(sessionId = "preview", plannedRouteId = "route"),
    route = PlannedRoute(
        id = "route",
        geometry = emptyList(),
        totalDistanceMeters = 52_000.0,
        expectedDurationSeconds = 3_000L
    ),
    progress = RouteProgress(
        nearestPointIndex = 0,
        distanceAlongRouteMeters = 11_100.0,
        remainingDistanceMeters = 40_900.0,
        progressFraction = 0.2f,
        crossTrackDistanceMeters = 0.0,
        status = NavigationStatus.ON_ROUTE
    ),
    destinationName = "Arrive at destination",
    destinationLatitude = 23.8,
    destinationLongitude = 90.4,
    currentInstruction = RouteInstruction(
        maneuverType = ManeuverType.CONTINUE,
        streetName = "NH44",
        instructionText = "Continue on NH44"
    ),
    nextInstruction = RouteInstruction(
        maneuverType = ManeuverType.TURN_RIGHT,
        instructionText = "Turn right onto Kothur Village Road"
    ),
    upcomingManeuver = RouteInstruction(
        maneuverType = ManeuverType.TURN_RIGHT,
        streetName = "Kothur Village Road",
        instructionText = "Turn right onto Kothur Village Road"
    ),
    currentRoadName = "NH44",
    primaryInstructionText = "Continue on NH44",
    isContinueStretch = true,
    distanceToNextManeuverMeters = 18_500.0,
    remainingDistanceMeters = 40_900.0,
    remainingDurationSeconds = 41 * 60L,
    etaTimestampEpochMs = 0L,
    cameraFollowMode = cameraFollowMode,
    upcomingSteps = listOf(
        UpcomingStep(RouteInstruction(ManeuverType.TURN_RIGHT, "Kothur Village Road", instructionText = "Turn right onto Kothur Village Road"), 18_500.0),
        UpcomingStep(RouteInstruction(ManeuverType.TURN_LEFT, "MG Road", instructionText = "Turn left onto MG Road"), 19_300.0),
        UpcomingStep(RouteInstruction(ManeuverType.ROUNDABOUT, instructionText = "At the roundabout, take the 2nd exit"), 25_100.0),
        UpcomingStep(RouteInstruction(ManeuverType.ARRIVE, instructionText = "Arrive at destination"), 40_900.0)
    )
)

internal val previewRideStats = RideStats(
    totalDistanceMeters = 11_100.0,
    elapsedTimeMs = 15 * 60_000L,
    movingTimeMs = 13 * 60_000L,
    maxSpeedKmh = 92.0,
    avgMovingSpeedKmh = 51.0,
    avgOverallSpeedKmh = 44.0
)

@Composable
internal fun RetroLiveMapLayoutPreviewContent(
    navState: NavigationUiState.Navigating?,
    isIdle: Boolean = false,
    statusBanner: LiveStatusBanner? = null
) {
    MotoLogTheme {
        val themeColors = MaterialTheme.motoColors
        RetroLiveMapLayout(
            stats = previewRideStats,
            speedKmh = 74.0,
            isMetric = true,
            pauseState = PauseState.RECORDING,
            isGpsLost = false,
            isSpeedAlert = false,
            attribution = "© OpenMapTiles © OpenStreetMap contributors",
            mapUnavailable = false,
            navState = navState,
            isFollowingRider = false,
            onRecenterClick = {},
            onNavRecenterClick = {},
            onPauseClick = {},
            onResumeClick = {},
            onStopConfirmed = {},
            onSwitchToCockpit = {},
            onNavigateToDestination = {},
            onEndNavigation = {},
            onToggleCameraMode = {},
            onDismissArrival = {},
            onManualReroute = {},
            onDismissRerouteError = {},
            onToggleMute = {},
            bikeName = "Preview bike",
            onSelectBikeClick = {},
            themeColors = themeColors,
            isIdle = isIdle,
            onStartClick = {},
            modifier = Modifier
                .fillMaxSize()
                .background(themeColors.background),
            statusBanner = statusBanner
        ) {
            // Stand-in for MaplibreMap, which can't render in Layout Preview.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFB9D3C2)),
                contentAlignment = Alignment.Center
            ) {
                Text("map", color = Color(0xFF3A5A47))
            }
        }
    }
}

@Preview(name = "Landscape nav 800x360", widthDp = 800, heightDp = 360, showBackground = true)
@Composable
private fun LandscapeNavPreview() {
    RetroLiveMapLayoutPreviewContent(navState = previewNavigatingState())
}

@Preview(name = "Landscape nav small 640x360", widthDp = 640, heightDp = 360, showBackground = true)
@Composable
private fun LandscapeNavSmallPreview() {
    RetroLiveMapLayoutPreviewContent(navState = previewNavigatingState())
}

@Preview(name = "Landscape no nav 800x360", widthDp = 800, heightDp = 360, showBackground = true)
@Composable
private fun LandscapeNoNavPreview() {
    RetroLiveMapLayoutPreviewContent(navState = null)
}

@Preview(name = "Portrait nav 411x891", widthDp = 411, heightDp = 891, showBackground = true)
@Composable
private fun PortraitNavPreview() {
    RetroLiveMapLayoutPreviewContent(navState = previewNavigatingState())
}

@Preview(name = "Portrait nav small 360x640", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun PortraitNavSmallPreview() {
    RetroLiveMapLayoutPreviewContent(navState = previewNavigatingState())
}

@Preview(name = "Portrait idle small 360x640", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun PortraitIdleSmallPreview() {
    RetroLiveMapLayoutPreviewContent(navState = null, isIdle = true)
}

internal val previewLocationBanner = LiveStatusBanner(
    message = "Battery Saver is turning GPS off. Disable it to keep recording.",
    isBlocking = true
)

@Preview(name = "Landscape nav + location banner 640x360", widthDp = 640, heightDp = 360, showBackground = true)
@Composable
private fun LandscapeNavBannerPreview() {
    RetroLiveMapLayoutPreviewContent(navState = previewNavigatingState(), statusBanner = previewLocationBanner)
}

@Preview(name = "Portrait nav + location banner 360x640", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun PortraitNavBannerPreview() {
    RetroLiveMapLayoutPreviewContent(navState = previewNavigatingState(), statusBanner = previewLocationBanner)
}
