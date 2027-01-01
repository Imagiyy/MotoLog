package com.abrar.motolog.ui.destination

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.NavigationSessionRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.map.MapStyleProvider
import com.abrar.motolog.shared.domain.model.Destination
import com.abrar.motolog.shared.domain.model.DestinationSourceType
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.NavigationSession
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.RouteAvoidance
import com.abrar.motolog.shared.domain.model.RouteProfile
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RouteStop
import com.abrar.motolog.shared.domain.model.withStops
import com.abrar.motolog.shared.domain.model.RoutingError
import com.abrar.motolog.shared.domain.repository.GeocodingRepository
import com.abrar.motolog.shared.domain.repository.RoutingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.abrar.motolog.shared.domain.model.RoutingMode
import com.abrar.motolog.data.routing.offline.RoadDataStore
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Priority
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

/**
 * ViewModel orchestrating destination search, map-pin selection, route candidates calculation,
 * and navigation session activation.
 */
@HiltViewModel
class DestinationViewModel @Inject constructor(
    private val routingRepository: RoutingRepository,
    private val geocodingRepository: GeocodingRepository,
    private val navigationSessionRepository: NavigationSessionRepository,
    private val trackingRepository: TrackingRepository,
    private val settingsRepository: SettingsRepository,
    private val fusedLocationClient: FusedLocationProviderClient? = null,
    @ApplicationContext private val context: Context? = null,
    val mapStyleProvider: MapStyleProvider? = null,
    private val roadDataStore: RoadDataStore? = null
) : ViewModel() {

    constructor(
        routingRepository: RoutingRepository,
        geocodingRepository: GeocodingRepository,
        navigationSessionRepository: NavigationSessionRepository,
        trackingRepository: TrackingRepository,
        settingsRepository: SettingsRepository
    ) : this(
        routingRepository = routingRepository,
        geocodingRepository = geocodingRepository,
        navigationSessionRepository = navigationSessionRepository,
        trackingRepository = trackingRepository,
        settingsRepository = settingsRepository,
        fusedLocationClient = null,
        context = null,
        mapStyleProvider = null,
        roadDataStore = null
    )

    private val _uiState = MutableStateFlow(DestinationUiState())
    val uiState: StateFlow<DestinationUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var roadDistanceJob: Job? = null

    val routingMode: StateFlow<RoutingMode> = settingsRepository.routingMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), RoutingMode.ONLINE_WITH_PHONE_BACKUP)

    val useMetricUnits: StateFlow<Boolean> = settingsRepository.useMetricUnits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)


    init {
        // Observe saved destinations
        viewModelScope.launch {
            navigationSessionRepository.getSavedDestinations().collect { savedList ->
                _uiState.update { it.copy(savedDestinations = savedList) }
            }
        }

        // Observe routing mode
        viewModelScope.launch {
            routingMode.collect { mode -> _uiState.update { it.copy(routingMode = mode) } }
        }

        // Observe unit preference
        viewModelScope.launch {
            useMetricUnits.collect { metric ->
                _uiState.update { it.copy(useMetricUnits = metric) }
            }
        }

        // Observe tracking session location if active
        viewModelScope.launch {
            trackingRepository.sessionState.collect { sessionState ->
                if (sessionState is TrackingSessionState.Tracking) {
                    val lat = sessionState.latitude
                    val lon = sessionState.longitude
                    if (lat != null && lon != null) {
                        val point = LocationPoint(
                            latitude = lat,
                            longitude = lon,
                            accuracyMeters = sessionState.accuracyMeters,
                            timestamp = System.currentTimeMillis()
                        )
                        _uiState.update { current ->
                            current.copy(
                                currentLocation = point,
                                mapCenterLatitude = if (current.mapCenterLatitude == 0.0) lat else current.mapCenterLatitude,
                                mapCenterLongitude = if (current.mapCenterLongitude == 0.0) lon else current.mapCenterLongitude
                            )
                        }
                    }
                }
            }
        }

        fetchCurrentLocation()
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocation() {
        val ctx = context ?: return
        val client = fusedLocationClient ?: return

        val hasFine = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasFine || hasCoarse) {
            try {
                client.lastLocation.addOnSuccessListener { loc ->
                    val isFresh = loc != null &&
                        (android.os.SystemClock.elapsedRealtime() - (loc.elapsedRealtimeNanos / 1_000_000L)) <= 60_000L
                    if (loc != null) {
                        applyFetchedLocation(loc)
                    }
                    if (!isFresh) {
                        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                            .addOnSuccessListener { curLoc ->
                                if (curLoc != null) {
                                    applyFetchedLocation(curLoc)
                                }
                            }
                    }
                }
            } catch (_: Exception) {
                // Ignore failure to fetch last known location
            }
        }
    }

    private fun applyFetchedLocation(loc: android.location.Location) {
        val point = LocationPoint(
            latitude = loc.latitude,
            longitude = loc.longitude,
            speedMps = if (loc.hasSpeed()) loc.speed else null,
            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else Float.MAX_VALUE,
            timestamp = if (loc.time > 0L) loc.time else System.currentTimeMillis(),
            altitudeMeters = if (loc.hasAltitude()) loc.altitude else null,
            elapsedTimestampMs = loc.elapsedRealtimeNanos / 1_000_000L
        )
        _uiState.update { current ->
            current.copy(
                currentLocation = point,
                mapCenterLatitude = if (current.mapCenterLatitude == 0.0) point.latitude else current.mapCenterLatitude,
                mapCenterLongitude = if (current.mapCenterLongitude == 0.0) point.longitude else current.mapCenterLongitude,
                errorMessage = if (current.errorMessage?.contains("location", ignoreCase = true) == true) null else current.errorMessage
            )
        }
        if (_uiState.value.selectedDestination != null && _uiState.value.routeCandidates.isEmpty() && !_uiState.value.isCalculatingRoute) {
            calculateRouteForSelectedDestination()
        }
        if (_uiState.value.searchResults.isNotEmpty() && _uiState.value.searchResults.any { it.roadDistanceMeters == null }) {
            fetchRoadDistances(point, _uiState.value.searchResults)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query, errorMessage = null) }
        searchJob?.cancel()
        roadDistanceJob?.cancel()

        if (query.trim().isEmpty()) {
            _uiState.update { it.copy(isSearching = false, searchResults = emptyList()) }
            return
        }

        searchJob = viewModelScope.launch {
            delay(300L)
            _uiState.update { it.copy(isSearching = true) }
            val currentLoc = _uiState.value.currentLocation
            val result = geocodingRepository.searchDestinations(
                query = query.trim(),
                nearLocation = currentLoc
            )
            result.fold(
                onSuccess = { destinations ->
                    _uiState.update { it.copy(isSearching = false, searchResults = destinations) }
                    if (currentLoc != null && destinations.isNotEmpty()) {
                        fetchRoadDistances(currentLoc, destinations)
                    }
                },
                onFailure = { error ->
                    val msg = when (error) {
                        is RoutingError.NetworkError, is RoutingError.Timeout ->
                            "Place search needs internet. You can still drop a pin on the map."
                        else -> error.message ?: "Search failed. Check your internet connection."
                    }
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            errorMessage = msg
                        )
                    }
                }
            )
        }
    }

    private fun fetchRoadDistances(origin: LocationPoint, destinations: List<Destination>) {
        roadDistanceJob?.cancel()
        roadDistanceJob = viewModelScope.launch {
            val destPoints = destinations.map {
                LocationPoint(
                    latitude = it.latitude,
                    longitude = it.longitude,
                    timestamp = System.currentTimeMillis()
                )
            }
            val result = routingRepository.calculateRoadDistances(origin, destPoints)
            result.getOrNull()?.let { distances ->
                if (distances.size == destinations.size) {
                    _uiState.update { current ->
                        if (current.searchResults.map { it.id } == destinations.map { it.id }) {
                            val updated = current.searchResults.mapIndexed { index, dest ->
                                val roadDist = distances.getOrNull(index)
                                if (roadDist != null) dest.copy(roadDistanceMeters = roadDist) else dest
                            }
                            current.copy(searchResults = updated)
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun selectDestination(destination: Destination) {
        // Search-result distances are route searches too; don't let the route wait behind them.
        roadDistanceJob?.cancel()
        if (_uiState.value.isAddingStop) {
            addStop(destination)
            return
        }
        _uiState.update {
            it.copy(
                selectedDestination = destination,
                searchResults = emptyList(),
                isMapPinMode = false,
                errorMessage = null
            )
        }
        calculateRouteForSelectedDestination()
    }

    fun clearSelectedDestination() {
        _uiState.update {
            it.copy(
                selectedDestination = null,
                stops = emptyList(),
                isAddingStop = false,
                routeCandidates = emptyList(),
                selectedRouteIndex = 0,
                errorMessage = null
            )
        }
    }

    /** Opens the place search (or map pin) to pick a stop; the picked place joins the end of the stop list. */
    fun startAddingStop() {
        if (!_uiState.value.canAddStop) return
        searchJob?.cancel()
        _uiState.update {
            it.copy(isAddingStop = true, searchQuery = "", searchResults = emptyList(), isSearching = false, errorMessage = null)
        }
    }

    fun cancelAddingStop() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(isAddingStop = false, isMapPinMode = false, searchQuery = "", searchResults = emptyList(), isSearching = false)
        }
    }

    private fun addStop(stop: Destination) {
        _uiState.update {
            it.copy(
                stops = if (it.stops.size < DestinationUiState.MAX_STOPS) it.stops + stop else it.stops,
                isAddingStop = false,
                isMapPinMode = false,
                searchQuery = "",
                searchResults = emptyList(),
                isSearching = false,
                errorMessage = null
            )
        }
        calculateRouteForSelectedDestination()
    }

    fun removeStop(index: Int) {
        val stops = _uiState.value.stops
        if (index !in stops.indices) return
        _uiState.update { it.copy(stops = stops.filterIndexed { i, _ -> i != index }) }
        calculateRouteForSelectedDestination()
    }

    /** Moves a stop one place earlier in the ride. */
    fun moveStopUp(index: Int) = swapStops(index, index - 1)

    /** Moves a stop one place later in the ride. */
    fun moveStopDown(index: Int) = swapStops(index, index + 1)

    private fun swapStops(a: Int, b: Int) {
        val stops = _uiState.value.stops
        if (a !in stops.indices || b !in stops.indices) return
        val reordered = stops.toMutableList().apply { this[a] = stops[b]; this[b] = stops[a] }
        _uiState.update { it.copy(stops = reordered) }
        calculateRouteForSelectedDestination()
    }

    /** Numbered stops for the planned route ("Stop 1", "Stop 2", ...). */
    private fun routeStops(stops: List<Destination>): List<RouteStop> = stops.mapIndexed { i, d ->
        RouteStop(number = i + 1, name = d.displayName, latitude = d.latitude, longitude = d.longitude)
    }

    /** Bumped for every route request; an answer to an older request (stops changed since) is dropped. */
    private var routeRequestSeq = 0

    fun calculateRouteForSelectedDestination() {
        val dest = _uiState.value.selectedDestination ?: return
        val origin = _uiState.value.currentLocation
        if (origin == null) {
            _uiState.update {
                it.copy(
                    errorMessage = "Current GPS location unavailable. Please ensure location services are enabled."
                )
            }
            fetchCurrentLocation()
            return
        }

        val seq = ++routeRequestSeq
        val stops = _uiState.value.stops
        viewModelScope.launch {
            _uiState.update { it.copy(isCalculatingRoute = true, errorMessage = null) }
            val request = RouteRequest(
                origin = origin,
                destination = LocationPoint(
                    latitude = dest.latitude,
                    longitude = dest.longitude,
                    accuracyMeters = 0f,
                    timestamp = System.currentTimeMillis()
                ),
                travelProfile = _uiState.value.travelProfile,
                avoidances = _uiState.value.avoidances,
                // Routers offer no alternatives through stops.
                alternatives = _uiState.value.requestAlternatives && stops.isEmpty(),
                requestTimestamp = System.currentTimeMillis(),
                waypoints = stops.map { LocationPoint(latitude = it.latitude, longitude = it.longitude) }
            )

            val result = routingRepository.calculateRoute(request)
            if (seq != routeRequestSeq) return@launch
            val numbered = routeStops(stops)
            result.fold(
                onSuccess = { routes ->
                    _uiState.update {
                        it.copy(
                            isCalculatingRoute = false,
                            routeCandidates = routes.map { route -> route.withStops(numbered) },
                            selectedRouteIndex = 0,
                            missingRoadData = emptyList(),
                            errorMessage = if (routes.isEmpty()) "No route found to destination" else null
                        )
                    }
                },
                onFailure = { error ->
                    val missingAreas = (error as? RoutingError.RoadDataMissing)?.missingAreas.orEmpty()
                    val msg = when {
                        missingAreas.isNotEmpty() -> if (_uiState.value.routingMode == RoutingMode.ON_PHONE_ONLY) {
                            "Road data for this area isn't on your phone yet."
                        } else {
                            "Road data for this area isn't on your phone, and the online route service couldn't be reached."
                        }
                        error is RoutingError.NoRouteFound && stops.isNotEmpty() -> "No route found through all the stops."
                        error is RoutingError.NoRouteFound -> "No route found between your location and the destination."
                        error is RoutingError.RateLimitExceeded -> "The online route service is busy. Please try again in a moment."
                        error is RoutingError.NetworkError -> "Couldn't reach the online route service. Check your internet."
                        else -> error.message ?: "Couldn't plan a route."
                    }
                    _uiState.update {
                        it.copy(
                            isCalculatingRoute = false,
                            routeCandidates = emptyList(),
                            missingRoadData = missingAreas,
                            errorMessage = msg
                        )
                    }
                }
            )
        }
    }

    fun setTravelProfile(profile: RouteProfile) {
        if (_uiState.value.travelProfile == profile) return
        _uiState.update { it.copy(travelProfile = profile) }
        calculateRouteForSelectedDestination()
    }

    fun toggleAvoidance(avoidance: RouteAvoidance) {
        val current = _uiState.value.avoidances
        val updated = if (current.contains(avoidance)) current - avoidance else current + avoidance
        _uiState.update { it.copy(avoidances = updated) }
        calculateRouteForSelectedDestination()
    }

    fun selectRouteAlternative(index: Int) {
        _uiState.update { it.copy(selectedRouteIndex = index) }
    }

    fun setMapPinMode(enabled: Boolean) {
        _uiState.update { it.copy(isMapPinMode = enabled, errorMessage = null) }
    }

    fun updateMapCenter(lat: Double, lon: Double) {
        _uiState.update { it.copy(mapCenterLatitude = lat, mapCenterLongitude = lon) }
    }

    fun confirmMapPinDestination(lat: Double, lon: Double) {
        viewModelScope.launch {
            _uiState.update { it.copy(isReverseGeocoding = true, errorMessage = null) }
            val result = geocodingRepository.reverseGeocode(lat, lon)
            val dest = result.getOrElse {
                Destination(
                    id = "pin_${System.currentTimeMillis()}",
                    latitude = lat,
                    longitude = lon,
                    displayName = String.format(Locale.US, "%.5f, %.5f", lat, lon),
                    sourceType = DestinationSourceType.MAP_PIN,
                    createdAtTimestamp = System.currentTimeMillis()
                )
            }
            if (_uiState.value.isAddingStop) {
                _uiState.update { it.copy(isReverseGeocoding = false) }
                addStop(dest)
                return@launch
            }
            _uiState.update {
                it.copy(
                    isReverseGeocoding = false,
                    isMapPinMode = false,
                    selectedDestination = dest
                )
            }
            calculateRouteForSelectedDestination()
        }
    }

    fun toggleFavorite(destination: Destination) {
        viewModelScope.launch {
            val isSaved = _uiState.value.savedDestinations.any { it.id == destination.id }
            if (isSaved) {
                navigationSessionRepository.deleteSavedDestination(destination.id)
            } else {
                navigationSessionRepository.saveDestination(destination, isFavorite = true)
            }
        }
    }

    /** Downloads the road data the last route was missing, then plans the route again. */
    fun downloadMissingRoadData() {
        val store = roadDataStore ?: return
        val areas = _uiState.value.missingRoadData
        if (areas.isEmpty() || _uiState.value.roadDataDownloadProgress != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(roadDataDownloadProgress = 0f, errorMessage = null) }
            try {
                areas.forEachIndexed { i, area ->
                    store.download(area) { p ->
                        _uiState.update { it.copy(roadDataDownloadProgress = (i + p) / areas.size) }
                    }
                }
                _uiState.update { it.copy(roadDataDownloadProgress = null, missingRoadData = emptyList()) }
                if (_uiState.value.selectedDestination != null) calculateRouteForSelectedDestination()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(roadDataDownloadProgress = null, errorMessage = "Download failed. Check your internet and try again.")
                }
            }
        }
    }

    fun startNavigation() {
        val selectedRoute = _uiState.value.selectedRoute ?: return
        viewModelScope.launch {
            val sessionId = UUID.randomUUID().toString()
            val currentRideId = (trackingRepository.sessionState.value as? TrackingSessionState.Tracking)?.rideId
            val session = NavigationSession(
                sessionId = sessionId,
                plannedRouteId = selectedRoute.id,
                rideId = currentRideId,
                status = NavigationStatus.ON_ROUTE,
                startedAtTimestamp = System.currentTimeMillis()
            )
            navigationSessionRepository.saveActiveSession(session, selectedRoute)
            _uiState.update { it.copy(navigationStarted = true) }
        }
    }

    fun onNavigationHandled() {
        _uiState.update { it.copy(navigationStarted = false) }
    }
}
