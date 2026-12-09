package com.abrar.motolog.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.abrar.motolog.shared.domain.model.MapThemePreference
import com.abrar.motolog.shared.domain.model.RoutingMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.shared.domain.engine.GpxPrivacyRedactor
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.ui.theme.motoColors
import com.abrar.motolog.shared.domain.model.FuelUnit
import com.abrar.motolog.shared.domain.model.SpeedAlertStyle
import com.abrar.motolog.shared.domain.model.TrackingMode
import kotlinx.coroutines.flow.collectLatest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val PRIVACY_POLICY_URL = "https://github.com/Imagiyy/MotoLog-Android#permissions--privacy"

private enum class SettingsCategory(val title: String) {
    UNITS("Units & Regional"),
    TRACKING("Tracking, GPS & Alerts"),
    DISPLAY("Display & Theme"),
    NAVIGATION("Navigation & Routing"),
    DATA("Data Ownership & Backup"),
    ABOUT("About & Compliance")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val useMetricUnits by viewModel.useMetricUnits.collectAsStateWithLifecycle()
    val fuelUnit by viewModel.fuelUnit.collectAsStateWithLifecycle()
    val currencySymbol by viewModel.currencySymbol.collectAsStateWithLifecycle()
    val trackingMode by viewModel.trackingMode.collectAsStateWithLifecycle()
    val speedAlertEnabled by viewModel.speedAlertEnabled.collectAsStateWithLifecycle()
    val speedAlertThresholdKmh by viewModel.speedAlertThresholdKmh.collectAsStateWithLifecycle()
    val speedAlertStyle by viewModel.speedAlertStyle.collectAsStateWithLifecycle()
    val autoPauseEnabled by viewModel.autoPauseEnabled.collectAsStateWithLifecycle()
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val voiceAnnouncementsEnabled by viewModel.voiceAnnouncementsEnabled.collectAsStateWithLifecycle()
    val thermalEcoMode by viewModel.thermalEcoMode.collectAsStateWithLifecycle()
    val activeBikes by viewModel.activeBikes.collectAsStateWithLifecycle()
    val gpxImportAddToOdoDefault by viewModel.gpxImportAddToOdoDefault.collectAsStateWithLifecycle()
    val routingMode by viewModel.routingMode.collectAsStateWithLifecycle()
    val routingApiKey by viewModel.routingApiKey.collectAsStateWithLifecycle()
    val routingSelfHostedUrl by viewModel.routingSelfHostedUrl.collectAsStateWithLifecycle()
    val nearbySearchEnabled by viewModel.nearbySearchEnabled.collectAsStateWithLifecycle()
    val initialSearchRadiusKm by viewModel.initialSearchRadiusKm.collectAsStateWithLifecycle()
    val globalSearchFallback by viewModel.globalSearchFallback.collectAsStateWithLifecycle()
    val routingAvoidTolls by viewModel.routingAvoidTolls.collectAsStateWithLifecycle()
    val routingAvoidFerries by viewModel.routingAvoidFerries.collectAsStateWithLifecycle()
    val routingAvoidHighways by viewModel.routingAvoidHighways.collectAsStateWithLifecycle()
    val routingAvoidUnpaved by viewModel.routingAvoidUnpaved.collectAsStateWithLifecycle()
    val routingAutoRerouteEnabled by viewModel.routingAutoRerouteEnabled.collectAsStateWithLifecycle()
    val navigationFeatureEnabled by viewModel.navigationFeatureEnabled.collectAsStateWithLifecycle()
    val gpxPrivacyZoneEnabled by viewModel.gpxPrivacyZoneEnabled.collectAsStateWithLifecycle()
    val gpxPrivacyRadiusMeters by viewModel.gpxPrivacyRadiusMeters.collectAsStateWithLifecycle()

    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val pendingRestore by viewModel.pendingRestoreManifest.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showLicensesScreen by remember { mutableStateOf(false) }
    var showPrivacyPolicyScreen by remember { mutableStateOf(false) }
    var activeCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    val scrollState = rememberScrollState()

    BackHandler(enabled = activeCategory != null && !showLicensesScreen && !showPrivacyPolicyScreen) {
        activeCategory = null
    }

    LaunchedEffect(activeCategory) {
        scrollState.scrollTo(0)
    }

    if (showPrivacyPolicyScreen) {
        PrivacyPolicyScreen(onNavigateBack = { showPrivacyPolicyScreen = false })
        return
    }

    if (showLicensesScreen) {
        LicensesScreen(onNavigateBack = { showLicensesScreen = false })
        return
    }

    LaunchedEffect(Unit) {
        viewModel.messageFlow.collectLatest { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // SAF Launchers
    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri?.let { viewModel.createBackup(it) }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.prepareRestore(it) }
    }

    val gpxExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportAllRidesGpx(it) }
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportRidesSummaryCsv(it) }
    }

    val gpxImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.prepareGpxImport(it) }
    }

    // Dialog States
    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showSpeedAlertDialog by remember { mutableStateOf(false) }
    var showBackupWarningDialog by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = activeCategory?.title ?: "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activeCategory != null) {
                                activeCategory = null
                            } else {
                                onNavigateBack()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Navigate back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (activeCategory) {
                null -> {
                    SettingsCategoryCard(
                        icon = Icons.Default.Straighten,
                        title = SettingsCategory.UNITS.title,
                        summary = "${if (useMetricUnits) "Metric (km, km/h)" else "Imperial (mi, mph)"} • ${fuelUnit.displayName} • $currencySymbol",
                        onClick = { activeCategory = SettingsCategory.UNITS }
                    )
                    SettingsCategoryCard(
                        icon = Icons.Default.GpsFixed,
                        title = SettingsCategory.TRACKING.title,
                        summary = "${trackingMode.displayName} • Auto-Pause ${if (autoPauseEnabled) "ON" else "OFF"} • Speed Alert ${if (speedAlertEnabled) "ON" else "OFF"}",
                        onClick = { activeCategory = SettingsCategory.TRACKING }
                    )
                    SettingsCategoryCard(
                        icon = Icons.Default.Palette,
                        title = SettingsCategory.DISPLAY.title,
                        summary = "Keep Screen ${if (keepScreenOn) "Awake" else "Auto"} • Thermal Saver ${if (thermalEcoMode) "ON" else "OFF"} • ${DashboardThemePresets.all.firstOrNull { it.mode == themeMode }?.name ?: "Sumi & Shu"}",
                        onClick = { activeCategory = SettingsCategory.DISPLAY }
                    )
                    SettingsCategoryCard(
                        icon = Icons.Default.Navigation,
                        title = SettingsCategory.NAVIGATION.title,
                        summary = if (navigationFeatureEnabled) {
                            "${routingMode.displayName} • Auto-Reroute ${if (routingAutoRerouteEnabled) "ON" else "OFF"}"
                        } else {
                            "Navigation subsystem disabled"
                        },
                        onClick = { activeCategory = SettingsCategory.NAVIGATION }
                    )
                    SettingsCategoryCard(
                        icon = Icons.Default.Save,
                        title = SettingsCategory.DATA.title,
                        summary = "Export GPX/CSV • Import GPX • Local Backup & Restore",
                        onClick = { activeCategory = SettingsCategory.DATA }
                    )
                    SettingsCategoryCard(
                        icon = Icons.Default.Info,
                        title = SettingsCategory.ABOUT.title,
                        summary = "Version, safety disclaimer, privacy policy & licenses",
                        onClick = { activeCategory = SettingsCategory.ABOUT }
                    )
                }

                SettingsCategory.UNITS -> {
                    SettingsSectionHeader(title = "Units & Regional")

            // Distance & Speed Units
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Straighten,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Distance & Speed Units",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SelectablePill(
                            selected = useMetricUnits,
                            text = "Metric (km, km/h)",
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.setUseMetricUnits(true) }
                        )
                        SelectablePill(
                            selected = !useMetricUnits,
                            text = "Imperial (mi, mph)",
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.setUseMetricUnits(false) }
                        )
                    }
                }
            }

            // Fuel Economy Unit
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocalGasStation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Fuel Economy Unit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Separate unit for fuel consumption calculations in garage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    FuelUnitDropdown(
                        selectedUnit = fuelUnit,
                        onUnitSelected = { viewModel.setFuelUnit(it) }
                    )
                }
            }

            // Currency Symbol
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showCurrencyDialog = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AttachMoney,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Currency Symbol",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Used for fuel cost display (no exchange/network)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = currencySymbol,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }

                }

                SettingsCategory.TRACKING -> {
                    SettingsSectionHeader(title = "Tracking & GPS")

            // Tracking Mode (Accuracy vs Battery)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.GpsFixed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Tracking Mode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    TrackingMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setTrackingMode(mode) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = trackingMode == mode,
                                onClick = { viewModel.setTrackingMode(mode) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = mode.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Auto-pause Setting Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PauseCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Auto-Pause",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Pause tracking when stopped under 3 km/h for 8s; resume when speed exceeds 5 km/h.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = autoPauseEnabled,
                        onCheckedChange = { viewModel.setAutoPauseEnabled(it) }
                    )
                }
            }

            // ============================================================
            // 3. SPEED ALERT
            // ============================================================
            SettingsSectionHeader(title = "Speed Alert")

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Speed Alert",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (speedAlertEnabled) "Active above ${UnitConverter.formatSpeedWithUnit(speedAlertThresholdKmh, useMetricUnits)}" else "Off",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (speedAlertEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = speedAlertEnabled,
                            onCheckedChange = { viewModel.setSpeedAlertEnabled(it) }
                        )
                    }

                    if (speedAlertEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        // Threshold button
                        OutlinedButton(
                            onClick = { showSpeedAlertDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Set Threshold: ${UnitConverter.formatSpeedWithUnit(speedAlertThresholdKmh, useMetricUnits)}",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "Alert Feedback Style:",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        SpeedAlertStyle.entries.forEach { style ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.setSpeedAlertStyle(style) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = speedAlertStyle == style,
                                    onClick = { viewModel.setSpeedAlertStyle(style) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = style.displayName,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "GPS speed is satellite-derived and is not a legal speedometer. This threshold is rider-configured for situational awareness.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Helmet Voice Announcements Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Helmet Voice Announcements",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Speaks speed warnings, auto-pause/resume, and ride milestones over Bluetooth intercoms (Sena, Cardo).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = voiceAnnouncementsEnabled,
                        onCheckedChange = { viewModel.setVoiceAnnouncementsEnabled(it) }
                    )
                }
            }

            // Battery Optimization & Background Tracking Reliability Shortcut
            val themeColors = MaterialTheme.motoColors
            val powerManager = remember(context) {
                context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            }
            var isBatteryExempt by remember(powerManager, context) {
                mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false)
            }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, powerManager) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        isBatteryExempt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = if (isBatteryExempt) themeColors.gpsGood else themeColors.gpsWarning,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background & Battery Optimization",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isBatteryExempt) {
                                    "Unrestricted — exempted from background battery kills"
                                } else {
                                    "Optimized — set MotoLog to Unrestricted so rides never stop with the screen off"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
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
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (isBatteryExempt) "Review Battery Settings" else "Open Battery Settings")
                    }
                }
            }

                }

                SettingsCategory.DISPLAY -> {
                    SettingsSectionHeader(title = "Display & Theme")

            // Keep Screen On Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ScreenLockPortrait,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Keep Screen On",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Keep display awake during active rides for glove-friendly viewing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = keepScreenOn,
                        onCheckedChange = { viewModel.setKeepScreenOn(it) }
                    )
                }
            }

            // Thermal & Battery Saver Mode Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.BatteryChargingFull,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Thermal & Battery Saver Mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Minimizes GPU redraws and optimizes battery cooling for phones mounted in direct handlebar sunlight.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = thermalEcoMode,
                        onCheckedChange = { viewModel.setThermalEcoMode(it) }
                    )
                }
            }

            // Dashboard Theme Selector Card (Sanzo Wada palettes)
            ColorCustomizerCard(
                selectedThemeMode = themeMode,
                onApplyPreset = { viewModel.applyDashboardColorPreset(it) },
                onResetDefaults = { viewModel.resetDashboardColors() }
            )

                }

                SettingsCategory.NAVIGATION -> {
                    SettingsSectionHeader(title = "Navigation & Routing")

                    Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Navigation Subsystem",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Destination planning, live route guidance, and acoustic voice turns",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = navigationFeatureEnabled,
                            onCheckedChange = { viewModel.setNavigationFeatureEnabled(it) }
                        )
                    }

                    if (navigationFeatureEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        // Routing Provider Mode
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Navigation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Routing Provider & Mode",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Choose hosted GraphHopper Cloud or keyless self-hosted instance",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = routingMode == RoutingMode.GRAPH_HOPPER_CLOUD,
                                    onClick = { viewModel.setRoutingMode(RoutingMode.GRAPH_HOPPER_CLOUD) },
                                    label = { Text("GraphHopper Cloud") },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = routingMode == RoutingMode.KEYLESS_GRAPH_HOPPER,
                                    onClick = { viewModel.setRoutingMode(RoutingMode.KEYLESS_GRAPH_HOPPER) },
                                    label = { Text("Keyless (Self-Hosted)") },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (routingMode == RoutingMode.GRAPH_HOPPER_CLOUD) {
                                Text(
                                    text = "Hosted routing service using your personal GraphHopper API key.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                var tempApiKey by remember(routingApiKey) { mutableStateOf(routingApiKey) }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = tempApiKey,
                                        onValueChange = { tempApiKey = it },
                                        label = { Text("GraphHopper Cloud API Key") },
                                        placeholder = { Text("Enter your GraphHopper key") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { viewModel.setRoutingApiKey(tempApiKey.trim()) },
                                        modifier = Modifier.padding(top = 8.dp)
                                    ) {
                                        Text("Save")
                                    }
                                }
                            } else {
                                Text(
                                    text = "Keyless Mode active: Zero API keys transmitted. Connects to your private GraphHopper instance with OpenStreetMap fallback.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )

                                var tempServerUrl by remember(routingSelfHostedUrl) { mutableStateOf(routingSelfHostedUrl) }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = tempServerUrl,
                                        onValueChange = { tempServerUrl = it },
                                        label = { Text("Server URL") },
                                        placeholder = { Text("http://localhost:8989") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { viewModel.setRoutingSelfHostedUrl(tempServerUrl.trim()) },
                                        modifier = Modifier.padding(top = 8.dp)
                                    ) {
                                        Text("Save")
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        // Nearby-First Search Configuration
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Nearby-First Search Bias",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Rank destination candidates near your current GPS location first",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = nearbySearchEnabled,
                                    onCheckedChange = { viewModel.setNearbySearchEnabled(it) }
                                )
                            }

                            if (nearbySearchEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Search Radius:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    listOf(25, 50, 100).forEach { radius ->
                                        FilterChip(
                                            selected = initialSearchRadiusKm == radius,
                                            onClick = { viewModel.setInitialSearchRadiusKm(radius) },
                                            label = { Text("$radius km") }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Global Fallback",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Search farther away if no nearby destination matches",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = globalSearchFallback,
                                        onCheckedChange = { viewModel.setGlobalSearchFallback(it) }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        // Motorcycle Route Avoidances
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Motorcycle Route Avoidances",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = routingAvoidTolls,
                                    onClick = { viewModel.setRoutingAvoidTolls(!routingAvoidTolls) },
                                    label = { Text("Tolls") }
                                )
                                FilterChip(
                                    selected = routingAvoidFerries,
                                    onClick = { viewModel.setRoutingAvoidFerries(!routingAvoidFerries) },
                                    label = { Text("Ferries") }
                                )
                                FilterChip(
                                    selected = routingAvoidHighways,
                                    onClick = { viewModel.setRoutingAvoidHighways(!routingAvoidHighways) },
                                    label = { Text("Highways") }
                                )
                                FilterChip(
                                    selected = routingAvoidUnpaved,
                                    onClick = { viewModel.setRoutingAvoidUnpaved(!routingAvoidUnpaved) },
                                    label = { Text("Unpaved") }
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Automatic Re-routing",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Recalculate route automatically when off-track",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = routingAutoRerouteEnabled,
                                onCheckedChange = { viewModel.setRoutingAutoRerouteEnabled(it) }
                            )
                        }
                    }
                }
            }

                }

                SettingsCategory.DATA -> {
                    SettingsSectionHeader(title = "Data Ownership & Backup")

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Export & Share Rides",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Export your ride history without cloud accounts. All data is owned by you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                gpxExportLauncher.launch("motolog_rides_$timestamp.gpx")
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("GPX File")
                        }

                        OutlinedButton(
                            onClick = { viewModel.shareAllRidesGpx() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share GPX")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                            csvExportLauncher.launch("motolog_summary_$timestamp.csv")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Rides Summary (CSV)")
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                    // GPX Privacy Zone (for exports & sharing)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "GPX Privacy Zone",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Hides points near ride start & end when exporting or sharing GPX files. History and ZIP backups keep full tracks.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = gpxPrivacyZoneEnabled,
                            onCheckedChange = { viewModel.setGpxPrivacyZoneEnabled(it) }
                        )
                    }

                    if (gpxPrivacyZoneEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GpxPrivacyRedactor.PRESET_RADII_METERS.forEach { radiusM ->
                                val label = if (radiusM >= 1000) "${radiusM / 1000} km" else "$radiusM m"
                                SelectablePill(
                                    selected = gpxPrivacyRadiusMeters == radiusM,
                                    text = label,
                                    modifier = Modifier.weight(1f),
                                    onClick = { viewModel.setGpxPrivacyRadiusMeters(radiusM) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                    Text(
                        text = "Import GPX Track",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = { gpxImportLauncher.launch(arrayOf("application/gpx+xml", "text/xml", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import GPX Track (SAF)")
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                    Text(
                        text = "Full Database Backup & Restore",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Creates a portable ZIP containing all rides, GPS points, bikes, maintenance records, and settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showBackupWarningDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Backup")
                        }

                        OutlinedButton(
                            onClick = { restoreLauncher.launch(arrayOf("application/zip", "*/*")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                }
            }

                }

                SettingsCategory.ABOUT -> {
                    SettingsSectionHeader(title = "About & Compliance")

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val appVersionLabel = remember(context) {
                        runCatching {
                            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                            val vCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                                pInfo.longVersionCode
                            } else {
                                @Suppress("DEPRECATION")
                                pInfo.versionCode.toLong()
                            }
                            "Version ${pInfo.versionName ?: "2.1.0"} (Build $vCode)"
                        }.getOrDefault("Version 2.1.0 (Build 3)")
                    }
                    Column {
                        Text(
                            text = "MotoLog",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = appVersionLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider()

                    // Safety disclaimer
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Speed readings are GPS-derived and do not replace a vehicle speedometer. Never operate or adjust settings while riding.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Map Attribution
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Maps powered by OpenFreeMap © OpenMapTiles © OpenStreetMap contributors.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider()

                    // Privacy Policy Button
                    OutlinedButton(
                        onClick = { showPrivacyPolicyScreen = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Privacy Policy")
                    }

                    // Open Source Licenses Button
                    OutlinedButton(
                        onClick = { showLicensesScreen = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Open Source Licenses")
                    }
                }
            }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    // ============================================================
    // DIALOGS
    // ============================================================

    // Currency Dialog
    if (showCurrencyDialog) {
        var tempSymbol by remember { mutableStateOf(currencySymbol) }
        AlertDialog(
            onDismissRequest = { showCurrencyDialog = false },
            title = { Text("Currency Symbol") },
            text = {
                Column {
                    Text(
                        text = "Enter currency symbol or code to display with fuel logs:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tempSymbol,
                        onValueChange = { tempSymbol = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("$", "€", "£", "₹", "¥", "C$").forEach { chip ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable { tempSymbol = chip }
                            ) {
                                Text(chip, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.setCurrencySymbol(tempSymbol)
                    showCurrencyDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCurrencyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Speed Alert Threshold Dialog
    if (showSpeedAlertDialog) {
        val userSpeed = UnitConverter.kmhToUserSpeed(speedAlertThresholdKmh, useMetricUnits)
        var tempSpeedStr by remember { mutableStateOf(userSpeed.toInt().toString()) }
        val speedUnitStr = UnitConverter.speedUnit(useMetricUnits)

        AlertDialog(
            onDismissRequest = { showSpeedAlertDialog = false },
            title = { Text("Speed Alert Threshold") },
            text = {
                Column {
                    Text(
                        text = "Enter alert speed threshold ($speedUnitStr):",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tempSpeedStr,
                        onValueChange = { tempSpeedStr = it.filter { c -> c.isDigit() } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        trailingIcon = { Text(speedUnitStr, modifier = Modifier.padding(end = 12.dp)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = tempSpeedStr.toDoubleOrNull() ?: 100.0
                    viewModel.setSpeedAlertThresholdUser(parsed, useMetricUnits)
                    showSpeedAlertDialog = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSpeedAlertDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Backup Location Warning Dialog
    if (showBackupWarningDialog) {
        AlertDialog(
            onDismissRequest = { showBackupWarningDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Location History Warning") },
            text = {
                Text(
                    text = "The backup file contains complete, unencrypted GPS ride tracks and location history. Store this file only in a location or cloud storage you trust.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    showBackupWarningDialog = false
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    backupLauncher.launch("motolog_backup_$timestamp.zip")
                }) {
                    Text("Proceed to Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupWarningDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // GPX Import Options Dialog
    pendingImport?.let { pending ->
        var selectedBikeId by remember { mutableStateOf<Long?>(activeBikes.firstOrNull()?.id) }
        var countsTowardOdo by remember(pending, gpxImportAddToOdoDefault) {
            mutableStateOf(gpxImportAddToOdoDefault)
        }

        AlertDialog(
            onDismissRequest = { viewModel.dismissImportDialog() },
            title = { Text("Import GPX Track") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Found ${pending.tracks.size} track(s) with ${pending.tracks.sumOf { it.points.size }} points.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (pending.isDuplicateDetected) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "A ride with similar start time and distance was already found in your history. Import anyway?",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    // Bike assignment
                    Text("Assign to Bike (Optional):", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    BikeAssignmentDropdown(
                        bikes = activeBikes,
                        selectedBikeId = selectedBikeId,
                        onBikeSelected = { selectedBikeId = it }
                    )

                    // Odometer counting checkbox
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { countsTowardOdo = !countsTowardOdo },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = countsTowardOdo,
                            onCheckedChange = { countsTowardOdo = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "Add distance to bike odometer",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Your selection is remembered for next import",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.executeImport(selectedBikeId, countsTowardOdo) }) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissImportDialog() }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Restore Confirmation Dialog
    pendingRestore?.let { (_, manifest) ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissRestoreDialog() },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Restore Database Backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Restoring will REPLACE all current data in the app with the backup contents:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Rides: ${manifest.rideCount}", fontWeight = FontWeight.SemiBold)
                    Text("• GPS Points: ${manifest.pointCount}", fontWeight = FontWeight.SemiBold)
                    Text("• Bikes: ${manifest.bikeCount}", fontWeight = FontWeight.SemiBold)
                    Text("• Maintenance Items: ${manifest.maintenanceCount}", fontWeight = FontWeight.SemiBold)
                    Text("• Fuel Logs: ${manifest.fuelLogCount}", fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "This operation cannot be undone. Are you sure you want to proceed?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmRestore() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Confirm Replace & Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissRestoreDialog() }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsCategoryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SelectablePill(
    selected: Boolean,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FuelUnitDropdown(
    selectedUnit: FuelUnit,
    onUnitSelected: (FuelUnit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = "${selectedUnit.displayName} (${selectedUnit.unitLabel})",
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            FuelUnit.entries.forEach { unit ->
                DropdownMenuItem(
                    text = { Text("${unit.displayName} (${unit.unitLabel})") },
                    onClick = {
                        onUnitSelected(unit)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BikeAssignmentDropdown(
    bikes: List<BikeEntity>,
    selectedBikeId: Long?,
    onBikeSelected: (Long?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val currentBikeName = bikes.firstOrNull { it.id == selectedBikeId }?.name ?: "No Bike Assigned"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = currentBikeName,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("No Bike Assigned") },
                onClick = {
                    onBikeSelected(null)
                    expanded = false
                }
            )
            bikes.forEach { bike ->
                DropdownMenuItem(
                    text = { Text(bike.name) },
                    onClick = {
                        onBikeSelected(bike.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

