package com.abrar.motolog.ui.history.detail

import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import kotlin.math.roundToInt
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.OutlinedButton
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.ui.garage.RegistrationPlateBadge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import com.abrar.motolog.shared.domain.engine.RideProfileSeries
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.model.RideSplit
import com.abrar.motolog.shared.domain.model.RouteMapData
import com.abrar.motolog.shared.domain.util.RideNameGenerator
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.motoColors
import com.abrar.motolog.ui.util.FormatUtils
import androidx.compose.foundation.isSystemInDarkTheme

/**
 * Detailed ride breakdown screen showing summary metrics, moving vs overall toggles,
 * and the per-kilometre splits table.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideDetailScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RideDetailViewModel = hiltViewModel(),
    onOpenDestinations: (() -> Unit)? = null,
    spotsViewModel: RideSpotsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val spots by spotsViewModel.spots.collectAsStateWithLifecycle()
    val isAddingPhotos by spotsViewModel.isAddingPhotos.collectAsStateWithLifecycle()
    val useMetricUnits by viewModel.useMetricUnits.collectAsStateWithLifecycle()
    val ride = uiState.ride
    val context = androidx.compose.ui.platform.LocalContext.current

    val gpxExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportRideGpx(context, it) }
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportRideCsv(context, it) }
    }

    var isOverflowMenuOpen by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris: List<Uri> ->
        spotsViewModel.addPhotos(uris)
    }
    var openPhotoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var noteSpotId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteSpotId by rememberSaveable { mutableStateOf<Long?>(null) }
    val spotActions = remember(spotsViewModel, onOpenDestinations) {
        RideSpotActions(
            onAddPhotos = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onOpenPhoto = { openPhotoId = it },
            onEditNote = { noteSpotId = it.id },
            onDelete = { deleteSpotId = it.id },
            onUseAsDestination = if (onOpenDestinations != null) spotsViewModel::useAsDestination else null
        )
    }
    val loadPhoto: PhotoLoader = remember(spotsViewModel) { { name, size -> spotsViewModel.loadBitmap(name, size) } }
    LaunchedEffect(spotsViewModel) {
        spotsViewModel.events.collect { event ->
            when (event) {
                is RideSpotsViewModel.Event.Message ->
                    android.widget.Toast.makeText(context, event.text, android.widget.Toast.LENGTH_SHORT).show()
                RideSpotsViewModel.Event.OpenDestinations -> onOpenDestinations?.invoke()
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    val titleText = if (ride != null) {
                        ride.name.ifBlank { RideNameGenerator.defaultNameForTimestamp(ride.startTime) }
                    } else {
                        "Ride Detail"
                    }
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (ride != null) {
                        IconButton(onClick = { viewModel.shareRideGpx(context) }) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share GPX"
                            )
                        }
                        Box {
                            IconButton(onClick = { isOverflowMenuOpen = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "More Ride Actions"
                                )
                            }
                            DropdownMenu(
                                expanded = isOverflowMenuOpen,
                                onDismissRequest = { isOverflowMenuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Rename Ride") },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        isOverflowMenuOpen = false
                                        viewModel.openRenameDialog()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export GPX") },
                                    leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                                    onClick = {
                                        isOverflowMenuOpen = false
                                        gpxExportLauncher.launch("ride_${ride.id}.gpx")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export CSV") },
                                    leadingIcon = { Icon(Icons.Default.TableChart, contentDescription = null) },
                                    onClick = {
                                        isOverflowMenuOpen = false
                                        csvExportLauncher.launch("ride_${ride.id}.csv")
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                ride == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Ride not found",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    RideDetailContent(
                        ride = ride,
                        assignedBike = uiState.assignedBike,
                        splits = uiState.splits,
                        selectedSplitInterval = uiState.selectedSplitInterval,
                        onSelectSplitInterval = viewModel::setSplitInterval,
                        routeMap = uiState.routeMap,
                        profileSeries = uiState.profileSeries,
                        isVisualsLoading = uiState.isVisualsLoading,
                        mapStyleProvider = viewModel.mapStyleProvider,
                        isSplitsLoading = uiState.isSplitsLoading,
                        showOverallStats = uiState.showOverallStats,
                        useMetricUnits = useMetricUnits,
                        onToggleStatsMode = viewModel::toggleStatsMode,
                        onChangeBike = viewModel::openChangeBikeDialog,
                        unlockedAchievements = uiState.unlockedAchievements,
                        spots = spots,
                        isAddingPhotos = isAddingPhotos,
                        loadPhoto = loadPhoto,
                        spotActions = spotActions
                    )
                }
            }

            if (uiState.isRenameDialogOpen && ride != null) {
                RenameRideDialog(
                    currentCandidateName = uiState.renameCandidateName,
                    defaultFallbackName = RideNameGenerator.defaultNameForTimestamp(ride.startTime),
                    onNameChange = viewModel::onRenameCandidateChanged,
                    onDismiss = viewModel::dismissRenameDialog,
                    onConfirm = viewModel::confirmRename
                )
            }

            openPhotoId?.let { startId ->
                PhotoViewerDialog(
                    photos = spots.filter { it.isPhoto },
                    startPhotoId = startId,
                    loadPhoto = loadPhoto,
                    onEditNote = { noteSpotId = it.id },
                    onDelete = { deleteSpotId = it.id },
                    onDismiss = { openPhotoId = null }
                )
            }
            noteSpotId?.let { id ->
                val spot = spots.firstOrNull { it.id == id }
                if (spot != null) {
                    SpotNoteDialog(
                        spot = spot,
                        onSave = { note ->
                            spotsViewModel.updateNote(id, note)
                            noteSpotId = null
                        },
                        onDismiss = { noteSpotId = null }
                    )
                }
            }
            deleteSpotId?.let { id ->
                val spot = spots.firstOrNull { it.id == id }
                if (spot != null) {
                    DeleteSpotDialog(
                        spot = spot,
                        onConfirm = {
                            spotsViewModel.deleteSpot(id)
                            deleteSpotId = null
                        },
                        onDismiss = { deleteSpotId = null }
                    )
                }
            }

            if (uiState.isChangeBikeDialogOpen) {
                ChangeBikeDialog(
                    currentBikeId = ride?.bikeId,
                    availableBikes = uiState.availableBikes,
                    onDismiss = viewModel::dismissChangeBikeDialog,
                    onSelectBike = viewModel::selectBikeForRide
                )
            }
        }
    }
}

@Composable
private fun RideDetailContent(
    ride: RideEntity,
    assignedBike: BikeEntity?,
    splits: List<RideSplit>,
    selectedSplitInterval: SplitInterval = SplitInterval.SPLIT_1KM,
    onSelectSplitInterval: (SplitInterval) -> Unit = {},
    routeMap: RouteMapData?,
    profileSeries: RideProfileSeries?,
    isVisualsLoading: Boolean,
    mapStyleProvider: com.abrar.motolog.shared.domain.map.MapStyleProvider,
    isSplitsLoading: Boolean,
    showOverallStats: Boolean,
    useMetricUnits: Boolean = true,
    onToggleStatsMode: () -> Unit,
    onChangeBike: () -> Unit,
    unlockedAchievements: List<String> = emptyList(),
    spots: List<com.abrar.motolog.data.local.entity.RideSpotEntity> = emptyList(),
    isAddingPhotos: Boolean = false,
    loadPhoto: PhotoLoader = { _, _ -> null },
    spotActions: RideSpotActions? = null
) {
    val spotMarkers = remember(spots) {
        spots.mapNotNull { spot ->
            val lat = spot.latitude ?: return@mapNotNull null
            val lon = spot.longitude ?: return@mapNotNull null
            MapSpotMarker(spot.id, lat, lon, spot.isPhoto)
        }
    }
    val stoppedTimeMs = (ride.elapsedTimeMs - ride.movingTimeMs).coerceAtLeast(0L)
    val themeColors = MaterialTheme.motoColors
    var isMapPanUnlocked by remember { mutableStateOf(false) }
    var isFullscreenMap by remember { mutableStateOf(false) }

    if (isFullscreenMap && routeMap != null && routeMap.segments.isNotEmpty()) {
        Dialog(
            onDismissRequest = { isFullscreenMap = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                RouteMap(
                    route = routeMap,
                    mapStyleProvider = mapStyleProvider,
                    useMetricUnits = useMetricUnits,
                    isInteractive = true,
                    isFullscreen = true,
                    onToggleFullscreen = { isFullscreenMap = false },
                    modifier = Modifier.fillMaxSize(),
                    spots = spotMarkers,
                    onPhotoClick = spotActions?.let { actions -> { id: Long -> actions.onOpenPhoto(id) } }
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (isVisualsLoading) {
            item(contentType = "visuals_loading") {
                Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (routeMap != null && routeMap.segments.isNotEmpty()) {
            item(contentType = "route_map") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    RouteMap(
                        route = routeMap,
                        mapStyleProvider = mapStyleProvider,
                        useMetricUnits = useMetricUnits,
                        isInteractive = isMapPanUnlocked,
                        isFullscreen = false,
                        onToggleFullscreen = { isFullscreenMap = true },
                        modifier = Modifier.fillMaxSize(),
                        spots = spotMarkers,
                        onPhotoClick = spotActions?.let { actions -> { id: Long -> actions.onOpenPhoto(id) } }
                    )

                    // Scroll-guard toggle chip so map panning doesn't hijack LazyColumn scrolling
                    Surface(
                        onClick = { isMapPanUnlocked = !isMapPanUnlocked },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isMapPanUnlocked) Icons.Default.OpenWith else Icons.Default.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isMapPanUnlocked) "Tap to lock map" else "Tap to move map",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Date & Status Header
        item(contentType = "date_header") {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = FormatUtils.formatDateTime(ride.startTime),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (ride.status == RideStatus.RECOVERED) {
                    Surface(
                        color = themeColors.gpsWarning.copy(alpha = 0.18f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Recovered ride",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (unlockedAchievements.isNotEmpty()) {
            item(contentType = "unlocked_achievements") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Unlocked on this ride: ${unlockedAchievements.joinToString(", ")}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Assigned Motorcycle Card
        item(contentType = "motorcycle_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TwoWheeler,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Motorcycle",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = assignedBike?.name ?: "No motorcycle assigned",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (assignedBike?.registrationNumber?.isNotBlank() == true) {
                                Spacer(modifier = Modifier.height(2.dp))
                                RegistrationPlateBadge(registrationNumber = assignedBike.registrationNumber)
                            }
                        }
                    }

                    OutlinedButton(onClick = onChangeBike) {
                        Text(if (assignedBike != null) "Change" else "Assign")
                    }
                }
            }
        }

        // Hero Card: Distance
        item(contentType = "hero_distance") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Total distance",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = UnitConverter.formatDistance(ride.distanceMeters, useMetricUnits, decimals = 2),
                        style = MotoLogTelemetryTypography.distanceHero,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (useMetricUnits) "kilometres" else "miles",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Toggleable Speed & Time Section (Moving vs Overall)
        item(contentType = "metrics_section") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Stats",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Moving vs Overall Pill Switch
                    MetricModeToggle(
                        showOverall = showOverallStats,
                        onToggle = onToggleStatsMode
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricStatCard(
                        title = if (showOverallStats) "Total time" else "Moving time",
                        value = FormatUtils.formatDuration(if (showOverallStats) ride.elapsedTimeMs else ride.movingTimeMs),
                        subtitle = "",
                        icon = Icons.Default.Timer,
                        modifier = Modifier.weight(1f)
                    )

                    MetricStatCard(
                        title = if (showOverallStats) "Average speed" else "Moving average",
                        value = UnitConverter.formatSpeedFromMsWithUnit(if (showOverallStats) ride.overallAvgSpeedMs else ride.avgMovingSpeedMs, useMetricUnits),
                        subtitle = "",
                        icon = Icons.Default.Speed,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Secondary Stats Grid
        item(contentType = "secondary_stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricStatCard(
                    title = "Max speed",
                    value = UnitConverter.formatSpeedFromMsWithUnit(ride.maxSpeedMs, useMetricUnits),
                    subtitle = "",
                    icon = Icons.AutoMirrored.Filled.TrendingUp,
                    modifier = Modifier.weight(1f)
                )

                MetricStatCard(
                    title = "Stopped time",
                    value = FormatUtils.formatDuration(stoppedTimeMs),
                    subtitle = "",
                    icon = Icons.Default.Timer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Lean angle (rides recorded with a gyroscope)
        if (ride.maxLeanLeftDeg > 0f || ride.maxLeanRightDeg > 0f) {
            item(contentType = "lean") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricStatCard(
                        title = "Max lean left",
                        value = "${ride.maxLeanLeftDeg.roundToInt()}°",
                        subtitle = "",
                        icon = Icons.AutoMirrored.Filled.RotateLeft,
                        modifier = Modifier.weight(1f)
                    )
                    MetricStatCard(
                        title = "Max lean right",
                        value = "${ride.maxLeanRightDeg.roundToInt()}°",
                        subtitle = "",
                        icon = Icons.AutoMirrored.Filled.RotateRight,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Elevation Metrics (Gain, Loss, Sensor Source)
        if (ride.elevationGainMeters > 0.0 || ride.elevationLossMeters > 0.0 || ride.elevationSource.isNotBlank()) {
            item(contentType = "elevation") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Elevation",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (ride.elevationSource.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = if (ride.elevationSource.equals("barometer", ignoreCase = true)) "Barometer" else "GPS altitude",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricStatCard(
                            title = "Gain",
                            value = "+${UnitConverter.formatElevationWithUnit(ride.elevationGainMeters, useMetricUnits)}",
                            subtitle = "",
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            modifier = Modifier.weight(1f)
                        )
                        MetricStatCard(
                            title = "Loss",
                            value = "-${UnitConverter.formatElevationWithUnit(ride.elevationLossMeters, useMetricUnits)}",
                            subtitle = "",
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Spots marked during the ride and photos added to it
        if (spotActions != null) {
            rideSpotsSection(
                spots = spots,
                isAddingPhotos = isAddingPhotos,
                loadPhoto = loadPhoto,
                actions = spotActions
            )
        }

        // Speed & Elevation Profile Charts (Scrubbable Canvas graphs)
        if (profileSeries != null && profileSeries.points.size >= 2) {
            item(contentType = "speed_profile_chart") {
                val speedSamples = remember(profileSeries, useMetricUnits) {
                    profileSeries.points.map { pt ->
                        pt.elapsedSeconds to (if (useMetricUnits) pt.speedKmh else pt.speedKmh * 0.621371)
                    }
                }
                val peakSpeed = speedSamples.maxOf { it.second }
                val avgSpeed = speedSamples.map { it.second }.average()
                val speedUnit = UnitConverter.speedUnit(useMetricUnits)
                RideTelemetryChartCard(
                    title = "Speed profile",
                    summaryText = "Avg ${String.format(java.util.Locale.US, "%.1f", avgSpeed)} • Peak ${String.format(java.util.Locale.US, "%.1f", peakSpeed)} $speedUnit",
                    samples = speedSamples,
                    lineColor = MaterialTheme.colorScheme.primary,
                    formatValue = { "${String.format(java.util.Locale.US, "%.1f", it)} $speedUnit" }
                )
            }

            if (profileSeries.hasElevation) {
                item(contentType = "elevation_profile_chart") {
                    val altSamples = remember(profileSeries, useMetricUnits) {
                        profileSeries.points.mapNotNull { pt ->
                            pt.altitudeMeters?.let { altMeters ->
                                val valConverted = if (useMetricUnits) altMeters else altMeters * 3.28084
                                pt.elapsedSeconds to valConverted
                            }
                        }
                    }
                    if (altSamples.size >= 2) {
                        val minAlt = altSamples.minOf { it.second }
                        val maxAlt = altSamples.maxOf { it.second }
                        val altUnit = if (useMetricUnits) "m" else "ft"
                        RideTelemetryChartCard(
                            title = "Elevation profile",
                            summaryText = "Min ${minAlt.toInt()} $altUnit • Max ${maxAlt.toInt()} $altUnit",
                            samples = altSamples,
                            lineColor = themeColors.arcLow,
                            formatValue = { "${it.toInt()} $altUnit" }
                        )
                    }
                }
            }
        }

        // Splits Header & Interval Selector
        item(contentType = "splits_header") {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Distance splits",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (splits.isNotEmpty()) {
                    Text(
                        text = "${splits.size} ${if (splits.size == 1) "split" else "splits"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Selectable interval chips: 1 km, 10 km, 100 km (or 1 mi, 10 mi, 100 mi)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SplitInterval.entries.forEach { interval ->
                    val label = if (useMetricUnits) interval.labelKm else interval.labelMi
                    val isSelected = interval == selectedSplitInterval
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectSplitInterval(interval) },
                        label = { Text(label, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                        leadingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null
                    )
                }
            }
        }

        // Splits Table Content
        when {
            isSplitsLoading -> {
                item(contentType = "splits_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            splits.isEmpty() -> {
                item(contentType = "splits_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Text(
                            text = "No distance splits recorded for this ride.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp)
                        )
                    }
                }
            }
            else -> {
                item(contentType = "splits_table_header") {
                    SplitsTableHeader()
                }

                items(
                    items = splits,
                    key = { it.splitNumber },
                    contentType = { "split_row" }
                ) { split ->
                    SplitRow(
                        split = split,
                        splitInterval = selectedSplitInterval,
                        useMetricUnits = useMetricUnits
                    )
                }
            }
        }

        item(contentType = "footer_spacer") { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun RideTelemetryChartCard(
    title: String,
    summaryText: String,
    samples: List<Pair<Long, Double>>,
    lineColor: Color,
    formatValue: (Double) -> String,
    modifier: Modifier = Modifier
) {
    if (samples.size < 2) return
    var selectedIndex by remember(samples) { mutableStateOf<Int?>(null) }

    val minVal = remember(samples) { samples.minOf { it.second } }
    val maxVal = remember(samples) { samples.maxOf { it.second } }
    val valueRange = (maxVal - minVal).coerceAtLeast(1.0)
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val activeSample = selectedIndex?.let { idx -> samples.getOrNull(idx) }
                Text(
                    text = if (activeSample != null) {
                        "${FormatUtils.formatDuration(activeSample.first * 1000L)} • ${formatValue(activeSample.second)}"
                    } else {
                        summaryText
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (activeSample != null) lineColor else MaterialTheme.colorScheme.onSurface
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .pointerInput(samples) {
                        detectTapGestures(
                            onTap = { offset ->
                                val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val idx = (fraction * (samples.size - 1)).toInt().coerceIn(0, samples.lastIndex)
                                selectedIndex = if (selectedIndex == idx) null else idx
                            }
                        )
                    }
                    .pointerInput(samples) {
                        detectHorizontalDragGestures(
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null },
                            onHorizontalDrag = { change, _ ->
                                val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                selectedIndex = (fraction * (samples.size - 1)).toInt().coerceIn(0, samples.lastIndex)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val topPad = 8.dp.toPx()
                val bottomPad = 8.dp.toPx()
                val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

                for (step in 0..3) {
                    val y = topPad + usableH * (step / 3f)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    )
                }

                val coords = samples.mapIndexed { index, pair ->
                    val x = (index.toFloat() / samples.lastIndex.coerceAtLeast(1)) * w
                    val normalized = ((pair.second - minVal) / valueRange).toFloat().coerceIn(0f, 1f)
                    val y = topPad + usableH * (1f - normalized)
                    Offset(x, y)
                }

                val linePath = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 1 until coords.size) {
                        lineTo(coords[i].x, coords[i].y)
                    }
                }

                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(coords.last().x, h)
                    lineTo(coords.first().x, h)
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            lineColor.copy(alpha = 0.28f),
                            lineColor.copy(alpha = 0.02f)
                        ),
                        startY = 0f,
                        endY = h
                    )
                )

                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                selectedIndex?.let { idx ->
                    coords.getOrNull(idx)?.let { pt ->
                        drawLine(
                            color = lineColor.copy(alpha = 0.6f),
                            start = Offset(pt.x, 0f),
                            end = Offset(pt.x, h),
                            strokeWidth = 1.5.dp.toPx()
                        )
                        drawCircle(
                            color = lineColor,
                            radius = 5.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = FormatUtils.formatDuration(samples.first().first * 1000L),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Drag to see values",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                Text(
                    text = FormatUtils.formatDuration(samples.last().first * 1000L),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MetricModeToggle(
    showOverall: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (!showOverall) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor = if (!showOverall) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "Moving",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Surface(
                color = if (showOverall) MaterialTheme.colorScheme.primary else Color.Transparent,
                contentColor = if (showOverall) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "Overall",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun MetricStatCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = value,
                style = MotoLogTelemetryTypography.statValue,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SplitsTableHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Split",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.4f),
            maxLines = 1
        )
        Text(
            text = "Distance",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.95f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = "Time",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.75f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = "Avg speed",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.95f),
            textAlign = TextAlign.End,
            maxLines = 1
        )
    }
}

@Composable
private fun SplitRow(
    split: RideSplit,
    splitInterval: SplitInterval = SplitInterval.SPLIT_1KM,
    useMetricUnits: Boolean = true
) {
    val unitSuffix = UnitConverter.distanceUnit(useMetricUnits)
    val multiplier = splitInterval.distanceMultiplier
    val splitTitle = remember(split.splitNumber, split.isPartial, multiplier, unitSuffix) {
        if (split.isPartial) {
            "Split ${split.splitNumber} (final)"
        } else {
            if (multiplier == 1) {
                "${split.splitNumber} $unitSuffix"
            } else {
                val startDist = (split.splitNumber - 1) * multiplier
                val endDist = split.splitNumber * multiplier
                "$startDist-$endDist $unitSuffix"
            }
        }
    }
    val formattedDistance = remember(split.distanceMeters, useMetricUnits) {
        UnitConverter.formatDistanceWithUnit(split.distanceMeters, useMetricUnits, decimals = 2)
    }
    val formattedDuration = remember(split.durationMs) {
        FormatUtils.formatDuration(split.durationMs)
    }
    val formattedSpeed = remember(split.avgSpeedKmh, useMetricUnits) {
        UnitConverter.formatSpeedWithUnit(split.avgSpeedKmh, useMetricUnits)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surface
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = splitTitle,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.4f)
        )
        Text(
            text = formattedDistance,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.95f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = formattedDuration,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.75f),
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Text(
            text = formattedSpeed,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(0.95f),
            textAlign = TextAlign.End,
            maxLines = 1
        )
    }
}

@Composable
private fun RenameRideDialog(
    currentCandidateName: String,
    defaultFallbackName: String,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Rename Ride",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Give this ride a memorable name, or leave blank for default ($defaultFallbackName).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = currentCandidateName,
                    onValueChange = onNameChange,
                    label = { Text("Ride Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ChangeBikeDialog(
    currentBikeId: Long?,
    availableBikes: List<BikeEntity>,
    onDismiss: () -> Unit,
    onSelectBike: (Long?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Motorcycle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Select which motorcycle this ride belongs to:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectBike(null) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (currentBikeId == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "None (Unassign)",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (currentBikeId == null) FontWeight.Bold else FontWeight.Normal
                    )
                }

                availableBikes.forEach { bike ->
                    val isSelected = bike.id == currentBikeId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectBike(bike.id) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = bike.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                            if (bike.makeModel.isNotBlank()) {
                                Text(
                                    text = bike.makeModel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
