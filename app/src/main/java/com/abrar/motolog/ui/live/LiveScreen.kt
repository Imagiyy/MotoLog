package com.abrar.motolog.ui.live

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsNotFixed
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.data.map.OpenFreeMapStyleProvider
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.ui.live.retro.CockpitUtils
import com.abrar.motolog.ui.live.retro.RacingTftDashboard
import com.abrar.motolog.ui.live.retro.RetroHoldToStopButton
import com.abrar.motolog.ui.live.retro.RetroLiveMap
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.ui.navigation.NavigationViewModel
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.TABULAR_NUMERIC_FEATURE
import com.abrar.motolog.ui.theme.TelemetryNumericFontFamily
import com.abrar.motolog.ui.theme.ThemeColors
import com.abrar.motolog.ui.theme.motoColors
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun LiveScreen(
    modifier: Modifier = Modifier,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToGarage: () -> Unit = {},
    onNavigateToDestination: () -> Unit = {},
    onNavigateToRideDetail: (Long) -> Unit = {},
    viewModel: LiveViewModel = hiltViewModel(),
    navigationViewModel: NavigationViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navState by navigationViewModel.uiState.collectAsStateWithLifecycle()
    val isNavigationFeatureEnabled by viewModel.isNavigationFeatureEnabled.collectAsStateWithLifecycle()
    val activeBikeName by viewModel.activeBikeName.collectAsStateWithLifecycle()
    val availableBikes by viewModel.availableBikes.collectAsStateWithLifecycle()
    val isDisclaimerAccepted by viewModel.isDisclaimerAccepted.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val batteryGuidanceSeen by viewModel.batteryGuidanceSeen.collectAsStateWithLifecycle()
    val speedAlertEnabled by viewModel.speedAlertEnabled.collectAsStateWithLifecycle()
    val speedAlertThresholdKmh by viewModel.speedAlertThresholdKmh.collectAsStateWithLifecycle()

    val themeColors = MaterialTheme.motoColors

    val haptic = LocalHapticFeedback.current
    val handleStart: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.startTracking()
    }
    val handlePause: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.pauseTracking()
    }
    val handleResume: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.resumeTracking()
    }

    // Keep screen on while viewing cockpit or tracking if setting is enabled
    val view = LocalView.current
    DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose {
            view.keepScreenOn = false
        }
    }

    // Permission, Bike Picker and Disclaimer Dialog States
    // rememberSaveable so an open dialog survives rotation / activity recreation.
    var showBikePickerDialog by rememberSaveable { mutableStateOf(false) }
    var showDisclaimerDialog by rememberSaveable { mutableStateOf(false) }
    var showBatteryGuidanceDialog by rememberSaveable { mutableStateOf(false) }
    var showPermissionRationaleDialog by rememberSaveable { mutableStateOf(false) }
    var showNotificationSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showApproximatePermissionDialog by rememberSaveable { mutableStateOf(false) }
    var showPermanentlyDeniedDialog by rememberSaveable { mutableStateOf(false) }
    // POST_NOTIFICATIONS is requested at most once per screen session. A denied
    // notification permission must never block a ride: the location foreground
    // service runs without it, only the visible notification is suppressed.
    var notificationPromptedThisSession by rememberSaveable { mutableStateOf(false) }

    fun proceedToStart() {
        if (!batteryGuidanceSeen) {
            showBatteryGuidanceDialog = true
        } else {
            handleStart()
        }
    }

    fun onNotificationPermissionDenied() {
        Toast.makeText(
            context,
            "Ride recording without notification. Lock-screen controls are off.",
            Toast.LENGTH_LONG
        ).show()
        val canAskAgain = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS)
            } == true
        if (!canAskAgain) {
            // Permanently denied (or system auto-denied): offer the settings deep link.
            showNotificationSettingsDialog = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        // Fix #34: Check actual permission state with ContextCompat so notification-only
        // requests don't misinterpret omitted location keys as location denial.
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)

        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions[Manifest.permission.POST_NOTIFICATIONS]
                ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        } else true

        when {
            fineGranted -> {
                if (!notifGranted) onNotificationPermissionDenied()
                proceedToStart()
            }
            coarseGranted -> {
                showApproximatePermissionDialog = true
            }
            else -> {
                val shouldShowRationale = activity?.let {
                    ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
                } ?: false

                if (!shouldShowRationale) {
                    showPermanentlyDeniedDialog = true
                }
            }
        }
    }

    fun initiateStart() {
        if (!isDisclaimerAccepted) {
            showDisclaimerDialog = true
            return
        }

        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true

        when {
            fineGranted && notifGranted -> proceedToStart()
            fineGranted && !notificationPromptedThisSession &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                // Ask once; the launcher callback starts the ride whatever the answer.
                notificationPromptedThisSession = true
                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
            fineGranted -> proceedToStart()
            else -> showPermissionRationaleDialog = true
        }
    }

    val useMetricUnits by viewModel.useMetricUnits.collectAsStateWithLifecycle()
    val defaultMapTheme by viewModel.defaultMapTheme.collectAsStateWithLifecycle()
    var currentViewMode by rememberSaveable { mutableStateOf(LiveViewMode.COCKPIT) }

    // When an active route navigation session starts or resumes, auto-switch to Map view
    LaunchedEffect(navState) {
        if (navState is NavigationUiState.Navigating && currentViewMode != LiveViewMode.MAP) {
            currentViewMode = LiveViewMode.MAP
        }
    }

    when (val state = uiState) {
        is LiveUiState.Tracking -> {
            if (currentViewMode == LiveViewMode.MAP && viewModel.mapStyleProvider != null) {
                RetroLiveMap(
                    latitude = state.latitude,
                    longitude = state.longitude,
                    routeCoordinates = state.routeCoordinates,
                    stats = state.stats,
                    speedKmh = state.speedKmh,
                    isMetric = useMetricUnits,
                    pauseState = state.pauseState,
                    isGpsLost = state.isGpsLost,
                    isSpeedAlert = state.isSpeedAlert,
                    mapStyleProvider = viewModel.mapStyleProvider,
                    onPauseClick = handlePause,
                    onResumeClick = handleResume,
                    onStopConfirmed = { viewModel.stopTracking() },
                    onSwitchToCockpit = { currentViewMode = LiveViewMode.COCKPIT },
                    onNavigateToDestination = onNavigateToDestination,
                    navigationUiState = navState,
                    bearingDegrees = state.bearingDegrees?.toDouble(),
                    onEndNavigation = navigationViewModel::endNavigation,
                    onToggleCameraMode = navigationViewModel::toggleCameraFollowMode,
                    onRecenterCamera = navigationViewModel::recenterCamera,
                    onUserMapInteraction = navigationViewModel::onUserMapInteraction,
                    onDismissArrival = navigationViewModel::dismissArrival,
                    onManualReroute = navigationViewModel::requestManualReroute,
                    onDismissRerouteError = navigationViewModel::dismissRerouteError,
                    onToggleMute = navigationViewModel::toggleMute,
                    defaultMapTheme = defaultMapTheme,
                    bikeName = state.bikeName,
                    themeColors = themeColors,
                    modifier = modifier.fillMaxSize()
                )
            } else {
                RacingTftDashboard(
                    stats = state.stats,
                    speedKmh = state.speedKmh,
                    accuracyMeters = state.accuracyMeters,
                    isMetric = useMetricUnits,
                    pauseState = state.pauseState,
                    isGpsLost = state.isGpsLost,
                    isSpeedAlert = state.isSpeedAlert,
                    bikeName = state.bikeName,
                    altitudeMeters = state.altitudeMeters,
                    bearingDegrees = state.bearingDegrees,
                    onPauseClick = handlePause,
                    onResumeClick = handleResume,
                    onStopConfirmed = { viewModel.stopTracking() },
                    onSwitchToMap = { currentViewMode = LiveViewMode.MAP },
                    keepScreenOn = keepScreenOn,
                    onToggleKeepScreenOn = { viewModel.setKeepScreenOn(!keepScreenOn) },
                    onNavigateToDestination = onNavigateToDestination,
                    isNavigationEnabled = isNavigationFeatureEnabled,
                    speedAlertEnabled = speedAlertEnabled,
                    speedAlertThresholdKmh = speedAlertThresholdKmh,
                    navigationUiState = navState,
                    themeColors = themeColors,
                    modifier = modifier.fillMaxSize()
                )
            }
        }

        is LiveUiState.WaitingForGps -> {
            TftWaitingForGpsView(
                currentAccuracyMeters = state.currentAccuracyMeters,
                useMetricUnits = useMetricUnits,
                keepScreenOn = keepScreenOn,
                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(!keepScreenOn) },
                onNavigateToDestination = onNavigateToDestination,
                isNavigationEnabled = isNavigationFeatureEnabled,
                onStopConfirmed = { viewModel.stopTracking() },
                themeColors = themeColors,
                modifier = modifier.fillMaxSize()
            )
        }

        is LiveUiState.Idle, is LiveUiState.RecoveryPrompt -> {
            val emptyStats = RideStats()
            if (currentViewMode == LiveViewMode.MAP && viewModel.mapStyleProvider != null) {
                RetroLiveMap(
                    latitude = null,
                    longitude = null,
                    routeCoordinates = emptyList(),
                    stats = emptyStats,
                    speedKmh = 0.0,
                    isMetric = useMetricUnits,
                    pauseState = PauseState.RECORDING,
                    isGpsLost = false,
                    isSpeedAlert = false,
                    mapStyleProvider = viewModel.mapStyleProvider,
                    onPauseClick = {},
                    onResumeClick = {},
                    onStopConfirmed = {},
                    onSwitchToCockpit = { currentViewMode = LiveViewMode.COCKPIT },
                    onNavigateToDestination = onNavigateToDestination,
                    navigationUiState = navState,
                    onEndNavigation = navigationViewModel::endNavigation,
                    onToggleCameraMode = navigationViewModel::toggleCameraFollowMode,
                    onRecenterCamera = navigationViewModel::recenterCamera,
                    onUserMapInteraction = navigationViewModel::onUserMapInteraction,
                    onDismissArrival = navigationViewModel::dismissArrival,
                    onManualReroute = navigationViewModel::requestManualReroute,
                    onDismissRerouteError = navigationViewModel::dismissRerouteError,
                    onToggleMute = navigationViewModel::toggleMute,
                    defaultMapTheme = defaultMapTheme,
                    bikeName = activeBikeName,
                    onSelectBikeClick = { showBikePickerDialog = true },
                    themeColors = themeColors,
                    isIdle = true,
                    onStartClick = { initiateStart() },
                    modifier = modifier.fillMaxSize()
                )
            } else {
                RacingTftDashboard(
                    stats = emptyStats,
                    speedKmh = 0.0,
                    accuracyMeters = 0f,
                    isMetric = useMetricUnits,
                    pauseState = PauseState.RECORDING,
                    isGpsLost = false,
                    isSpeedAlert = false,
                    bikeName = activeBikeName,
                    onPauseClick = {},
                    onResumeClick = {},
                    onStopConfirmed = {},
                    onSwitchToMap = { currentViewMode = LiveViewMode.MAP },
                    isIdle = true,
                    onStartClick = { initiateStart() },
                    keepScreenOn = keepScreenOn,
                    onToggleKeepScreenOn = { viewModel.setKeepScreenOn(!keepScreenOn) },
                    onNavigateToDestination = onNavigateToDestination,
                    isNavigationEnabled = isNavigationFeatureEnabled,
                    onSelectBikeClick = { showBikePickerDialog = true },
                    speedAlertEnabled = speedAlertEnabled,
                    speedAlertThresholdKmh = speedAlertThresholdKmh,
                    navigationUiState = navState,
                    themeColors = themeColors,
                    modifier = modifier.fillMaxSize()
                )
            }
        }

        is LiveUiState.Stopped -> {
            RideSummaryView(
                state = state,
                useMetricUnits = useMetricUnits,
                mapStyleProvider = viewModel.mapStyleProvider ?: remember { OpenFreeMapStyleProvider() },
                onStartNewRide = { viewModel.resetToIdle() },
                onViewDetails = {
                    if (state.rideId > 0) {
                        onNavigateToRideDetail(state.rideId)
                    }
                },
                availableBikes = availableBikes,
                onRenameRide = { newName -> viewModel.renameStoppedRide(state.rideId, newName) },
                onAssignBike = { bikeId -> viewModel.assignBikeToStoppedRide(state.rideId, bikeId) },
                onShareGpx = { viewModel.shareStoppedRideGpx(context, state.rideId) },
                modifier = modifier.fillMaxSize()
            )
        }
    }

    // Safety Disclaimer Dialog
    if (showDisclaimerDialog) {
        AlertDialog(
            onDismissRequest = { showDisclaimerDialog = false },
            title = {
                Text(
                    text = "Rider Safety Disclaimer",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Speed is derived solely from GPS and is NOT a legal speedometer.\n\n" +
                    "• Always observe posted speed limits and road conditions.\n" +
                    "• Operate this app only when safely stopped.\n" +
                    "• Never look at or interact with the screen while riding."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisclaimerDialog = false
                        viewModel.acceptDisclaimer()
                        initiateStart()
                    },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("I Understand & Accept")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisclaimerDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Active Bike Picker Dialog (Idle dashboard)
    if (showBikePickerDialog) {
        AlertDialog(
            onDismissRequest = { showBikePickerDialog = false },
            title = {
                Text(
                    text = "Select Active Motorcycle",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (availableBikes.isEmpty()) {
                        Text(
                            text = "No motorcycles added yet. Add your motorcycle in the Garage to track odometer mileage and service reminders.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = themeColors.mutedText
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Button(
                            onClick = {
                                showBikePickerDialog = false
                                onNavigateToGarage()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Open Garage", style = MotoLogTelemetryTypography.midRideAction)
                        }
                    } else {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.selectActiveBike(null)
                                    showBikePickerDialog = false
                                },
                            color = if (activeBikeName == null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "No motorcycle assigned",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                if (activeBikeName == null) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        availableBikes.forEach { bike ->
                            val isSelected = bike.name == activeBikeName
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        viewModel.selectActiveBike(bike.id)
                                        showBikePickerDialog = false
                                    },
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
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
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = bike.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold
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
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showBikePickerDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Done")
                }
            }
        )
    }

    // Battery Optimization Guidance Dialog (shown once before first ride)
    if (showBatteryGuidanceDialog) {
        AlertDialog(
            onDismissRequest = {
                showBatteryGuidanceDialog = false
                viewModel.setBatteryGuidanceSeen(true)
                initiateStart()
            },
            title = {
                Text(
                    text = "Battery Optimization Guidance",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Many phone manufacturers (Samsung, Xiaomi, OnePlus, Oppo, Vivo) aggressively kill background tracking when the screen turns off.\n\n" +
                    "To guarantee your ride is recorded uninterrupted in your pocket or handlebar mount, we recommend setting MotoLog to 'Unrestricted' battery usage in system settings."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBatteryGuidanceDialog = false
                        viewModel.setBatteryGuidanceSeen(true)
                        val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { context.startActivity(batteryIntent) }
                            .onFailure {
                                val appSettings = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                runCatching { context.startActivity(appSettings) }
                            }
                    },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Open Battery Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBatteryGuidanceDialog = false
                        viewModel.setBatteryGuidanceSeen(true)
                        initiateStart()
                    }
                ) {
                    Text("Continue")
                }
            }
        )
    }

    // Crash / Force-Kill Recovery Prompt Dialog
    if (uiState is LiveUiState.RecoveryPrompt) {
        val activeRide = (uiState as LiveUiState.RecoveryPrompt).activeRide
        AlertDialog(
            onDismissRequest = { /* Rider must choose recover or discard */ },
            title = {
                Text(
                    text = "Unfinished Ride Detected",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "An unfinished ride was detected from a previous session (interrupted by an app force-close or device crash).\n\n" +
                    "Would you like to reconstruct and save your ride stats up to the last recorded point, or discard it?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.recoverRide(activeRide) },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Recover Ride")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.discardRide(activeRide) },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Discard")
                }
            }
        )
    }

    // Location Permission Rationale Dialog
    if (showPermissionRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionRationaleDialog = false },
            title = { Text("Location Permission Required", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "MotoLog needs Precise (Fine) Location access to track your motorcycle speed, " +
                    "distance, and route accurately.\n\n" +
                    "Tracking only runs between Start and Stop. Your location data is stored strictly " +
                    "on your device and is never uploaded to any server or shared."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionRationaleDialog = false
                        notificationPromptedThisSession = true
                        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        } else {
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        }
                        permissionLauncher.launch(permissions)
                    },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Grant Permission")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionRationaleDialog = false }) {
                    Text("Not Now")
                }
            }
        )
    }

    // Notification permission denied permanently: the ride still records, offer Settings.
    if (showNotificationSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showNotificationSettingsDialog = false },
            title = { Text("Notifications are off", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Your ride is recording. Without notification permission MotoLog can't show live " +
                    "speed or the lock-screen Pause and Stop controls.\n\n" +
                    "You can turn notifications on in system settings at any time."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNotificationSettingsDialog = false
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        )
                                    )
                                }
                            }
                    },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Notification settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showNotificationSettingsDialog = false },
                    modifier = Modifier.heightIn(min = 56.dp)
                ) {
                    Text("Not now")
                }
            }
        )
    }

    // Approximate Only Warning Dialog
    if (showApproximatePermissionDialog) {
        AlertDialog(
            onDismissRequest = { showApproximatePermissionDialog = false },
            title = { Text("Precise Location Needed", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "MotoLog was granted 'Approximate' location. Approximate location is not accurate " +
                    "enough to derive a motorcycle speedometer or calculate travel distance.\n\n" +
                    "Please choose 'Precise' location in system settings."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showApproximatePermissionDialog = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Open App Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApproximatePermissionDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Permanently Denied Dialog
    if (showPermanentlyDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showPermanentlyDeniedDialog = false },
            title = { Text("Location Access Disabled", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Location permission is permanently denied. MotoLog cannot track motorcycle rides without " +
                    "precise location access.\n\n" +
                    "Please tap below to enable location permission in Android settings."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermanentlyDeniedDialog = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    },
                    modifier = Modifier.height(56.dp)
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermanentlyDeniedDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

enum class LiveViewMode {
    COCKPIT,
    MAP
}

// ============================================================
// TFT-style Waiting for GPS View
// ============================================================
@Composable
private fun TftWaitingForGpsView(
    currentAccuracyMeters: Float?,
    useMetricUnits: Boolean,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onNavigateToDestination: () -> Unit = {},
    isNavigationEnabled: Boolean = true,
    onStopConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    themeColors: ThemeColors = MaterialTheme.motoColors
) {
    Box(
        modifier = modifier
            .background(themeColors.background)
            .padding(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar (Settings moved to main navigation)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(themeColors.surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MotoLog",
                    color = themeColors.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onToggleKeepScreenOn,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (keepScreenOn) Icons.Default.ScreenLockPortrait else Icons.Default.ScreenRotation,
                            contentDescription = if (keepScreenOn) "Screen stay awake enabled" else "Screen stay awake disabled",
                            tint = if (keepScreenOn) themeColors.accent else themeColors.mutedText
                        )
                    }
                    if (isNavigationEnabled) {
                        IconButton(
                            onClick = onNavigateToDestination,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Navigation,
                                contentDescription = "Navigate",
                                tint = themeColors.accent
                            )
                        }
                    }
                }
            }

            // Calm tonal GPS lock card
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val infiniteTransition = rememberInfiniteTransition(label = "gpsPulse")
                val pulseAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1000),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "gpsPulseAlpha"
                )

                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(themeColors.gpsWarning.copy(alpha = pulseAlpha * 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.GpsNotFixed,
                        contentDescription = "Acquiring GPS",
                        tint = themeColors.gpsWarning.copy(alpha = pulseAlpha),
                        modifier = Modifier.size(42.dp)
                    )
                }

                Text(
                    text = "Waiting for GPS lock",
                    color = themeColors.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                val accuracyText = if (currentAccuracyMeters != null) {
                    val acc = if (useMetricUnits) "±${currentAccuracyMeters.toInt()} m" else "±${(currentAccuracyMeters * 3.28084).toInt()} ft"
                    val target = if (useMetricUnits) "≤25 m" else "≤82 ft"
                    "Current: $acc (target $target)"
                } else {
                    "Searching satellites..."
                }
                Text(
                    text = accuracyText,
                    color = themeColors.mutedText,
                    style = MotoLogTelemetryTypography.midRideLabel.copy(
                        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                    )
                )
            }

            RetroHoldToStopButton(
                onStopConfirmed = onStopConfirmed,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
            )
        }
    }
}

@Composable
private fun TftStoppedView(
    stats: RideStats,
    useMetricUnits: Boolean,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier,
    themeColors: ThemeColors = MaterialTheme.motoColors
) {
    val totalDistKm = stats.totalDistanceMeters / 1000.0
    val displayDistance = if (useMetricUnits) totalDistKm else totalDistKm * 0.621371
    val distUnit = if (useMetricUnits) "km" else "mi"
    val spdUnit = if (useMetricUnits) "km/h" else "mph"
    val avgSpeedDisplay = if (useMetricUnits) stats.avgMovingSpeedKmh else stats.avgMovingSpeedKmh * 0.621371
    val maxSpeedDisplay = if (useMetricUnits) stats.maxSpeedKmh else stats.maxSpeedKmh * 0.621371
    val overallAvgSpeed = if (useMetricUnits) stats.avgOverallSpeedKmh else stats.avgOverallSpeedKmh * 0.621371

    val movingTimeStr = CockpitUtils.formatDurationMs(stats.movingTimeMs)
    val totalTimeStr = CockpitUtils.formatDurationMs(stats.elapsedTimeMs)

    BoxWithConstraints(
        modifier = modifier
            .background(themeColors.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val isLandscape = maxWidth > maxHeight
        val cardHeight = if (isLandscape) 68.dp else 80.dp
        val spacing = if (isLandscape) 10.dp else 12.dp

        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(themeColors.accentContainer)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Ride complete",
                    color = themeColors.onAccentContainer,
                    style = MotoLogTelemetryTypography.midRideStatus
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(themeColors.surface)
                    .padding(vertical = 14.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Total distance",
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideLabel
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f", displayDistance),
                            color = themeColors.onSurface,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = TelemetryNumericFontFamily,
                            style = TextStyle(fontFeatureSettings = TABULAR_NUMERIC_FEATURE)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = distUnit,
                            color = themeColors.mutedText,
                            style = MotoLogTelemetryTypography.midRideUnit,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TftSummaryCard(
                    label = "Moving time",
                    value = movingTimeStr,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                TftSummaryCard(
                    label = "Moving avg",
                    value = String.format(Locale.US, "%.1f", avgSpeedDisplay),
                    unit = spdUnit,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TftSummaryCard(
                    label = "Max speed",
                    value = String.format(Locale.US, "%.1f", maxSpeedDisplay),
                    unit = spdUnit,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                TftSummaryCard(
                    label = "Total time",
                    value = totalTimeStr,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TftSummaryCard(
                    label = "Overall avg",
                    value = String.format(Locale.US, "%.1f", overallAvgSpeed),
                    unit = spdUnit,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                TftSummaryCard(
                    label = "GPS fixes",
                    value = "${stats.acceptedPointCount}",
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onResetClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = themeColors.accent,
                    contentColor = themeColors.onAccent
                )
            ) {
                Text(
                    text = "Start new ride",
                    style = MotoLogTelemetryTypography.midRideAction.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

@Composable
private fun TftSummaryCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    themeColors: ThemeColors = MaterialTheme.motoColors
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(themeColors.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = themeColors.mutedText,
                style = MotoLogTelemetryTypography.midRideLabel,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = value,
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.statValue
                )
                if (unit != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = unit,
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideUnit,
                        modifier = Modifier.padding(bottom = 1.dp)
                    )
                }
            }
        }
    }
}
