package com.abrar.motolog.ui.live.retro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.ThemeColors

/**
 * Pure HUD layout for the live map, independent of MapLibre so it can be previewed and tested.
 *
 * Portrait: top controls and the turn card stack in a column; the bottom HUD (route summary,
 * stats toggle, cockpit cluster) gets only the space that is left and scrolls inside it, so
 * the cards can never be drawn over each other.
 *
 * Landscape: an opaque side panel holds navigation and stats (scrolling, with speed and
 * Pause/Stop pinned at its bottom) and the map gets the rest of the width, uncovered.
 *
 * [map] receives camera padding that matches the area covered by HUD cards so the rider puck
 * and MapLibre's ornaments stay in the visible part of the map.
 */
@Composable
internal fun RetroLiveMapLayout(
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    attribution: String,
    mapUnavailable: Boolean,
    navState: NavigationUiState.Navigating?,
    isFollowingRider: Boolean,
    onRecenterClick: () -> Unit,
    onNavRecenterClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToCockpit: () -> Unit,
    onNavigateToDestination: () -> Unit,
    onEndNavigation: () -> Unit,
    onToggleCameraMode: () -> Unit,
    onDismissArrival: () -> Unit,
    onManualReroute: () -> Unit,
    onDismissRerouteError: () -> Unit,
    onToggleMute: () -> Unit,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    themeColors: ThemeColors,
    isIdle: Boolean,
    onStartClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusBanner: LiveStatusBanner? = null,
    map: @Composable (cameraPadding: PaddingValues) -> Unit
) {
    var isHudMinimized by rememberSaveable { mutableStateOf(false) }
    var wasNavigating by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(navState != null) {
        if (navState != null && !wasNavigating) {
            isHudMinimized = true
            wasNavigating = true
        } else if (navState == null) {
            wasNavigating = false
        }
    }

    val density = LocalDensity.current
    var topOverlayPx by remember { mutableIntStateOf(0) }
    var bottomOverlayPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(modifier = modifier) {
        val isLandscape = maxWidth > maxHeight
        val panelWidth = landscapePanelWidth(maxWidth)
        val isShortScreen = maxHeight < COMPACT_HEIGHT_THRESHOLD
        val cameraPadding = with(density) {
            PaddingValues(
                top = topOverlayPx.toDp(),
                bottom = if (isLandscape) 0.dp else bottomOverlayPx.toDp()
            )
        }

        Row(modifier = Modifier.fillMaxSize()) {
            if (isLandscape) {
                LandscapeSidePanel(
                    stats = stats,
                    speedKmh = speedKmh,
                    isMetric = isMetric,
                    pauseState = pauseState,
                    isGpsLost = isGpsLost,
                    isSpeedAlert = isSpeedAlert,
                    navState = navState,
                    isDetailsHidden = isHudMinimized,
                    onToggleDetails = { isHudMinimized = !isHudMinimized },
                    onNavRecenterClick = onNavRecenterClick,
                    onPauseClick = onPauseClick,
                    onResumeClick = onResumeClick,
                    onStopConfirmed = onStopConfirmed,
                    onEndNavigation = onEndNavigation,
                    onToggleCameraMode = onToggleCameraMode,
                    onManualReroute = onManualReroute,
                    onDismissRerouteError = onDismissRerouteError,
                    onToggleMute = onToggleMute,
                    bikeName = bikeName,
                    onSelectBikeClick = onSelectBikeClick,
                    themeColors = themeColors,
                    isIdle = isIdle,
                    onStartClick = onStartClick,
                    statusBanner = statusBanner,
                    modifier = Modifier
                        .width(panelWidth)
                        .fillMaxHeight()
                        .testTag(LiveMapTestTags.SIDE_PANEL)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag(LiveMapTestTags.MAP_PANE)
            ) {
                map(cameraPadding)

                // OSM attribution (licence requirement): bottom-start of the visible map area,
                // stacked above the MapLibre logo, never under a HUD card.
                MapAttributionBadge(
                    attribution = attribution,
                    mapUnavailable = mapUnavailable,
                    themeColors = themeColors,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = cameraPadding.calculateBottomPadding())
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom)
                        )
                        .padding(start = 8.dp, bottom = ATTRIBUTION_ABOVE_LOGO_OFFSET)
                        .testTag(LiveMapTestTags.ATTRIBUTION)
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { topOverlayPx = it.height }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MapTopControls(
                            // The Route pill duplicates the active route summary while navigating.
                            showRouteButton = navState == null,
                            isFollowingRider = isFollowingRider,
                            onSwitchToCockpit = onSwitchToCockpit,
                            onNavigateToDestination = onNavigateToDestination,
                            onRecenterClick = onRecenterClick,
                            themeColors = themeColors
                        )
                        if (!isLandscape && navState != null) {
                            NavigationTurnGuidanceCard(
                                navState = navState,
                                isMetric = isMetric,
                                themeColors = themeColors,
                                onManualReroute = onManualReroute,
                                onDismissRerouteError = onDismissRerouteError,
                                onToggleMute = onToggleMute,
                                compact = isShortScreen,
                                modifier = Modifier.testTag(LiveMapTestTags.TURN_CARD)
                            )
                        }
                        // Portrait: the banner joins the top column (counted in the camera padding),
                        // so the bottom HUD only gets the space left below it.
                        if (!isLandscape && statusBanner != null) {
                            LocationIssueBanner(
                                message = statusBanner.message,
                                isBlocking = statusBanner.isBlocking,
                                themeColors = themeColors
                            )
                        }
                    }

                    if (!isLandscape) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            PortraitBottomHud(
                                stats = stats,
                                speedKmh = speedKmh,
                                isMetric = isMetric,
                                pauseState = pauseState,
                                isGpsLost = isGpsLost,
                                isSpeedAlert = isSpeedAlert,
                                navState = navState,
                                isHudMinimized = isHudMinimized,
                                onSetHudMinimized = { isHudMinimized = it },
                                onNavRecenterClick = onNavRecenterClick,
                                onPauseClick = onPauseClick,
                                onResumeClick = onResumeClick,
                                onStopConfirmed = onStopConfirmed,
                                onEndNavigation = onEndNavigation,
                                onToggleCameraMode = onToggleCameraMode,
                                bikeName = bikeName,
                                onSelectBikeClick = onSelectBikeClick,
                                themeColors = themeColors,
                                isIdle = isIdle,
                                onStartClick = onStartClick,
                                compact = isShortScreen,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .onSizeChanged { bottomOverlayPx = it.height }
                                    .testTag(LiveMapTestTags.BOTTOM_HUD)
                            )
                        }
                    }
                }
            }
        }

        if (navState != null && navState.isArrived) {
            NavigationArrivalOverlay(
                destinationName = navState.destinationName,
                themeColors = themeColors,
                onFinishNavigation = onEndNavigation,
                onDismiss = onDismissArrival,
                modifier = Modifier
                    .align(Alignment.Center)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp)
            )
        }
    }
}

@Composable
private fun PortraitBottomHud(
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    navState: NavigationUiState.Navigating?,
    isHudMinimized: Boolean,
    onSetHudMinimized: (Boolean) -> Unit,
    onNavRecenterClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onEndNavigation: () -> Unit,
    onToggleCameraMode: () -> Unit,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    themeColors: ThemeColors,
    isIdle: Boolean,
    onStartClick: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    // reverseScrolling anchors the content to the bottom: when it is taller than the space
    // left under the turn card, the speed and Pause/Stop controls stay visible and the rider
    // scrolls up for the route summary, instead of the whole column being clipped.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState(), reverseScrolling = true)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (navState != null) {
            NavigationBottomBar(
                navState = navState,
                isMetric = isMetric,
                themeColors = themeColors,
                onEndNavigation = onEndNavigation,
                onToggleCameraMode = onToggleCameraMode,
                onRecenterCamera = onNavRecenterClick,
                compact = compact
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            StatsTogglePill(
                isHidden = isHudMinimized,
                onToggle = { onSetHudMinimized(!isHudMinimized) },
                themeColors = themeColors,
                modifier = Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount > 20) {
                            onSetHudMinimized(true)
                        } else if (dragAmount < -20) {
                            onSetHudMinimized(false)
                        }
                    }
                }
            )
        }

        AnimatedVisibility(
            visible = !isHudMinimized,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            RetroMiniCockpitCluster(
                stats = stats,
                speedKmh = speedKmh,
                isMetric = isMetric,
                pauseState = pauseState,
                isGpsLost = isGpsLost,
                isSpeedAlert = isSpeedAlert,
                onPauseClick = onPauseClick,
                onResumeClick = onResumeClick,
                onStopConfirmed = onStopConfirmed,
                bikeName = bikeName,
                onSelectBikeClick = onSelectBikeClick,
                themeColors = themeColors,
                isIdle = isIdle,
                onStartClick = onStartClick
            )
        }

        AnimatedVisibility(
            visible = isHudMinimized,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            RetroCompactMinimizedHudPill(
                speedKmh = speedKmh,
                isMetric = isMetric,
                pauseState = pauseState,
                isGpsLost = isGpsLost,
                isSpeedAlert = isSpeedAlert,
                onPauseClick = onPauseClick,
                onResumeClick = onResumeClick,
                onStopConfirmed = onStopConfirmed,
                themeColors = themeColors,
                isIdle = isIdle,
                onStartClick = onStartClick
            )
        }
    }
}

@Composable
private fun LandscapeSidePanel(
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    navState: NavigationUiState.Navigating?,
    isDetailsHidden: Boolean,
    onToggleDetails: () -> Unit,
    onNavRecenterClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onEndNavigation: () -> Unit,
    onToggleCameraMode: () -> Unit,
    onManualReroute: () -> Unit,
    onDismissRerouteError: () -> Unit,
    onToggleMute: () -> Unit,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    themeColors: ThemeColors,
    isIdle: Boolean,
    onStartClick: () -> Unit,
    statusBanner: LiveStatusBanner?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(themeColors.background)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Pinned above the scrolling content so a location problem is never scrolled out of view.
        if (statusBanner != null) {
            LocationIssueBanner(
                message = statusBanner.message,
                isBlocking = statusBanner.isBlocking,
                themeColors = themeColors
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (navState != null) {
                NavigationTurnGuidanceCard(
                    navState = navState,
                    isMetric = isMetric,
                    themeColors = themeColors,
                    onManualReroute = onManualReroute,
                    onDismissRerouteError = onDismissRerouteError,
                    onToggleMute = onToggleMute,
                    compact = true,
                    modifier = Modifier.testTag(LiveMapTestTags.TURN_CARD)
                )
                NavigationBottomBar(
                    navState = navState,
                    isMetric = isMetric,
                    themeColors = themeColors,
                    onEndNavigation = onEndNavigation,
                    onToggleCameraMode = onToggleCameraMode,
                    onRecenterCamera = onNavRecenterClick,
                    compact = true
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                StatsTogglePill(
                    isHidden = isDetailsHidden,
                    onToggle = onToggleDetails,
                    themeColors = themeColors
                )
            }

            AnimatedVisibility(
                visible = !isDetailsHidden,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                RetroMiniCockpitCluster(
                    stats = stats,
                    speedKmh = speedKmh,
                    isMetric = isMetric,
                    pauseState = pauseState,
                    isGpsLost = isGpsLost,
                    isSpeedAlert = isSpeedAlert,
                    onPauseClick = onPauseClick,
                    onResumeClick = onResumeClick,
                    onStopConfirmed = onStopConfirmed,
                    bikeName = bikeName,
                    onSelectBikeClick = onSelectBikeClick,
                    themeColors = themeColors,
                    isIdle = isIdle,
                    onStartClick = onStartClick,
                    showSpeedAndControls = false
                )
            }
        }

        // Speed (AAA digits) and Pause / Hold-stop are pinned: always visible, never scrolled away.
        RetroCompactMinimizedHudPill(
            speedKmh = speedKmh,
            isMetric = isMetric,
            pauseState = pauseState,
            isGpsLost = isGpsLost,
            isSpeedAlert = isSpeedAlert,
            onPauseClick = onPauseClick,
            onResumeClick = onResumeClick,
            onStopConfirmed = onStopConfirmed,
            themeColors = themeColors,
            isIdle = isIdle,
            onStartClick = onStartClick,
            speedFontSize = 34.sp,
            modifier = Modifier.testTag(LiveMapTestTags.SPEED_CONTROLS)
        )
    }
}

@Composable
private fun MapTopControls(
    showRouteButton: Boolean,
    isFollowingRider: Boolean,
    onSwitchToCockpit: () -> Unit,
    onNavigateToDestination: () -> Unit,
    onRecenterClick: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        // FlowRow wraps the pills on a narrow map pane instead of pushing Recenter off-screen.
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MapPillButton(
                icon = Icons.Default.Speed,
                label = "Cockpit",
                contentDescription = "Switch to Cockpit",
                onClick = onSwitchToCockpit,
                themeColors = themeColors
            )
            if (showRouteButton) {
                MapPillButton(
                    icon = Icons.Default.Navigation,
                    label = "Route",
                    contentDescription = "Navigate to destination",
                    onClick = onNavigateToDestination,
                    themeColors = themeColors
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            modifier = Modifier
                .size(GLOVE_TARGET)
                .clip(CircleShape)
                .clickable { onRecenterClick() },
            color = if (isFollowingRider) themeColors.accentContainer else themeColors.surface,
            shadowElevation = 2.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.GpsFixed,
                    contentDescription = "Recenter on rider",
                    tint = if (isFollowingRider) themeColors.onAccentContainer else themeColors.mutedText,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
internal fun MapPillButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = GLOVE_TARGET)
            .clip(RoundedCornerShape(28.dp))
            .clickable { onClick() },
        color = themeColors.surface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = GLOVE_TARGET)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = themeColors.accent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = themeColors.onSurface,
                style = MotoLogTelemetryTypography.midRideAction,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatsTogglePill(
    isHidden: Boolean,
    onToggle: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    MapPillButton(
        icon = if (isHidden) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
        label = if (isHidden) "Show stats" else "Hide stats",
        contentDescription = if (isHidden) "Show stats" else "Hide stats",
        onClick = onToggle,
        themeColors = themeColors,
        modifier = modifier.testTag(LiveMapTestTags.STATS_TOGGLE)
    )
}

/** Side panel width in landscape: wide enough for the nav card, leaving the map >= half. */
internal fun landscapePanelWidth(totalWidth: Dp): Dp =
    (totalWidth * 0.46f).coerceIn(LANDSCAPE_PANEL_MIN_WIDTH, LANDSCAPE_PANEL_MAX_WIDTH)

internal val GLOVE_TARGET = 56.dp
internal val LANDSCAPE_PANEL_MIN_WIDTH = 296.dp
internal val LANDSCAPE_PANEL_MAX_WIDTH = 420.dp
private val COMPACT_HEIGHT_THRESHOLD = 640.dp

/** Space reserved for the MapLibre logo drawn by the map's default ornaments. */
private val ATTRIBUTION_ABOVE_LOGO_OFFSET = 40.dp

internal object LiveMapTestTags {
    const val SIDE_PANEL = "live_map_side_panel"
    const val MAP_PANE = "live_map_pane"
    const val TURN_CARD = "live_map_turn_card"
    const val BOTTOM_HUD = "live_map_bottom_hud"
    const val STATS_TOGGLE = "live_map_stats_toggle"
    const val SPEED_CONTROLS = "live_map_speed_controls"
    const val ATTRIBUTION = "live_map_attribution"
    const val LOCATION_BANNER = "live_location_banner"
}
