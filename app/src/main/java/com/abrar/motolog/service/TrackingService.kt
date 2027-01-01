package com.abrar.motolog.service

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.ServiceCompat
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.sensor.BarometerSource
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.engine.AutoPauseStateMachine
import com.abrar.motolog.shared.domain.engine.AutoStopPolicy
import com.abrar.motolog.shared.domain.engine.LeanAngleEstimator
import com.abrar.motolog.shared.domain.engine.MaxLeanTracker
import com.abrar.motolog.shared.domain.engine.GpsLeanEstimator
import com.abrar.motolog.data.sensor.LeanMonitor
import com.abrar.motolog.data.sensor.LeanSensorSource
import com.abrar.motolog.shared.domain.engine.ElevationCalculator
import com.abrar.motolog.shared.domain.engine.PointFilterResult
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.engine.SpeedAlertEngine
import com.abrar.motolog.shared.domain.location.LocationSource
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.model.SpeedAlertStyle
import com.abrar.motolog.shared.domain.model.TrackingMode
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.abrar.motolog.shared.domain.time.Clock
import com.abrar.motolog.util.LocationSettingsHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

/**
 * Foreground Service owning the motorcycle ride tracking session.
 *
 * Runs with foregroundServiceType="location" independently of any UI.
 * Collects GPS updates, feeds RideCalculator, coordinates auto-pause and manual pause,
 * monitors GPS signal loss and location settings, buffers and batch-writes points to Room,
 * periodically checkpoints the active ride, and maintains an ongoing notification with live
 * glanceable stats, turn guidance and controls.
 *
 * Lifecycle rules:
 * - Commands are processed strictly in arrival order by one consumer (a START sent right after a STOP
 *   runs after the stop finished, never before it).
 * - START / CONTINUE_RIDE always call startForeground() synchronously in onStartCommand; failures
 *   (no permission, background start not allowed) are caught and reported instead of crashing.
 * - The service stops itself with stopSelfResult(startId) so a command that arrived meanwhile keeps it alive.
 * - START_STICKY: if an OEM kills the process mid-ride, the restart resumes the same ride with a gap
 *   marker, or posts a "Ride interrupted" notification when it is not allowed to run in the foreground.
 */
@AndroidEntryPoint
class TrackingService : Service() {

    @Inject lateinit var locationSource: LocationSource
    @Inject lateinit var rideNotificationManager: RideNotificationManager
    @Inject lateinit var trackingRepository: TrackingRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var rideDao: RideDao
    @Inject lateinit var ridePointDao: RidePointDao
    @Inject lateinit var bikeDao: BikeDao
    @Inject lateinit var clock: Clock
    @Inject lateinit var maintenanceNotificationManager: MaintenanceNotificationManager
    @Inject lateinit var barometerSource: BarometerSource
    @Inject lateinit var leanSensorSource: LeanSensorSource
    @Inject lateinit var leanMonitor: LeanMonitor
    @Inject lateinit var voiceAnnouncer: HelmetVoiceAnnouncer
    @Inject lateinit var serviceStatus: TrackingServiceStatus
    @Inject lateinit var guidanceBridge: RideGuidanceBridge
    @Inject lateinit var locationSettings: LocationSettingsHelper

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught error in tracking coroutine", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)

    /** Outlives [serviceScope] so onDestroy can drain the point writer after cancelling producers. */
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + exceptionHandler)

    /**
     * Explicit service lifecycle states to prevent start/stop races.
     * Transitions: IDLE -> STARTING -> TRACKING -> STOPPING -> IDLE
     */
    private enum class ServiceState { IDLE, STARTING, TRACKING, STOPPING }

    private data class PendingCommand(val command: ServiceCommand, val startId: Int, val rideId: Long)

    /** Single ordered command queue (onStartCommand -> one consumer coroutine). */
    private val commandChannel = Channel<PendingCommand>(Channel.UNLIMITED)
    private var commandConsumerJob: Job? = null
    private val startIds = StartIdTracker()

    /** Mutex serializing all command handling to prevent concurrent state mutations. */
    private val commandMutex = Mutex()

    /** Mutex confining all RideCalculator access to prevent concurrent state corruption. */
    private val calculatorMutex = Mutex()

    private var rideCalculator = RideCalculator()
    @Volatile private var activeRideId: Long = 0L
    @Volatile private var serviceState: ServiceState = ServiceState.IDLE
    private val isGpsLost = AtomicBoolean(false)

    /** Set after resuming a ride in place: the first accepted fix is flagged as a gap (see resumeSession). */
    private val resumeGapPending = AtomicBoolean(false)

    private var locationJob: Job? = null
    private var signalLossMonitorJob: Job? = null
    private var settingsJob: Job? = null
    private var batchWriterJob: Job? = null
    private var checkpointJob: Job? = null
    private var barometerJob: Job? = null
    private var leanJob: Job? = null
    private val leanEstimator = LeanAngleEstimator()
    private val maxLean = MaxLeanTracker()
    /** Phones without a gyroscope: lean from the GPS heading change instead. */
    private val gpsLean = GpsLeanEstimator()
    /** Latest GPS ground speed, for the lean angle (it needs speed x turn rate). */
    @Volatile private var latestSpeedMps = 0.0
    @Volatile private var leanPaused = false
    private var wakeLockRefreshJob: Job? = null
    private var guidanceJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile private var altitudeSelector = AltitudeSourceSelector(barometerAvailable = false, sessionStartMs = 0L)

    // Bounded queue for batching points to Room. Backpressure suspends location processing
    // rather than growing the heap unboundedly if Room writes stall.
    private var pointChannel = Channel<RidePointEntity>(capacity = 5_000)

    /** Monotonic elapsedRealtime millis when we last accepted a valid GPS fix. */
    @Volatile private var lastValidFixTime = 0L
    private var lastNotificationUpdateTime = 0L
    private var rideStartElapsedMs = 0L
    private var firstFixElapsedMs: Long? = null
    private var anchorWallEpochMs = 0L
    @Volatile private var lastObservedAccuracy = Float.MAX_VALUE
    @Volatile private var lastKnownLatitude: Double? = null
    @Volatile private var lastKnownLongitude: Double? = null

    private val speedAlertEngine = SpeedAlertEngine()
    @Volatile private var isMetricUnits = true
    @Volatile private var speedAlertEnabled = false
    @Volatile private var speedAlertThresholdKmh = TrackingConstants.SPEED_ALERT_DEFAULT_THRESHOLD_KMH
    @Volatile private var speedAlertStyle = SpeedAlertStyle.ALL
    @Volatile private var activeTrackingMode = TrackingMode.HIGH_ACCURACY
    private var toneGenerator: ToneGenerator? = null

    /** Inputs of the last notification, so guidance / location changes can rebuild it. */
    private data class NotificationInputs(
        val stats: RideStats = RideStats(),
        val pauseState: PauseState = PauseState.RECORDING,
        val isGpsLost: Boolean = false,
        val accuracyMeters: Float = Float.MAX_VALUE,
        val isWaitingGps: Boolean = true
    )

    @Volatile private var lastNotificationInputs = NotificationInputs()
    @Volatile private var lastNotification: Notification? = null
    @Volatile private var currentLocationIssue = LocationIssue.NONE

    /** Ends the ride after the bike has stood still for the set time (see AutoStopPolicy). */
    private val autoStop = AutoStopPolicy()
    /** Set when auto stop asked for the stop: the ride is trimmed back to when it last moved. */
    @Volatile private var autoStopTrimAtMs: Long? = null

    private val currentSamplingRateMs = AtomicLong(TrackingConstants.LOCATION_UPDATE_INTERVAL_MS)

    private val sessionPrefs by lazy { getSharedPreferences(SESSION_PREFS, Context.MODE_PRIVATE) }

    private fun updateAdaptiveSampling(pauseState: PauseState) {
        if (activeTrackingMode == TrackingMode.BATTERY_SAVER) return

        // Only ease GPS sampling during explicit manual pauses; keep 1s polling active
        // for riding, stops, auto-pause, and fast GPS signal re-acquisition.
        val targetIntervalMs = if (pauseState == PauseState.MANUALLY_PAUSED) {
            TrackingConstants.ADAPTIVE_PAUSED_INTERVAL_MS
        } else {
            TrackingConstants.LOCATION_UPDATE_INTERVAL_MS
        }

        if (currentSamplingRateMs.getAndSet(targetIntervalMs) != targetIntervalMs) {
            val fastestMs = if (targetIntervalMs == TrackingConstants.LOCATION_UPDATE_INTERVAL_MS) {
                TrackingConstants.LOCATION_FASTEST_INTERVAL_MS
            } else {
                (targetIntervalMs - 1_000L).coerceAtLeast(1_000L)
            }
            locationSource.updateSamplingRate(targetIntervalMs, fastestMs)
        }
    }

    /**
     * Acquires (or re-arms) the partial wake lock. Calling acquire(timeout) again on a held,
     * non-reference-counted lock restarts its timeout, which is how [startWakeLockRefresher] keeps very
     * long rides covered without an unbounded acquire.
     */
    private fun acquireTrackingWakeLock() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val lock = wakeLock ?: powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MotoLog:TrackingWakeLock"
            ).apply {
                setReferenceCounted(false)
            }.also {
                wakeLock = it
            }
            lock.acquire(WAKE_LOCK_TIMEOUT_MS)
        } catch (_: Exception) {
        }
    }

    private fun startWakeLockRefresher() {
        wakeLockRefreshJob?.cancel()
        wakeLockRefreshJob = serviceScope.launch {
            while (isActive) {
                delay(WAKE_LOCK_REFRESH_MS)
                if (serviceState != ServiceState.TRACKING) break
                acquireTrackingWakeLock()
            }
        }
    }

    private fun releaseTrackingWakeLock() {
        wakeLockRefreshJob?.cancel()
        wakeLockRefreshJob = null
        try {
            wakeLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
            wakeLock = null
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "TrackingService"
        const val ACTION_START = "com.abrar.motolog.action.START"
        const val ACTION_PAUSE = "com.abrar.motolog.action.PAUSE"
        const val ACTION_RESUME = "com.abrar.motolog.action.RESUME"
        const val ACTION_STOP = "com.abrar.motolog.action.STOP"

        /** Continue an interrupted ACTIVE ride in place (from the recovery prompt). */
        const val ACTION_CONTINUE_RIDE = "com.abrar.motolog.action.CONTINUE_RIDE"
        const val EXTRA_RIDE_ID = "com.abrar.motolog.extra.RIDE_ID"

        private const val WAKE_LOCK_TIMEOUT_MS = 12 * 60 * 60 * 1000L
        private const val WAKE_LOCK_REFRESH_MS = 60 * 60 * 1000L
        private const val LOCATION_CHECK_INTERVAL_MS = 5_000L
        private const val HEARTBEAT_INTERVAL_MS = 30_000L
        private const val COMPLETION_SPEECH_TIMEOUT_MS = 10_000L

        private const val SESSION_PREFS = "motolog_tracking_session"
        private const val KEY_RIDE_ID = "active_ride_id"
        private const val KEY_HEARTBEAT = "heartbeat_wall_ms"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        commandConsumerJob = serviceScope.launch {
            for (pending in commandChannel) {
                var selfManagedStop = false
                try {
                    commandMutex.withLock {
                        selfManagedStop = dispatch(pending)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Command ${pending.command} failed", e)
                }
                if (!selfManagedStop && TrackingCommandPolicy.shouldStopAfter(serviceState == ServiceState.IDLE)) {
                    // Nothing is running (e.g. Pause from a stale notification): do not linger as a
                    // started service. A newer queued command makes this a no-op.
                    withContext(Dispatchers.Main) { stopSelfResult(pending.startId) }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startIds.record(startId)
        val command = TrackingCommandPolicy.fromAction(intent?.action)
        if (command == null) {
            if (serviceState == ServiceState.IDLE) stopSelfResult(startId)
            return START_STICKY
        }

        // startForegroundService() requires startForeground() within a few seconds, whatever state we
        // are in (a START that arrives while a previous ride is still STOPPING included), so promote
        // synchronously before queueing.
        if (TrackingCommandPolicy.needsImmediateForeground(command)) {
            val notification = if (serviceState == ServiceState.IDLE) {
                buildRideNotification(NotificationInputs())
            } else {
                lastNotification ?: buildRideNotification(lastNotificationInputs)
            }
            if (!tryStartForeground(notification)) {
                if (serviceState == ServiceState.IDLE) {
                    serviceStatus.reportError(
                        "Couldn't start ride recording. Check that MotoLog has location and notification permission, then try again."
                    )
                    trackingRepository.updateState(TrackingSessionState.Idle)
                    stopSelfResult(startId)
                    return START_STICKY
                }
                // Already recording: foreground was established when the session started.
            }
        }

        val rideId = intent?.getLongExtra(EXTRA_RIDE_ID, 0L) ?: 0L
        commandChannel.trySend(PendingCommand(command, startId, rideId))
        return START_STICKY
    }

    /** @return true when the handler schedules its own stopSelfResult (normal stop). */
    private suspend fun dispatch(pending: PendingCommand): Boolean {
        return when (pending.command) {
            ServiceCommand.START -> {
                handleStart()
                false
            }
            ServiceCommand.CONTINUE_RIDE -> {
                handleContinueRide(pending.rideId.takeIf { it > 0L }, fromStickyRestart = false)
                false
            }
            ServiceCommand.STICKY_RESTART -> {
                handleStickyRestart()
                false
            }
            ServiceCommand.PAUSE -> {
                handlePause()
                false
            }
            ServiceCommand.RESUME -> {
                handleResume()
                false
            }
            ServiceCommand.STOP -> handleStop()
        }
    }

    /**
     * Calls startForeground with the location type, catching what Android 12+/14+ can throw:
     * ForegroundServiceStartNotAllowedException (background start), SecurityException (location
     * permission missing or not usable while in the background), and invalid/missing type errors.
     */
    private fun tryStartForeground(notification: Notification): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    TrackingConstants.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(TrackingConstants.NOTIFICATION_ID, notification)
            }
            lastNotification = notification
            true
        } catch (e: SecurityException) {
            Log.e(TAG, "startForeground refused: missing permission", e)
            false
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.e(TAG, "startForeground refused: background start not allowed", e)
            } else {
                Log.e(TAG, "startForeground failed", e)
            }
            false
        }
    }

    private suspend fun promoteToForegroundOnMain(inputs: NotificationInputs): Boolean =
        withContext(Dispatchers.Main) { tryStartForeground(buildRideNotification(inputs)) }

    private suspend fun handleStart() {
        if (serviceState != ServiceState.IDLE) {
            // Already tracking or in transition; ignore duplicate start
            return
        }
        startSession(resumeRide = null)
    }

    /**
     * The process was killed while the service was running and Android restarted it (START_STICKY,
     * null intent). Resume the ride this service was recording, if it is recent and still ACTIVE.
     */
    private suspend fun handleStickyRestart() {
        if (serviceState != ServiceState.IDLE) return
        val storedRideId = sessionPrefs.getLong(KEY_RIDE_ID, 0L)
        val heartbeat = sessionPrefs.getLong(KEY_HEARTBEAT, 0L)
        if (storedRideId <= 0L) return
        val ride = withContext(Dispatchers.IO) { rideDao.getRideById(storedRideId) }
        if (ride == null || ride.status != RideStatus.ACTIVE) {
            clearSessionRecord()
            return
        }
        if (!TrackingCommandPolicy.shouldAutoResume(storedRideId, heartbeat, System.currentTimeMillis())) {
            Log.w(TAG, "Sticky restart: ride $storedRideId too old to resume automatically")
            reportInterrupted(storedRideId)
            clearSessionRecord()
            return
        }
        handleContinueRide(storedRideId, fromStickyRestart = true)
    }

    /**
     * Continue an ACTIVE ride in place, either after a sticky restart or from the recovery prompt.
     */
    private suspend fun handleContinueRide(rideId: Long?, fromStickyRestart: Boolean) {
        if (serviceState != ServiceState.IDLE) return
        val ride = withContext(Dispatchers.IO) {
            val byId = rideId?.let { rideDao.getRideById(it) }
            byId ?: if (rideId == null) rideDao.findActiveRide() else null
        }?.takeIf { it.status == RideStatus.ACTIVE }
        if (ride == null) {
            if (!fromStickyRestart) {
                serviceStatus.reportError("That ride can no longer be continued.")
                withContext(Dispatchers.Main) { stopForeground(STOP_FOREGROUND_REMOVE) }
            }
            trackingRepository.updateState(TrackingSessionState.Idle)
            return
        }
        if (fromStickyRestart && !promoteToForegroundOnMain(NotificationInputs())) {
            // Android 12+ usually forbids a background restart from entering the foreground, and
            // Android 14 refuses location-type services started from the background. Tell the rider.
            reportInterrupted(ride.id)
            clearSessionRecord()
            return
        }
        startSession(resumeRide = ride)
    }

    private fun reportInterrupted(rideId: Long) {
        serviceStatus.markInterrupted(rideId)
        trackingRepository.updateState(TrackingSessionState.Idle)
        rideNotificationManager.showRideInterrupted(rideId)
    }

    /**
     * Start (or resume in place) a ride tracking session inside commandMutex.
     */
    private suspend fun startSession(resumeRide: RideEntity?) {
        serviceState = ServiceState.STARTING
        isGpsLost.set(false)
        resumeGapPending.set(false)
        lastValidFixTime = 0L
        lastNotificationUpdateTime = 0L
        rideStartElapsedMs = SystemClock.elapsedRealtime()
        firstFixElapsedMs = null
        anchorWallEpochMs = 0L
        lastObservedAccuracy = Float.MAX_VALUE
        lastKnownLatitude = null
        lastKnownLongitude = null
        currentLocationIssue = LocationIssue.NONE
        lastNotificationInputs = NotificationInputs()
        speedAlertEngine.reset()
        autoStopTrimAtMs = null
        autoStop.enabled = settingsRepository.autoStopEnabled.firstOrNull() ?: true
        autoStop.stopAfterMs = (settingsRepository.autoStopMinutes.firstOrNull()
            ?: SettingsRepository.DEFAULT_AUTO_STOP_MINUTES) * 60_000L
        autoStop.onRideStarted(clock.currentTimeMillis())
        serviceStatus.onSessionStarted()
        rideNotificationManager.cancelRideInterrupted()
        rideNotificationManager.cancelAutoStartPrompt()
        acquireTrackingWakeLock()

        try {
            if (!promoteToForegroundOnMain(NotificationInputs())) {
                throw IllegalStateException("Foreground promotion refused")
            }

            trackingRepository.updateState(TrackingSessionState.WaitingForGps())

            activeTrackingMode = settingsRepository.trackingMode.firstOrNull() ?: TrackingMode.HIGH_ACCURACY
            val initialAutoPause = settingsRepository.autoPauseEnabled.firstOrNull() ?: true
            isMetricUnits = settingsRepository.useMetricUnits.firstOrNull() ?: true
            val gapThresholdMs = if (activeTrackingMode == TrackingMode.BATTERY_SAVER) {
                TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
            } else {
                TrackingConstants.GAP_THRESHOLD_MS
            }
            val initialInterval = if (activeTrackingMode == TrackingMode.BATTERY_SAVER) {
                TrackingConstants.BATTERY_SAVER_UPDATE_INTERVAL_MS
            } else {
                TrackingConstants.LOCATION_UPDATE_INTERVAL_MS
            }
            currentSamplingRateMs.set(initialInterval)

            if (resumeRide == null) {
                calculatorMutex.withLock {
                    rideCalculator = RideCalculator(
                        gapThresholdMs = gapThresholdMs,
                        autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = initialAutoPause)
                    )
                }
                // A stale bike id (reinstall, cloud restore, deleted bike) would fail the foreign key.
                val currentBikeId = settingsRepository.currentBikeId.firstOrNull()
                val validBikeId = withContext(Dispatchers.IO) {
                    currentBikeId?.takeIf { bikeDao.getBikeById(it) != null }
                }
                val initialRide = RideEntity(
                    bikeId = validBikeId,
                    startTime = System.currentTimeMillis(),
                    status = RideStatus.ACTIVE
                )
                activeRideId = withContext(Dispatchers.IO) { rideDao.insert(initialRide) }
            } else {
                val replayed = replayStoredPoints(resumeRide.id, gapThresholdMs)
                replayed.autoPauseStateMachine.autoPauseEnabled = initialAutoPause
                calculatorMutex.withLock { rideCalculator = replayed }
                activeRideId = resumeRide.id
                // The next accepted fix follows an unknown stretch: flag it as a gap so fix-to-fix
                // distance is never accumulated across the dead time. The gap bridge can still credit
                // the straight chord when the gap is short and speeds on both sides agree, exactly
                // as the replay used by recovery/splits would, so live and replayed totals match.
                resumeGapPending.set(true)
                // Let the signal-loss monitor flag "GPS lost" if no fix arrives after the restart.
                lastValidFixTime = SystemClock.elapsedRealtime()
            }
            writeSessionRecord(activeRideId)

            startSettingsObservers()

            val barometerAvailable = barometerSource.isAvailable()
            altitudeSelector = AltitudeSourceSelector(
                barometerAvailable = barometerAvailable,
                sessionStartMs = SystemClock.elapsedRealtime()
            )
            if (barometerAvailable) {
                startBarometerCollection()
                startLeanCollection()
            }

            pointChannel = Channel(capacity = 5_000)
            startBatchWriter()
            startCheckpointRunner()
            startGuidanceObserver()

            serviceState = ServiceState.TRACKING
            startLocationCollection()
            startSignalLossMonitor()
            startWakeLockRefresher()

            if (resumeRide != null) {
                val (stats, pause) = calculatorMutex.withLock {
                    rideCalculator.stats to rideCalculator.autoPauseStateMachine.pauseState
                }
                trackingRepository.updateState(
                    TrackingSessionState.Tracking(
                        rideId = activeRideId,
                        pauseState = pause,
                        isGpsLost = false,
                        stats = stats,
                        accuracyMeters = Float.MAX_VALUE
                    )
                )
                updateNotificationImmediate(stats, pause, isGpsLost = false, accuracyMeters = Float.MAX_VALUE, isWaitingGps = false)
                voiceAnnouncer.announceRideResumedAfterInterruption()
            }
        } catch (e: CancellationException) {
            teardownAfterFailedStart()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start tracking session: ${e.message}", e)
            val failedResumeId = resumeRide?.id
            teardownAfterFailedStart()
            if (failedResumeId != null) {
                reportInterrupted(failedResumeId)
            } else {
                serviceStatus.reportError("Couldn't start ride recording: ${e.message ?: e.javaClass.simpleName}")
                trackingRepository.updateState(TrackingSessionState.Idle)
            }
            withContext(NonCancellable + Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            // The command consumer calls stopSelfResult(startId) because the state is IDLE again.
        }
    }

    private suspend fun teardownAfterFailedStart() {
        withContext(NonCancellable) {
            settingsJob?.cancel()
            barometerJob?.cancel()
            checkpointJob?.cancel()
            guidanceJob?.cancel()
            signalLossMonitorJob?.cancel()
            locationJob?.cancelAndJoin()
            locationSource.stopLocationUpdates()
            barometerSource.stopListening()
            leanJob?.cancel()
            leanMonitor.publish(null)
            pointChannel.close()
            batchWriterJob?.let { withTimeoutOrNull(3_000L) { it.join() } ?: it.cancel() }
            releaseTrackingWakeLock()
            clearSessionRecord()
            activeRideId = 0L
            serviceState = ServiceState.IDLE
        }
    }

    /**
     * Rebuilds the calculator from stored points, replaying the stored pause flags exactly like
     * TrackingRepositoryImpl.recoverRide (auto-pause disabled during replay so it cannot pause the
     * replay at places the live ride did not).
     */
    private suspend fun replayStoredPoints(rideId: Long, gapThresholdMs: Long): RideCalculator =
        withContext(Dispatchers.IO) {
            val calculator = RideCalculator(
                gapThresholdMs = gapThresholdMs,
                autoPauseStateMachine = AutoPauseStateMachine(autoPauseEnabled = false)
            )
            var offset = 0
            val pageSize = 1_000
            var lastPoint: RidePointEntity? = null
            while (true) {
                val page = ridePointDao.getPointsForRidePaged(rideId, pageSize, offset)
                if (page.isEmpty()) break
                page.forEach { point ->
                    calculator.process(
                        GpsPoint(
                            timestampEpochMs = point.timestamp,
                            latitude = point.latitude,
                            longitude = point.longitude,
                            speedMps = point.speedMs.toFloat(),
                            accuracyMeters = point.accuracyMeters,
                            altitudeMeters = point.altitudeMeters.takeIf { it.isFinite() && it != 0.0 },
                            isPaused = point.isPaused,
                            isGap = point.isGap
                        )
                    )
                    lastPoint = point
                }
                offset += page.size
                if (page.size < pageSize) break
            }
            lastPoint?.let {
                lastKnownLatitude = it.latitude
                lastKnownLongitude = it.longitude
            }
            calculator
        }

    private fun startSettingsObservers() {
        settingsJob?.cancel()
        settingsJob = serviceScope.launch {
            launch {
                settingsRepository.autoPauseEnabled.collect { enabled ->
                    calculatorMutex.withLock {
                        rideCalculator.autoPauseStateMachine.autoPauseEnabled = enabled
                    }
                }
            }
            launch {
                settingsRepository.autoStopEnabled.collect { autoStop.enabled = it }
            }
            launch {
                settingsRepository.autoStopMinutes.collect { autoStop.stopAfterMs = it * 60_000L }
            }
            launch {
                settingsRepository.useMetricUnits.collect { metric ->
                    isMetricUnits = metric
                }
            }
            launch {
                settingsRepository.speedAlertEnabled.collect { enabled ->
                    speedAlertEnabled = enabled
                }
            }
            launch {
                settingsRepository.speedAlertThresholdKmh.collect { threshold ->
                    speedAlertThresholdKmh = threshold
                }
            }
            launch {
                settingsRepository.speedAlertStyle.collect { style ->
                    speedAlertStyle = style
                }
            }
            launch {
                settingsRepository.voiceAnnouncementsEnabled.collect { enabled ->
                    voiceAnnouncer.setEnabled(enabled)
                }
            }
        }
    }

    /** Rebuilds the notification when the navigation banner text changes. */
    private fun startGuidanceObserver() {
        guidanceJob?.cancel()
        guidanceJob = serviceScope.launch {
            guidanceBridge.guidance
                .distinctUntilChanged { old, new ->
                    old?.instructionText == new?.instructionText && old?.destinationName == new?.destinationName
                }
                .collect {
                    if (serviceState == ServiceState.TRACKING) refreshNotification()
                }
        }
    }

    /**
     * Start collecting location updates from LocationSource.
     */
    private fun startLocationCollection() {
        locationJob?.cancel()
        locationJob = serviceScope.launch {
            try {
                collectLocationUpdates()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failure while processing a fix must not leave a zombie session that records nothing.
                Log.e(TAG, "Location processing failed; stopping ride safely", e)
                commandChannel.trySend(PendingCommand(ServiceCommand.STOP, startIds.latestStartId, 0L))
            }
        }
    }

    private suspend fun collectLocationUpdates() {
            locationSource.getLocationUpdates(activeTrackingMode)
                .catch {
                    // Stop through the ordered command queue so cleanup is not cancelled by the
                    // failing location collection job itself.
                    Log.e(TAG, "Location stream failed; stopping ride safely", it)
                    commandChannel.trySend(PendingCommand(ServiceCommand.STOP, startIds.latestStartId, 0L))
                }
                .collect { locationPoint ->
                    val fixElapsedMs = locationPoint.elapsedTimestampMs
                    if (fixElapsedMs != null && fixElapsedMs > 0L && fixElapsedMs < rideStartElapsedMs - 2_000L) {
                        // Discard pre-start cached fixes so they do not inject phantom delays or gaps.
                        return@collect
                    }

                    lastObservedAccuracy = locationPoint.accuracyMeters

                    if (!locationPoint.accuracyMeters.isFinite() ||
                        locationPoint.accuracyMeters > TrackingConstants.MIN_GPS_ACCURACY_METERS
                    ) {
                        val (statsSnapshot, pauseSnapshot) = calculatorMutex.withLock {
                            rideCalculator.stats to rideCalculator.autoPauseStateMachine.pauseState
                        }
                        if (statsSnapshot.acceptedPointCount == 0) {
                            trackingRepository.updateState(
                                TrackingSessionState.WaitingForGps(locationPoint.accuracyMeters)
                            )
                            updateNotificationThrottled(
                                statsSnapshot,
                                pauseState = pauseSnapshot,
                                isGpsLost = false,
                                accuracyMeters = locationPoint.accuracyMeters,
                                isWaitingGps = true
                            )
                        } else if (!isGpsLost.get()) {
                            trackingRepository.updateState(
                                TrackingSessionState.Tracking(
                                    rideId = activeRideId,
                                    pauseState = pauseSnapshot,
                                    isGpsLost = false,
                                    stats = statsSnapshot,
                                    accuracyMeters = locationPoint.accuracyMeters,
                                    latitude = lastKnownLatitude,
                                    longitude = lastKnownLongitude
                                )
                            )
                        }
                        return@collect
                    }

                    if (!locationPoint.latitude.isFinite() ||
                        locationPoint.latitude !in -90.0..90.0 ||
                        !locationPoint.longitude.isFinite() ||
                        locationPoint.longitude !in -180.0..180.0
                    ) {
                        return@collect
                    }

                    val wasGpsLost = isGpsLost.getAndSet(false)
                    lastValidFixTime = SystemClock.elapsedRealtime()
                    lastKnownLatitude = locationPoint.latitude
                    lastKnownLongitude = locationPoint.longitude

                    val rawWallTimestamp = locationPoint.timestamp.takeIf { it > 0L } ?: clock.currentTimeMillis()
                    val pointTimestamp = if (fixElapsedMs != null && fixElapsedMs > 0L) {
                        val baseElapsed = firstFixElapsedMs ?: fixElapsedMs.also {
                            firstFixElapsedMs = it
                            anchorWallEpochMs = rawWallTimestamp
                        }
                        anchorWallEpochMs + (fixElapsedMs - baseElapsed).coerceAtLeast(0L)
                    } else {
                        rawWallTimestamp
                    }

                    val forceGap = resumeGapPending.get()
                    val gpsPoint = GpsPoint(
                        timestampEpochMs = pointTimestamp,
                        latitude = locationPoint.latitude,
                        longitude = locationPoint.longitude,
                        speedMps = locationPoint.speedMps,
                        accuracyMeters = locationPoint.accuracyMeters,
                        speedAccuracyMps = locationPoint.speedAccuracyMps,
                        isGap = forceGap
                    )

                    val filterResult = calculatorMutex.withLock { rideCalculator.process(gpsPoint) }

                    if (filterResult is PointFilterResult.Rejected) {
                        return@collect
                    }
                    if (forceGap) resumeGapPending.set(false)

                    val (isGap, pauseState, speedKmh) = if (filterResult is PointFilterResult.Accepted) {
                        Triple(filterResult.isGap || forceGap, filterResult.pauseState, filterResult.speedKmh)
                    } else {
                        val ps = calculatorMutex.withLock { rideCalculator.autoPauseStateMachine.pauseState }
                        Triple(forceGap, ps, 0.0)
                    }
                    val measuredSpeedKmh = (filterResult as? PointFilterResult.Accepted)?.measuredSpeedKmh ?: speedKmh
                    autoStop.onSpeed(measuredSpeedKmh, pointTimestamp)
                    latestSpeedMps = measuredSpeedKmh / 3.6
                    leanPaused = pauseState.isPaused
                    val gyroLean = leanJob?.isActive == true
                    if (!gyroLean) {
                        val lean = gpsLean.update(locationPoint.bearingDegrees, latestSpeedMps, pointTimestamp)
                        if (!pauseState.isPaused && !isGap) maxLean.add(lean, pointTimestamp)
                        leanMonitor.publish(lean.toFloat())
                    }

                    // Evaluate speed alert
                    val alertFired = speedAlertEngine.evaluate(
                        currentSpeedKmh = speedKmh,
                        thresholdKmh = speedAlertThresholdKmh,
                        isEnabled = speedAlertEnabled,
                        currentTimeMs = pointTimestamp
                    )
                    if (alertFired) {
                        triggerSpeedAlertFeedback(speedAlertStyle)
                    }

                    // Persist the speed the engine actually used (not the paused-zeroed display speed) so a
                    // replay of stored points for recovery and splits reproduces the live distance.
                    val pointSpeedMps = locationPoint.speedMps
                    val speedMs = if (pointSpeedMps != null) {
                        pointSpeedMps.toDouble()
                    } else {
                        measuredSpeedKmh / 3.6
                    }

                    // One altitude source per ride (see AltitudeSourceSelector); null = unknown.
                    val altitude = altitudeSelector.select(locationPoint.altitudeMeters, SystemClock.elapsedRealtime())

                    val pointEntity = RidePointEntity(
                        rideId = activeRideId,
                        timestamp = pointTimestamp,
                        latitude = locationPoint.latitude,
                        longitude = locationPoint.longitude,
                        speedMs = speedMs,
                        accuracyMeters = locationPoint.accuracyMeters,
                        altitudeMeters = altitude ?: 0.0,
                        isPaused = pauseState.isPaused,
                        isGap = isGap,
                        leanDeg = (if (gyroLean) leanEstimator.leanDegrees else gpsLean.leanDegrees).toFloat()
                    )
                    // Suspending send back-pressures the collector if the bounded channel is full.
                    // The channel is only closed after this job has been cancelled and joined, but a
                    // closed channel must never crash the service.
                    try {
                        pointChannel.send(pointEntity)
                    } catch (_: ClosedSendChannelException) {
                        return@collect
                    }

                    val currentStats = calculatorMutex.withLock { rideCalculator.stats }
                    if (currentStats.acceptedPointCount == 1) {
                        voiceAnnouncer.announceRideStarted()
                    }
                    val isSpeedExceeded = speedAlertEnabled && speedKmh >= speedAlertThresholdKmh

                    trackingRepository.updateState(
                        TrackingSessionState.Tracking(
                            rideId = activeRideId,
                            pauseState = pauseState,
                            isGpsLost = false,
                            stats = currentStats,
                            accuracyMeters = locationPoint.accuracyMeters,
                            isSpeedAlert = isSpeedExceeded,
                            latitude = locationPoint.latitude,
                            longitude = locationPoint.longitude,
                            altitudeMeters = altitude,
                            bearingDegrees = locationPoint.bearingDegrees
                        )
                    )

                    if (wasGpsLost) {
                        // Immediately inform user of recovered fix
                        updateNotificationImmediate(
                            currentStats,
                            pauseState = pauseState,
                            isGpsLost = false,
                            accuracyMeters = locationPoint.accuracyMeters,
                            isWaitingGps = false
                        )
                    } else {
                        updateNotificationThrottled(
                            currentStats,
                            pauseState = pauseState,
                            isGpsLost = false,
                            accuracyMeters = locationPoint.accuracyMeters,
                            isWaitingGps = false
                        )
                    }

                    updateAdaptiveSampling(pauseState)
                }
    }

    /**
     * Start collecting barometer altitude readings into the per-ride [AltitudeSourceSelector].
     */
    private fun startBarometerCollection() {
        barometerJob?.cancel()
        barometerJob = serviceScope.launch {
            barometerSource.getAltitudeUpdates()
                .catch { /* Barometer failure is non-critical; the selector falls back to GPS if no sample came */ }
                .collect { altitude ->
                    altitudeSelector.onBarometerSample(altitude, SystemClock.elapsedRealtime())
                }
        }
    }

    /** Lean angle from the gyroscope, about 50 Hz; published to the live screen 10 times a second. */
    private fun startLeanCollection() {
        leanJob?.cancel()
        leanEstimator.reset()
        maxLean.reset()
        gpsLean.reset()
        latestSpeedMps = 0.0
        if (!leanSensorSource.isAvailable()) {
            leanMonitor.publish(0f) // GPS-based lean, updated per fix in the location loop
            return
        }
        leanJob = serviceScope.launch(Dispatchers.Default) {
            var lastPublishNanos = 0L
            leanSensorSource.samples()
                .catch { Log.w(TAG, "Lean sensors failed", it) }
                .collect { sample ->
                    val lean = leanEstimator.update(sample.gyro, sample.up, latestSpeedMps, sample.timestampNanos)
                    if (!leanPaused) maxLean.add(lean, sample.timestampNanos / 1_000_000L)
                    if (sample.timestampNanos - lastPublishNanos >= 100_000_000L) {
                        lastPublishNanos = sample.timestampNanos
                        leanMonitor.publish(lean.toFloat())
                    }
                }
        }
    }

    /**
     * Periodic monitor declaring GPS signal lost if no update arrives within GPS_SIGNAL_LOST_TIMEOUT_SECONDS,
     * and watching for location being switched off or throttled by Battery Saver mid-ride.
     */
    private fun startSignalLossMonitor() {
        signalLossMonitorJob?.cancel()
        signalLossMonitorJob = serviceScope.launch {
            var lastLocationCheck = 0L
            var lastHeartbeat = 0L
            while (isActive && (serviceState == ServiceState.TRACKING || serviceState == ServiceState.STARTING)) {
                delay(1_000L)
                val nowElapsed = SystemClock.elapsedRealtime()

                if (nowElapsed - lastLocationCheck >= LOCATION_CHECK_INTERVAL_MS) {
                    lastLocationCheck = nowElapsed
                    checkLocationIssue()
                }
                if (nowElapsed - lastHeartbeat >= HEARTBEAT_INTERVAL_MS) {
                    lastHeartbeat = nowElapsed
                    writeHeartbeat()
                }

                val lastValid = lastValidFixTime
                val timeoutSec = if (activeTrackingMode == TrackingMode.BATTERY_SAVER) {
                    TrackingConstants.BATTERY_SAVER_SIGNAL_LOST_TIMEOUT_SECONDS
                } else {
                    TrackingConstants.GPS_SIGNAL_LOST_TIMEOUT_SECONDS
                }
                val isTimedOut = lastValid > 0L && (nowElapsed - lastValid >= timeoutSec * 1000L)

                val (stats, pauseState) = calculatorMutex.withLock {
                    rideCalculator.stats to rideCalculator.autoPauseStateMachine.pauseState
                }
                if (serviceState == ServiceState.TRACKING && autoStopTrimAtMs == null &&
                    autoStop.shouldStop(clock.currentTimeMillis(), pauseState)
                ) {
                    Log.i(TAG, "Auto stop: no movement for ${autoStop.stopAfterMs / 60_000} min")
                    autoStopTrimAtMs = autoStop.lastMovingAtMs
                    commandChannel.trySend(PendingCommand(ServiceCommand.STOP, startIds.latestStartId, 0L))
                }
                if (isTimedOut && !isGpsLost.get() && stats.acceptedPointCount > 0) {
                    isGpsLost.set(true)

                    trackingRepository.updateState(
                        TrackingSessionState.Tracking(
                            rideId = activeRideId,
                            pauseState = pauseState,
                            isGpsLost = true,
                            stats = stats,
                            accuracyMeters = lastObservedAccuracy,
                            latitude = lastKnownLatitude,
                            longitude = lastKnownLongitude
                        )
                    )

                    updateNotificationImmediate(
                        stats = stats,
                        pauseState = pauseState,
                        isGpsLost = true,
                        accuracyMeters = lastObservedAccuracy,
                        isWaitingGps = false
                    )
                }
            }
        }
    }

    private fun checkLocationIssue() {
        val issue = try {
            locationSettings.currentIssue()
        } catch (_: Exception) {
            LocationIssue.NONE
        }
        if (issue != currentLocationIssue) {
            currentLocationIssue = issue
            serviceStatus.setLocationIssue(issue)
            refreshNotification()
        }
    }

    /**
     * Pause active ride manually.
     * Called inside commandMutex.
     */
    private suspend fun handlePause() {
        if (serviceState != ServiceState.TRACKING) return
        val (pauseState, stats) = calculatorMutex.withLock {
            rideCalculator.manualPause() to rideCalculator.stats
        }
        voiceAnnouncer.announcePaused()

        trackingRepository.updateState(
            TrackingSessionState.Tracking(
                rideId = activeRideId,
                pauseState = pauseState,
                isGpsLost = isGpsLost.get(),
                stats = stats,
                accuracyMeters = lastObservedAccuracy,
                latitude = lastKnownLatitude,
                longitude = lastKnownLongitude
            )
        )
        updateNotificationImmediate(
            stats,
            pauseState = pauseState,
            isGpsLost = isGpsLost.get(),
            accuracyMeters = lastObservedAccuracy,
            isWaitingGps = false
        )
        updateAdaptiveSampling(pauseState)
    }

    /**
     * Resume paused ride manually.
     * Called inside commandMutex.
     */
    private suspend fun handleResume() {
        if (serviceState != ServiceState.TRACKING) return
        autoStop.onResumed(clock.currentTimeMillis())
        val resumeElapsed = SystemClock.elapsedRealtime()
        val anchorElapsed = firstFixElapsedMs
        val resumeTimestamp = if (anchorElapsed != null) {
            anchorWallEpochMs + (resumeElapsed - anchorElapsed).coerceAtLeast(0L)
        } else {
            clock.currentTimeMillis()
        }
        val (pauseState, stats) = calculatorMutex.withLock {
            rideCalculator.manualResume(resumeTimestamp) to rideCalculator.stats
        }
        voiceAnnouncer.announceResumed()

        trackingRepository.updateState(
            TrackingSessionState.Tracking(
                rideId = activeRideId,
                pauseState = pauseState,
                isGpsLost = isGpsLost.get(),
                stats = stats,
                accuracyMeters = lastObservedAccuracy,
                latitude = lastKnownLatitude,
                longitude = lastKnownLongitude
            )
        )
        updateNotificationImmediate(
            stats,
            pauseState = pauseState,
            isGpsLost = isGpsLost.get(),
            accuracyMeters = lastObservedAccuracy,
            isWaitingGps = false
        )
        updateAdaptiveSampling(pauseState)
    }

    /**
     * Cancel and join every producer before the point channel is closed, so the collector can never
     * send into a closed channel.
     */
    private suspend fun stopProducers() {
        locationJob?.cancelAndJoin()
        signalLossMonitorJob?.cancelAndJoin()
        settingsJob?.cancelAndJoin()
        barometerJob?.cancelAndJoin()
        leanJob?.cancelAndJoin()
        leanMonitor.publish(null)
        guidanceJob?.cancelAndJoin()
        checkpointJob?.cancelAndJoin()
        locationSource.stopLocationUpdates()
        barometerSource.stopListening()
    }

    /**
     * Stop ride, flush database writes, checkpoint final stats, dismiss notification, and terminate service.
     * Called inside commandMutex so no concurrent start/pause/resume can interleave.
     *
     * Whatever fails (full disk, Room error), the service always ends IDLE with the foreground
     * notification removed; an unsaved ride stays ACTIVE in Room and is offered for recovery.
     *
     * @return true: this handler schedules its own stopSelfResult (after the summary is spoken).
     */
    private suspend fun handleStop(): Boolean {
        if (serviceState != ServiceState.TRACKING && serviceState != ServiceState.STARTING) return false
        serviceState = ServiceState.STOPPING
        val rideId = activeRideId
        val stopStartId = startIds.latestStartId

        var finalState: TrackingSessionState = TrackingSessionState.Idle
        var unsavedRideId: Long? = null
        var discardedEmpty = false
        var completionSummary: Triple<Double, Double, Boolean>? = null

        try {
            stopProducers()
            lastKnownLatitude = null
            lastKnownLongitude = null

            // Close the channel to signal the writer, then flush remaining points
            pointChannel.close()
            withTimeoutOrNull(3_000L) {
                batchWriterJob?.join()
            } ?: run {
                Log.w(TAG, "Batch writer drain timed out, cancelling job")
                batchWriterJob?.cancelAndJoin()
            }

            if (rideId <= 0L) {
                Log.w(TAG, "handleStop called with invalid activeRideId=$rideId")
            } else {
                val finalStats = calculatorMutex.withLock { rideCalculator.stats }
                if (finalStats.isZeroRide()) {
                    withContext(Dispatchers.IO) {
                        ridePointDao.deletePointsForRide(rideId)
                        rideDao.getRideById(rideId)?.let { rideDao.delete(it) }
                    }
                    discardedEmpty = true
                } else {
                    val completedRide = finalizeRide(rideId, finalStats)
                    finalState = TrackingSessionState.Stopped(finalStats, completedRide.id)
                    try {
                        maintenanceNotificationManager.checkAndNotify(completedRide.bikeId)
                    } catch (_: Exception) {
                        // Non-critical
                    }
                    if (autoStopTrimAtMs != null) {
                        rideNotificationManager.showRideAutoSaved(completedRide.id, finalStats.totalDistanceMeters, isMetricUnits)
                    }
                    completionSummary = Triple(
                        finalStats.totalDistanceMeters / 1000.0,
                        finalStats.avgMovingSpeedKmh,
                        isMetricUnits
                    )
                }
            }
        } catch (e: CancellationException) {
            unsavedRideId = rideId.takeIf { it > 0L }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save ride $rideId on stop", e)
            unsavedRideId = rideId.takeIf { it > 0L }
            finalState = TrackingSessionState.Idle
            serviceStatus.reportError(
                "Couldn't save the ride (${e.message ?: e.javaClass.simpleName}). It was kept and can be recovered."
            )
        } finally {
            withContext(NonCancellable) {
                try {
                    toneGenerator?.release()
                } catch (_: Exception) {
                }
                toneGenerator = null
                releaseTrackingWakeLock()
                clearSessionRecord()
                activeRideId = 0L
                serviceState = ServiceState.IDLE
                currentLocationIssue = LocationIssue.NONE
                serviceStatus.setLocationIssue(LocationIssue.NONE)
                unsavedRideId?.let { serviceStatus.markInterrupted(it) }
                trackingRepository.updateState(finalState)
                withContext(Dispatchers.Main) {
                    if (discardedEmpty) {
                        android.widget.Toast.makeText(applicationContext, "Empty ride discarded", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                }
            }
        }

        // Speak the summary outside the command mutex and only then stop, so stopSelf -> onDestroy
        // cannot cut it off and a START arriving meanwhile is not delayed. stopSelfResult uses the
        // startId captured at stop time: a newer command keeps the service alive.
        val summary = completionSummary
        serviceScope.launch {
            if (summary != null) {
                voiceAnnouncer.announceRideCompletedAndAwait(
                    distanceKm = summary.first,
                    avgSpeedKmh = summary.second,
                    isMetric = summary.third,
                    timeoutMs = COMPLETION_SPEECH_TIMEOUT_MS
                )
            }
            withContext(Dispatchers.Main) {
                if (serviceState == ServiceState.IDLE) stopSelfResult(stopStartId)
            }
        }
        return true
    }

    private suspend fun finalizeRide(rideId: Long, finalStats: RideStats): RideEntity = withContext(Dispatchers.IO) {
        val stoppedAt = System.currentTimeMillis()
        // Auto stop: the ride really ended when the bike last moved, not after the wait.
        val trimAt = autoStopTrimAtMs?.takeIf { it in 1 until stoppedAt }
        if (trimAt != null) ridePointDao.deletePointsAfter(rideId, trimAt)
        val trimmedMs = if (trimAt != null) stoppedAt - trimAt else 0L
        val now = stoppedAt - trimmedMs
        val elapsedMs = (finalStats.elapsedTimeMs - trimmedMs).coerceAtLeast(finalStats.movingTimeMs)
        val existingRide = rideDao.getRideById(rideId)
        val startTime = existingRide?.startTime ?: now
        val rideName = if (existingRide?.name.isNullOrBlank()) {
            com.abrar.motolog.shared.domain.util.RideNameGenerator.defaultNameForTimestamp(startTime)
        } else {
            existingRide.name
        }
        val usesBarometer = altitudeSelector.usesBarometer
        val elevationResult = computeElevation(rideId, usesBarometer)
        val finalRide = RideEntity(
            id = rideId,
            bikeId = existingRide?.bikeId,
            name = rideName,
            startTime = startTime,
            endTime = now,
            distanceMeters = finalStats.totalDistanceMeters,
            elapsedTimeMs = elapsedMs,
            movingTimeMs = finalStats.movingTimeMs,
            avgMovingSpeedMs = finalStats.avgMovingSpeedKmh / 3.6,
            overallAvgSpeedMs = if (elapsedMs > 0L) finalStats.totalDistanceMeters / (elapsedMs / 1000.0) else 0.0,
            maxSpeedMs = finalStats.maxSpeedKmh / 3.6,
            status = RideStatus.COMPLETED,
            maxLeanLeftDeg = maxLean.maxLeftDegrees.toFloat(),
            maxLeanRightDeg = maxLean.maxRightDegrees.toFloat(),
            elevationGainMeters = elevationResult?.gainMeters ?: 0.0,
            elevationLossMeters = elevationResult?.lossMeters ?: 0.0,
            elevationSource = when {
                usesBarometer && elevationResult != null -> "barometer"
                elevationResult != null -> "gps"
                else -> ""
            }
        )
        rideDao.update(finalRide)
        finalRide
    }

    /**
     * Dedicated batch writer consuming from the bounded point channel.
     * Retries failed Room writes with exponential backoff and drains remaining
     * items immediately when the channel is closed during Stop.
     */
    private fun startBatchWriter() {
        batchWriterJob?.cancel()
        val channel = pointChannel
        batchWriterJob = serviceScope.launch(Dispatchers.IO) {
            val batch = mutableListOf<RidePointEntity>()
            try {
                while (isActive) {
                    var closed = false
                    while (true) {
                        val result = channel.tryReceive()
                        val point = result.getOrNull()
                        if (point != null) {
                            batch.add(point)
                        } else {
                            closed = result.isClosed
                            break
                        }
                    }
                    if (batch.isNotEmpty()) {
                        writeBatchWithRetry(batch)
                        batch.clear()
                    }
                    if (closed) {
                        break
                    }
                    val received = withTimeoutOrNull(TrackingConstants.DB_BATCH_WRITE_INTERVAL_MS) {
                        channel.receiveCatching()
                    }
                    if (received != null) {
                        received.getOrNull()?.let { batch.add(it) }
                        if (received.isClosed) {
                            break
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Fall through to drain remaining queued points
            } finally {
                while (true) {
                    val point = channel.tryReceive().getOrNull() ?: break
                    batch.add(point)
                }
                if (batch.isNotEmpty()) {
                    withContext(NonCancellable) {
                        writeBatchWithRetry(batch)
                    }
                    batch.clear()
                }
            }
        }
    }

    /**
     * Writes a batch of points to Room with chunking and retry on failure.
     * Retries up to 3 times with exponential backoff before logging the failure.
     */
    private suspend fun writeBatchWithRetry(batch: List<RidePointEntity>) {
        val chunks = batch.chunked(100)
        for (chunk in chunks) {
            writeChunkWithRetry(chunk)
        }
    }

    private suspend fun writeChunkWithRetry(chunk: List<RidePointEntity>) {
        var attempts = 0
        val maxAttempts = 3
        var delayMs = 500L
        val startTime = SystemClock.elapsedRealtime()
        while (attempts < maxAttempts) {
            try {
                ridePointDao.insertAll(chunk)
                val durationMs = SystemClock.elapsedRealtime() - startTime
                if (durationMs > 250) {
                    Log.w(TAG, "Slow batch write: ${chunk.size} points took ${durationMs}ms")
                }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                attempts++
                Log.e(TAG, "Batch write failed (attempt $attempts/$maxAttempts): ${e.message}")
                if (attempts < maxAttempts) {
                    delay(delayMs)
                    delayMs *= 2
                }
            }
        }
        Log.e(TAG, "Batch write permanently failed after $maxAttempts attempts, ${chunk.size} points lost")
    }

    /**
     * Periodic checkpoint updating Ride summary fields in Room every CHECKPOINT_INTERVAL_MS.
     */
    private fun startCheckpointRunner() {
        checkpointJob?.cancel()
        checkpointJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(TrackingConstants.CHECKPOINT_INTERVAL_MS)
                if (serviceState != ServiceState.TRACKING) break

                val currentSession = trackingRepository.sessionState.value as? TrackingSessionState.Tracking ?: continue
                val stats = currentSession.stats
                val rideId = activeRideId
                if (rideId <= 0L) continue
                try {
                    val existing = rideDao.getRideById(rideId)
                    if (existing != null && existing.status == RideStatus.ACTIVE) {
                        val checkpoint = existing.copy(
                            distanceMeters = stats.totalDistanceMeters,
                            elapsedTimeMs = stats.elapsedTimeMs,
                            movingTimeMs = stats.movingTimeMs,
                            avgMovingSpeedMs = stats.avgMovingSpeedKmh / 3.6,
                            overallAvgSpeedMs = stats.avgOverallSpeedKmh / 3.6,
                            maxSpeedMs = stats.maxSpeedKmh / 3.6
                        )
                        rideDao.update(checkpoint)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Checkpoint failed: ${e.message}")
                }
            }
        }
    }

    private fun writeSessionRecord(rideId: Long) {
        try {
            sessionPrefs.edit()
                .putLong(KEY_RIDE_ID, rideId)
                .putLong(KEY_HEARTBEAT, System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun writeHeartbeat() {
        try {
            sessionPrefs.edit().putLong(KEY_HEARTBEAT, System.currentTimeMillis()).apply()
        } catch (_: Exception) {
        }
    }

    private fun clearSessionRecord() {
        try {
            sessionPrefs.edit().remove(KEY_RIDE_ID).remove(KEY_HEARTBEAT).apply()
        } catch (_: Exception) {
        }
    }

    private fun buildRideNotification(inputs: NotificationInputs): Notification {
        val guidance = guidanceBridge.guidance.value?.takeIf { it.instructionText.isNotBlank() }
        return rideNotificationManager.buildNotification(
            stats = inputs.stats,
            pauseState = inputs.pauseState,
            isGpsLost = inputs.isGpsLost,
            accuracyMeters = inputs.accuracyMeters,
            isWaitingGps = inputs.isWaitingGps,
            isMetric = isMetricUnits,
            destinationName = guidance?.destinationName,
            remainingDistanceMeters = guidance?.remainingDistanceMeters,
            nextInstructionText = guidance?.instructionText,
            locationIssueText = currentLocationIssue.message
        )
    }

    /**
     * Update notification with rate-limiting to prevent notification churn.
     */
    private fun updateNotificationThrottled(
        stats: RideStats,
        pauseState: PauseState,
        isGpsLost: Boolean,
        accuracyMeters: Float,
        isWaitingGps: Boolean
    ) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastNotificationUpdateTime >= TrackingConstants.NOTIFICATION_UPDATE_INTERVAL_MS) {
            lastNotificationUpdateTime = now
            updateNotificationImmediate(stats, pauseState, isGpsLost, accuracyMeters, isWaitingGps)
        }
    }

    private fun updateNotificationImmediate(
        stats: RideStats,
        pauseState: PauseState,
        isGpsLost: Boolean,
        accuracyMeters: Float,
        isWaitingGps: Boolean
    ) {
        postNotification(NotificationInputs(stats, pauseState, isGpsLost, accuracyMeters, isWaitingGps))
    }

    private fun refreshNotification() {
        postNotification(lastNotificationInputs)
    }

    private fun postNotification(inputs: NotificationInputs) {
        if (serviceState == ServiceState.IDLE || serviceState == ServiceState.STOPPING) return
        lastNotificationInputs = inputs
        val notification = buildRideNotification(inputs)
        lastNotification = notification
        try {
            val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.notify(TrackingConstants.NOTIFICATION_ID, notification)
        } catch (_: Exception) {
        }
    }

    /**
     * Triggers non-blocking haptic and/or subtle audio alert when speed threshold is crossed.
     */
    private fun triggerSpeedAlertFeedback(style: SpeedAlertStyle) {
        if (style == SpeedAlertStyle.VISUAL_AND_HAPTIC || style == SpeedAlertStyle.ALL) {
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(250)
                }
            } catch (_: Exception) {}
        }

        if (style == SpeedAlertStyle.ALL) {
            voiceAnnouncer.announceSpeedWarning()
            try {
                if (toneGenerator == null) {
                    toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                }
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
            } catch (_: Exception) {}
        }
    }

    /**
     * Compute elevation gain and loss from stored points for the ride.
     */
    private suspend fun computeElevation(rideId: Long, usesBarometer: Boolean): ElevationCalculator.ElevationResult? =
        withContext(Dispatchers.IO) {
            val threshold = if (usesBarometer) {
                TrackingConstants.ELEVATION_MIN_CHANGE_BAROMETER_METERS
            } else {
                TrackingConstants.ELEVATION_MIN_CHANGE_GPS_METERS
            }
            val accumulator = ElevationCalculator.StreamingAccumulator(
                minimumChangeThreshold = threshold,
                smoothingWindow = TrackingConstants.ELEVATION_SMOOTHING_WINDOW
            )
            val pageSize = 1_000
            var offset = 0
            while (true) {
                val page = ridePointDao.getPointsForRidePaged(rideId, pageSize, offset)
                if (page.isEmpty()) break
                accumulator.addAll(
                    page.asSequence()
                        .filter { !it.isGap && it.altitudeMeters.isFinite() && it.altitudeMeters != 0.0 }
                        .map { it.altitudeMeters }
                        .asIterable()
                )
                offset += page.size
                if (page.size < pageSize) break
            }

            if (accumulator.sampleCount() < 2 || !accumulator.hasNonZeroElevation()) {
                return@withContext null
            }
            accumulator.finish()
        }

    override fun onDestroy() {
        val rideId = activeRideId
        val leftActiveRide = serviceState != ServiceState.IDLE && rideId > 0L
        serviceState = ServiceState.IDLE

        try {
            locationSource.stopLocationUpdates()
            barometerSource.stopListening()
            leanJob?.cancel()
            leanMonitor.publish(null)
        } catch (_: Exception) {
        }
        releaseTrackingWakeLock()
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
        }
        toneGenerator = null

        if (leftActiveRide) {
            // Destroyed mid-ride while the process lives (system stop, failed restart): the ride stays
            // ACTIVE in Room. Reset shared state so the UI and tile do not freeze on "Recording", and
            // offer recovery in-app and from a notification.
            Log.w(TAG, "onDestroy with active ride $rideId; ride left as ACTIVE for recovery")
            reportInterrupted(rideId)
        } else {
            val state = trackingRepository.sessionState.value
            if (state is TrackingSessionState.Tracking || state is TrackingSessionState.WaitingForGps) {
                trackingRepository.updateState(TrackingSessionState.Idle)
            }
        }
        serviceStatus.setLocationIssue(LocationIssue.NONE)
        // Deliberately no voiceAnnouncer.stop(): flushing here cut off the "ride completed" summary.

        // Cancel and join producers first, then close the channel and let the writer flush what was
        // buffered, then cancel everything else.
        commandChannel.close()
        val producers = listOfNotNull(
            locationJob, signalLossMonitorJob, settingsJob, barometerJob, guidanceJob, checkpointJob, wakeLockRefreshJob
        )
        val writer = batchWriterJob
        val channel = pointChannel
        cleanupScope.launch {
            try {
                producers.forEach { it.cancelAndJoin() }
                channel.close()
                if (writer != null) {
                    withTimeoutOrNull(3_000L) { writer.join() } ?: writer.cancel()
                }
            } finally {
                serviceScope.cancel()
                cleanupScope.cancel()
            }
        }
        super.onDestroy()
    }
}
