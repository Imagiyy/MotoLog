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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.data.map.MapSupport
import com.abrar.motolog.shared.domain.map.MapStyleProvider
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.MapThemePreference
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.ui.navigation.CameraFollowMode
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.SemanticGpsColors
import com.abrar.motolog.ui.theme.TABULAR_NUMERIC_FEATURE
import com.abrar.motolog.ui.theme.TelemetryNumericFontFamily
import com.abrar.motolog.ui.theme.ThemeColors
import com.abrar.motolog.ui.theme.motoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.AndroidRenderMode
import org.maplibre.compose.map.MapEvent
import org.maplibre.compose.map.MapUiOptions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.map.renderMode
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Live GPS tracking map with real-time rider location puck, breadcrumb trail,
 * and floating Sanzo Wada tonal cockpit HUD.
 */
@Composable
fun RetroLiveMap(
    latitude: Double?,
    longitude: Double?,
    routeCoordinates: List<Pair<Double, Double>>,
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    mapStyleProvider: MapStyleProvider,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToCockpit: () -> Unit,
    onNavigateToDestination: () -> Unit = {},
    navigationUiState: NavigationUiState = NavigationUiState.Idle,
    bearingDegrees: Double? = null,
    onEndNavigation: () -> Unit = {},
    onToggleCameraMode: () -> Unit = {},
    onRecenterCamera: () -> Unit = {},
    onUserMapInteraction: () -> Unit = {},
    onDismissArrival: () -> Unit = {},
    onManualReroute: () -> Unit = {},
    onDismissRerouteError: () -> Unit = {},
    onToggleMute: () -> Unit = {},
    defaultMapTheme: MapThemePreference = MapThemePreference.LIGHT,
    bikeName: String? = null,
    onSelectBikeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    themeColors: ThemeColors = MaterialTheme.motoColors,
    isIdle: Boolean = false,
    onStartClick: () -> Unit = {}
) {
    val isNativeSupported = remember { MapSupport.isNativeSupported }
    if (!isNativeSupported) {
        RetroMapUnavailableFallback(
            stats = stats,
            speedKmh = speedKmh,
            isMetric = isMetric,
            pauseState = pauseState,
            isGpsLost = isGpsLost,
            isSpeedAlert = isSpeedAlert,
            mapStyleProvider = mapStyleProvider,
            onPauseClick = onPauseClick,
            onResumeClick = onResumeClick,
            onStopConfirmed = onStopConfirmed,
            onSwitchToCockpit = onSwitchToCockpit,
            bikeName = bikeName,
            onSelectBikeClick = onSelectBikeClick,
            themeColors = themeColors,
            isIdle = isIdle,
            onStartClick = onStartClick,
            modifier = modifier
        )
        return
    }

    var mapUnavailable by remember { mutableStateOf(false) }
    var followRider by remember { mutableStateOf(true) }
    val isDarkMap = defaultMapTheme == MapThemePreference.DARK
    var isHudMinimized by rememberSaveable { mutableStateOf(false) }
    var wasNavigating by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val navState = navigationUiState as? NavigationUiState.Navigating
    LaunchedEffect(navState != null) {
        if (navState != null && !wasNavigating) {
            isHudMinimized = true
            wasNavigating = true
        } else if (navState == null) {
            wasNavigating = false
        }
    }

    val initialCameraPosition = remember {
        if (latitude != null && longitude != null) {
            CameraPosition(
                bearing = 0.0,
                target = Position(longitude, latitude),
                tilt = 0.0,
                zoom = 16.0
            )
        } else {
            CameraPosition(
                bearing = 0.0,
                target = Position(0.0, 0.0),
                tilt = 0.0,
                zoom = 2.0
            )
        }
    }

    val cameraFollowMode = navState?.cameraFollowMode ?: CameraFollowMode.FOLLOW_HEAD_UP

    val styleUrl = mapStyleProvider.getStyleUrl(isDarkTheme = isDarkMap)
    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(styleUrl),
        initialCameraPosition = initialCameraPosition
    ) {
        val plannedRoute = navState?.route
        val plannedRouteCoords = remember(plannedRoute?.id) {
            plannedRoute?.geometry?.map { Pair(it.latitude, it.longitude) } ?: emptyList()
        }
        val plannedRouteGeoJson = remember(plannedRouteCoords) {
            if (plannedRouteCoords.size >= 2) lineStringJson(plannedRouteCoords) else EMPTY_GEOJSON
        }
        val plannedRouteSource = rememberGeoJsonSource(GeoJsonData.JsonString(plannedRouteGeoJson))
        LineLayer(
            id = "planned-route-line",
            source = plannedRouteSource,
            color = const(themeColors.arcLow),
            width = const(6.dp)
        )

        val destLat = navState?.destinationLatitude
        val destLon = navState?.destinationLongitude
        val destGeoJson = remember(destLat, destLon) {
            if (destLat != null && destLon != null && (destLat != 0.0 || destLon != 0.0)) {
                pointJson(destLat, destLon)
            } else {
                EMPTY_GEOJSON
            }
        }
        val destSource = rememberGeoJsonSource(GeoJsonData.JsonString(destGeoJson))
        CircleLayer(
            id = "destination-pin-halo",
            source = destSource,
            color = const(themeColors.gpsGood.copy(alpha = 0.30f)),
            radius = const(18.dp)
        )
        CircleLayer(
            id = "destination-pin-core",
            source = destSource,
            color = const(themeColors.gpsGood),
            radius = const(8.dp),
            strokeColor = const(themeColors.onSurface),
            strokeWidth = const(2.5.dp)
        )

        val lineGeoJson = remember(routeCoordinates) {
            if (routeCoordinates.size >= 2) lineStringJson(routeCoordinates) else EMPTY_GEOJSON
        }
        val lineSource = rememberGeoJsonSource(GeoJsonData.JsonString(lineGeoJson))
        LineLayer(
            id = "live-route-trail",
            source = lineSource,
            color = const(themeColors.accent),
            width = const(4.5.dp)
        )

        val puckGeoJson = remember(latitude, longitude) {
            if (latitude != null && longitude != null) pointJson(latitude, longitude) else EMPTY_GEOJSON
        }
        val puckSource = rememberGeoJsonSource(GeoJsonData.JsonString(puckGeoJson))

        CircleLayer(
            id = "rider-puck-halo",
            source = puckSource,
            color = const(themeColors.accent.copy(alpha = 0.28f)),
            radius = const(14.dp)
        )
        CircleLayer(
            id = "rider-puck-core",
            source = puckSource,
            color = const(themeColors.accent),
            radius = const(7.dp),
            strokeColor = const(themeColors.onAccent),
            strokeWidth = const(2.dp)
        )
    }

    LaunchedEffect(latitude, longitude, followRider, cameraFollowMode, bearingDegrees) {
        if (followRider && latitude != null && longitude != null && cameraFollowMode != CameraFollowMode.FREE) {
            try {
                val currentZoom = if (mapState.cameraPosition.zoom > 1.0) mapState.cameraPosition.zoom else 16.5
                val targetBearing = if (cameraFollowMode == CameraFollowMode.FOLLOW_HEAD_UP && bearingDegrees != null && speedKmh >= 3.0) {
                    bearingDegrees
                } else {
                    0.0
                }
                val targetTilt = if (cameraFollowMode == CameraFollowMode.FOLLOW_HEAD_UP && speedKmh >= 3.0) 35.0 else 0.0

                mapState.animateCameraPosition(
                    CameraPosition(
                        bearing = targetBearing,
                        target = Position(longitude, latitude),
                        tilt = targetTilt,
                        zoom = currentZoom
                    ),
                    CameraAnimation.Ease(duration = 500.milliseconds)
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            }
        }
    }

    LaunchedEffect(mapState) {
        mapState.events.collect { event ->
            when (event) {
                is MapEvent.StyleLoadFailed, is MapEvent.SourceDataFailed -> mapUnavailable = true
                is MapEvent.StyleLoaded -> mapUnavailable = false
                is MapEvent.CameraMoveStarted -> {
                    if (event.animated != true) {
                        followRider = false
                        onUserMapInteraction()
                    }
                }
                else -> {}
            }
        }
    }

    val uiOptions = remember {
        MapUiOptions {
            renderMode = AndroidRenderMode.Texture
        }
    }

    Box(modifier = modifier) {
        MaplibreMap(
            state = mapState,
            uiOptions = uiOptions,
            modifier = Modifier.fillMaxSize()
        )

        // Top Header Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onSwitchToCockpit() },
                    color = themeColors.surface.copy(alpha = 0.94f),
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = "Switch to Cockpit",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Cockpit",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onNavigateToDestination() },
                    color = themeColors.surface.copy(alpha = 0.94f),
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Navigation,
                            contentDescription = "Navigate to destination",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Route",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable {
                        followRider = true
                        onRecenterCamera()
                        if (latitude != null && longitude != null) {
                            coroutineScope.launch {
                                try {
                                    val isHeadUp = cameraFollowMode == CameraFollowMode.FOLLOW_HEAD_UP
                                    val targetBearing = if (isHeadUp && bearingDegrees != null && speedKmh >= 3.0) bearingDegrees else 0.0
                                    val targetTilt = if (isHeadUp && speedKmh >= 3.0) 35.0 else 0.0
                                    mapState.animateCameraPosition(
                                        CameraPosition(
                                            bearing = targetBearing,
                                            target = Position(longitude, latitude),
                                            tilt = targetTilt,
                                            zoom = 16.5
                                        ),
                                        CameraAnimation.Ease(duration = 500.milliseconds)
                                    )
                                } catch (_: Exception) {
                                }
                            }
                        }
                    },
                color = if (followRider) themeColors.accentContainer else themeColors.surface.copy(alpha = 0.94f),
                shadowElevation = 2.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.GpsFixed,
                        contentDescription = "Recenter on rider",
                        tint = if (followRider) themeColors.onAccentContainer else themeColors.mutedText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        if (navState != null) {
            NavigationTurnGuidanceCard(
                navState = navState,
                isMetric = isMetric,
                themeColors = themeColors,
                onManualReroute = onManualReroute,
                onDismissRerouteError = onDismissRerouteError,
                onToggleMute = onToggleMute,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 68.dp, start = 12.dp, end = 12.dp)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp)
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        if (dragAmount > 20) {
                            isHudMinimized = true
                        } else if (dragAmount < -20) {
                            isHudMinimized = false
                        }
                    }
                },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (navState != null) {
                NavigationBottomBar(
                    navState = navState,
                    isMetric = isMetric,
                    themeColors = themeColors,
                    onEndNavigation = onEndNavigation,
                    onToggleCameraMode = onToggleCameraMode,
                    onRecenterCamera = {
                        followRider = true
                        onRecenterCamera()
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapAttributionBadge(
                    attribution = mapStyleProvider.getAttribution(),
                    mapUnavailable = mapUnavailable,
                    themeColors = themeColors
                )

                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { isHudMinimized = !isHudMinimized },
                    color = themeColors.surface.copy(alpha = 0.94f),
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isHudMinimized) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isHudMinimized) "Show stats" else "Hide stats",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isHudMinimized) "Show stats" else "Hide stats",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }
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

        if (navState != null && navState.isArrived) {
            NavigationArrivalOverlay(
                destinationName = navState.destinationName,
                themeColors = themeColors,
                onFinishNavigation = onEndNavigation,
                onDismiss = onDismissArrival,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            )
        }
    }
}

@Composable
private fun RetroMapUnavailableFallback(
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    mapStyleProvider: MapStyleProvider,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToCockpit: () -> Unit,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    themeColors: ThemeColors,
    isIdle: Boolean = false,
    onStartClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.background(themeColors.background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp)),
                color = themeColors.surface
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Map unavailable",
                        color = themeColors.accent,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Map rendering is unavailable on this device architecture. All GPS telemetry and route recording remain active.",
                        color = themeColors.mutedText,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { onSwitchToCockpit() },
                color = themeColors.surface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = "Switch to Cockpit",
                        tint = themeColors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Cockpit",
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideAction
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MapAttributionBadge(
                attribution = mapStyleProvider.getAttribution(),
                mapUnavailable = true,
                themeColors = themeColors
            )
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
    }
}

@Composable
private fun RetroMiniCockpitCluster(
    stats: RideStats,
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    themeColors: ThemeColors,
    isIdle: Boolean = false,
    onStartClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showOverallStats by rememberSaveable { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = if (showOverallStats) 1 else 0,
        pageCount = { 2 }
    )

    LaunchedEffect(showOverallStats) {
        val target = if (showOverallStats) 1 else 0
        if (pagerState.currentPage != target) {
            pagerState.animateScrollToPage(target)
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        val pageOverall = pagerState.currentPage == 1
        if (pageOverall != showOverallStats) {
            showOverallStats = pageOverall
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        color = themeColors.surface.copy(alpha = 0.95f),
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isIdle && (isGpsLost || pauseState.isPaused || isSpeedAlert)) {
                val bannerColor = when {
                    isGpsLost || isSpeedAlert -> themeColors.gpsError
                    else -> themeColors.gpsWarning
                }
                val bannerText = when {
                    isGpsLost -> "GPS signal lost — distance paused"
                    pauseState == PauseState.AUTO_PAUSED -> "Auto-paused while stationary"
                    pauseState.isPaused -> "Ride paused"
                    else -> "Speed alert threshold reached"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(bannerColor.copy(alpha = if (themeColors.isLight) 0.16f else 0.22f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = bannerText,
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideStatus
                    )
                }
            } else if (isIdle && onSelectBikeClick != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(themeColors.surfaceVariant)
                        .clickable { onSelectBikeClick() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TwoWheeler,
                            contentDescription = "Motorcycle",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = bikeName ?: "No motorcycle selected",
                            color = if (bikeName != null) themeColors.onSurface else themeColors.mutedText,
                            style = MotoLogTelemetryTypography.midRideStatus,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (bikeName != null) "Switch" else "Select",
                            color = themeColors.accent,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Status Indicators & AAA Speed Readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RetroJewelLamp(
                        label = "Live",
                        isActive = !isIdle && !pauseState.isPaused && !isGpsLost,
                        color = JewelColor.GREEN,
                        themeColors = themeColors
                    )
                    RetroJewelLamp(
                        label = if (pauseState == PauseState.AUTO_PAUSED) "Auto" else "Pause",
                        isActive = !isIdle && pauseState.isPaused,
                        color = JewelColor.AMBER,
                        themeColors = themeColors,
                        shouldBlink = true
                    )
                    RetroJewelLamp(
                        label = "GPS",
                        isActive = !isIdle && isGpsLost,
                        color = JewelColor.RED,
                        themeColors = themeColors,
                        shouldBlink = true
                    )
                }

                val displaySpeed = if (isMetric) speedKmh else speedKmh * 0.621371
                val unitLabel = if (isMetric) "km/h" else "mph"
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = displaySpeed.toInt().coerceAtLeast(0).toString(),
                        color = themeColors.onSurface,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = TelemetryNumericFontFamily,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = TABULAR_NUMERIC_FEATURE)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = unitLabel,
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideUnit,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }

            MovingOverallModeToggle(
                showOverallStats = showOverallStats,
                onSelectMode = { wantOverall ->
                    showOverallStats = wantOverall
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(if (wantOverall) 1 else 0)
                    }
                },
                themeColors = themeColors
            )

            // Swipeable metric row (>= 16sp labels + tabular values)
            val totalDistKm = stats.totalDistanceMeters / 1000.0
            val distanceDisplay = if (isMetric) totalDistKm else totalDistKm * 0.621371
            val distanceUnit = if (isMetric) "km" else "mi"
            val speedUnit = if (isMetric) "km/h" else "mph"

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth()
            ) { page ->
                val isOverallPage = page == 1
                val selectedAvgKmh = if (isOverallPage) stats.avgOverallSpeedKmh else stats.avgMovingSpeedKmh
                val avgSpeedDisplay = if (isMetric) selectedAvgKmh else selectedAvgKmh * 0.621371
                val timeDisplayMs = if (isOverallPage) stats.elapsedTimeMs else stats.movingTimeMs

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MapStatTile(
                        label = "Trip",
                        value = "${String.format(Locale.US, "%.1f", distanceDisplay)} $distanceUnit",
                        themeColors = themeColors,
                        modifier = Modifier.weight(1f)
                    )
                    MapStatTile(
                        label = if (isOverallPage) "Total" else "Moving",
                        value = CockpitUtils.formatDurationMs(timeDisplayMs),
                        themeColors = themeColors,
                        modifier = Modifier.weight(1f)
                    )
                    MapStatTile(
                        label = "Avg",
                        value = "${avgSpeedDisplay.toInt()} $speedUnit",
                        themeColors = themeColors,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (isIdle) {
                Button(
                    onClick = onStartClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.accent,
                        contentColor = themeColors.onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Text(
                        text = "Start ride",
                        style = MotoLogTelemetryTypography.midRideAction.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            } else {
                ThemedCockpitControlsRow(
                    isPaused = pauseState.isPaused,
                    onPauseClick = onPauseClick,
                    onResumeClick = onResumeClick,
                    onStopConfirmed = onStopConfirmed,
                    themeColors = themeColors
                )
            }
        }
    }
}

@Composable
private fun MapStatTile(
    label: String,
    value: String,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(themeColors.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            color = themeColors.mutedText,
            style = MotoLogTelemetryTypography.midRideLabel,
            maxLines = 1
        )
        Text(
            text = value,
            color = themeColors.onSurface,
            style = MotoLogTelemetryTypography.midRideStatus.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = TABULAR_NUMERIC_FEATURE
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun MapAttributionBadge(
    attribution: String,
    mapUnavailable: Boolean,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") } },
        color = themeColors.surface.copy(alpha = 0.88f)
    ) {
        Text(
            text = if (mapUnavailable) "Map offline • $attribution" else attribution,
            style = MaterialTheme.typography.bodySmall,
            color = themeColors.mutedText,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun RetroCompactMinimizedHudPill(
    speedKmh: Double,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    themeColors: ThemeColors,
    isIdle: Boolean = false,
    onStartClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val displaySpeed = if (isMetric) speedKmh else speedKmh * 0.621371
    val speedUnit = if (isMetric) "km/h" else "mph"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)),
        color = themeColors.surface.copy(alpha = 0.95f),
        shadowElevation = 3.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RetroJewelLamp(
                    label = when {
                        isGpsLost -> "GPS"
                        pauseState == PauseState.AUTO_PAUSED -> "Auto"
                        pauseState.isPaused -> "Pause"
                        else -> "Live"
                    },
                    isActive = !isIdle,
                    color = if (isGpsLost) JewelColor.RED else if (pauseState.isPaused) JewelColor.AMBER else JewelColor.GREEN,
                    themeColors = themeColors,
                    shouldBlink = pauseState.isPaused || isGpsLost
                )

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = String.format(Locale.US, "%.0f", displaySpeed),
                        color = themeColors.onSurface,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = TelemetryNumericFontFamily,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = TABULAR_NUMERIC_FEATURE)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = speedUnit,
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideUnit,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }

            if (isIdle) {
                Button(
                    onClick = onStartClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.accent,
                        contentColor = themeColors.onAccent
                    ),
                    modifier = Modifier.height(56.dp)
                ) {
                    Text(
                        text = "Start ride",
                        style = MotoLogTelemetryTypography.midRideAction.copy(fontWeight = FontWeight.Bold)
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = {
                            if (pauseState.isPaused) onResumeClick() else onPauseClick()
                        },
                        modifier = Modifier
                            .height(56.dp)
                            .widthIn(min = 84.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (pauseState.isPaused) themeColors.accent else themeColors.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (pauseState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = null,
                                tint = if (pauseState.isPaused) themeColors.onAccent else themeColors.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (pauseState.isPaused) "Resume" else "Pause",
                                color = if (pauseState.isPaused) themeColors.onAccent else themeColors.onSurface,
                                style = MotoLogTelemetryTypography.midRideAction
                            )
                        }
                    }

                    RetroHoldToStopButton(
                        onStopConfirmed = onStopConfirmed,
                        label = "Hold stop",
                        modifier = Modifier
                            .widthIn(min = 124.dp)
                            .height(56.dp)
                    )
                }
            }
        }
    }
}

/**
 * Top turn-by-turn guidance card for glanceable rider navigation.
 */
@Composable
fun NavigationTurnGuidanceCard(
    navState: NavigationUiState.Navigating,
    isMetric: Boolean,
    themeColors: ThemeColors = MaterialTheme.motoColors,
    onManualReroute: () -> Unit = {},
    onDismissRerouteError: () -> Unit = {},
    onToggleMute: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        color = themeColors.surface.copy(alpha = 0.95f),
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (navState.rerouteErrorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(themeColors.gpsError.copy(alpha = 0.20f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = navState.rerouteErrorMessage,
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideStatus,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onManualReroute() },
                            color = themeColors.gpsError
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = "Retry",
                                    color = SemanticGpsColors.OnSemanticDark,
                                    style = MotoLogTelemetryTypography.midRideAction
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onDismissRerouteError() },
                            color = themeColors.surfaceVariant
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = themeColors.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            } else if (navState.isRerouting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(themeColors.accentContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.5.dp,
                        color = themeColors.onAccentContainer
                    )
                    Text(
                        text = "Recalculating route...",
                        color = themeColors.onAccentContainer,
                        style = MotoLogTelemetryTypography.midRideStatus
                    )
                }
            } else if (navState.isOffRouteWarning) {
                val devDist = CockpitUtils.formatDistance(navState.progress.crossTrackDistanceMeters, isMetric)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(themeColors.gpsWarning.copy(alpha = 0.20f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Off route",
                            tint = themeColors.gpsWarning,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Off route ($devDist)",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideStatus
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onManualReroute() },
                        color = themeColors.surfaceVariant
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = "Reroute",
                                color = themeColors.onSurface,
                                style = MotoLogTelemetryTypography.midRideAction
                            )
                        }
                    }
                }
            } else if (navState.isGpsLost) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(themeColors.gpsError.copy(alpha = 0.20f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.GpsOff,
                        contentDescription = "GPS signal lost",
                        tint = themeColors.gpsError,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "GPS signal lost — holding position",
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideStatus
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = themeColors.accentContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ManeuverIcon(
                            maneuverType = navState.currentInstruction?.maneuverType ?: ManeuverType.CONTINUE,
                            tint = themeColors.onAccentContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val formattedDist = CockpitUtils.formatDistance(navState.distanceToNextManeuverMeters, isMetric)
                    Text(
                        text = formattedDist,
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.statValue
                    )
                    Text(
                        text = navState.currentInstruction?.streetName
                            ?: navState.currentInstruction?.instructionText
                            ?: "Continue along route",
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideLabel,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleMute() },
                    color = if (navState.isMuted) themeColors.gpsWarning.copy(alpha = 0.20f) else themeColors.surfaceVariant
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (navState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (navState.isMuted) "Unmute voice guidance" else "Mute voice guidance",
                            tint = if (navState.isMuted) themeColors.gpsWarning else themeColors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            navState.nextInstruction?.let { next ->
                Text(
                    text = "Then: ${next.instructionText}",
                    color = themeColors.mutedText,
                    style = MotoLogTelemetryTypography.midRideLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Bottom navigation metrics card displaying remaining distance, time, ETA, camera toggle, and End action.
 */
@Composable
fun NavigationBottomBar(
    navState: NavigationUiState.Navigating,
    isMetric: Boolean,
    themeColors: ThemeColors = MaterialTheme.motoColors,
    onEndNavigation: () -> Unit,
    onToggleCameraMode: () -> Unit,
    onRecenterCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        color = themeColors.surface.copy(alpha = 0.95f),
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Remaining",
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideLabel
                    )
                    Text(
                        text = CockpitUtils.formatDistance(navState.remainingDistanceMeters, isMetric),
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.statValue
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    val etaFormatted = CockpitUtils.formatEta(navState.etaTimestampEpochMs)
                    val minutesRemaining = (navState.remainingDurationSeconds / 60).coerceAtLeast(0)
                    Text(
                        text = "ETA $etaFormatted",
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideLabel.copy(
                            fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                        )
                    )
                    Text(
                        text = if (minutesRemaining >= 60) {
                            "${minutesRemaining / 60}h ${minutesRemaining % 60}m"
                        } else {
                            "$minutesRemaining min"
                        },
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.statValue
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = themeColors.accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = navState.destinationName,
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.midRideLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleCameraMode() },
                    color = themeColors.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = "Toggle camera perspective",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (navState.cameraFollowMode == CameraFollowMode.FOLLOW_HEAD_UP) "Head-up" else "North-up",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }

                if (navState.cameraFollowMode == CameraFollowMode.FREE) {
                    Surface(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onRecenterCamera() },
                        color = themeColors.accentContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GpsFixed,
                                contentDescription = "Recenter",
                                tint = themeColors.onAccentContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Recenter",
                                color = themeColors.onAccentContainer,
                                style = MotoLogTelemetryTypography.midRideAction
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = onEndNavigation,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.gpsError,
                        contentColor = SemanticGpsColors.OnSemanticDark
                    ),
                    modifier = Modifier.height(52.dp)
                ) {
                    Text(
                        text = "End route",
                        style = MotoLogTelemetryTypography.midRideAction.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

/**
 * Arrival confirmation overlay displayed when rider reaches the destination.
 */
@Composable
fun NavigationArrivalOverlay(
    destinationName: String,
    themeColors: ThemeColors = MaterialTheme.motoColors,
    onFinishNavigation: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp)),
        color = themeColors.surface,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = themeColors.gpsGood.copy(alpha = 0.2f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Arrived",
                        tint = themeColors.gpsGood,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            Text(
                text = "Arrived at destination",
                color = themeColors.onSurface,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = destinationName,
                color = themeColors.mutedText,
                style = MotoLogTelemetryTypography.midRideLabel,
                textAlign = TextAlign.Center
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onFinishNavigation,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.accent,
                        contentColor = themeColors.onAccent
                    )
                ) {
                    Text(
                        text = "Finish route",
                        style = MotoLogTelemetryTypography.midRideAction.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Surface(
                    modifier = Modifier
                        .height(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onDismiss() },
                    color = themeColors.surfaceVariant
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Keep map",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }
            }
        }
    }
}

/**
 * Directional maneuver icon renderer.
 */
@Composable
fun ManeuverIcon(
    maneuverType: ManeuverType,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val (icon, rotation) = when (maneuverType) {
        ManeuverType.DEPART, ManeuverType.CONTINUE -> Icons.Default.ArrowUpward to 0f
        ManeuverType.TURN_SLIGHT_LEFT -> Icons.Default.ArrowUpward to -45f
        ManeuverType.TURN_LEFT -> Icons.AutoMirrored.Filled.ArrowBack to 0f
        ManeuverType.TURN_SHARP_LEFT -> Icons.Default.ArrowUpward to -135f
        ManeuverType.TURN_SLIGHT_RIGHT -> Icons.Default.ArrowUpward to 45f
        ManeuverType.TURN_RIGHT -> Icons.AutoMirrored.Filled.ArrowForward to 0f
        ManeuverType.TURN_SHARP_RIGHT -> Icons.Default.ArrowUpward to 135f
        ManeuverType.U_TURN -> Icons.Default.Refresh to 180f
        ManeuverType.ROUNDABOUT -> Icons.Default.Refresh to 0f
        ManeuverType.MERGE, ManeuverType.RAMP, ManeuverType.FORK -> Icons.Default.ArrowUpward to 0f
        ManeuverType.ARRIVE -> Icons.Default.Place to 0f
        ManeuverType.UNKNOWN -> Icons.Default.Navigation to 0f
    }
    Icon(
        imageVector = icon,
        contentDescription = maneuverType.name,
        tint = tint,
        modifier = modifier.rotate(rotation)
    )
}

private const val EMPTY_GEOJSON = "{\"type\":\"FeatureCollection\",\"features\":[]}"

private fun lineStringJson(points: List<Pair<Double, Double>>): String =
    "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[${points.joinToString { "[${it.second},${it.first}]" }}]}}"

private fun pointJson(latitude: Double, longitude: Double): String =
    "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[${longitude},${latitude}]}}"
