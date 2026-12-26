package com.abrar.motolog.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

import android.content.Context
import com.abrar.motolog.data.io.RideShareHelper
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.shared.domain.repository.GeocodingRepository
import com.abrar.motolog.shared.domain.util.RideNameGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

import com.abrar.motolog.shared.domain.map.MapStyleProvider
import com.abrar.motolog.service.LocationIssue
import com.abrar.motolog.service.RideGuidance
import com.abrar.motolog.service.RideGuidanceBridge
import com.abrar.motolog.service.TrackingServiceHealth
import com.abrar.motolog.service.TrackingServiceLauncher
import com.abrar.motolog.service.TrackingServiceStatus
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.util.BatteryGuideTarget
import com.abrar.motolog.util.LocationSettingsCheck
import com.abrar.motolog.util.LocationSettingsHelper
import com.abrar.motolog.util.OemBatteryGuideLauncher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

/**
 * ViewModel for the Live ride tracking screen.
 *
 * Does NOT hold the tracking session or GPS math itself; observes shared state
 * from [TrackingRepository] and forwards user intent to the foreground service.
 */
@HiltViewModel
class LiveViewModel @Inject constructor(
    private val trackingRepository: TrackingRepository,
    private val settingsRepository: SettingsRepository,
    private val garageRepository: GarageRepository? = null,
    private val ridePointDao: RidePointDao? = null,
    val mapStyleProvider: MapStyleProvider? = null,
    private val rideDao: RideDao? = null,
    private val geocodingRepository: GeocodingRepository? = null,
    private val serviceStatus: TrackingServiceStatus? = null,
    private val batteryGuide: OemBatteryGuideLauncher? = null,
    private val locationSettings: LocationSettingsHelper? = null,
    private val guidanceBridge: RideGuidanceBridge? = null,
    private val serviceLauncher: TrackingServiceLauncher? = null
) : ViewModel() {

    constructor(
        trackingRepository: TrackingRepository,
        settingsRepository: SettingsRepository
    ) : this(trackingRepository, settingsRepository, null, null, null, null, null)

    private val _uiState = MutableStateFlow<LiveUiState>(LiveUiState.Idle)
    val uiState: StateFlow<LiveUiState> = _uiState.asStateFlow()

    private var activeRidePointsJob: Job? = null
    private var locationResolutionJob: Job? = null
    var ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
    private val _routePoints = MutableStateFlow<List<Pair<Double, Double>>>(emptyList())
    private val _activeBikeName = MutableStateFlow<String?>(null)
    val activeBikeName: StateFlow<String?> = _activeBikeName.asStateFlow()
    val availableBikes: StateFlow<List<BikeEntity>> = (garageRepository?.activeBikes ?: flowOf(emptyList()))
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )
    private var currentActiveBikeName: String? = null

    /** Main-thread only: ride whose points are being observed for the live polyline. */
    private var currentTrackingRideId: Long? = null

    /** Dispatcher for polyline simplification of long rides (overridable in tests). */
    var computeDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default

    /** Wall clock for polyline publish throttling (overridable in tests). */
    var nowMs: () -> Long = { System.currentTimeMillis() }

    /**
     * Live polyline state. Single owner: only the trail consumer coroutine (see [handleTrailCommand])
     * reads or writes these, so DB seeding (IO) and live fixes (Main) can no longer race on one list.
     */
    private sealed interface TrailCommand {
        data class Reset(val rideId: Long?) : TrailCommand
        data class Seed(val rideId: Long, val points: List<Pair<Double, Double>>) : TrailCommand
        data class Append(val point: Pair<Double, Double>, val distanceMeters: Double, val pauseState: PauseState) : TrailCommand
        data class Snapshot(val reply: CompletableDeferred<List<Pair<Double, Double>>>) : TrailCommand
        data object PublishNow : TrailCommand
    }

    private val trailCommands = Channel<TrailCommand>(Channel.UNLIMITED)
    private val trail = IncrementalRouteSimplifier()
    private var trailRideId: Long? = null
    private var trailSeeded = false
    private val trailPendingLive = ArrayList<Pair<Double, Double>>()
    private var lastRoutePublishDistanceMeters = 0.0
    private var lastRoutePublishEpochMs = 0L
    private var lastRoutePublishPauseState: PauseState? = null
    private var lastTrailPauseState: PauseState? = null
    private var lastTrailDistanceMeters = 0.0

    /** Set from the UI: when the map is not on screen, polyline publishing is skipped entirely. */
    @Volatile
    private var isRouteMapVisible = true

    private var guidanceJob: Job? = null

    /** Service health (location issue, start/save errors, interrupted ride). */
    val serviceHealth: StateFlow<TrackingServiceHealth> =
        serviceStatus?.health ?: MutableStateFlow(TrackingServiceHealth()).asStateFlow()

    private val _isIgnoringBatteryOptimizations = MutableStateFlow(batteryGuide?.isIgnoringBatteryOptimizations() ?: true)

    /** True once the rider has set MotoLog to "Unrestricted" / not optimized. Refresh on resume. */
    val isIgnoringBatteryOptimizations: StateFlow<Boolean> = _isIgnoringBatteryOptimizations.asStateFlow()
    private val batteryGuidanceSnoozed = MutableStateFlow(false)

    val isDisclaimerAccepted: StateFlow<Boolean> = settingsRepository.disclaimerAccepted
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = false
        )

    val keepScreenOn: StateFlow<Boolean> = settingsRepository.keepScreenOn
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = true
        )

    val batteryGuidanceSeen: StateFlow<Boolean> = settingsRepository.batteryGuidanceSeen
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = false
        )

    /**
     * Whether the battery guidance should be shown before starting a ride: while MotoLog is still
     * battery-optimized (OEMs kill it mid-ride), until the rider snoozes it for this session. Without
     * the battery helper (tests) it falls back to "not seen yet".
     */
    val shouldShowBatteryGuidance: StateFlow<Boolean> = combine(
        settingsRepository.batteryGuidanceSeen,
        _isIgnoringBatteryOptimizations,
        batteryGuidanceSnoozed
    ) { seen, ignoring, snoozed ->
        if (batteryGuide == null) !seen else !ignoring && !snoozed
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = false
    )

    val useMetricUnits: StateFlow<Boolean> = settingsRepository.useMetricUnits
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = true
        )

    val defaultMapTheme: StateFlow<com.abrar.motolog.shared.domain.model.MapThemePreference> = settingsRepository.defaultMapTheme
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = com.abrar.motolog.shared.domain.model.MapThemePreference.LIGHT
        )

    val dashboardTextColor: StateFlow<Long> = settingsRepository.dashboardTextColor
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsRepository.DEFAULT_DASHBOARD_TEXT_COLOR
        )

    val dashboardBgColor: StateFlow<Long> = settingsRepository.dashboardBgColor
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsRepository.DEFAULT_DASHBOARD_BG_COLOR
        )

    val dashboardAccentColor: StateFlow<Long> = settingsRepository.dashboardAccentColor
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsRepository.DEFAULT_DASHBOARD_ACCENT_COLOR
        )

    val dashboardComponentColor: StateFlow<Long> = settingsRepository.dashboardComponentColor
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsRepository.DEFAULT_DASHBOARD_COMPONENT_COLOR
        )

    val speedAlertEnabled: StateFlow<Boolean> = settingsRepository.speedAlertEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = false
        )

    val speedAlertThresholdKmh: StateFlow<Double> = settingsRepository.speedAlertThresholdKmh
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = com.abrar.motolog.shared.domain.TrackingConstants.SPEED_ALERT_DEFAULT_THRESHOLD_KMH
        )

    val isNavigationFeatureEnabled: StateFlow<Boolean> = settingsRepository.navigationFeatureEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = true
        )

    init {
        // Single consumer owning the live polyline state.
        viewModelScope.launch {
            for (command in trailCommands) {
                handleTrailCommand(command)
            }
        }

        // Observe current active bike name from Garage
        viewModelScope.launch {
            garageRepository?.currentBikeId?.collect { bikeId ->
                currentActiveBikeName = if (bikeId != null) {
                    garageRepository.getBikeById(bikeId)?.name
                } else {
                    null
                }
                _activeBikeName.value = currentActiveBikeName
                val current = _uiState.value
                if (current is LiveUiState.Tracking) {
                    _uiState.value = current.copy(bikeName = currentActiveBikeName)
                }
            }
        }

        // Observe repository session state from foreground service
        viewModelScope.launch {
            trackingRepository.sessionState.collect { sessionState ->
                // Do not override an active recovery prompt with Idle
                if (_uiState.value is LiveUiState.RecoveryPrompt && sessionState is TrackingSessionState.Idle) {
                    return@collect
                }
                val locationIssue = serviceHealth.value.locationIssue
                _uiState.value = when (sessionState) {
                    is TrackingSessionState.Idle -> {
                        stopObservingRidePoints()
                        LiveUiState.Idle
                    }
                    is TrackingSessionState.WaitingForGps -> {
                        stopObservingRidePoints()
                        LiveUiState.WaitingForGps(
                            currentAccuracyMeters = sessionState.accuracyMeters,
                            locationIssue = locationIssue
                        )
                    }
                    is TrackingSessionState.Tracking -> {
                        startObservingRidePointsIfNeeded(sessionState.rideId)
                        val lat = sessionState.latitude
                        val lon = sessionState.longitude
                        if (lat != null && lon != null) {
                            trailCommands.trySend(
                                TrailCommand.Append(
                                    point = Pair(lat, lon),
                                    distanceMeters = sessionState.stats.totalDistanceMeters,
                                    pauseState = sessionState.pauseState
                                )
                            )
                        }
                        LiveUiState.Tracking(
                            speedKmh = sessionState.stats.currentSpeedKmh,
                            accuracyMeters = sessionState.accuracyMeters,
                            pauseState = sessionState.pauseState,
                            isPaused = sessionState.pauseState.isPaused,
                            isGpsLost = sessionState.isGpsLost,
                            stats = sessionState.stats,
                            isSpeedAlert = sessionState.isSpeedAlert,
                            latitude = sessionState.latitude,
                            longitude = sessionState.longitude,
                            routeCoordinates = _routePoints.value,
                            bikeName = currentActiveBikeName,
                            altitudeMeters = sessionState.altitudeMeters,
                            bearingDegrees = sessionState.bearingDegrees,
                            locationIssue = locationIssue
                        )
                    }
                    is TrackingSessionState.Stopped -> {
                        val rideId = sessionState.rideId
                        val publishedCoords = _routePoints.value
                        val snapshot = requestTrailSnapshot()
                        stopObservingRidePoints()
                        val stopped = LiveUiState.Stopped(
                            stats = sessionState.stats,
                            rideId = rideId,
                            routeCoordinates = publishedCoords,
                            bikeName = currentActiveBikeName
                        )
                        viewModelScope.launch {
                            // Full (not rate-limited / map-hidden) polyline of the finished ride.
                            val coords = snapshot.await().ifEmpty { publishedCoords }
                            val current = _uiState.value
                            if (current is LiveUiState.Stopped && current.rideId == rideId && coords.isNotEmpty()) {
                                _uiState.value = current.copy(routeCoordinates = coords)
                            }
                            resolveLocationNamesAndPointsForStoppedRide(rideId, coords, sessionState.stats)
                        }
                        stopped
                    }
                }
            }
        }

        // Service health: fold location issues into the live state, and surface rides the service
        // could not keep recording (killed, failed restart, failed save) as a recovery prompt.
        viewModelScope.launch {
            serviceHealth.collect { health ->
                _uiState.update { state ->
                    when (state) {
                        is LiveUiState.Tracking ->
                            if (state.locationIssue != health.locationIssue) state.copy(locationIssue = health.locationIssue) else state
                        is LiveUiState.WaitingForGps ->
                            if (state.locationIssue != health.locationIssue) state.copy(locationIssue = health.locationIssue) else state
                        else -> state
                    }
                }
                val interruptedId = health.interruptedRideId
                if (interruptedId != null) {
                    showInterruptedRidePrompt(interruptedId)
                }
            }
        }

        // Check for unfinished ride on startup (crash/force-kill recovery)
        checkActiveRideRecovery()
    }

    private suspend fun showInterruptedRidePrompt(rideId: Long) {
        val state = _uiState.value
        if (state is LiveUiState.Tracking || state is LiveUiState.RecoveryPrompt) return
        val ride = withContext(ioDispatcher) {
            try {
                rideDao?.getRideById(rideId)
            } catch (_: Exception) {
                null
            }
        } ?: if (rideDao == null) trackingRepository.checkActiveRideOnStartup() else null
        if (ride == null || ride.status != com.abrar.motolog.data.local.entity.RideStatus.ACTIVE) {
            serviceStatus?.clearInterrupted(rideId)
            return
        }
        val now = _uiState.value
        if (now !is LiveUiState.Tracking && now !is LiveUiState.RecoveryPrompt) {
            _uiState.value = LiveUiState.RecoveryPrompt(ride)
        }
    }

    // ---- Live polyline (single-owner trail) ----

    private suspend fun handleTrailCommand(command: TrailCommand) {
        when (command) {
            is TrailCommand.Reset -> {
                trail.clear()
                trailRideId = command.rideId
                trailSeeded = command.rideId == null
                trailPendingLive.clear()
                lastRoutePublishDistanceMeters = 0.0
                lastRoutePublishEpochMs = 0L
                lastRoutePublishPauseState = null
                lastTrailPauseState = null
                lastTrailDistanceMeters = 0.0
                _routePoints.value = emptyList()
            }
            is TrailCommand.Seed -> {
                if (command.rideId != trailRideId || trailSeeded) return
                trailSeeded = true
                trail.clear()
                trail.addAll(command.points)
                // Fixes that arrived while the DB was loading (may repeat the last stored points;
                // consecutive duplicates are dropped and DP removes the rest).
                trail.addAll(trailPendingLive)
                trailPendingLive.clear()
                publishTrail(force = true)
            }
            is TrailCommand.Append -> {
                if (trailRideId != null && !trailSeeded) trailPendingLive.add(command.point)
                trail.add(command.point)
                lastTrailPauseState = command.pauseState
                lastTrailDistanceMeters = command.distanceMeters
                val now = nowMs()
                val elapsed = now - lastRoutePublishEpochMs
                val distanceDelta = kotlin.math.abs(command.distanceMeters - lastRoutePublishDistanceMeters)
                val pauseChanged = lastRoutePublishPauseState != command.pauseState
                // Rate-limited to ~5 s: publish when the ride moved >= 25 m or 10 s passed, or on the
                // first point / a pause transition.
                val due = trail.rawCount == 1 || pauseChanged ||
                    (elapsed >= ROUTE_PUBLISH_MIN_INTERVAL_MS && (distanceDelta >= 25.0 || elapsed >= ROUTE_PUBLISH_MAX_INTERVAL_MS))
                if (due) publishTrail(force = false)
            }
            is TrailCommand.Snapshot -> {
                command.reply.complete(trailSnapshot())
            }
            is TrailCommand.PublishNow -> publishTrail(force = true)
        }
    }

    private suspend fun trailSnapshot(): List<Pair<Double, Double>> {
        if (trail.isEmpty) return emptyList()
        return if (trail.rawCount > INLINE_SIMPLIFY_LIMIT) {
            withContext(computeDispatcher) { trail.snapshot() }
        } else {
            trail.snapshot()
        }
    }

    /** Publishes the polyline unless the map is hidden ([force] only bypasses the rate limit, which callers apply). */
    @Suppress("UNUSED_PARAMETER")
    private suspend fun publishTrail(force: Boolean) {
        if (!isRouteMapVisible) return
        lastRoutePublishEpochMs = nowMs()
        lastRoutePublishDistanceMeters = lastTrailDistanceMeters
        lastRoutePublishPauseState = lastTrailPauseState
        val coords = trailSnapshot()
        _routePoints.value = coords
        _uiState.update { state ->
            if (state is LiveUiState.Tracking) state.copy(routeCoordinates = coords) else state
        }
    }

    private fun requestTrailSnapshot(): CompletableDeferred<List<Pair<Double, Double>>> {
        val reply = CompletableDeferred<List<Pair<Double, Double>>>()
        if (trailCommands.trySend(TrailCommand.Snapshot(reply)).isFailure) reply.complete(emptyList())
        return reply
    }

    /**
     * Tell the ViewModel whether the live map is on screen. While hidden, the polyline is still
     * recorded but not simplified or published; it is published immediately when the map returns.
     */
    fun setRouteMapVisible(visible: Boolean) {
        val wasVisible = isRouteMapVisible
        isRouteMapVisible = visible
        if (visible && !wasVisible) trailCommands.trySend(TrailCommand.PublishNow)
    }

    private fun startObservingRidePointsIfNeeded(rideId: Long) {
        if (currentTrackingRideId == rideId) return
        currentTrackingRideId = rideId
        activeRidePointsJob?.cancel()
        trailCommands.trySend(TrailCommand.Reset(rideId))
        val dao = ridePointDao
        if (dao == null) {
            trailCommands.trySend(TrailCommand.Seed(rideId, emptyList()))
            return
        }
        activeRidePointsJob = viewModelScope.launch(ioDispatcher) {
            val initial = try {
                dao.loadPointsForRouteDisplay(rideId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            trailCommands.trySend(TrailCommand.Seed(rideId, initial))
        }
    }

    /**
     * Loads a ride's points for display, downsampled across the WHOLE ride (not truncated after the
     * first N points), always keeping the real last point.
     */
    private suspend fun RidePointDao.loadPointsForRouteDisplay(
        rideId: Long,
        pageSize: Int = 1_000,
        maxPoints: Int = 10_000
    ): List<Pair<Double, Double>> {
        val sampler = StreamingDownsampler<Pair<Double, Double>>(maxPoints)
        var offset = 0
        while (true) {
            val page = getPointsForRidePaged(rideId = rideId, limit = pageSize, offset = offset)
            if (page.isEmpty()) break
            page.forEach { sampler.add(Pair(it.latitude, it.longitude)) }
            offset += page.size
            if (page.size < pageSize) break
        }
        return sampler.result()
    }

    private fun stopObservingRidePoints() {
        activeRidePointsJob?.cancel()
        activeRidePointsJob = null
        trailCommands.trySend(TrailCommand.Reset(null))
        currentTrackingRideId = null
    }

    private fun checkActiveRideRecovery() {
        viewModelScope.launch {
            if (trackingRepository.sessionState.value is TrackingSessionState.Idle) {
                val activeRide = trackingRepository.checkActiveRideOnStartup()
                if (activeRide != null) {
                    _uiState.value = LiveUiState.RecoveryPrompt(activeRide)
                }
            }
        }
    }

    fun startTracking() {
        serviceStatus?.clearError()
        trackingRepository.startTracking()
    }

    fun pauseTracking() {
        trackingRepository.pauseTracking()
    }

    fun resumeTracking() {
        trackingRepository.resumeTracking()
    }

    fun stopTracking() {
        trackingRepository.stopTracking()
    }

    fun resetToIdle() {
        trackingRepository.resetToIdle()
        locationResolutionJob?.cancel()
        activeRidePointsJob?.cancel()
        activeRidePointsJob = null
        trailCommands.trySend(TrailCommand.Reset(null))
        _routePoints.value = emptyList()
        currentTrackingRideId = null
        _uiState.value = LiveUiState.Idle
    }

    override fun onCleared() {
        locationResolutionJob?.cancel()
        activeRidePointsJob?.cancel()
        guidanceJob?.cancel()
        // Navigation state dies with the UI; do not leave stale turn text in the ride notification.
        guidanceBridge?.publish(null)
        trailCommands.close()
    }

    /**
     * Continue an interrupted ride in place (recovery prompt "Continue ride"). The service replays the
     * stored points and marks the dead time as a GPS gap. Call from the foreground UI only.
     */
    fun continueRide(activeRide: RideEntity) {
        val launcher = serviceLauncher ?: return
        serviceStatus?.clearInterrupted(activeRide.id)
        serviceStatus?.clearError()
        if (launcher.continueRide(activeRide.id)) {
            _uiState.value = LiveUiState.WaitingForGps()
        }
    }

    /** True when continuing an interrupted ride is supported (service launcher available). */
    val canContinueInterruptedRide: Boolean get() = serviceLauncher != null

    fun dismissServiceError() {
        serviceStatus?.clearError()
    }

    // ---- Location settings ----

    /** Synchronous platform check (location switch / GPS provider). True when unknown. */
    fun isLocationEnabled(): Boolean = locationSettings?.isLocationEnabled() ?: true

    /**
     * Checks location settings before starting a ride. [onResult] runs on the main thread with
     * Satisfied (start), Resolvable (launch its PendingIntent via StartIntentSenderForResult and start
     * on RESULT_OK), or Unavailable (show the issue and offer system location settings).
     */
    fun checkLocationSettings(onResult: (LocationSettingsCheck) -> Unit) {
        val helper = locationSettings
        if (helper == null) {
            onResult(LocationSettingsCheck.Satisfied)
            return
        }
        viewModelScope.launch {
            val result = try {
                helper.checkLocationSettings()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (helper.isLocationEnabled()) LocationSettingsCheck.Satisfied
                else LocationSettingsCheck.Unavailable(LocationIssue.LOCATION_DISABLED)
            }
            onResult(result)
        }
    }

    // ---- Battery optimization / OEM guidance ----

    /** OEM battery / autostart screens that resolve on this device; the last entry is always App info. */
    fun batteryGuideTargets(): List<BatteryGuideTarget> = batteryGuide?.availableTargets().orEmpty()

    /**
     * Opens [target] (or the most specific available screen), falling back through the others if an
     * OEM screen refuses to open. Pass the Activity context.
     */
    fun openBatteryGuide(context: Context, target: BatteryGuideTarget? = null): Boolean {
        val guide = batteryGuide ?: return false
        return guide.launch(context, target)
    }

    /** Re-read isIgnoringBatteryOptimizations (call on ON_RESUME, after returning from settings). */
    fun refreshBatteryOptimizationStatus() {
        _isIgnoringBatteryOptimizations.value = batteryGuide?.isIgnoringBatteryOptimizations() ?: true
    }

    /** "Continue" on the guidance dialog: do not show it again until the app is reopened. */
    fun snoozeBatteryGuidance() {
        batteryGuidanceSnoozed.value = true
        setBatteryGuidanceSeen(true)
    }

    // ---- Navigation guidance for the ride notification ----

    /**
     * Mirrors the navigation banner into the ride notification. Collected in this ViewModel's scope,
     * so it keeps working while the screen is off.
     */
    fun bindNavigationGuidance(navigationState: Flow<NavigationUiState>) {
        val bridge = guidanceBridge ?: return
        guidanceJob?.cancel()
        guidanceJob = viewModelScope.launch {
            navigationState.collect { state -> bridge.publish(state.toRideGuidance()) }
        }
    }

    fun recoverRide(activeRide: RideEntity) {
        serviceStatus?.clearInterrupted(activeRide.id)
        viewModelScope.launch {
            val stats = trackingRepository.recoverRide(activeRide)
            val coords = requestTrailSnapshot().await().ifEmpty { _routePoints.value }
            _uiState.value = LiveUiState.Stopped(
                stats = stats,
                rideId = activeRide.id,
                routeCoordinates = coords,
                bikeName = currentActiveBikeName
            )
            resolveLocationNamesAndPointsForStoppedRide(activeRide.id, coords, stats)
        }
    }

    private fun resolveLocationNamesAndPointsForStoppedRide(
        rideId: Long,
        coordinates: List<Pair<Double, Double>>,
        stats: com.abrar.motolog.shared.domain.model.RideStats
    ) {
        locationResolutionJob?.cancel()
        locationResolutionJob = viewModelScope.launch(ioDispatcher) {
            val actualCoords = if (coordinates.isNotEmpty()) {
                coordinates
            } else if (rideId > 0L && ridePointDao != null) {
                ridePointDao.loadPointsForRouteDisplay(rideId)
            } else {
                emptyList()
            }

            var startName: String? = null
            var endName: String? = null

            if (actualCoords.isNotEmpty()) {
                val startPt = actualCoords.first()
                val endPt = actualCoords.last()

                if (geocodingRepository != null) {
                    try {
                        startName = extractCityOrPlace(
                            geocodingRepository.reverseGeocode(startPt.first, startPt.second).getOrNull()?.displayName
                        )
                    } catch (_: Exception) {}
                    try {
                        endName = extractCityOrPlace(
                            geocodingRepository.reverseGeocode(endPt.first, endPt.second).getOrNull()?.displayName
                        )
                    } catch (_: Exception) {}
                }
            }

            // Update UI state
            val current = _uiState.value
            if (current is LiveUiState.Stopped && (current.rideId == rideId || current.rideId == 0L)) {
                _uiState.value = current.copy(
                    rideId = if (current.rideId == 0L) rideId else current.rideId,
                    routeCoordinates = if (current.routeCoordinates.isEmpty()) actualCoords else current.routeCoordinates,
                    startLocationName = startName ?: current.startLocationName,
                    endLocationName = endName ?: current.endLocationName
                )
            }

            // Also update ride name in Room if applicable
            if (rideId > 0L && rideDao != null) {
                try {
                    val existingRide = rideDao.getRideById(rideId)
                    if (existingRide != null && isAutoGeneratedRideName(existingRide.name)) {
                        val computedTitle = when {
                            startName != null && endName != null && startName != endName -> "$startName → $endName"
                            startName != null && endName != null -> "$startName Loop"
                            startName != null -> "$startName Ride"
                            endName != null -> "Ride to $endName"
                            else -> null
                        }
                        if (computedTitle != null) {
                            rideDao.update(existingRide.copy(name = computedTitle))
                            val afterNameState = _uiState.value
                            if (afterNameState is LiveUiState.Stopped && afterNameState.rideId == rideId) {
                                _uiState.value = afterNameState.copy(rideName = computedTitle)
                            }
                        }
                    } else if (existingRide != null && existingRide.name.isNotBlank()) {
                        val afterNameState = _uiState.value
                        if (afterNameState is LiveUiState.Stopped && afterNameState.rideId == rideId) {
                            _uiState.value = afterNameState.copy(rideName = existingRide.name)
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun extractCityOrPlace(displayName: String?): String? {
        if (displayName.isNullOrBlank()) return null
        if (displayName.startsWith("Dropped Pin", ignoreCase = true) || displayName.startsWith("Location:", ignoreCase = true)) {
            return null
        }
        val parts = displayName.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (parts.isEmpty()) return null

        val firstHasDigits = parts[0].any { it.isDigit() }
        return if (firstHasDigits && parts.size > 1) {
            parts[1]
        } else {
            parts[0]
        }
    }

    fun discardRide(activeRide: RideEntity) {
        serviceStatus?.clearInterrupted(activeRide.id)
        viewModelScope.launch {
            trackingRepository.discardRide(activeRide)
            _uiState.value = LiveUiState.Idle
        }
    }

    fun acceptDisclaimer() {
        viewModelScope.launch {
            settingsRepository.setDisclaimerAccepted(true)
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setKeepScreenOn(enabled)
        }
    }

    fun setBatteryGuidanceSeen(seen: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBatteryGuidanceSeen(seen)
        }
    }

    fun selectActiveBike(bikeId: Long?) {
        val repo = garageRepository ?: return
        viewModelScope.launch {
            repo.setCurrentBikeId(bikeId)
        }
    }

    fun renameStoppedRide(rideId: Long, newName: String) {
        if (rideId <= 0L) return
        val dao = rideDao ?: return
        viewModelScope.launch(ioDispatcher) {
            val existing = dao.getRideById(rideId) ?: return@launch
            val fallback = RideNameGenerator.defaultNameForTimestamp(existing.startTime)
            val sanitized = RideNameGenerator.sanitizeRideName(newName, fallback, maxLength = 50)
            dao.update(existing.copy(name = sanitized))
            val current = _uiState.value
            if (current is LiveUiState.Stopped && current.rideId == rideId) {
                _uiState.value = current.copy(rideName = sanitized)
            }
        }
    }

    fun assignBikeToStoppedRide(rideId: Long, bikeId: Long?) {
        if (rideId <= 0L) return
        val dao = rideDao ?: return
        viewModelScope.launch(ioDispatcher) {
            dao.updateRideBike(rideId, bikeId)
            val assignedName = bikeId?.let { garageRepository?.getBikeById(it)?.name }
            val current = _uiState.value
            if (current is LiveUiState.Stopped && current.rideId == rideId) {
                _uiState.value = current.copy(bikeName = assignedName)
            }
        }
    }

    fun shareStoppedRideGpx(context: Context, rideId: Long) {
        if (rideId <= 0L) return
        val dao = rideDao ?: return
        viewModelScope.launch(ioDispatcher) {
            try {
                val ride = dao.getRideById(rideId) ?: return@launch
                val privacyRadiusMeters = settingsRepository.activeGpxPrivacyRadiusMeters()
                RideShareHelper.buildAndLaunchGpxShareIntent(
                    context = context,
                    ride = ride,
                    ridePointDao = ridePointDao,
                    fallbackPointsProvider = { emptyList() },
                    useMetricUnits = useMetricUnits.value,
                    privacyRadiusMeters = privacyRadiusMeters
                )
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        "Failed to share GPX: ${e.localizedMessage ?: "Unknown error"}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private companion object {
        const val ROUTE_PUBLISH_MIN_INTERVAL_MS = 5_000L
        const val ROUTE_PUBLISH_MAX_INTERVAL_MS = 10_000L
        const val INLINE_SIMPLIFY_LIMIT = 500
    }
}

/**
 * Only the time-of-day default ("Morning ride", ...) or a blank name may be replaced by the place-based
 * auto name. A rider's own name that happens to end in "ride" is kept.
 */
internal fun isAutoGeneratedRideName(name: String): Boolean =
    name.isBlank() || name.trim() in AUTO_GENERATED_RIDE_NAMES

private val AUTO_GENERATED_RIDE_NAMES = setOf("Morning ride", "Afternoon ride", "Evening ride", "Night ride")

/** Notification guidance for an active, not yet arrived navigation; null otherwise. */
internal fun NavigationUiState.toRideGuidance(): RideGuidance? {
    val nav = this as? NavigationUiState.Navigating ?: return null
    if (nav.isArrived || nav.primaryInstructionText.isBlank()) return null
    return RideGuidance(
        destinationName = nav.destinationName,
        instructionText = nav.primaryInstructionText,
        remainingDistanceMeters = nav.remainingDistanceMeters
    )
}
