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
import androidx.compose.foundation.layout.offset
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
import com.abrar.motolog.ui.navigation.CameraFollowMode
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
    /** Saves the current place; the button shows only while recording. */
    onMarkSpot: (() -> Unit)? = null,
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
        val panelPrefs = rememberLandscapePanelPrefs()
        val totalWidth = maxWidth
        val panelWidth = panelPrefs.panelWidth(
            totalWidth = totalWidth,
            default = if (navState != null) landscapeNavPanelWidth(maxWidth) else landscapePanelWidth(maxWidth)
        )
        val isShortScreen = maxHeight < COMPACT_HEIGHT_THRESHOLD
        val cameraPadding = with(density) {
            PaddingValues(
                top = topOverlayPx.toDp(),
                bottom = if (isLandscape) 0.dp else bottomOverlayPx.toDp()
            )
        }

        val sidePanel: @Composable () -> Unit = {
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
                    side = panelPrefs.side,
                    modifier = Modifier
                        .width(panelWidth)
                        .fillMaxHeight()
                        .testTag(LiveMapTestTags.SIDE_PANEL)
                )
        }

        Row(modifier = Modifier.fillMaxSize()) {
            if (isLandscape && panelPrefs.side == PanelSide.LEFT) sidePanel()

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag(LiveMapTestTags.MAP_PANE)
            ) {
                map(cameraPadding)

                // OSM attribution (licence requirement): bottom-start of the visible map area,
                // stacked above the MapLibre logo, never under a HUD card. In portrait navigation it
                // sits top-left under the turn banner instead, away from the road ahead.
                if (navState == null) MapAttributionBadge(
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
                        // Keep map buttons clear of the edge capsule on the panel's side.
                        .padding(
                            start = if (isLandscape && panelPrefs.side == PanelSide.LEFT) EDGE_CAPSULE_WIDTH else 0.dp,
                            end = if (isLandscape && panelPrefs.side == PanelSide.RIGHT) EDGE_CAPSULE_WIDTH else 0.dp
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { topOverlayPx = it.height }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // While navigating, the top of the map holds only the turn banner (Google Maps
                        // style); cockpit and voice move to round side buttons, recenter to a pill.
                        if (navState == null) {
                            MapTopControls(
                                showRouteButton = true,
                                isFollowingRider = isFollowingRider,
                                onSwitchToCockpit = onSwitchToCockpit,
                                onNavigateToDestination = onNavigateToDestination,
                                onRecenterClick = onRecenterClick,
                                themeColors = themeColors,
                                // Landscape: the stats toggle rides with the map pills instead of
                                // taking a whole row of the side panel.
                                statsToggle = if (isLandscape) {
                                    {
                                        StatsTogglePill(
                                            isHidden = isHudMinimized,
                                            onToggle = { isHudMinimized = !isHudMinimized },
                                            themeColors = themeColors
                                        )
                                    }
                                } else {
                                    null
                                }
                            )
                        }
                        if (!isLandscape && navState != null) {
                            NavManeuverBanner(
                                navState = navState,
                                isMetric = isMetric,
                                onManualReroute = onManualReroute,
                                onDismissRerouteError = onDismissRerouteError,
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

                    val showRecenter = navState != null && !isFollowingRider
                    if (!isLandscape && navState != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            NavMapSideButtons(
                                navState = navState,
                                themeColors = themeColors,
                                onToggleMute = onToggleMute,
                                onSwitchToCockpit = onSwitchToCockpit,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 12.dp)
                            )
                            MapAttributionBadge(
                                attribution = attribution,
                                mapUnavailable = mapUnavailable,
                                themeColors = themeColors,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 12.dp, end = GLOVE_TARGET + 24.dp)
                                    .testTag(LiveMapTestTags.ATTRIBUTION)
                            )
                            PortraitNavBottom(
                                stats = stats,
                                speedKmh = speedKmh,
                                isMetric = isMetric,
                                pauseState = pauseState,
                                isGpsLost = isGpsLost,
                                isSpeedAlert = isSpeedAlert,
                                navState = navState,
                                isExpanded = !isHudMinimized,
                                onToggleExpanded = { isHudMinimized = !isHudMinimized },
                                showRecenter = showRecenter,
                                onRecenterClick = onRecenterClick,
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
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .onSizeChanged { bottomOverlayPx = it.height }
                                    .testTag(LiveMapTestTags.BOTTOM_HUD)
                            )
                        }
                    } else if (isLandscape && navState != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            NavMapSideButtons(
                                navState = navState,
                                themeColors = themeColors,
                                onToggleMute = onToggleMute,
                                onSwitchToCockpit = onSwitchToCockpit,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(end = 12.dp)
                            )
                            // Credit top-left, clear of Re-centre (bottom-right) and the side buttons.
                            MapAttributionBadge(
                                attribution = attribution,
                                mapUnavailable = mapUnavailable,
                                themeColors = themeColors,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 12.dp, end = GLOVE_TARGET + 24.dp)
                                    .testTag(LiveMapTestTags.ATTRIBUTION)
                            )
                            if (showRecenter) {
                                NavRecenterPill(
                                    onClick = onRecenterClick,
                                    themeColors = themeColors,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                        .padding(12.dp)
                                )
                            }
                        }
                    } else if (!isLandscape) {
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

                if (onMarkSpot != null && !isIdle) {
                    // Bottom-right of the visible map: above the portrait HUD, and above
                    // Re-centre in landscape navigation.
                    val extraBottom = if (isLandscape && navState != null) GLOVE_TARGET + 12.dp else 0.dp
                    MarkSpotButton(
                        onClick = onMarkSpot,
                        themeColors = themeColors,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = if (isLandscape) 0.dp else cameraPadding.calculateBottomPadding())
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    if (isLandscape) WindowInsetsSides.End + WindowInsetsSides.Bottom else WindowInsetsSides.End
                                )
                            )
                            .padding(
                                end = 12.dp + if (isLandscape && panelPrefs.side == PanelSide.RIGHT) EDGE_CAPSULE_WIDTH else 0.dp,
                                bottom = 12.dp + extraBottom
                            )
                    )
                }
            }

            if (isLandscape && panelPrefs.side == PanelSide.RIGHT) sidePanel()
        }

        // Resize handle on the panel's map-facing edge (drawn over both, so no extra strip).
        if (isLandscape) {
            val edgeX = if (panelPrefs.side == PanelSide.LEFT) {
                panelWidth - EDGE_PANEL_OVERLAP
            } else {
                totalWidth - panelWidth - EDGE_TOUCH_WIDTH + EDGE_PANEL_OVERLAP
            }
            LandscapePanelEdgeHandle(
                prefs = panelPrefs,
                currentPanelWidth = panelWidth,
                totalWidth = totalWidth,
                themeColors = themeColors,
                modifier = Modifier.offset(x = edgeX)
            )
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

/**
 * Portrait bottom while navigating: speed bubble (and Re-centre after panning) floating on the map,
 * then the one-line ETA bar. Expanding the bar reveals ride stats with Pause / Hold-stop.
 */
@Composable
private fun PortraitNavBottom(
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    navState: NavigationUiState.Navigating,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    showRecenter: Boolean,
    onRecenterClick: () -> Unit,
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState(), reverseScrolling = true)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            NavSpeedBubble(
                speedKmh = speedKmh,
                isMetric = isMetric,
                isSpeedAlert = isSpeedAlert,
                themeColors = themeColors
            )
            Spacer(modifier = Modifier.weight(1f))
            if (showRecenter) {
                NavRecenterPill(onClick = onRecenterClick, themeColors = themeColors)
            }
        }
        NavEtaBar(
            navState = navState,
            isMetric = isMetric,
            themeColors = themeColors,
            isExpanded = isExpanded,
            onToggleExpanded = onToggleExpanded,
            onEndNavigation = onEndNavigation,
            onToggleCameraMode = onToggleCameraMode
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
        if (isIdle && !isExpanded) {
            // Not recording yet: keep Start reachable without expanding the bar.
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
                isIdle = true,
                onStartClick = onStartClick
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
    side: PanelSide = PanelSide.LEFT,
    modifier: Modifier = Modifier
) {
    // Only the screen edge the panel touches needs the cutout/nav-bar inset.
    val outerEdge = if (side == PanelSide.LEFT) WindowInsetsSides.Start else WindowInsetsSides.End
    Column(
        modifier = modifier
            .background(themeColors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(outerEdge + WindowInsetsSides.Vertical))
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
        // fill = false: the cards and the speed pill stack with no gap; the column only grows
        // (and scrolls) when the content is taller than the screen.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (navState != null) {
                NavManeuverBanner(
                    navState = navState,
                    isMetric = isMetric,
                    onManualReroute = onManualReroute,
                    onDismissRerouteError = onDismissRerouteError,
                    compact = true,
                    modifier = Modifier.testTag(LiveMapTestTags.TURN_CARD)
                )
                NavEtaBar(
                    navState = navState,
                    isMetric = isMetric,
                    themeColors = themeColors,
                    isExpanded = !isDetailsHidden,
                    onToggleExpanded = onToggleDetails,
                    onEndNavigation = onEndNavigation,
                    onToggleCameraMode = onToggleCameraMode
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

            AnimatedVisibility(
                visible = navState == null && !isDetailsHidden,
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
    statsToggle: (@Composable () -> Unit)? = null,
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
            statsToggle?.invoke()
        }
        // The map follows the rider by default; Recenter only appears after the rider pans away.
        if (!isFollowingRider) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .size(GLOVE_TARGET)
                    .clip(CircleShape)
                    .clickable { onRecenterClick() },
                color = themeColors.accentContainer,
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.GpsFixed,
                        contentDescription = "Recenter on rider",
                        tint = themeColors.onAccentContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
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

/** Navigating, the panel only holds the banner, ETA bar and speed controls: give the map more room. */
internal fun landscapeNavPanelWidth(totalWidth: Dp): Dp =
    (totalWidth * 0.38f).coerceIn(LANDSCAPE_PANEL_MIN_WIDTH, 360.dp)

internal val GLOVE_TARGET = 56.dp
internal val LANDSCAPE_PANEL_MIN_WIDTH = 296.dp
internal val LANDSCAPE_PANEL_MAX_WIDTH = 420.dp
private val COMPACT_HEIGHT_THRESHOLD = 640.dp

/** Gap between the credit chip and the bottom edge of the map. */
private val ATTRIBUTION_ABOVE_LOGO_OFFSET = 8.dp

internal object LiveMapTestTags {
    const val SIDE_PANEL = "live_map_side_panel"
    const val PANEL_HANDLE = "live_map_panel_handle"
    const val PANEL_LOCK = "live_map_panel_lock"
    const val PANEL_SWAP = "live_map_panel_swap"
    const val MAP_PANE = "live_map_pane"
    const val TURN_CARD = "live_map_turn_card"
    const val BOTTOM_HUD = "live_map_bottom_hud"
    const val STATS_TOGGLE = "live_map_stats_toggle"
    const val SPEED_CONTROLS = "live_map_speed_controls"
    const val ATTRIBUTION = "live_map_attribution"
    const val LOCATION_BANNER = "live_location_banner"
}
