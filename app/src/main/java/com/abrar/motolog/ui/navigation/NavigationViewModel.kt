package com.abrar.motolog.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.NavigationSessionRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.engine.RouteProgressEngine
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteProgress
import com.abrar.motolog.shared.domain.model.RouteProfile
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RouteStop
import com.abrar.motolog.shared.domain.model.withStops
import com.abrar.motolog.shared.domain.model.RoutingError
import com.abrar.motolog.shared.domain.repository.RoutingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.abrar.motolog.shared.domain.time.Clock
import com.abrar.motolog.shared.domain.time.DefaultClock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.abrar.motolog.shared.domain.engine.NavigationVoiceEngine
import com.abrar.motolog.shared.domain.voice.VoiceAnnouncer
import com.abrar.motolog.shared.domain.diagnostics.NavigationDiagnostics
import com.abrar.motolog.shared.domain.diagnostics.NavigationDiagnosticsSnapshot

/**
 * ViewModel managing active route navigation, real-time GPS progress matching,
 * turn-by-turn guidance, off-route detection, rerouting, camera perspective modes,
 * and motorcycle acoustic voice guidance with Bluetooth helmet audio focus.
 *
 * Keeps navigation logic cleanly decoupled from LiveViewModel's ride telemetry.
 */
@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val navigationSessionRepository: NavigationSessionRepository,
    private val trackingRepository: TrackingRepository,
    private val settingsRepository: SettingsRepository,
    private val routingRepository: RoutingRepository,
    private val routeProgressEngine: RouteProgressEngine = RouteProgressEngine(),
    private val clock: Clock = DefaultClock,
    private val voiceEngine: NavigationVoiceEngine = NavigationVoiceEngine(),
    private val voiceAnnouncer: VoiceAnnouncer? = null,
    private val diagnostics: NavigationDiagnostics = NavigationDiagnostics()
) : ViewModel() {

    private val _uiState = MutableStateFlow<NavigationUiState>(NavigationUiState.Idle)
    val uiState: StateFlow<NavigationUiState> = _uiState.asStateFlow()

    private var lastCheckpointTimestampMs: Long = 0L
    private var lastCheckpointDistanceMeters: Double = 0.0

    private var latestFix: LocationPoint? = null
    private var rerouteJob: Job? = null
    private var lastRerouteFailureTimestampMs: Long = 0L

    /** Last GPS course taken while moving fast enough for it to be trustworthy, and when. */
    private var lastReliableHeadingDegrees: Double? = null
    private var lastReliableHeadingAtMs: Long = 0L

    /** When the last stop was reached, to hide "You've reached Stop n" after a while. */
    private var stopReachedAtMs: Long = 0L

    /** Exponentially smoothed riding speed (km/h) used to temper the route time model for ETA. */
    private var smoothedSpeedKmh: Double? = null

    val useMetricUnits: StateFlow<Boolean> = settingsRepository.useMetricUnits
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = true
        )

    val autoRerouteEnabled: StateFlow<Boolean> = settingsRepository.routingAutoRerouteEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = true
        )

    init {
        // 1. Observe active persistent navigation session
        viewModelScope.launch {
            navigationSessionRepository.observeActiveSessionWithRoute().collect { sessionWithRoute ->
                if (sessionWithRoute == null) {
                    _uiState.value = NavigationUiState.Idle
                    routeProgressEngine.reset()
                } else {
                    val (session, route) = sessionWithRoute
                    if (session.endedAtTimestamp != null || route == null) {
                        _uiState.value = NavigationUiState.Idle
                        routeProgressEngine.reset()
                    } else {
                        setupActiveRoute(session, route)
                    }
                }
            }
        }

        // 2. Observe location fixes from TrackingRepository
        viewModelScope.launch {
            trackingRepository.sessionState.collect { sessionState ->
                val current = _uiState.value
                if (current is NavigationUiState.Navigating) {
                    when (sessionState) {
                        is TrackingSessionState.Tracking -> {
                            val lat = sessionState.latitude
                            val lon = sessionState.longitude
                            val speedKmh = sessionState.stats.currentSpeedKmh
                            val accuracy = sessionState.accuracyMeters
                            val isGpsLost = sessionState.isGpsLost

                            if (lat != null && lon != null && !isGpsLost) {
                                val now = clock.currentTimeMillis()
                                val bearing = sessionState.bearingDegrees?.toDouble()
                                if (bearing != null && bearing.isFinite() && speedKmh >= HEADING_MIN_SPEED_KMH) {
                                    lastReliableHeadingDegrees = bearing
                                    lastReliableHeadingAtMs = now
                                }
                                val fix = LocationPoint(
                                    latitude = lat,
                                    longitude = lon,
                                    speedMps = (speedKmh / 3.6).toFloat(),
                                    accuracyMeters = accuracy,
                                    timestamp = now,
                                    elapsedTimestampMs = now,
                                    bearingDegrees = bearing?.toFloat()
                                )
                                processLocationUpdate(fix, current, sessionState.stats.currentSpeedKmh)
                            } else if (isGpsLost && !current.isGpsLost) {
                                diagnostics.recordGpsSignalLoss()
                                _uiState.update { state ->
                                    if (state is NavigationUiState.Navigating) {
                                        state.copy(isGpsLost = true)
                                    } else state
                                }
                            }
                        }
                        is TrackingSessionState.WaitingForGps -> {
                            if (!current.isGpsLost) {
                                diagnostics.recordGpsSignalLoss()
                            }
                            _uiState.update { state ->
                                if (state is NavigationUiState.Navigating) {
                                    state.copy(isGpsLost = true)
                                } else state
                            }
                        }
                        else -> {
                            // In Idle/Stopped, keep navigation session intact
                        }
                    }
                }
            }
        }

        // 3. Observe voice announcements preference
        viewModelScope.launch {
            settingsRepository.voiceAnnouncementsEnabled.collect { enabled ->
                voiceAnnouncer?.setGloballyEnabled(enabled)
            }
        }
    }

    private fun setupActiveRoute(
        session: com.abrar.motolog.shared.domain.model.NavigationSession,
        route: PlannedRoute
    ) {
        val current = _uiState.value
        if (current is NavigationUiState.Navigating && current.session.sessionId == session.sessionId) {
            // Re-emission of the session we are already driving. Room re-emits the active session
            // on every progress checkpoint (every 5 s / 25 m) and during reroute persistence. Rebuilding
            // the state here used to reset the ETA to the full-route duration, wipe the reroute/mute
            // flags and, during a reroute, could swap the engine back to a stale route snapshot.
            // This ViewModel is the only writer of route changes within a session, so the in-memory
            // route stays authoritative; only adopt session metadata.
            _uiState.update { state ->
                if (state is NavigationUiState.Navigating && state.session.sessionId == session.sessionId) {
                    state.copy(
                        session = state.session.copy(
                            rerouteCount = maxOf(state.session.rerouteCount, session.rerouteCount)
                        )
                    )
                } else state
            }
            return
        }

        if (routeProgressEngine.currentRoute?.id != route.id) {
            // A session restored after the app was killed keeps the stops already reached behind it.
            routeProgressEngine.setRoute(route, passedStops = session.lastKnownProgress?.passedStopCount ?: 0)
        }
        smoothedSpeedKmh = null

        val initialProgress = routeProgressEngine.lastProgress ?: RouteProgress(
            nearestPointIndex = 0,
            distanceAlongRouteMeters = 0.0,
            remainingDistanceMeters = route.totalDistanceMeters,
            progressFraction = 0f,
            crossTrackDistanceMeters = 0.0,
            status = NavigationStatus.ON_ROUTE,
            currentInstructionIndex = if (route.instructions.isNotEmpty()) 0 else null,
            timestamp = clock.currentTimeMillis()
        )

        val destinationPoint = route.geometry.lastOrNull()
        val originPoint = route.geometry.firstOrNull()

        val destName = route.instructions.lastOrNull()?.streetName?.takeIf { it.isNotBlank() }
            ?: route.instructions.lastOrNull()?.instructionText?.takeIf { it.isNotBlank() }
            ?: "Destination"

        val guidance = buildGuidance(route, initialProgress)
        val remainingDuration = computeRemainingDurationSeconds(initialProgress.remainingDistanceMeters)

        val currentFollowMode = (current as? NavigationUiState.Navigating)?.cameraFollowMode
            ?: CameraFollowMode.FOLLOW_HEAD_UP

        _uiState.value = NavigationUiState.Navigating(
            session = session,
            route = route,
            progress = initialProgress,
            destinationName = destName,
            destinationLatitude = destinationPoint?.latitude ?: 0.0,
            destinationLongitude = destinationPoint?.longitude ?: 0.0,
            originLatitude = originPoint?.latitude,
            originLongitude = originPoint?.longitude,
            currentInstruction = guidance.displayInstruction,
            nextInstruction = guidance.thenInstruction,
            upcomingManeuver = guidance.upcoming,
            currentRoadName = guidance.currentRoadName,
            primaryInstructionText = guidance.primaryText,
            isContinueStretch = guidance.isContinueStretch,
            distanceToNextManeuverMeters = guidance.distanceToManeuverMeters,
            upcomingSteps = guidance.upcomingSteps,
            remainingDistanceMeters = initialProgress.remainingDistanceMeters,
            remainingDurationSeconds = remainingDuration,
            etaTimestampEpochMs = clock.currentTimeMillis() + (remainingDuration * 1000L),
            status = initialProgress.status,
            isArrived = initialProgress.status == NavigationStatus.ARRIVED,
            cameraFollowMode = currentFollowMode,
            isOffRouteWarning = initialProgress.status == NavigationStatus.OFF_ROUTE_WARNING,
            isRerouting = initialProgress.status == NavigationStatus.OFF_ROUTE_REROUTE_NEEDED,
            isGpsLost = false,
            isMuted = voiceAnnouncer?.isMuted() ?: false
        ).withStopInfo()
    }

    /** Next stop, "of N", and distance / time to it, from the progress engine. */
    private fun NavigationUiState.Navigating.withStopInfo(): NavigationUiState.Navigating {
        val next = routeProgressEngine.nextStopIndex?.let { route.stops.getOrNull(it) }
        return copy(
            nextStop = next,
            totalStops = route.stops.maxOfOrNull { it.number } ?: 0,
            distanceToNextStopMeters = next?.let { routeProgressEngine.getDistanceToNextStop() },
            durationToNextStopSeconds = next?.let { routeProgressEngine.getModelDurationToNextStopSeconds() }
        )
    }

    /** Stops still ahead of the rider on the active route, in order. */
    private fun remainingStops(route: PlannedRoute): List<RouteStop> =
        route.stops.drop(routeProgressEngine.passedStopCount)

    /** Banner/voice guidance derived from the engine's snapped progress. */
    private data class Guidance(
        val upcomingIndex: Int?,
        val upcoming: RouteInstruction?,
        val displayInstruction: RouteInstruction?,
        val thenInstruction: RouteInstruction?,
        val currentRoadName: String?,
        val primaryText: String,
        val isContinueStretch: Boolean,
        val distanceToManeuverMeters: Double,
        val upcomingSteps: List<UpcomingStep>
    )

    private fun buildGuidance(route: PlannedRoute, progress: RouteProgress): Guidance {
        val upcomingIdx = progress.currentInstructionIndex
        val steps = if (upcomingIdx == null || progress.status == NavigationStatus.ARRIVED) {
            emptyList()
        } else {
            (upcomingIdx until minOf(route.instructions.size, upcomingIdx + MAX_UPCOMING_STEPS)).mapNotNull { i ->
                val instruction = route.instructions[i]
                if (instruction.maneuverType == ManeuverType.DEPART) null
                else UpcomingStep(instruction, routeProgressEngine.getDistanceToInstruction(i))
            }
        }
        val upcoming = upcomingIdx?.let { route.instructions.getOrNull(it) }
        val afterUpcoming = upcomingIdx?.let { route.instructions.getOrNull(it + 1) }
        val distToManeuver = upcomingIdx?.let { routeProgressEngine.getDistanceToInstruction(it) } ?: 0.0

        // Road currently being ridden: the step whose maneuver is behind the rider.
        val stepIdx = routeProgressEngine.getCurrentStepIndex()
        val currentRoad = stepIdx
            ?.let { route.instructions.getOrNull(it) }
            ?.takeIf { it.maneuverType != ManeuverType.ARRIVE }
            ?.streetName
            ?.takeIf { it.isNotBlank() }

        val isArrived = progress.status == NavigationStatus.ARRIVED
        val isStretch = !isArrived && upcoming != null && distToManeuver > CONTINUE_STRETCH_METERS

        return if (isStretch) {
            val text = if (currentRoad != null) "Continue on $currentRoad" else "Continue along the route"
            Guidance(
                upcomingIndex = upcomingIdx,
                upcoming = upcoming,
                displayInstruction = RouteInstruction(
                    maneuverType = ManeuverType.CONTINUE,
                    streetName = currentRoad,
                    distanceMeters = distToManeuver,
                    instructionText = text
                ),
                thenInstruction = upcoming,
                currentRoadName = currentRoad,
                primaryText = text,
                isContinueStretch = true,
                distanceToManeuverMeters = distToManeuver,
                upcomingSteps = steps
            )
        } else {
            Guidance(
                upcomingIndex = upcomingIdx,
                upcoming = upcoming,
                displayInstruction = upcoming,
                thenInstruction = if (isArrived) null else afterUpcoming,
                currentRoadName = currentRoad,
                primaryText = upcoming?.instructionText?.takeIf { it.isNotBlank() }
                    ?: upcoming?.streetName?.takeIf { it.isNotBlank() }
                    ?: "Continue along the route",
                isContinueStretch = false,
                distanceToManeuverMeters = distToManeuver,
                upcomingSteps = steps
            )
        }
    }

    /**
     * Remaining time: the routing provider's time model for the remaining part of the route,
     * blended 50/50 with "remaining distance / smoothed riding speed" while actually moving.
     * Using raw instantaneous speed made the ETA jump by minutes on every speed change.
     */
    private fun computeRemainingDurationSeconds(remainingDistanceMeters: Double): Long {
        val model = routeProgressEngine.getRemainingModelDurationSeconds()
        val speed = smoothedSpeedKmh
        if (speed == null || speed < ETA_MIN_MOVING_SPEED_KMH) return model
        val speedBased = remainingDistanceMeters / (speed / 3.6)
        return ((model + speedBased) / 2.0).toLong().coerceAtLeast(0L)
    }

    private fun updateSmoothedSpeed(currentSpeedKmh: Double) {
        if (!currentSpeedKmh.isFinite() || currentSpeedKmh < 0.0) return
        val previous = smoothedSpeedKmh
        smoothedSpeedKmh = if (previous == null) currentSpeedKmh else previous + SPEED_SMOOTHING_ALPHA * (currentSpeedKmh - previous)
    }

    private fun processLocationUpdate(
        fix: LocationPoint,
        current: NavigationUiState.Navigating,
        currentSpeedKmh: Double
    ) {
        latestFix = fix
        updateSmoothedSpeed(currentSpeedKmh)
        val updatedProgress = routeProgressEngine.onLocationUpdate(fix)

        val guidance = buildGuidance(current.route, updatedProgress)
        val currIdx = guidance.upcomingIndex
        val distToManeuver = guidance.distanceToManeuverMeters

        // Remaining duration & ETA calculation
        val remainingDist = updatedProgress.remainingDistanceMeters
        val remainingDurationSeconds = if (updatedProgress.status == NavigationStatus.ARRIVED) {
            0L
        } else {
            computeRemainingDurationSeconds(remainingDist)
        }

        val nowMs = clock.currentTimeMillis()
        val etaEpochMs = nowMs + (remainingDurationSeconds * 1000L)
        val isArrived = updatedProgress.status == NavigationStatus.ARRIVED
        val isOffRoute = updatedProgress.status == NavigationStatus.OFF_ROUTE_WARNING
        val isRerouteNeeded = updatedProgress.status == NavigationStatus.OFF_ROUTE_REROUTE_NEEDED

        if (isOffRoute && !current.isOffRouteWarning) {
            diagnostics.recordOffRouteWarning()
        }
        if (isArrived && !current.isArrived) {
            diagnostics.recordArrival()
        }

        // Stops reached on this fix ("You've reached Stop 1"); guidance has already moved on to the next leg.
        val reachedStops = current.route.stops.subList(
            current.progress.passedStopCount.coerceIn(0, current.route.stops.size),
            updatedProgress.passedStopCount.coerceIn(0, current.route.stops.size)
        ).takeIf { updatedProgress.passedStopCount > current.progress.passedStopCount }.orEmpty()
        val reachedStop = reachedStops.lastOrNull()
        if (reachedStop != null) stopReachedAtMs = nowMs
        val stopMessage = when {
            reachedStop != null -> "You've reached ${reachedStop.label}"
            current.stopReachedMessage != null && nowMs - stopReachedAtMs < STOP_MESSAGE_MS -> current.stopReachedMessage
            else -> null
        }

        val autoReroute = autoRerouteEnabled.value
        val wasAlreadyArrived = current.session.status == NavigationStatus.ARRIVED
        val updatedSession = if (isArrived && !wasAlreadyArrived) {
            current.session.copy(status = NavigationStatus.ARRIVED)
        } else {
            current.session
        }

        _uiState.value = current.copy(
            session = updatedSession,
            progress = updatedProgress,
            currentInstruction = guidance.displayInstruction,
            nextInstruction = guidance.thenInstruction,
            upcomingManeuver = guidance.upcoming,
            currentRoadName = guidance.currentRoadName,
            primaryInstructionText = guidance.primaryText,
            isContinueStretch = guidance.isContinueStretch,
            distanceToNextManeuverMeters = distToManeuver,
            upcomingSteps = guidance.upcomingSteps,
            remainingDistanceMeters = remainingDist,
            remainingDurationSeconds = remainingDurationSeconds,
            etaTimestampEpochMs = etaEpochMs,
            status = updatedProgress.status,
            isArrived = isArrived,
            isOffRouteWarning = isOffRoute,
            isRerouting = (isRerouteNeeded && autoReroute) || current.isRerouting,
            isGpsLost = false,
            stopReachedMessage = stopMessage
        ).withStopInfo()

        if (isRerouteNeeded && autoReroute) {
            val backoffElapsed = lastRerouteFailureTimestampMs == 0L || (nowMs - lastRerouteFailureTimestampMs >= 15_000L)
            if (rerouteJob?.isActive != true && backoffElapsed) {
                triggerReroute(current, fix)
            }
        }

        if (reachedStop != null) {
            val spoken = voiceEngine.onStopReached(reachedStop.label, reachedStop.name)
            diagnostics.recordVoiceAnnouncement()
            voiceAnnouncer?.speak(spoken.text, isUrgent = spoken.isUrgent)
        }

        val announcement = if (reachedStop != null) null else voiceEngine.evaluateAnnouncement(
            instruction = guidance.upcoming,
            instructionIndex = currIdx,
            distanceToManeuverMeters = distToManeuver,
            currentSpeedKmh = currentSpeedKmh,
            isMetric = useMetricUnits.value,
            status = updatedProgress.status,
            nowMs = nowMs,
            currentRoadName = guidance.currentRoadName
        )
        if (announcement != null) {
            diagnostics.recordVoiceAnnouncement()
            voiceAnnouncer?.speak(announcement.text, isUrgent = announcement.isUrgent)
        }

        val timeDelta = nowMs - lastCheckpointTimestampMs
        val distanceDelta = kotlin.math.abs(updatedProgress.distanceAlongRouteMeters - lastCheckpointDistanceMeters)
        val statusChanged = updatedProgress.status != current.progress.status
        val justArrived = isArrived && !wasAlreadyArrived

        if (timeDelta >= 5_000L || distanceDelta >= 25.0 || statusChanged || justArrived || reachedStop != null) {
            lastCheckpointTimestampMs = nowMs
            lastCheckpointDistanceMeters = updatedProgress.distanceAlongRouteMeters
            viewModelScope.launch {
                navigationSessionRepository.checkpointProgress(
                    sessionId = current.session.sessionId,
                    progress = updatedProgress
                )
                if (justArrived) {
                    navigationSessionRepository.finishSession(
                        sessionId = current.session.sessionId,
                        finalStatus = NavigationStatus.ARRIVED
                    )
                }
            }
        }
    }

    /**
     * Dispatch a recalculation / reroute request from the rider's current position to the destination.
     * Retains the current route line and state until recalculation succeeds.
     */
    fun triggerReroute(current: NavigationUiState.Navigating, originFix: LocationPoint) {
        diagnostics.recordRerouteTriggered()
        rerouteJob?.cancel()
        val nowMs = clock.currentTimeMillis()
        routeProgressEngine.markRerouteTriggered(nowMs)

        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                state.copy(isRerouting = true, rerouteErrorMessage = null)
            } else state
        }

        // Only the stops still ahead: stops already reached (or skipped) are not ridden again.
        val stopsAhead = remainingStops(routeProgressEngine.currentRoute ?: current.route)
        rerouteJob = viewModelScope.launch {
            val destination = LocationPoint(
                latitude = current.destinationLatitude,
                longitude = current.destinationLongitude
            )
            val request = RouteRequest(
                origin = originFix,
                destination = destination,
                travelProfile = RouteProfile.MOTORCYCLE,
                alternatives = false,
                requestTimestamp = nowMs,
                originHeadingDegrees = rerouteHeadingDegrees(nowMs),
                waypoints = stopsAhead.map { it.toLocationPoint() }
            )

            val result = routingRepository.calculateRoute(request)
            result.fold(
                onSuccess = { routes ->
                    val newRoute = routes.firstOrNull()
                    if (newRoute != null) {
                        applyRerouteSuccess(current, newRoute.withStops(stopsAhead))
                    } else {
                        applyRerouteFailure("No route returned for recalculation. Retaining current route.")
                    }
                },
                onFailure = { error ->
                    val message = when (error) {
                        is RoutingError.Timeout -> "Reroute timed out. Retaining current route."
                        is RoutingError.RateLimitExceeded -> "Routing rate limit reached. Retaining current route."
                        is RoutingError.NoRouteFound -> "No alternative route found. Retaining current route."
                        else -> "Recalculation failed (${error.message ?: "network error"}). Retaining current route."
                    }
                    applyRerouteFailure(message)
                }
            )
        }
    }

    /**
     * Heading to send with a reroute: the rider's recent course while moving. Without it the router
     * snaps the start to either side of the road and often answers "make a U-turn" back to the old
     * route, even when the road ahead also reaches the destination. Stale headings (stopped for a
     * while, maybe turned around) are not sent.
     */
    private fun rerouteHeadingDegrees(nowMs: Long): Double? {
        val heading = lastReliableHeadingDegrees ?: return null
        return if (nowMs - lastReliableHeadingAtMs <= HEADING_MAX_AGE_MS) heading else null
    }

    private suspend fun applyRerouteSuccess(
        current: NavigationUiState.Navigating,
        newRoute: PlannedRoute
    ) {
        val live = _uiState.value as? NavigationUiState.Navigating
        if (live == null || live.session.sessionId != current.session.sessionId) {
            // Navigation ended or a different session started while the request was in flight.
            return
        }
        diagnostics.recordRerouteSuccess()

        // Switch the engine first so that any session re-emission triggered by the persistence
        // below already sees the new route (and cannot clear the reroute cooldown).
        routeProgressEngine.setRoute(newRoute, isReroute = true)
        voiceEngine.reset()

        // Snap the latest fix onto the new route right away, so the banner shows the real upcoming
        // maneuver instead of the DEPART step and the full-route totals.
        latestFix?.let { fix ->
            val progressed = routeProgressEngine.onLocationUpdate(fix)
            if (progressed.status == NavigationStatus.OFF_ROUTE_REROUTE_NEEDED) {
                // Never chain a reroute straight off the new route's first fix.
                routeProgressEngine.markRerouteTriggered(clock.currentTimeMillis())
            }
        }

        val nowMs = clock.currentTimeMillis()
        val newProgress = routeProgressEngine.lastProgress ?: RouteProgress(
            nearestPointIndex = 0,
            distanceAlongRouteMeters = 0.0,
            remainingDistanceMeters = newRoute.totalDistanceMeters,
            progressFraction = 0f,
            crossTrackDistanceMeters = 0.0,
            status = NavigationStatus.ON_ROUTE,
            timestamp = nowMs
        )
        val guidance = buildGuidance(newRoute, newProgress)
        val remainingDuration = computeRemainingDurationSeconds(newProgress.remainingDistanceMeters)

        // The saved progress must describe the new route (its stop count starts again at 0).
        val updatedSession = live.session.copy(
            rerouteCount = live.session.rerouteCount + 1,
            plannedRouteId = newRoute.id,
            lastKnownProgress = newProgress
        )

        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                state.copy(
                    session = updatedSession,
                    route = newRoute,
                    progress = newProgress,
                    currentInstruction = guidance.displayInstruction,
                    nextInstruction = guidance.thenInstruction,
                    upcomingManeuver = guidance.upcoming,
                    currentRoadName = guidance.currentRoadName,
                    primaryInstructionText = guidance.primaryText,
                    isContinueStretch = guidance.isContinueStretch,
                    distanceToNextManeuverMeters = guidance.distanceToManeuverMeters,
                    upcomingSteps = guidance.upcomingSteps,
                    remainingDistanceMeters = newProgress.remainingDistanceMeters,
                    remainingDurationSeconds = remainingDuration,
                    etaTimestampEpochMs = nowMs + (remainingDuration * 1000L),
                    status = NavigationStatus.ON_ROUTE,
                    isOffRouteWarning = false,
                    isRerouting = false,
                    rerouteErrorMessage = null
                ).withStopInfo()
            } else state
        }

        navigationSessionRepository.incrementRerouteCount(current.session.sessionId)
        navigationSessionRepository.saveActiveSession(updatedSession, newRoute)

        val nextStreet = guidance.currentRoadName
            ?: newRoute.instructions.firstOrNull()?.streetName?.takeIf { it.isNotBlank() }
        val announcement = voiceEngine.onRerouteCompleted(nextStreet)
        voiceAnnouncer?.speak(announcement.text, isUrgent = announcement.isUrgent)
    }

    private fun applyRerouteFailure(message: String) {
        diagnostics.recordRerouteFailure()
        lastRerouteFailureTimestampMs = clock.currentTimeMillis()
        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                state.copy(
                    isRerouting = false,
                    rerouteErrorMessage = message
                )
            } else state
        }
    }

    /**
     * Request a manual reroute from the UI using the latest known rider coordinate.
     * Bypasses the network failure backoff timer.
     */
    fun requestManualReroute() {
        val current = _uiState.value as? NavigationUiState.Navigating ?: return
        val fix = latestFix ?: LocationPoint(
            latitude = current.originLatitude ?: current.route.geometry.firstOrNull()?.latitude ?: 0.0,
            longitude = current.originLongitude ?: current.route.geometry.firstOrNull()?.longitude ?: 0.0
        )
        lastRerouteFailureTimestampMs = 0L
        triggerReroute(current, fix)
    }

    /**
     * Skip the next stop: guidance goes on to the stop after it (or the destination) and the route
     * is planned again without it. If that fails the current line stays, with the stop counted as done.
     */
    fun skipNextStop() {
        val current = _uiState.value as? NavigationUiState.Navigating ?: return
        if (routeProgressEngine.nextStopIndex == null) return
        val progress = routeProgressEngine.skipNextStop() ?: current.progress
        val guidance = buildGuidance(current.route, progress)
        val updated = current.copy(
            progress = progress,
            currentInstruction = guidance.displayInstruction,
            nextInstruction = guidance.thenInstruction,
            upcomingManeuver = guidance.upcoming,
            primaryInstructionText = guidance.primaryText,
            isContinueStretch = guidance.isContinueStretch,
            distanceToNextManeuverMeters = guidance.distanceToManeuverMeters,
            upcomingSteps = guidance.upcomingSteps,
            stopReachedMessage = null
        ).withStopInfo()
        _uiState.value = updated
        viewModelScope.launch { navigationSessionRepository.checkpointProgress(current.session.sessionId, progress) }
        val fix = latestFix ?: LocationPoint(
            latitude = current.originLatitude ?: current.route.geometry.firstOrNull()?.latitude ?: 0.0,
            longitude = current.originLongitude ?: current.route.geometry.firstOrNull()?.longitude ?: 0.0
        )
        lastRerouteFailureTimestampMs = 0L
        triggerReroute(updated, fix)
    }

    /**
     * Dismiss the reroute error notification.
     */
    fun dismissRerouteError() {
        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                state.copy(rerouteErrorMessage = null)
            } else state
        }
    }

    /**
     * Stop and finish active navigation. Does NOT stop ride recording.
     * Cancels any pending or in-flight reroute network requests.
     */
    fun endNavigation() {
        voiceAnnouncer?.stop()
        voiceEngine.reset()
        rerouteJob?.cancel()
        routingRepository.cancelActiveRequests()
        val current = _uiState.value
        if (current is NavigationUiState.Navigating) {
            viewModelScope.launch {
                navigationSessionRepository.finishSession(
                    sessionId = current.session.sessionId,
                    finalStatus = if (current.isArrived) NavigationStatus.ARRIVED else NavigationStatus.ON_ROUTE
                )
                routeProgressEngine.reset()
                _uiState.value = NavigationUiState.Idle
            }
        }
    }

    override fun onCleared() {
        voiceAnnouncer?.stop()
        rerouteJob?.cancel()
        routingRepository.cancelActiveRequests()
    }

    /**
     * Set explicit camera follow mode (Head-Up, North-Up, or Free).
     */
    fun setCameraFollowMode(mode: CameraFollowMode) {
        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                state.copy(cameraFollowMode = mode)
            } else state
        }
    }

    /**
     * Toggle camera orientation between Head-Up (3D bearing) and North-Up.
     */
    fun toggleCameraFollowMode() {
        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                val nextMode = when (state.cameraFollowMode) {
                    CameraFollowMode.FOLLOW_HEAD_UP -> CameraFollowMode.FOLLOW_NORTH_UP
                    CameraFollowMode.FOLLOW_NORTH_UP -> CameraFollowMode.FOLLOW_HEAD_UP
                    CameraFollowMode.FREE -> CameraFollowMode.FOLLOW_HEAD_UP
                }
                state.copy(cameraFollowMode = nextMode)
            } else state
        }
    }

    /**
     * Re-center camera onto current rider position with auto-follow engaged.
     */
    fun recenterCamera() {
        setCameraFollowMode(modeBeforeFreePan)
    }

    /** Orientation the rider had before panning, restored by Re-centre (north-up stays north-up). */
    private var modeBeforeFreePan: CameraFollowMode = CameraFollowMode.FOLLOW_HEAD_UP

    /**
     * Called when the rider gestures or drags the map manually.
     */
    fun onUserMapInteraction() {
        _uiState.update { state ->
            if (state is NavigationUiState.Navigating && state.cameraFollowMode != CameraFollowMode.FREE) {
                modeBeforeFreePan = state.cameraFollowMode
                state.copy(cameraFollowMode = CameraFollowMode.FREE)
            } else state
        }
    }

    /**
     * Dismiss arrival dialog while preserving navigation state.
     */
    fun dismissArrival() {
        _uiState.update { state ->
            if (state is NavigationUiState.Navigating) {
                state.copy(isArrived = false)
            } else state
        }
    }

    /**
     * Toggle voice guidance mute for the active navigation session.
     */
    fun toggleMute() {
        val current = _uiState.value
        if (current is NavigationUiState.Navigating) {
            val nextMuted = !current.isMuted
            voiceAnnouncer?.setMuted(nextMuted)
            _uiState.value = current.copy(isMuted = nextMuted)
        }
    }

    /**
     * Export anonymized diagnostics counters as formatted JSON.
     * Contains zero coordinates, PII, or tokens.
     */
    fun getDiagnosticsJson(): String = diagnostics.exportDiagnosticsJson(clock.currentTimeMillis())

    /**
     * Get snapshot of current diagnostics counters.
     */
    fun getDiagnosticsSnapshot(): NavigationDiagnosticsSnapshot =
        diagnostics.getSnapshot(clock.currentTimeMillis())

    companion object {
        /** Beyond this distance to the next maneuver the banner shows "Continue on <road>". */
        const val CONTINUE_STRETCH_METERS = 2_000.0

        /** Below this smoothed speed the ETA relies solely on the provider's time model. */
        private const val ETA_MIN_MOVING_SPEED_KMH = 15.0

        /** EMA factor per GPS fix (~1 Hz) for the ETA speed estimate (time constant ~10 s). */
        private const val SPEED_SMOOTHING_ALPHA = 0.1

        /** GPS course below this speed is too noisy to steer a reroute. */
        private const val HEADING_MIN_SPEED_KMH = 8.0

        /** Steps listed in the expandable turn list. */
        private const val MAX_UPCOMING_STEPS = 12

        /** How long "You've reached Stop n" stays in the banner. */
        private const val STOP_MESSAGE_MS = 20_000L

        /** A heading older than this (stopped, or GPS course lost) is not sent with a reroute. */
        private const val HEADING_MAX_AGE_MS = 20_000L
    }
}
