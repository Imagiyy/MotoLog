package com.abrar.motolog.data.repository

import android.content.Context
import android.content.Intent
import android.app.ForegroundServiceStartNotAllowedException
import android.os.Build
import android.util.Log
import androidx.room.withTransaction
import androidx.core.content.ContextCompat
import com.abrar.motolog.data.local.MotoLogDatabase
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.engine.AutoPauseStateMachine
import com.abrar.motolog.shared.domain.engine.ElevationCalculator
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.abrar.motolog.service.TrackingService
import com.abrar.motolog.service.TrackingServiceStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton implementation of [TrackingRepository] bridging UI and TrackingService.
 */
@Singleton
class TrackingRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rideDao: RideDao,
    private val ridePointDao: RidePointDao,
    private val database: MotoLogDatabase,
    private val maintenanceNotificationManager: javax.inject.Provider<com.abrar.motolog.service.MaintenanceNotificationManager>,
    private val settingsRepository: SettingsRepository? = null,
    private val serviceStatus: TrackingServiceStatus? = null
) : TrackingRepository {

    private val _sessionState = MutableStateFlow<TrackingSessionState>(TrackingSessionState.Idle)
    override val sessionState: StateFlow<TrackingSessionState> = _sessionState.asStateFlow()

    override fun startTracking() {
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_START
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: SecurityException) {
            // Missing FOREGROUND_SERVICE_LOCATION prerequisites (e.g. location permission revoked).
            Log.e(TAG, "Ride start refused", e)
            serviceStatus?.reportError(
                "Android refused to start ride recording. Check that MotoLog has precise location permission, then try again."
            )
        } catch (e: IllegalStateException) {
            // API 31+: ForegroundServiceStartNotAllowedException (a subclass) when the app is not in the
            // foreground; API 26-30: background start restrictions.
            val notAllowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            Log.e(TAG, "Ride start refused (foreground start not allowed=$notAllowed)", e)
            serviceStatus?.reportError(
                "Android didn't allow ride recording to start in the background. Open MotoLog and tap Start again."
            )
        }
    }

    override fun pauseTracking() {
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_PAUSE
        }
        context.startService(intent)
    }

    override fun resumeTracking() {
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_RESUME
        }
        context.startService(intent)
    }

    override fun stopTracking() {
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_STOP
        }
        context.startService(intent)
    }

    override fun resetToIdle() {
        _sessionState.value = TrackingSessionState.Idle
    }

    override suspend fun checkActiveRideOnStartup(): RideEntity? = withContext(Dispatchers.IO) {
        val activeRides = rideDao.getRidesByStatus(RideStatus.ACTIVE)
            .sortedByDescending { it.startTime }
        for (activeRide in activeRides) {
            val pointCount = ridePointDao.getPointCount(activeRide.id)
            if (pointCount == 0) {
                database.withTransaction {
                    ridePointDao.deletePointsForRide(activeRide.id)
                    rideDao.delete(activeRide)
                }
            } else {
                return@withContext activeRide
            }
        }
        null
    }

    override suspend fun recoverRide(activeRide: RideEntity): RideStats = withContext(Dispatchers.IO) {
        val trackingMode = settingsRepository?.trackingMode?.firstOrNull()
            ?: com.abrar.motolog.shared.domain.model.TrackingMode.HIGH_ACCURACY
        val gapThresholdMs = if (trackingMode == com.abrar.motolog.shared.domain.model.TrackingMode.BATTERY_SAVER) {
            TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
        } else {
            TrackingConstants.GAP_THRESHOLD_MS
        }
        // Stored isPaused flags already record every pause the live engine applied (auto and manual),
        // so they are replayed as-is. Re-running auto-pause on top of them would pause the replay at
        // places the live ride did not, dropping distance and moving time from the recovered ride.
        val calculator = RideCalculator(
            gapThresholdMs = gapThresholdMs,
            autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = false)
        )
        val elevationAccumulator = ElevationCalculator.StreamingAccumulator(
            minimumChangeThreshold = TrackingConstants.ELEVATION_MIN_CHANGE_GPS_METERS,
            smoothingWindow = TrackingConstants.ELEVATION_SMOOTHING_WINDOW
        )
        var lastPointTimestamp = System.currentTimeMillis()
        var offset = 0
        val pageSize = 1_000
        while (true) {
            val page = ridePointDao.getPointsForRidePaged(activeRide.id, pageSize, offset)
            if (page.isEmpty()) break
            page.forEach { point ->
                val validAltitude = point.altitudeMeters.takeIf { it.isFinite() && it != 0.0 }
                calculator.process(
                    GpsPoint(
                        timestampEpochMs = point.timestamp,
                        latitude = point.latitude,
                        longitude = point.longitude,
                        speedMps = point.speedMs.toFloat(),
                        accuracyMeters = point.accuracyMeters,
                        altitudeMeters = validAltitude,
                        isPaused = point.isPaused,
                        isGap = point.isGap
                    )
                )
                if (!point.isGap && validAltitude != null) {
                    elevationAccumulator.add(validAltitude)
                }
                lastPointTimestamp = point.timestamp
            }
            offset += page.size
            if (page.size < pageSize) break
        }

        val recoveredStats = calculator.stats
        val endTime = lastPointTimestamp
        val elevationResult = if (elevationAccumulator.sampleCount() >= 2 && elevationAccumulator.hasNonZeroElevation()) {
            elevationAccumulator.finish()
        } else null

        val rideName = if (activeRide.name.isBlank()) {
            com.abrar.motolog.shared.domain.util.RideNameGenerator.defaultNameForTimestamp(activeRide.startTime)
        } else {
            activeRide.name
        }

        val recoveredRide = activeRide.copy(
            name = rideName,
            endTime = endTime,
            distanceMeters = recoveredStats.totalDistanceMeters,
            elapsedTimeMs = recoveredStats.elapsedTimeMs,
            movingTimeMs = recoveredStats.movingTimeMs,
            avgMovingSpeedMs = recoveredStats.avgMovingSpeedKmh / 3.6,
            overallAvgSpeedMs = recoveredStats.avgOverallSpeedKmh / 3.6,
            maxSpeedMs = recoveredStats.maxSpeedKmh / 3.6,
            elevationGainMeters = elevationResult?.gainMeters ?: activeRide.elevationGainMeters,
            elevationLossMeters = elevationResult?.lossMeters ?: activeRide.elevationLossMeters,
            elevationSource = if (elevationResult != null && activeRide.elevationSource.isBlank()) "gps" else activeRide.elevationSource,
            status = RideStatus.RECOVERED
        )
        database.withTransaction {
            rideDao.update(recoveredRide)
        }

        _sessionState.value = TrackingSessionState.Stopped(recoveredStats, activeRide.id)
        try {
            maintenanceNotificationManager.get().checkAndNotify(activeRide.bikeId)
        } catch (e: Exception) {
            // Non-critical
        }
        recoveredStats
    }

    override suspend fun discardRide(activeRide: RideEntity) = withContext(Dispatchers.IO) {
        database.withTransaction {
            ridePointDao.deletePointsForRide(activeRide.id)
            rideDao.delete(activeRide)
        }
        _sessionState.value = TrackingSessionState.Idle
    }

    override fun updateState(state: TrackingSessionState) {
        _sessionState.value = state
    }

    private companion object {
        const val TAG = "TrackingRepository"
    }
}
