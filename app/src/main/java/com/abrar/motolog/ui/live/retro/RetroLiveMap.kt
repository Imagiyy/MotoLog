package com.abrar.motolog.ui.live.retro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import com.abrar.motolog.data.map.MapSupport
import com.abrar.motolog.shared.domain.map.MapStyleProvider
import com.abrar.motolog.shared.domain.model.ManeuverType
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
import org.maplibre.compose.camera.CubicBezier
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.expressions.value.IconPitchAlignment
import org.maplibre.compose.expressions.value.IconRotationAlignment
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.layers.SymbolLayer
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
    bikeName: String? = null,
    onSelectBikeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    themeColors: ThemeColors = MaterialTheme.motoColors,
    isIdle: Boolean = false,
    onStartClick: () -> Unit = {},
    statusBanner: LiveStatusBanner? = null,
    onMarkSpot: (() -> Unit)? = null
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
            statusBanner = statusBanner,
            modifier = modifier
        )
        return
    }

    var mapUnavailable by remember { mutableStateOf(false) }
    // Saveable so rotating mid-ride keeps the rider's follow/free-pan choice.
    var followRider by rememberSaveable { mutableStateOf(true) }
    // Last camera position, saved across rotation so the map doesn't jump back to the default.
    var savedCamera by rememberSaveable { mutableStateOf<List<Double>?>(null) }
    // The map is always the light style, whatever the app theme.
    val isDarkMap = false
    val coroutineScope = rememberCoroutineScope()

    val navState = navigationUiState as? NavigationUiState.Navigating

    val initialCameraPosition = remember {
        val saved = savedCamera
        when {
            saved != null && saved.size == 5 -> CameraPosition(
                bearing = saved[0],
                target = Position(saved[1], saved[2]),
                tilt = saved[3],
                zoom = saved[4]
            )
            latitude != null && longitude != null -> CameraPosition(
                bearing = 0.0,
                target = Position(longitude, latitude),
                tilt = 0.0,
                zoom = 16.0
            )
            else -> CameraPosition(
                bearing = 0.0,
                target = Position(0.0, 0.0),
                tilt = 0.0,
                zoom = 2.0
            )
        }
    }

    val cameraFollowMode = navState?.cameraFollowMode ?: CameraFollowMode.FOLLOW_HEAD_UP
    val isNavigating = navState != null

    // Continuous marker position between GPS fixes (see RiderPoseAnimator).
    val riderPose = rememberRiderPose(latitude, longitude, bearingDegrees, speedKmh)
    val arrowPainter = rememberVectorPainter(NavigationArrowIcon)

    val styleUrl = mapStyleProvider.getStyleUrl(isDarkTheme = isDarkMap)
    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(styleUrl),
        initialCameraPosition = initialCameraPosition
    ) {
        // Ride trail (published, simplified polyline) plus a live tail that follows the marker every
        // frame, so the line no longer lags several seconds behind the bike.
        val lineGeoJson = remember(routeCoordinates) {
            if (routeCoordinates.size >= 2) lineStringJson(routeCoordinates) else EMPTY_GEOJSON
        }
        val lineSource = rememberGeoJsonSource(GeoJsonData.JsonString(lineGeoJson))
        LineLayer(
            id = "live-route-trail",
            source = lineSource,
            color = const(themeColors.accent),
            width = const(if (isNavigating) 3.5.dp else 4.5.dp),
            cap = const(LineCap.Round),
            join = const(LineJoin.Round)
        )
        LiveTrailTail(
            routeCoordinates = routeCoordinates,
            latitude = latitude,
            longitude = longitude,
            animator = riderPose,
            color = themeColors.accent,
            width = if (isNavigating) 3.5.dp else 4.5.dp
        )

        // Planned route, Google Maps style: dark casing under a bright line, and only the part still
        // ahead of the rider (the ridden part disappears behind the marker).
        val plannedRoute = navState?.route
        val segmentIndex = navState?.progress?.nearestPointIndex ?: 0
        val remainingGeoJson = remember(plannedRoute?.id, segmentIndex, latitude, longitude) {
            val geometry = plannedRoute?.geometry.orEmpty()
            if (geometry.size < 2) {
                EMPTY_GEOJSON
            } else {
                val idx = segmentIndex.coerceIn(0, geometry.size - 2)
                val a = geometry[idx]
                val b = geometry[idx + 1]
                val start = if (latitude != null && longitude != null) {
                    projectOntoSegment(latitude, longitude, a.latitude, a.longitude, b.latitude, b.longitude)
                } else {
                    a.latitude to a.longitude
                }
                val coords = ArrayList<Pair<Double, Double>>(geometry.size - idx)
                coords.add(start)
                for (i in idx + 1 until geometry.size) coords.add(geometry[i].latitude to geometry[i].longitude)
                if (coords.size >= 2) lineStringJson(coords) else EMPTY_GEOJSON
            }
        }
        val plannedRouteSource = rememberGeoJsonSource(GeoJsonData.JsonString(remainingGeoJson))
        LineLayer(
            id = "planned-route-casing",
            source = plannedRouteSource,
            color = const(NavRouteCasingColor),
            width = const(11.dp),
            cap = const(LineCap.Round),
            join = const(LineJoin.Round)
        )
        LineLayer(
            id = "planned-route-line",
            source = plannedRouteSource,
            color = const(NavRouteColor),
            width = const(7.dp),
            cap = const(LineCap.Round),
            join = const(LineJoin.Round)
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
            color = const(NavDestinationColor.copy(alpha = 0.30f)),
            radius = const(18.dp)
        )
        CircleLayer(
            id = "destination-pin-core",
            source = destSource,
            color = const(NavDestinationColor),
            radius = const(8.dp),
            strokeColor = const(Color.White),
            strokeWidth = const(2.5.dp)
        )

        RiderMarker(
            animator = riderPose,
            arrowPainter = arrowPainter,
            accent = if (isNavigating) NavRouteColor else themeColors.accent
        )
    }

    // Camera follow: on every fix, glide linearly to the fix over the same duration as the marker,
    // so the two move together at the display frame rate instead of easing in and out once a second.
    val heldBearing = riderPose.target?.bearingDegrees
    val isHeadUp = cameraFollowMode == CameraFollowMode.FOLLOW_HEAD_UP
    var smoothedSpeedKmh by remember { mutableDoubleStateOf(speedKmh) }
    // Bumped by the Re-centre button; the follow effect answers it with one eased fly-back.
    var recenterRequest by remember { mutableIntStateOf(0) }
    var handledRecenter by remember { mutableIntStateOf(0) }
    LaunchedEffect(riderPose.fixSequence, followRider, cameraFollowMode, isNavigating, recenterRequest) {
        smoothedSpeedKmh += (speedKmh - smoothedSpeedKmh) * 0.2
        val target = riderPose.target ?: return@LaunchedEffect
        if (!followRider || cameraFollowMode == CameraFollowMode.FREE) return@LaunchedEffect
        val isRecenter = recenterRequest != handledRecenter
        handledRecenter = recenterRequest
        try {
            val current = mapState.cameraPosition
            val zoom = when {
                isNavigating -> RiderPoseAnimator.navigationZoomForSpeed(smoothedSpeedKmh)
                isRecenter || current.zoom < 10.0 -> 16.5
                else -> current.zoom
            }
            val bearing = if (isHeadUp) target.bearingDegrees ?: current.bearing else 0.0
            val tilt = when {
                !isHeadUp -> 0.0
                isNavigating -> NAV_TILT_DEGREES
                target.bearingDegrees != null -> RIDE_TILT_DEGREES
                else -> 0.0
            }
            val duration = riderPose.glideDurationMs.coerceAtLeast(RiderPoseAnimator.MIN_GLIDE_MS)
            // Fly back to the marker where it is now (eased), or glide with it to the latest fix (linear).
            val pose = if (isRecenter) riderPose.pose ?: target else target
            mapState.animateCameraPosition(
                CameraPosition(
                    bearing = bearing,
                    target = Position(pose.longitude, pose.latitude),
                    tilt = tilt,
                    zoom = zoom
                ),
                if (isRecenter) {
                    CameraAnimation.Ease(duration = RECENTER_ANIMATION_MS.milliseconds)
                } else {
                    CameraAnimation.Ease(duration = duration.milliseconds, easing = CubicBezier.Linear)
                }
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
        }
    }

    LaunchedEffect(mapState) {
        mapState.events.collect { event ->
            when (event) {
                is MapEvent.StyleLoadFailed, is MapEvent.SourceDataFailed -> mapUnavailable = true
                is MapEvent.StyleLoaded -> mapUnavailable = false
                else -> {}
            }
        }
    }

    LaunchedEffect(mapState) {
        snapshotFlow { mapState.cameraPosition }
            .collect { pos ->
                if (pos.zoom > 1.0) {
                    savedCamera = listOf(pos.bearing, pos.target.longitude, pos.target.latitude, pos.tilt, pos.zoom)
                }
            }
    }

    val uiOptions = remember {
        MapUiOptions {
            renderMode = AndroidRenderMode.Texture
        }
    }

    RetroLiveMapLayout(
        stats = stats,
        speedKmh = speedKmh,
        isMetric = isMetric,
        pauseState = pauseState,
        isGpsLost = isGpsLost,
        isSpeedAlert = isSpeedAlert,
        attribution = mapStyleProvider.getAttribution(),
        mapUnavailable = mapUnavailable,
        navState = navState,
        // No position yet means nothing to re-centre on, so the button stays hidden.
        isFollowingRider = (followRider && cameraFollowMode != CameraFollowMode.FREE) || riderPose.target == null,
        onRecenterClick = {
            followRider = true
            recenterRequest++
            onRecenterCamera()
        },
        onNavRecenterClick = {
            followRider = true
            recenterRequest++
            onRecenterCamera()
        },
        onPauseClick = onPauseClick,
        onResumeClick = onResumeClick,
        onStopConfirmed = onStopConfirmed,
        onSwitchToCockpit = onSwitchToCockpit,
        onNavigateToDestination = onNavigateToDestination,
        onEndNavigation = onEndNavigation,
        onToggleCameraMode = onToggleCameraMode,
        onDismissArrival = onDismissArrival,
        onManualReroute = onManualReroute,
        onDismissRerouteError = onDismissRerouteError,
        onToggleMute = onToggleMute,
        bikeName = bikeName,
        onSelectBikeClick = onSelectBikeClick,
        themeColors = themeColors,
        isIdle = isIdle,
        onStartClick = onStartClick,
        modifier = modifier,
        statusBanner = statusBanner,
        onMarkSpot = onMarkSpot
    ) { cameraPadding ->
        // cameraPadding keeps the rider puck centred in the part of the map that is not
        // covered by HUD cards, and moves MapLibre's logo/attribution ornaments with it.
        // While navigating head-up, push the marker into the lower part of the visible map (as Google
        // Maps does) so the road ahead gets most of the screen.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val layoutDirection = LocalLayoutDirection.current
            val visibleHeight = maxHeight - cameraPadding.calculateTopPadding() - cameraPadding.calculateBottomPadding()
            val lookAhead = if (isNavigating && isHeadUp && followRider) {
                (visibleHeight * NAV_LOOK_AHEAD_FRACTION).coerceAtLeast(0.dp)
            } else {
                0.dp
            }
            val padding = PaddingValues(
                start = cameraPadding.calculateStartPadding(layoutDirection),
                end = cameraPadding.calculateEndPadding(layoutDirection),
                top = cameraPadding.calculateTopPadding() + lookAhead,
                bottom = cameraPadding.calculateBottomPadding()
            )
            MaplibreMap(
                state = mapState,
                cameraPadding = padding,
                uiOptions = uiOptions,
                modifier = Modifier
                    .fillMaxSize()
                    .detectMapPan {
                        // Only a real drag or pinch by the rider stops following; the map's own
                        // camera moves never do (they used to, so Re-centre flickered and gave up).
                        if (followRider) {
                            followRider = false
                            onUserMapInteraction()
                        }
                    }
            ) {
                // No default ornaments: the library's logo and expanding credit bar floated over the
                // road and duplicated our own credit chip (MapAttributionBadge), which carries the
                // OpenStreetMap licence notice instead.
            }
        }
    }
}

/**
 * Calls [onPan] once per gesture when a finger moves beyond touch slop or a second finger lands
 * (pinch / rotate / tilt). Observes the Initial pass without consuming, so the map still gets every
 * event and a plain tap does not count.
 */
private fun Modifier.detectMapPan(onPan: () -> Unit): Modifier = pointerInput(Unit) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var reported = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (!reported) {
                val moved = pressed.any { (it.position - down.position).getDistance() > slop }
                if (pressed.size >= 2 || moved) {
                    reported = true
                    onPan()
                }
            }
        }
    }
}

/** Live tail of the ride trail: last published point, fixes since then, and the gliding marker. */
@Composable
private fun LiveTrailTail(
    routeCoordinates: List<Pair<Double, Double>>,
    latitude: Double?,
    longitude: Double?,
    animator: RiderPoseAnimator,
    color: Color,
    width: Dp
) {
    val tail = remember(routeCoordinates) { mutableStateListOf<Pair<Double, Double>>() }
    LaunchedEffect(routeCoordinates, latitude, longitude) {
        if (latitude == null || longitude == null) return@LaunchedEffect
        val p = latitude to longitude
        if (tail.lastOrNull() != p && routeCoordinates.lastOrNull() != p) tail.add(p)
    }
    val pose = animator.pose
    val geoJson = run {
        val anchor = routeCoordinates.lastOrNull()
        val points = ArrayList<Pair<Double, Double>>(tail.size + 2)
        if (anchor != null) points.add(anchor)
        // The newest fix is where the marker is gliding to; draw up to the marker, not past it.
        val settled = if (pose != null && tail.isNotEmpty()) tail.subList(0, tail.size - 1) else tail
        points.addAll(settled)
        if (pose != null) points.add(pose.latitude to pose.longitude)
        if (points.size >= 2) lineStringJson(points) else EMPTY_GEOJSON
    }
    val source = rememberGeoJsonSource(GeoJsonData.JsonString(geoJson))
    LineLayer(
        id = "live-route-trail-tail",
        source = source,
        color = const(color),
        width = const(width),
        cap = const(LineCap.Round),
        join = const(LineJoin.Round)
    )
}

/** Rider marker: a heading arrow lying flat on the map once a direction is known, a dot before that. */
@Composable
private fun RiderMarker(
    animator: RiderPoseAnimator,
    arrowPainter: Painter,
    accent: Color
) {
    val pose = animator.pose
    val geoJson = if (pose != null) pointJson(pose.latitude, pose.longitude) else EMPTY_GEOJSON
    val source = rememberGeoJsonSource(GeoJsonData.JsonString(geoJson))
    val bearing = pose?.bearingDegrees
    CircleLayer(
        id = "rider-puck-halo",
        source = source,
        color = const(accent.copy(alpha = 0.20f)),
        radius = const(if (bearing != null) 22.dp else 14.dp)
    )
    if (bearing == null) {
        CircleLayer(
            id = "rider-puck-core",
            source = source,
            color = const(accent),
            radius = const(8.dp),
            strokeColor = const(Color.White),
            strokeWidth = const(2.5.dp)
        )
    } else {
        SymbolLayer(
            id = "rider-puck-arrow",
            source = source,
            iconImage = image(arrowPainter, DpSize(34.dp, 34.dp)),
            iconRotate = const(bearing.toFloat()),
            iconRotationAlignment = const(IconRotationAlignment.Map),
            iconPitchAlignment = const(IconPitchAlignment.Map),
            iconAllowOverlap = const(true),
            iconIgnorePlacement = const(true)
        )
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
    statusBanner: LiveStatusBanner? = null,
    modifier: Modifier = Modifier
) {
    // One scrolling column: the notice, controls and stats can never overlap or be clipped,
    // whatever the orientation or screen height.
    Column(
        modifier = modifier
            .background(themeColors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MapPillButton(
            icon = Icons.Default.Speed,
            label = "Cockpit",
            contentDescription = "Switch to Cockpit",
            onClick = onSwitchToCockpit,
            themeColors = themeColors
        )
        if (statusBanner != null) {
            LocationIssueBanner(
                message = statusBanner.message,
                isBlocking = statusBanner.isBlocking,
                themeColors = themeColors
            )
        }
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
        MapAttributionBadge(
            attribution = mapStyleProvider.getAttribution(),
            mapUnavailable = true,
            themeColors = themeColors
        )
    }
}

@Composable
internal fun RetroMiniCockpitCluster(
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
    modifier: Modifier = Modifier,
    /** False when speed + Pause/Stop are pinned elsewhere (landscape side panel). */
    showSpeedAndControls: Boolean = true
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
        color = themeColors.surface,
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
                if (showSpeedAndControls) Row(verticalAlignment = Alignment.Bottom) {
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

            if (!showSpeedAndControls) {
                // Speed and ride controls are pinned in the landscape side panel.
            } else if (isIdle) {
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
internal fun MapAttributionBadge(
    attribution: String,
    mapUnavailable: Boolean,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    // Shown in full at first (licence requirement), then folded into a small (i) chip that
    // re-opens it, so the credit never sits over the road while riding.
    var expanded by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(expanded, mapUnavailable) {
        if (expanded && !mapUnavailable) {
            kotlinx.coroutines.delay(ATTRIBUTION_VISIBLE_MS)
            expanded = false
        }
    }
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(if (expanded || mapUnavailable) 8.dp else 14.dp))
            .clickable {
                if (expanded || mapUnavailable) {
                    runCatching { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                } else {
                    expanded = true
                }
            },
        color = themeColors.surface.copy(alpha = 0.85f)
    ) {
        if (expanded || mapUnavailable) {
            Text(
                text = if (mapUnavailable) "Map offline • $attribution" else attribution,
                style = MaterialTheme.typography.bodySmall,
                color = themeColors.mutedText,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        } else {
            Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "Map data credits: $attribution",
                    tint = themeColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun RetroCompactMinimizedHudPill(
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
    modifier: Modifier = Modifier,
    speedFontSize: TextUnit = 28.sp
) {
    val displaySpeed = if (isMetric) speedKmh else speedKmh * 0.621371
    val speedUnit = if (isMetric) "km/h" else "mph"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)),
        color = themeColors.surface,
        shadowElevation = 3.dp
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Speed + Pause + Hold-stop need ~400dp in one row; on narrower containers
            // (small portrait phones, the landscape side panel) stack them instead of clipping.
            val stacked = maxWidth < HUD_PILL_SINGLE_ROW_MIN_WIDTH

            val speedBlock: @Composable () -> Unit = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RetroJewelLamp(
                        label = when {
                            isGpsLost -> "GPS"
                            pauseState == PauseState.AUTO_PAUSED -> "Auto"
                            pauseState.isPaused -> "Pause"
                            isSpeedAlert -> "Alert"
                            else -> "Live"
                        },
                        isActive = !isIdle,
                        color = if (isGpsLost || isSpeedAlert) JewelColor.RED else if (pauseState.isPaused) JewelColor.AMBER else JewelColor.GREEN,
                        themeColors = themeColors,
                        shouldBlink = pauseState.isPaused || isGpsLost
                    )

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = String.format(Locale.US, "%.0f", displaySpeed.coerceAtLeast(0.0)),
                            color = themeColors.onSurface,
                            fontSize = speedFontSize,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = TelemetryNumericFontFamily,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = TABULAR_NUMERIC_FEATURE),
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = speedUnit,
                            color = themeColors.mutedText,
                            style = MotoLogTelemetryTypography.midRideUnit,
                            modifier = Modifier.padding(bottom = 3.dp),
                            maxLines = 1
                        )
                    }
                    if (!isIdle) LeanReadout(themeColors = themeColors)
                }
            }

            val startButton: @Composable (Modifier) -> Unit = { mod ->
                Button(
                    onClick = onStartClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.accent,
                        contentColor = themeColors.onAccent
                    ),
                    modifier = mod.height(56.dp)
                ) {
                    Text(
                        text = "Start ride",
                        style = MotoLogTelemetryTypography.midRideAction.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }

            val pauseButton: @Composable (Modifier) -> Unit = { mod ->
                Surface(
                    onClick = {
                        if (pauseState.isPaused) onResumeClick() else onPauseClick()
                    },
                    modifier = mod.height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = if (pauseState.isPaused) themeColors.accent else themeColors.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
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
                            style = MotoLogTelemetryTypography.midRideAction,
                            maxLines = 1
                        )
                    }
                }
            }

            if (stacked) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedBlock()
                    if (isIdle) {
                        startButton(Modifier.fillMaxWidth())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pauseButton(Modifier.weight(1f))
                            RetroHoldToStopButton(
                                onStopConfirmed = onStopConfirmed,
                                label = "Hold stop",
                                modifier = Modifier
                                    .weight(1.2f)
                                    .height(56.dp)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    speedBlock()
                    if (isIdle) {
                        startButton(Modifier)
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pauseButton(Modifier.widthIn(min = 84.dp))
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
    }
}

internal val HUD_PILL_SINGLE_ROW_MIN_WIDTH = 400.dp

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
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        color = themeColors.surface,
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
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
                    modifier = Modifier.size(if (compact) 48.dp else 52.dp),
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
                    val primaryText = bannerInstructionText(navState)
                    Text(
                        text = primaryText,
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideLabel,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val roadName = navState.currentRoadName
                    if (!roadName.isNullOrBlank() && !primaryText.contains(roadName, ignoreCase = true)) {
                        Text(
                            text = "On $roadName",
                            color = themeColors.mutedText,
                            style = MotoLogTelemetryTypography.midRideLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(56.dp)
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
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        color = themeColors.surface,
        shadowElevation = 3.dp
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // FlowRow: North-up + Recenter + End route don't fit one row on narrow
            // phones or in the landscape side panel, so wrap instead of clipping End route.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .height(56.dp)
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
                            .height(56.dp)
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

                Button(
                    onClick = onEndNavigation,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.gpsError,
                        contentColor = SemanticGpsColors.OnSemanticDark
                    ),
                    modifier = Modifier.height(56.dp)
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
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp)),
        color = themeColors.surface,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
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
                        .height(56.dp),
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
                        .height(56.dp)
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

/**
 * Main banner line. Prefers the navigation engine's ready-made text ("Continue on NH44",
 * "Turn right onto MG Road", "Arrive at destination"), then the instruction itself.
 */
internal fun bannerInstructionText(navState: NavigationUiState.Navigating): String =
    navState.primaryInstructionText.ifBlank {
        navState.currentInstruction?.instructionText?.takeIf { it.isNotBlank() }
            ?: navState.currentInstruction?.streetName?.takeIf { it.isNotBlank() }
            ?: "Continue along route"
    }

private const val EMPTY_GEOJSON = "{\"type\":\"FeatureCollection\",\"features\":[]}"

private fun lineStringJson(points: List<Pair<Double, Double>>): String =
    "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[${points.joinToString { "[${it.second},${it.first}]" }}]}}"

private fun pointJson(latitude: Double, longitude: Double): String =
    "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[${longitude},${latitude}]}}"
