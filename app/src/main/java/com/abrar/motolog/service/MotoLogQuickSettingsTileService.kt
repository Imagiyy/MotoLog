package com.abrar.motolog.service

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import com.abrar.motolog.MainActivity
import com.abrar.motolog.R
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Pure presentation model for the Android Quick Settings tile.
 */
data class QuickSettingsTilePresentation(
    val state: Int,
    val label: String,
    val subtitle: String,
    val contentDescription: String,
    val action: QuickSettingsTileAction
)

enum class QuickSettingsTileAction {
    OPEN_APP,
    PAUSE_TRACKING,
    RESUME_TRACKING
}

/**
 * Maps the current [TrackingSessionState] and unit preference to Quick Settings tile state.
 * Extracted as a pure function for direct unit testing.
 */
fun resolveQuickSettingsTilePresentation(
    sessionState: TrackingSessionState,
    isMetric: Boolean
): QuickSettingsTilePresentation {
    return when (sessionState) {
        is TrackingSessionState.Idle,
        is TrackingSessionState.Stopped -> QuickSettingsTilePresentation(
            state = Tile.STATE_INACTIVE,
            label = "MotoLog",
            subtitle = "Tap to start ride",
            contentDescription = "MotoLog. Double tap to open app and start ride.",
            action = QuickSettingsTileAction.OPEN_APP
        )

        is TrackingSessionState.WaitingForGps -> {
            val accText = if (sessionState.accuracyMeters in 0.1f..9999f) {
                "Accuracy ${sessionState.accuracyMeters.toInt()} m"
            } else {
                "Acquiring GPS fix"
            }
            QuickSettingsTilePresentation(
                state = Tile.STATE_ACTIVE,
                label = "Waiting GPS",
                subtitle = accText,
                contentDescription = "Waiting for GPS signal. Tap to open MotoLog.",
                action = QuickSettingsTileAction.OPEN_APP
            )
        }

        is TrackingSessionState.Tracking -> {
            val distText = UnitConverter.formatDistanceWithUnit(
                sessionState.stats.totalDistanceMeters,
                isMetric
            )
            when (sessionState.pauseState) {
                PauseState.MANUALLY_PAUSED -> QuickSettingsTilePresentation(
                    state = Tile.STATE_INACTIVE,
                    label = "Ride Paused",
                    subtitle = "Tap to resume · $distText",
                    contentDescription = "Ride paused at $distText. Tap to resume.",
                    action = QuickSettingsTileAction.RESUME_TRACKING
                )

                PauseState.AUTO_PAUSED -> QuickSettingsTilePresentation(
                    state = Tile.STATE_ACTIVE,
                    label = "Auto-Paused",
                    subtitle = "Tap to pause · $distText",
                    contentDescription = "Ride auto-paused at $distText. Tap to pause manually.",
                    action = QuickSettingsTileAction.PAUSE_TRACKING
                )

                PauseState.RECORDING -> {
                    val speedOrSignal = if (sessionState.isGpsLost) {
                        "GPS lost"
                    } else {
                        UnitConverter.formatSpeedWithUnit(
                            sessionState.stats.currentSpeedKmh,
                            isMetric
                        )
                    }
                    QuickSettingsTilePresentation(
                        state = Tile.STATE_ACTIVE,
                        label = if (sessionState.isGpsLost) "GPS Lost" else "Recording",
                        subtitle = "$speedOrSignal · $distText",
                        contentDescription = "Ride active, $speedOrSignal, $distText. Tap to pause.",
                        action = QuickSettingsTileAction.PAUSE_TRACKING
                    )
                }
            }
        }
    }
}

/**
 * Android Quick Settings tile providing glanceable ride status and one-tap Pause/Resume
 * while riding, or launching MotoLog when idle so foreground-location permissions stay
 * strictly Play-Store-compliant (`whileInUse` with visible activity start).
 */
@AndroidEntryPoint
class MotoLogQuickSettingsTileService : TileService() {

    @Inject
    lateinit var trackingRepository: TrackingRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listenJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        if (!::trackingRepository.isInitialized || !::settingsRepository.isInitialized) return
        listenJob = serviceScope.launch {
            combine(
                trackingRepository.sessionState,
                settingsRepository.useMetricUnits
            ) { sessionState, isMetric ->
                resolveQuickSettingsTilePresentation(sessionState, isMetric)
            }.collect { presentation ->
                applyPresentation(presentation)
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listenJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (!::trackingRepository.isInitialized) {
            openMainActivity()
            return
        }
        val presentation = resolveQuickSettingsTilePresentation(
            sessionState = trackingRepository.sessionState.value,
            isMetric = true
        )
        when (presentation.action) {
            QuickSettingsTileAction.OPEN_APP -> openMainActivity()
            QuickSettingsTileAction.PAUSE_TRACKING -> trackingRepository.pauseTracking()
            QuickSettingsTileAction.RESUME_TRACKING -> trackingRepository.resumeTracking()
        }
    }

    private fun applyPresentation(presentation: QuickSettingsTilePresentation) {
        val tile = qsTile ?: return
        tile.state = presentation.state
        tile.label = presentation.label
        tile.contentDescription = presentation.contentDescription
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notification)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = presentation.subtitle
        }
        tile.updateTile()
    }

    private fun openMainActivity() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val wrapper = PendingIntentActivityWrapper(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT,
            false
        )
        TileServiceCompat.startActivityAndCollapse(this, wrapper)
    }
}

