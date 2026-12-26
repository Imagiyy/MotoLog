package com.abrar.motolog.ui.live.retro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery2Bar
import androidx.compose.material.icons.filled.Battery4Bar
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.TABULAR_NUMERIC_FEATURE
import com.abrar.motolog.ui.theme.TelemetryNumericFontFamily
import com.abrar.motolog.ui.theme.ThemeColors
import com.abrar.motolog.ui.theme.motoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class BatteryState(
    val level: Int = 100,
    val isCharging: Boolean = false
)

@Composable
fun rememberBatteryState(): BatteryState {
    val context = LocalContext.current
    var batteryState by remember {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, filter)
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 100
        mutableStateOf(BatteryState(pct, isCharging))
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                if (level >= 0 && scale > 0) {
                    batteryState = BatteryState(level * 100 / scale, isCharging)
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }
    return batteryState
}

data class CompassState(
    val degrees: Int = 0,
    val cardinal: String = "N"
)

private fun degreesToCardinal(degrees: Int): String {
    val normalized = ((degrees % 360) + 360) % 360
    return when {
        normalized >= 338 || normalized < 23 -> "N"
        normalized in 23..67 -> "NE"
        normalized in 68..112 -> "E"
        normalized in 113..157 -> "SE"
        normalized in 158..202 -> "S"
        normalized in 203..247 -> "SW"
        normalized in 248..292 -> "W"
        else -> "NW"
    }
}

@Composable
fun rememberCompassHeading(bearingDegrees: Float?, speedKmh: Double): CompassState {
    if (bearingDegrees != null && speedKmh >= 3.0) {
        val deg = ((bearingDegrees.roundToInt() % 360) + 360) % 360
        return CompassState(deg, degreesToCardinal(deg))
    }

    val context = LocalContext.current
    var sensorDegrees by remember { mutableIntStateOf(0) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensorManager == null || rotationSensor == null) {
            return@DisposableEffect onDispose {}
        }

        val listener = object : SensorEventListener {
            private val rotationMatrix = FloatArray(9)
            private val orientation = FloatArray(3)
            private var lastUpdateMs = 0L

            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastUpdateMs < 500L) return
                lastUpdateMs = now
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientation)
                val azimuthRad = orientation[0]
                val deg = ((Math.toDegrees(azimuthRad.toDouble()).roundToInt() % 360) + 360) % 360
                sensorDegrees = deg
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    return CompassState(sensorDegrees, degreesToCardinal(sensorDegrees))
}

@Composable
fun BatteryIndicator(
    batteryState: BatteryState,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    iconSize: Dp = 20.dp
) {
    val icon = when {
        batteryState.isCharging -> Icons.Default.BatteryChargingFull
        batteryState.level >= 80 -> Icons.Default.BatteryFull
        batteryState.level >= 50 -> Icons.Default.Battery5Bar
        batteryState.level >= 20 -> Icons.Default.Battery4Bar
        else -> Icons.Default.Battery2Bar
    }
    val iconTint = when {
        batteryState.isCharging -> themeColors.gpsGood
        batteryState.level <= 15 -> themeColors.gpsError
        batteryState.level <= 30 -> themeColors.gpsWarning
        else -> themeColors.mutedText
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Battery ${batteryState.level}%",
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
        Text(
            text = "${batteryState.level}%",
            color = themeColors.onSurface,
            style = MotoLogTelemetryTypography.midRideStatus.copy(
                fontFeatureSettings = TABULAR_NUMERIC_FEATURE
            ),
            maxLines = 1
        )
    }
}

/**
 * Primary glove-friendly motorcycle cockpit dashboard using calm Sanzo Wada tokens
 * and distinct dial styles per theme.
 */
@Composable
fun RacingTftDashboard(
    stats: RideStats,
    speedKmh: Double,
    accuracyMeters: Float,
    isMetric: Boolean,
    pauseState: PauseState,
    isGpsLost: Boolean,
    isSpeedAlert: Boolean,
    bikeName: String?,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToMap: () -> Unit,
    modifier: Modifier = Modifier,
    isIdle: Boolean = false,
    altitudeMeters: Double? = null,
    bearingDegrees: Float? = null,
    onStartClick: () -> Unit = {},
    keepScreenOn: Boolean = false,
    onToggleKeepScreenOn: () -> Unit = {},
    onNavigateToDestination: () -> Unit = {},
    isNavigationEnabled: Boolean = true,
    onSelectBikeClick: (() -> Unit)? = null,
    speedAlertEnabled: Boolean = false,
    speedAlertThresholdKmh: Double = TrackingConstants.SPEED_ALERT_DEFAULT_THRESHOLD_KMH,
    navigationUiState: NavigationUiState = NavigationUiState.Idle,
    themeColors: ThemeColors = MaterialTheme.motoColors,
    statusBanner: LiveStatusBanner? = null
) {
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    var currentTimeString by remember { mutableStateOf(timeFormat.format(Date())) }
    LaunchedEffect(timeFormat) {
        while (true) {
            currentTimeString = timeFormat.format(Date())
            delay(1000L)
        }
    }

    var showOverallStats by rememberSaveable { mutableStateOf(false) }

    val batteryState = rememberBatteryState()
    val compass = rememberCompassHeading(bearingDegrees = bearingDegrees, speedKmh = speedKmh)
    val altitudeDisplay = remember(altitudeMeters, isMetric) {
        if (altitudeMeters != null) {
            if (isMetric) "${altitudeMeters.roundToInt()} m" else "${(altitudeMeters * 3.28084).roundToInt()} ft"
        } else {
            "--"
        }
    }
    val headingDisplay = remember(compass) { "${compass.cardinal} ${compass.degrees}°" }

    val totalDistanceKm = stats.totalDistanceMeters / 1000.0
    val displaySpeed = if (isMetric) speedKmh else speedKmh * 0.621371
    val displayDistance = if (isMetric) totalDistanceKm else totalDistanceKm * 0.621371
    val speedUnit = if (isMetric) "km/h" else "mph"
    val distanceUnit = if (isMetric) "km" else "mi"
    val maxScaleKmh = 240.0
    val maxScaleDisplay = if (isMetric) maxScaleKmh else maxScaleKmh * 0.621371

    val avgMovingSpeedDisplay = if (isMetric) stats.avgMovingSpeedKmh else stats.avgMovingSpeedKmh * 0.621371
    val avgOverallSpeedDisplay = if (isMetric) stats.avgOverallSpeedKmh else stats.avgOverallSpeedKmh * 0.621371
    val maxSpeedDisplay = if (isMetric) stats.maxSpeedKmh else stats.maxSpeedKmh * 0.621371
    val movingTimeDisplay = remember(stats.movingTimeMs) {
        CockpitUtils.formatDurationMs(stats.movingTimeMs)
    }
    val overallTimeDisplay = remember(stats.elapsedTimeMs) {
        CockpitUtils.formatDurationMs(stats.elapsedTimeMs)
    }

    // The location banner sits above the cockpit in the same column, so the cockpit only gets
    // the remaining height and nothing is drawn over the gauge or the controls.
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(themeColors.background)
    ) {
        if (statusBanner != null) {
            LocationIssueBanner(
                message = statusBanner.message,
                isBlocking = statusBanner.isBlocking,
                themeColors = themeColors,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)
            )
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val isLandscape = maxWidth > maxHeight

            if (isLandscape) {
                TftLandscapeView(
                    displaySpeed = displaySpeed,
                    speedUnit = speedUnit,
                    displayDistance = displayDistance,
                    distanceUnit = distanceUnit,
                    avgMovingSpeedDisplay = avgMovingSpeedDisplay,
                    avgOverallSpeedDisplay = avgOverallSpeedDisplay,
                    maxSpeedDisplay = maxSpeedDisplay,
                    movingTimeDisplay = movingTimeDisplay,
                    overallTimeDisplay = overallTimeDisplay,
                    showOverallStats = showOverallStats,
                    onSelectStatsMode = { showOverallStats = it },
                    speedKmh = speedKmh,
                    maxScaleKmh = maxScaleKmh,
                    maxScaleDisplay = maxScaleDisplay,
                    speedAlertEnabled = speedAlertEnabled,
                    speedAlertThresholdKmh = speedAlertThresholdKmh,
                    currentTimeString = currentTimeString,
                    isSpeedAlert = isSpeedAlert,
                    isGpsLost = isGpsLost,
                    pauseState = pauseState,
                    bikeName = bikeName,
                    onSelectBikeClick = onSelectBikeClick,
                    accuracyMeters = accuracyMeters,
                    isMetric = isMetric,
                    isIdle = isIdle,
                    onStartClick = onStartClick,
                    onPauseClick = onPauseClick,
                    onResumeClick = onResumeClick,
                    onStopConfirmed = onStopConfirmed,
                    onSwitchToMap = onSwitchToMap,
                    onNavigateToDestination = onNavigateToDestination,
                    isNavigationEnabled = isNavigationEnabled,
                    themeColors = themeColors,
                    batteryState = batteryState,
                    altitudeDisplay = altitudeDisplay,
                    headingDisplay = headingDisplay,
                    showExtendedInfo = maxWidth >= LANDSCAPE_NARROW_WIDTH
                )
            } else {
                TftPortraitView(
                    displaySpeed = displaySpeed,
                    speedUnit = speedUnit,
                    displayDistance = displayDistance,
                    distanceUnit = distanceUnit,
                    avgMovingSpeedDisplay = avgMovingSpeedDisplay,
                    avgOverallSpeedDisplay = avgOverallSpeedDisplay,
                    maxSpeedDisplay = maxSpeedDisplay,
                    movingTimeDisplay = movingTimeDisplay,
                    overallTimeDisplay = overallTimeDisplay,
                    showOverallStats = showOverallStats,
                    onSelectStatsMode = { showOverallStats = it },
                    speedKmh = speedKmh,
                    maxScaleKmh = maxScaleKmh,
                    maxScaleDisplay = maxScaleDisplay,
                    speedAlertEnabled = speedAlertEnabled,
                    speedAlertThresholdKmh = speedAlertThresholdKmh,
                    currentTimeString = currentTimeString,
                    isSpeedAlert = isSpeedAlert,
                    isGpsLost = isGpsLost,
                    pauseState = pauseState,
                    bikeName = bikeName,
                    onSelectBikeClick = onSelectBikeClick,
                    accuracyMeters = accuracyMeters,
                    isMetric = isMetric,
                    isIdle = isIdle,
                    keepScreenOn = keepScreenOn,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onNavigateToDestination = onNavigateToDestination,
                    isNavigationEnabled = isNavigationEnabled,
                    navigationUiState = navigationUiState,
                    onStartClick = onStartClick,
                    onPauseClick = onPauseClick,
                    onResumeClick = onResumeClick,
                    onStopConfirmed = onStopConfirmed,
                    onSwitchToMap = onSwitchToMap,
                    themeColors = themeColors,
                    batteryState = batteryState,
                    altitudeDisplay = altitudeDisplay,
                    headingDisplay = headingDisplay
                )
            }
        }
    }
}

@Composable
private fun TftLandscapeView(
    displaySpeed: Double,
    speedUnit: String,
    displayDistance: Double,
    distanceUnit: String,
    avgMovingSpeedDisplay: Double,
    avgOverallSpeedDisplay: Double,
    maxSpeedDisplay: Double,
    movingTimeDisplay: String,
    overallTimeDisplay: String,
    showOverallStats: Boolean,
    onSelectStatsMode: (Boolean) -> Unit,
    speedKmh: Double,
    maxScaleKmh: Double,
    maxScaleDisplay: Double,
    speedAlertEnabled: Boolean,
    speedAlertThresholdKmh: Double,
    currentTimeString: String,
    isSpeedAlert: Boolean,
    isGpsLost: Boolean,
    pauseState: PauseState,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    accuracyMeters: Float,
    isMetric: Boolean,
    isIdle: Boolean,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToMap: () -> Unit,
    onNavigateToDestination: () -> Unit,
    isNavigationEnabled: Boolean,
    themeColors: ThemeColors,
    batteryState: BatteryState,
    altitudeDisplay: String,
    headingDisplay: String,
    showExtendedInfo: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(themeColors.background)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Main upper cockpit panel on calm tonal surface (zero borders)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(themeColors.surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left: Speedometer Gauge + AAA Speed Digits
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1.05f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                val gaugeSize = minOf(maxWidth, maxHeight) * 0.96f

                Box(
                    modifier = Modifier.size(gaugeSize),
                    contentAlignment = Alignment.Center
                ) {
                    SpeedArcGauge(
                        currentSpeedDisplay = displaySpeed,
                        maxScaleDisplay = maxScaleDisplay,
                        speedKmh = speedKmh,
                        maxScaleKmh = maxScaleKmh,
                        speedAlertEnabled = speedAlertEnabled,
                        speedAlertThresholdKmh = speedAlertThresholdKmh,
                        isSpeedAlert = isSpeedAlert,
                        themeColors = themeColors,
                        modifier = Modifier.fillMaxSize()
                    )

                    Text(
                        text = displaySpeed.roundToInt().toString(),
                        color = themeColors.onSurface,
                        fontSize = (gaugeSize.value * 0.36f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = TelemetryNumericFontFamily,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            fontFeatureSettings = TABULAR_NUMERIC_FEATURE,
                            lineHeight = (gaugeSize.value * 0.36f).sp,
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            )
                        ),
                        modifier = Modifier.align(Alignment.Center)
                    )

                    Text(
                        text = speedUnit,
                        color = themeColors.mutedText,
                        style = MotoLogTelemetryTypography.midRideUnit,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(y = (gaugeSize.value * 0.22f).dp)
                    )
                }
            }

            // Middle: Bike / Status banner + Distance/Max + Swipeable Moving/Overall Stats
            // Scrolls (with min height = panel height so SpaceBetween still spreads on tall
            // screens) so the stats can't be clipped on ~360dp-tall landscape phones.
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1.2f)
                    .fillMaxHeight()
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                CockpitRideStatusStrip(
                    isIdle = isIdle,
                    isGpsLost = isGpsLost,
                    pauseState = pauseState,
                    isSpeedAlert = isSpeedAlert,
                    bikeName = bikeName,
                    onSelectBikeClick = onSelectBikeClick,
                    themeColors = themeColors
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryStatItem(
                        value = String.format(Locale.US, "%.1f", displayDistance),
                        unit = distanceUnit,
                        label = "Distance",
                        themeColors = themeColors,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryStatItem(
                        value = String.format(Locale.US, "%.1f", maxSpeedDisplay),
                        unit = speedUnit,
                        label = "Top speed",
                        themeColors = themeColors,
                        modifier = Modifier.weight(1f)
                    )
                }

                SwipeableStatsSection(
                    movingTimeDisplay = movingTimeDisplay,
                    overallTimeDisplay = overallTimeDisplay,
                    avgMovingSpeedDisplay = avgMovingSpeedDisplay,
                    avgOverallSpeedDisplay = avgOverallSpeedDisplay,
                    speedUnit = speedUnit,
                    showOverallStats = showOverallStats,
                    onSelectStatsMode = onSelectStatsMode,
                    themeColors = themeColors
                )
            }
            }

            // Right: Live status pills (semantic colors, >= 16sp)
            TftRealStatusColumn(
                isIdle = isIdle,
                isGpsLost = isGpsLost,
                pauseState = pauseState,
                isSpeedAlert = isSpeedAlert,
                themeColors = themeColors,
                modifier = Modifier
                    .width(84.dp)
                    .fillMaxHeight()
            )
        }

        // Bottom control & status bar
        TftLandscapeBottomBar(
            currentTimeString = currentTimeString,
            isGpsLost = isGpsLost,
            accuracyMeters = accuracyMeters,
            isIdle = isIdle,
            pauseState = pauseState,
            onStartClick = onStartClick,
            onPauseClick = onPauseClick,
            onResumeClick = onResumeClick,
            onStopConfirmed = onStopConfirmed,
            onSwitchToMap = onSwitchToMap,
            onNavigateToDestination = onNavigateToDestination,
            isNavigationEnabled = isNavigationEnabled,
            themeColors = themeColors,
            batteryState = batteryState,
            altitudeDisplay = altitudeDisplay,
            headingDisplay = headingDisplay,
            showExtendedInfo = showExtendedInfo,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun TftPortraitView(
    displaySpeed: Double,
    speedUnit: String,
    displayDistance: Double,
    distanceUnit: String,
    avgMovingSpeedDisplay: Double,
    avgOverallSpeedDisplay: Double,
    maxSpeedDisplay: Double,
    movingTimeDisplay: String,
    overallTimeDisplay: String,
    showOverallStats: Boolean,
    onSelectStatsMode: (Boolean) -> Unit,
    speedKmh: Double,
    maxScaleKmh: Double,
    maxScaleDisplay: Double,
    speedAlertEnabled: Boolean,
    speedAlertThresholdKmh: Double,
    currentTimeString: String,
    isSpeedAlert: Boolean,
    isGpsLost: Boolean,
    pauseState: PauseState,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    accuracyMeters: Float,
    isMetric: Boolean,
    isIdle: Boolean,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onNavigateToDestination: () -> Unit,
    isNavigationEnabled: Boolean,
    navigationUiState: NavigationUiState,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToMap: () -> Unit,
    themeColors: ThemeColors,
    batteryState: BatteryState,
    altitudeDisplay: String,
    headingDisplay: String
) {
    // Small phones (e.g. 360x640 dp minus system bars) can't fit every card plus a weighted
    // gauge: the weighted gauge would collapse to nothing and the controls would be clipped.
    // There the column scrolls and the gauge gets a fixed, readable height instead.
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isShortScreen = maxHeight < PORTRAIT_SHORT_SCREEN_HEIGHT
    val fixedGaugeHeight = (maxWidth * 0.72f).coerceIn(200.dp, 300.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(themeColors.background)
            .then(if (isShortScreen) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top status bar: Battery % + Stay Awake + Map + Nav (Settings removed)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(themeColors.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            BatteryIndicator(
                batteryState = batteryState,
                themeColors = themeColors
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onToggleKeepScreenOn,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (keepScreenOn) Icons.Default.ScreenLockPortrait else Icons.Default.ScreenRotation,
                        contentDescription = if (keepScreenOn) "Keep screen on enabled" else "Keep screen on disabled",
                        tint = if (keepScreenOn) themeColors.accent else themeColors.mutedText,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSwitchToMap() },
                    color = themeColors.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Map,
                            contentDescription = "Map view",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Map",
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }

                if (isNavigationEnabled) {
                    Surface(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onNavigateToDestination() },
                        color = themeColors.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Navigation,
                                contentDescription = "Navigate",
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
            }
        }

        CockpitRideStatusStrip(
            isIdle = isIdle,
            isGpsLost = isGpsLost,
            pauseState = pauseState,
            isSpeedAlert = isSpeedAlert,
            bikeName = bikeName,
            onSelectBikeClick = onSelectBikeClick,
            themeColors = themeColors
        )

        val navState = navigationUiState as? NavigationUiState.Navigating
        if (navState != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSwitchToMap() },
                color = themeColors.accentContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ManeuverIcon(
                        maneuverType = navState.currentInstruction?.maneuverType ?: ManeuverType.CONTINUE,
                        tint = themeColors.onAccentContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    val distFormatted = CockpitUtils.formatDistance(navState.distanceToNextManeuverMeters, isMetric)
                    Text(
                        text = distFormatted,
                        color = themeColors.onAccentContainer,
                        style = MotoLogTelemetryTypography.midRideStatus.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                        )
                    )
                    Text(
                        text = bannerInstructionText(navState),
                        color = themeColors.onAccentContainer,
                        style = MotoLogTelemetryTypography.midRideLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Map",
                        color = themeColors.onAccentContainer,
                        style = MotoLogTelemetryTypography.midRideAction
                    )
                }
            }
        }

        // Speedometer centerpiece card
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isShortScreen) Modifier.height(fixedGaugeHeight) else Modifier.weight(1.25f))
                .clip(RoundedCornerShape(20.dp))
                .background(themeColors.surface),
            contentAlignment = Alignment.Center
        ) {
            val gaugeSize = minOf(maxWidth, maxHeight) * 0.90f

            Box(
                modifier = Modifier.size(gaugeSize),
                contentAlignment = Alignment.Center
            ) {
                SpeedArcGauge(
                    currentSpeedDisplay = displaySpeed,
                    maxScaleDisplay = maxScaleDisplay,
                    speedKmh = speedKmh,
                    maxScaleKmh = maxScaleKmh,
                    speedAlertEnabled = speedAlertEnabled,
                    speedAlertThresholdKmh = speedAlertThresholdKmh,
                    isSpeedAlert = isSpeedAlert,
                    themeColors = themeColors,
                    modifier = Modifier.fillMaxSize()
                )

                Text(
                    text = displaySpeed.roundToInt().toString(),
                    color = themeColors.onSurface,
                    fontSize = (gaugeSize.value * 0.36f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = TelemetryNumericFontFamily,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFeatureSettings = TABULAR_NUMERIC_FEATURE,
                        lineHeight = (gaugeSize.value * 0.36f).sp,
                        lineHeightStyle = LineHeightStyle(
                            alignment = LineHeightStyle.Alignment.Center,
                            trim = LineHeightStyle.Trim.Both
                        )
                    ),
                    modifier = Modifier.align(Alignment.Center)
                )

                Text(
                    text = speedUnit,
                    color = themeColors.mutedText,
                    style = MotoLogTelemetryTypography.midRideUnit,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (gaugeSize.value * 0.22f).dp)
                )
            }
        }

        // Telemetry panel: Primary Distance + Top speed & Swipeable Moving/Overall metrics
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(themeColors.surface)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryStatItem(
                    value = String.format(Locale.US, "%.1f", displayDistance),
                    unit = distanceUnit,
                    label = "Distance",
                    themeColors = themeColors,
                    isHero = true,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatItem(
                    value = String.format(Locale.US, "%.1f", maxSpeedDisplay),
                    unit = speedUnit,
                    label = "Top speed",
                    themeColors = themeColors,
                    isHero = true,
                    modifier = Modifier.weight(1f)
                )
            }

            SwipeableStatsSection(
                movingTimeDisplay = movingTimeDisplay,
                overallTimeDisplay = overallTimeDisplay,
                avgMovingSpeedDisplay = avgMovingSpeedDisplay,
                avgOverallSpeedDisplay = avgOverallSpeedDisplay,
                speedUnit = speedUnit,
                showOverallStats = showOverallStats,
                onSelectStatsMode = onSelectStatsMode,
                themeColors = themeColors
            )
        }

        // Bottom GPS + Altitude/Heading/Time strip
        TftPortraitBottomInfo(
            currentTimeString = currentTimeString,
            isGpsLost = isGpsLost,
            accuracyMeters = accuracyMeters,
            altitudeDisplay = altitudeDisplay,
            headingDisplay = headingDisplay,
            themeColors = themeColors,
            modifier = Modifier.fillMaxWidth()
        )

        // Glove-friendly primary action button or Pause / 2s Hold-to-Stop row
        if (isIdle) {
            Button(
                onClick = onStartClick,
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
                themeColors = themeColors,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    }
}

private val PORTRAIT_SHORT_SCREEN_HEIGHT = 600.dp
private val LANDSCAPE_NARROW_WIDTH = 720.dp

@Composable
private fun SwipeableStatsSection(
    movingTimeDisplay: String,
    overallTimeDisplay: String,
    avgMovingSpeedDisplay: Double,
    avgOverallSpeedDisplay: Double,
    speedUnit: String,
    showOverallStats: Boolean,
    onSelectStatsMode: (Boolean) -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = if (showOverallStats) 1 else 0,
        pageCount = { 2 }
    )

    LaunchedEffect(showOverallStats) {
        val targetPage = if (showOverallStats) 1 else 0
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        val pageOverall = pagerState.currentPage == 1
        if (pageOverall != showOverallStats) {
            onSelectStatsMode(pageOverall)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MovingOverallModeToggle(
            showOverallStats = showOverallStats,
            onSelectMode = { wantOverall ->
                onSelectStatsMode(wantOverall)
                coroutineScope.launch {
                    pagerState.animateScrollToPage(if (wantOverall) 1 else 0)
                }
            },
            themeColors = themeColors
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val isOverallPage = page == 1
            val timeValue = if (isOverallPage) overallTimeDisplay else movingTimeDisplay
            val timeLabel = if (isOverallPage) "Total time" else "Moving time"
            val avgValue = if (isOverallPage) avgOverallSpeedDisplay else avgMovingSpeedDisplay
            val avgLabel = if (isOverallPage) "Overall avg" else "Moving avg"

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(themeColors.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TelemetryStatItem(
                    value = timeValue,
                    unit = "",
                    label = timeLabel,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f)
                )
                TelemetryStatItem(
                    value = String.format(Locale.US, "%.1f", avgValue),
                    unit = speedUnit,
                    label = avgLabel,
                    themeColors = themeColors,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CockpitRideStatusStrip(
    isIdle: Boolean,
    isGpsLost: Boolean,
    pauseState: PauseState,
    isSpeedAlert: Boolean,
    bikeName: String?,
    onSelectBikeClick: (() -> Unit)?,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    when {
        !isIdle && isGpsLost -> {
            StatusAlertRow(
                icon = Icons.Default.GpsOff,
                text = "GPS signal lost — distance paused",
                indicatorColor = themeColors.gpsError,
                themeColors = themeColors,
                modifier = modifier
            )
        }
        !isIdle && pauseState == PauseState.AUTO_PAUSED -> {
            StatusAlertRow(
                icon = Icons.Default.PauseCircle,
                text = "Auto-paused while stationary",
                indicatorColor = themeColors.gpsWarning,
                themeColors = themeColors,
                modifier = modifier
            )
        }
        !isIdle && pauseState == PauseState.MANUALLY_PAUSED -> {
            StatusAlertRow(
                icon = Icons.Default.PauseCircle,
                text = "Ride paused — tap Resume",
                indicatorColor = themeColors.gpsWarning,
                themeColors = themeColors,
                modifier = modifier
            )
        }
        !isIdle && isSpeedAlert -> {
            StatusAlertRow(
                icon = Icons.Default.Warning,
                text = "Speed alert threshold reached",
                indicatorColor = themeColors.gpsError,
                themeColors = themeColors,
                modifier = modifier
            )
        }
        else -> {
            val switchBike = if (isIdle) onSelectBikeClick else null
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = if (switchBike != null) 48.dp else 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(themeColors.surfaceVariant)
                    .let { base ->
                        if (switchBike != null) base.clickable { switchBike() } else base
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                if (switchBike != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (bikeName != null) "Switch" else "Select",
                            color = themeColors.accent,
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Choose motorcycle",
                            tint = themeColors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusAlertRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    indicatorColor: Color,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(indicatorColor.copy(alpha = if (themeColors.isLight) 0.16f else 0.20f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = indicatorColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = text,
            color = themeColors.onSurface,
            style = MotoLogTelemetryTypography.midRideStatus,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TftRealStatusColumn(
    isIdle: Boolean,
    isGpsLost: Boolean,
    pauseState: PauseState,
    isSpeedAlert: Boolean,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(themeColors.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.Start
    ) {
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
            themeColors = themeColors
        )
        RetroJewelLamp(
            label = "GPS",
            isActive = !isIdle,
            color = if (isGpsLost) JewelColor.RED else JewelColor.GREEN,
            themeColors = themeColors
        )
        RetroJewelLamp(
            label = "Alert",
            isActive = isSpeedAlert,
            color = JewelColor.RED,
            themeColors = themeColors
        )
    }
}

@Composable
private fun TelemetryStatItem(
    value: String,
    unit: String,
    label: String,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    isHero: Boolean = false
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = value,
                color = themeColors.onSurface,
                style = if (isHero) MotoLogTelemetryTypography.distanceHero else MotoLogTelemetryTypography.statValue,
                maxLines = 1
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    color = themeColors.mutedText,
                    style = MotoLogTelemetryTypography.midRideUnit,
                    modifier = Modifier.padding(bottom = 2.dp),
                    maxLines = 1
                )
            }
        }
        Text(
            text = label,
            color = themeColors.mutedText,
            style = MotoLogTelemetryTypography.midRideLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TftLandscapeBottomBar(
    currentTimeString: String,
    isGpsLost: Boolean,
    accuracyMeters: Float,
    isIdle: Boolean,
    pauseState: PauseState,
    onStartClick: () -> Unit,
    onPauseClick: () -> Unit,
    onResumeClick: () -> Unit,
    onStopConfirmed: () -> Unit,
    onSwitchToMap: () -> Unit,
    onNavigateToDestination: () -> Unit,
    isNavigationEnabled: Boolean,
    themeColors: ThemeColors,
    batteryState: BatteryState,
    altitudeDisplay: String,
    headingDisplay: String,
    modifier: Modifier = Modifier,
    showExtendedInfo: Boolean = true
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(themeColors.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BatteryIndicator(
                batteryState = batteryState,
                themeColors = themeColors
            )

            GpsAccuracyChip(
                isGpsLost = isGpsLost,
                accuracyMeters = accuracyMeters,
                themeColors = themeColors
            )

            // On narrow landscape phones the Map/Route/controls take most of the bar;
            // drop the secondary readouts there rather than squeezing them into clipped text.
            if (showExtendedInfo) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Terrain,
                    contentDescription = "Altitude",
                    tint = themeColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = altitudeDisplay,
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.midRideLabel.copy(
                        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                    ),
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Explore,
                    contentDescription = "Heading",
                    tint = themeColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = headingDisplay,
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.midRideLabel.copy(
                        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                    ),
                    maxLines = 1
                )
            }

            Text(
                text = currentTimeString,
                color = themeColors.mutedText,
                style = MotoLogTelemetryTypography.midRideLabel.copy(
                    fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                ),
                maxLines = 1
            )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSwitchToMap() },
                color = themeColors.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Map,
                        contentDescription = "Map",
                        tint = themeColors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Map",
                        color = themeColors.onSurface,
                        style = MotoLogTelemetryTypography.midRideAction
                    )
                }
            }

            if (isNavigationEnabled) {
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onNavigateToDestination() },
                    color = themeColors.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Navigation,
                            contentDescription = "Navigate",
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

            if (isIdle) {
                Button(
                    onClick = onStartClick,
                    modifier = Modifier
                        .height(56.dp)
                        .widthIn(min = 120.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = themeColors.accent,
                        contentColor = themeColors.onAccent
                    )
                ) {
                    Text(
                        text = "Start ride",
                        style = MotoLogTelemetryTypography.midRideAction.copy(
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
                    themeColors = themeColors,
                    modifier = Modifier.width(268.dp)
                )
            }
        }
    }
}

@Composable
private fun TftPortraitBottomInfo(
    currentTimeString: String,
    isGpsLost: Boolean,
    accuracyMeters: Float,
    altitudeDisplay: String,
    headingDisplay: String,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(themeColors.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Terrain,
                    contentDescription = "Altitude",
                    tint = themeColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Alt $altitudeDisplay",
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.midRideLabel.copy(
                        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                    ),
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Explore,
                    contentDescription = "Heading",
                    tint = themeColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = headingDisplay,
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.midRideLabel.copy(
                        fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                    ),
                    maxLines = 1
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GpsAccuracyChip(
                isGpsLost = isGpsLost,
                accuracyMeters = accuracyMeters,
                themeColors = themeColors
            )

            Text(
                text = currentTimeString,
                color = themeColors.mutedText,
                style = MotoLogTelemetryTypography.midRideLabel.copy(
                    fontFeatureSettings = TABULAR_NUMERIC_FEATURE
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GpsAccuracyChip(
    isGpsLost: Boolean,
    accuracyMeters: Float,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val dotColor = when {
        isGpsLost -> themeColors.gpsError
        accuracyMeters > 20f -> themeColors.gpsWarning
        else -> themeColors.gpsGood
    }
    val statusText = when {
        isGpsLost -> "GPS lost"
        accuracyMeters > 0f -> "GPS ±${accuracyMeters.roundToInt()} m"
        else -> "GPS ready"
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = statusText,
            color = themeColors.onSurface,
            style = MotoLogTelemetryTypography.midRideLabel.copy(
                fontFeatureSettings = TABULAR_NUMERIC_FEATURE
            ),
            maxLines = 1
        )
    }
}
