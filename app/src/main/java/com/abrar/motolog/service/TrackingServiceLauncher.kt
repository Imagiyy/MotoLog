package com.abrar.motolog.service

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends the service commands that TrackingRepository does not cover (continuing an interrupted ride).
 */
@Singleton
class TrackingServiceLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val serviceStatus: TrackingServiceStatus
) {
    /**
     * Continue [rideId] in place. Must be called while the app is in the foreground (from the recovery
     * prompt), because a location foreground service cannot be started from the background.
     * @return false if Android refused to start the service.
     */
    fun continueRide(rideId: Long): Boolean {
        val intent = Intent(context, TrackingService::class.java).apply {
            action = TrackingService.ACTION_CONTINUE_RIDE
            putExtra(TrackingService.EXTRA_RIDE_ID, rideId)
        }
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            // IllegalStateException / ForegroundServiceStartNotAllowedException when not in the foreground.
            Log.e("TrackingServiceLauncher", "Could not continue ride $rideId", e)
            serviceStatus.reportError("Couldn't resume the ride. Open MotoLog and try again.")
            false
        }
    }
}
