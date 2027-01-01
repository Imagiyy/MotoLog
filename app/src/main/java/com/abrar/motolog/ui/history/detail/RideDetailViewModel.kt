package com.abrar.motolog.ui.history.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.map.MapLibreMapProvider
import com.abrar.motolog.data.map.OpenFreeMapStyleProvider
import com.abrar.motolog.domain.engine.RouteMapPreparer
import com.abrar.motolog.domain.engine.TrackGap
import com.abrar.motolog.data.routing.RoadPathFinder
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.model.LocationPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import com.abrar.motolog.shared.domain.engine.RideChartPreparer
import com.abrar.motolog.domain.repository.RideRepository
import com.abrar.motolog.shared.domain.map.MapStyleProvider
import com.abrar.motolog.shared.domain.map.MapProvider
import com.abrar.motolog.shared.domain.util.RideNameGenerator
import com.abrar.motolog.ui.navigation.RideDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

import android.content.Context
import android.net.Uri
import com.abrar.motolog.data.io.CsvExporter
import com.abrar.motolog.data.io.GpxExporter
import com.abrar.motolog.data.io.RideShareHelper
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.engine.UnitConverter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.first
import com.abrar.motolog.shared.domain.stats.AchievementEngine
import kotlinx.datetime.TimeZone
import kotlinx.coroutines.flow.stateIn

/**
 * ViewModel for the Ride Detail screen.
 *
 * Loads the RideEntity summary from Room and computes distance splits off
 * the main thread on [Dispatchers.Default] to ensure 60/120fps UI responsiveness.
 */
@HiltViewModel
class RideDetailViewModel internal constructor(
    private val rideRepository: RideRepository,
    private val rideDao: RideDao,
    private val bikeDao: BikeDao,
    savedStateHandle: SavedStateHandle,
    private val mapProvider: MapProvider,
    private val settingsRepository: SettingsRepository?,
    private val ridePointDao: RidePointDao?,
    internal var defaultDispatcher: CoroutineDispatcher,
    private val roadPathFinder: RoadPathFinder? = null
) : ViewModel() {

    @Inject
    constructor(
        rideRepository: RideRepository,
        rideDao: RideDao,
        bikeDao: BikeDao,
        savedStateHandle: SavedStateHandle,
        mapProvider: MapProvider,
        settingsRepository: SettingsRepository? = null,
        ridePointDao: RidePointDao? = null,
        roadPathFinder: RoadPathFinder? = null
    ) : this(
        rideRepository,
        rideDao,
        bikeDao,
        savedStateHandle,
        mapProvider,
        settingsRepository,
        ridePointDao,
        Dispatchers.Default,
        roadPathFinder
    )

    internal constructor(
        rideRepository: RideRepository,
        rideDao: RideDao,
        bikeDao: BikeDao,
        savedStateHandle: SavedStateHandle,
        defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
    ) : this(
        rideRepository,
        rideDao,
        bikeDao,
        savedStateHandle,
        MapLibreMapProvider(OpenFreeMapStyleProvider()),
        null,
        null,
        defaultDispatcher
    )

    val mapStyleProvider: MapStyleProvider
        get() = mapProvider.styleProvider

    private var loadJob: Job? = null

    val useMetricUnits: StateFlow<Boolean> = settingsRepository?.useMetricUnits
        ?.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)
        ?: MutableStateFlow(true).asStateFlow()


    private val rideId: Long = runCatching {
        savedStateHandle.toRoute<RideDetailRoute>().rideId
    }.getOrElse {
        savedStateHandle.get<Long>("rideId") ?: -1L
    }

    private val _uiState = MutableStateFlow(RideDetailUiState())
    val uiState: StateFlow<RideDetailUiState> = _uiState.asStateFlow()

    /** Splits for every interval, computed in the same streaming pass as the display sample. */
    @Volatile
    private var splitsByInterval: Map<SplitInterval, List<com.abrar.motolog.shared.domain.model.RideSplit>> = emptyMap()

    init {
        loadRideDetail()
    }

    fun loadRideDetail() {
        if (rideId <= 0L) {
            loadJob?.cancel()
            _uiState.update { it.copy(isLoading = false, isSplitsLoading = false) }
            return
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isSplitsLoading = true, isVisualsLoading = true) }
            val ride = rideRepository.getRideById(rideId)
            val assignedBike = ride?.bikeId?.let { bikeDao.getBikeById(it) }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    ride = ride,
                    assignedBike = assignedBike,
                    renameCandidateName = ride?.name.orEmpty()
                )
            }
            if (ride != null) launch { loadUnlockedAchievements(ride.id) }

            var entities: List<RidePointEntity> = emptyList()
            val visuals = withContext(defaultDispatcher) {
                val track = loadRideTrack(rideId)
                splitsByInterval = track.splitsByInterval
                val points = track.displayPoints
                entities = points.map { point ->
                    RidePointEntity(
                        rideId = rideId,
                        timestamp = point.timestampEpochMs,
                        latitude = point.latitude,
                        longitude = point.longitude,
                        speedMs = point.speedMps?.toDouble() ?: 0.0,
                        accuracyMeters = point.accuracyMeters,
                        altitudeMeters = point.altitudeMeters ?: 0.0,
                        isPaused = point.isPaused,
                        isGap = point.isGap
                    )
                }

                Triple(
                    track.splitsByInterval[_uiState.value.selectedSplitInterval].orEmpty(),
                    RouteMapPreparer.prepare(entities),
                    RideChartPreparer.prepare(points)
                )
            }

            _uiState.update {
                it.copy(
                    isSplitsLoading = false,
                    isVisualsLoading = false,
                    // Re-read the interval: the user may have switched it while points loaded.
                    splits = splitsByInterval[it.selectedSplitInterval] ?: visuals.first,
                    routeMap = visuals.second,
                    profileSeries = visuals.third
                )
            }
            followRoadsAcrossGaps(entities)
        }
    }

    /**
     * Achievements are worked out from ride summaries (no points), so this is cheap even with
     * thousands of rides. A failure here must never break the detail screen.
     */
    private suspend fun loadUnlockedAchievements(rideId: Long) {
        val titles = try {
            val isMetric = settingsRepository?.useMetricUnits?.firstOrNull() ?: true
            val summaries = rideRepository.observeRideSummaries().first()
            withContext(defaultDispatcher) {
                AchievementEngine.unlockedByRide(rideId, summaries, TimeZone.currentSystemDefault(), isMetric)
                    .map { it.achievement.title(isMetric) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        _uiState.update { it.copy(unlockedAchievements = titles) }
    }

    /**
     * Streams every stored point once: splits are computed from all of them, while the map
     * and charts get an evenly spaced sample across the whole ride (see [RideTrackLoader]).
     * The split gap threshold is inferred from the ride's own sampling interval rather than
     * the tracking mode currently selected in settings.
     */
    private suspend fun loadRideTrack(rideId: Long): RideTrack {
        val isMetric = settingsRepository?.useMetricUnits?.firstOrNull() ?: true
        val splitBaseMeters = if (isMetric) 1000.0 else UnitConverter.METERS_PER_MILE
        val dao = ridePointDao
        if (dao == null) {
            val all = rideRepository.getPointsForRide(rideId)
            return RideTrackLoader.load(all.size, splitBaseMeters) { offset, limit ->
                if (offset >= all.size) emptyList() else all.subList(offset, minOf(all.size, offset + limit))
            }
        }
        return RideTrackLoader.load(dao.getPointCount(rideId), splitBaseMeters) { offset, limit ->
            dao.getPointsForRidePaged(rideId = rideId, limit = limit, offset = offset).map { it.toGpsPoint() }
        }
    }

    /**
     * The map first bridges GPS dropouts with straight lines; this redraws longer ones along
     * the road between the two fixes (online router, or the phone's for short gaps), keeping
     * a road only when it is a believable path for the time the gap lasted.
     */
    private suspend fun followRoadsAcrossGaps(entities: List<RidePointEntity>) {
        val finder = roadPathFinder ?: return
        val gaps = withContext(defaultDispatcher) { RouteMapPreparer.findGaps(entities) }
            .filter { it.chordMeters in ROAD_FILL_MIN_METERS..ROAD_FILL_MAX_METERS }
            .take(MAX_ROAD_FILLS)
        if (gaps.isEmpty()) return
        val paths = mutableMapOf<Long, List<LocationPoint>>()
        for (gap in gaps) {
            val path = try {
                withTimeoutOrNull(ROAD_FILL_TIMEOUT_MS) {
                    finder.roadPath(
                        LocationPoint(gap.fromLatitude, gap.fromLongitude),
                        LocationPoint(gap.toLatitude, gap.toLongitude)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
            if (isBelievableRoad(gap, path)) paths[gap.key] = path
        }
        if (paths.isEmpty()) return
        val map = withContext(defaultDispatcher) { RouteMapPreparer.prepare(entities, roadPaths = paths) }
        _uiState.update { it.copy(routeMap = map) }
    }

    private fun RidePointEntity.toGpsPoint() = com.abrar.motolog.shared.domain.model.GpsPoint(
        timestampEpochMs = timestamp,
        latitude = latitude,
        longitude = longitude,
        speedMps = speedMs.toFloat(),
        accuracyMeters = accuracyMeters,
        speedAccuracyMps = null,
        altitudeMeters = altitudeMeters,
        isPaused = isPaused,
        isGap = isGap
    )

    fun setSplitInterval(interval: SplitInterval) {
        _uiState.update { state ->
            state.copy(
                selectedSplitInterval = interval,
                splits = splitsByInterval[interval] ?: state.splits
            )
        }
    }

    fun toggleStatsMode() {
        _uiState.update { it.copy(showOverallStats = !it.showOverallStats) }
    }

    fun openRenameDialog() {
        val currentName = _uiState.value.ride?.name.orEmpty()
        _uiState.update {
            it.copy(
                isRenameDialogOpen = true,
                renameCandidateName = currentName
            )
        }
    }

    fun dismissRenameDialog() {
        _uiState.update { it.copy(isRenameDialogOpen = false) }
    }

    fun onRenameCandidateChanged(name: String) {
        _uiState.update { it.copy(renameCandidateName = name) }
    }

    fun confirmRename() {
        val currentRide = _uiState.value.ride ?: return
        val defaultName = RideNameGenerator.defaultNameForTimestamp(currentRide.startTime)
        val sanitized = RideNameGenerator.sanitizeRideName(
            name = _uiState.value.renameCandidateName,
            fallbackDefaultName = defaultName,
            maxLength = 50
        )

        viewModelScope.launch {
            rideRepository.renameRide(currentRide.id, sanitized)
            val updatedRide = currentRide.copy(name = sanitized)
            _uiState.update {
                it.copy(
                    ride = updatedRide,
                    isRenameDialogOpen = false,
                    renameCandidateName = sanitized
                )
            }
        }
    }

    fun openChangeBikeDialog() {
        viewModelScope.launch {
            val bikes = bikeDao.getActiveBikesOnce()
            _uiState.update {
                it.copy(
                    isChangeBikeDialogOpen = true,
                    availableBikes = bikes
                )
            }
        }
    }

    fun dismissChangeBikeDialog() {
        _uiState.update { it.copy(isChangeBikeDialogOpen = false) }
    }

    fun selectBikeForRide(newBikeId: Long?) {
        viewModelScope.launch {
            rideDao.updateRideBike(rideId, newBikeId)
            val updatedBike = newBikeId?.let { bikeDao.getBikeById(it) }
            val updatedRide = _uiState.value.ride?.copy(bikeId = newBikeId)
            _uiState.update {
                it.copy(
                    ride = updatedRide,
                    assignedBike = updatedBike,
                    isChangeBikeDialogOpen = false
                )
            }
        }
    }

    fun exportRideGpx(context: Context, uri: Uri) {
        val currentRide = _uiState.value.ride ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open export file.")
                stream.use { out ->
                    val dao = ridePointDao
                    val privacyRadiusMeters = settingsRepository?.activeGpxPrivacyRadiusMeters() ?: 0.0
                    if (dao != null) {
                        GpxExporter.exportRidesPaged(
                            rides = listOf(currentRide),
                            pointsProvider = { rideId, offset, limit ->
                                dao.getPointsForRidePaged(rideId, limit, offset)
                            },
                            outputStream = out,
                            privacyRadiusMeters = privacyRadiusMeters
                        )
                    } else {
                        val points = rideRepository.getPointsForRide(currentRide.id)
                        GpxExporter.exportRide(
                            ride = currentRide,
                            points = points.map { pt ->
                                RidePointEntity(
                                    rideId = currentRide.id,
                                    timestamp = pt.timestampEpochMs,
                                    latitude = pt.latitude,
                                    longitude = pt.longitude,
                                    speedMs = pt.speedMps?.toDouble() ?: 0.0,
                                    accuracyMeters = pt.accuracyMeters,
                                    altitudeMeters = pt.altitudeMeters ?: 0.0,
                                    isPaused = pt.isPaused,
                                    isGap = pt.isGap
                                )
                            },
                            outputStream = out,
                            privacyRadiusMeters = privacyRadiusMeters
                        )
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        "GPX export failed: ${e.localizedMessage ?: "Unknown error"}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun exportRideCsv(context: Context, uri: Uri) {
        val currentRide = _uiState.value.ride ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val stream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open export file.")
                stream.use { out -> writeRideCsv(currentRide, out) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        "CSV export failed: ${e.localizedMessage ?: "Unknown error"}",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    /**
     * Writes the ride's points as CSV, applying the same privacy-zone trim as GPX export so a
     * CSV cannot reveal the start/end locations the user chose to hide.
     */
    internal suspend fun writeRideCsv(ride: com.abrar.motolog.data.local.entity.RideEntity, out: java.io.OutputStream) {
        val dao = ridePointDao
        val privacyRadiusMeters = settingsRepository?.activeGpxPrivacyRadiusMeters() ?: 0.0
        if (dao != null) {
            CsvExporter.exportRidePointsPaged(
                outputStream = out,
                privacyRadiusMeters = privacyRadiusMeters,
                loadPage = { offset, limit ->
                    dao.getPointsForRidePaged(ride.id, limit, offset)
                }
            )
        } else {
            val points = rideRepository.getPointsForRide(ride.id)
            CsvExporter.exportRidePoints(
                points.map { pt ->
                    RidePointEntity(
                        rideId = ride.id,
                        timestamp = pt.timestampEpochMs,
                        latitude = pt.latitude,
                        longitude = pt.longitude,
                        speedMs = pt.speedMps?.toDouble() ?: 0.0,
                        accuracyMeters = pt.accuracyMeters,
                        altitudeMeters = pt.altitudeMeters ?: 0.0,
                        isPaused = pt.isPaused,
                        isGap = pt.isGap
                    )
                },
                out,
                privacyRadiusMeters
            )
        }
    }

    fun shareRideGpx(context: Context) {
        val currentRide = _uiState.value.ride ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val privacyRadiusMeters = settingsRepository?.activeGpxPrivacyRadiusMeters() ?: 0.0
                RideShareHelper.buildAndLaunchGpxShareIntent(
                    context = context,
                    ride = currentRide,
                    ridePointDao = ridePointDao,
                    fallbackPointsProvider = { rideRepository.getPointsForRide(currentRide.id) },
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

    internal companion object {
        /** Shorter gaps look fine as a straight line. */
        const val ROAD_FILL_MIN_METERS = 200.0
        const val ROAD_FILL_MAX_METERS = 100_000.0
        const val MAX_ROAD_FILLS = 30
        private const val ROAD_FILL_TIMEOUT_MS = 15_000L

        /** A road much longer than the straight line is a different road, not the one ridden. */
        fun isBelievableRoad(gap: TrackGap, path: List<LocationPoint>): Boolean {
            if (path.size < 2) return false
            val roadMeters = path.zipWithNext { a, b ->
                RideCalculator.haversineDistanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            }.sum()
            val chord = gap.chordMeters
            if (roadMeters > maxOf(chord * 2.5, chord + 1_500.0)) return false
            return RouteMapPreparer.bridge(gap, path) != null
        }
    }
}
