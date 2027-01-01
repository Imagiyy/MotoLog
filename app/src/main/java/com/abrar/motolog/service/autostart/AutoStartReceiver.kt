package com.abrar.motolog.service.autostart

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.service.RideNotificationManager
import com.abrar.motolog.service.TrackingService
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Motion detection says the rider set off. Start recording if Android allows it from the
 * background ("Allow all the time" location); otherwise show a one-tap "Start ride" prompt.
 * Also re-registers motion detection after a reboot or app update.
 */
@AndroidEntryPoint
class AutoStartReceiver : BroadcastReceiver() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var trackingRepository: TrackingRepository
    @Inject lateinit var rideNotificationManager: RideNotificationManager
    @Inject lateinit var autoStartManager: AutoStartManager

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> autoStartManager.sync()
                    ACTION_TRANSITION -> onTransition(context, intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Auto start failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun onTransition(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val events = ActivityTransitionResult.extractResult(intent)?.transitionEvents.orEmpty()
        val setOff = events.any {
            it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER &&
                it.activityType in setOf(DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE)
        }
        if (!setOff || !settingsRepository.autoStartEnabled.first()) return
        val state = trackingRepository.sessionState.value
        if (state !is TrackingSessionState.Idle && state !is TrackingSessionState.Stopped) return

        if (AutoStartManager.hasBackgroundLocation(context) && startRecording(context)) {
            Log.i(TAG, "Riding detected: recording started")
        } else {
            Log.i(TAG, "Riding detected: asking the rider")
            rideNotificationManager.showAutoStartPrompt()
        }
    }

    private fun startRecording(context: Context): Boolean = try {
        // Activity-transition broadcasts are exempt from Android's background start limits.
        ContextCompat.startForegroundService(
            context,
            Intent(context, TrackingService::class.java).setAction(TrackingService.ACTION_START)
        )
        true
    } catch (e: Exception) {
        Log.w(TAG, "Background start refused", e)
        false
    }

    companion object {
        private const val TAG = "AutoStart"
        const val ACTION_TRANSITION = "com.abrar.motolog.action.ACTIVITY_TRANSITION"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
