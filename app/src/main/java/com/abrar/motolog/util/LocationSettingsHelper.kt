package com.abrar.motolog.util

import android.app.PendingIntent
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.location.LocationManagerCompat
import com.abrar.motolog.service.LocationIssue
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Result of checking whether the device location settings allow a GPS ride.
 */
sealed interface LocationSettingsCheck {
    data object Satisfied : LocationSettingsCheck

    /**
     * Settings are off but Play services can fix them with a system dialog. Launch [resolution] with
     * `ActivityResultContracts.StartIntentSenderForResult` (IntentSenderRequest.Builder(resolution)).
     */
    data class Resolvable(val resolution: PendingIntent) : LocationSettingsCheck

    /** Settings are off and cannot be resolved in-app; send the rider to system location settings. */
    data class Unavailable(val issue: LocationIssue) : LocationSettingsCheck
}

/**
 * Pure classification of the platform location state into a [LocationIssue].
 *
 * [locationPowerSaveMode] uses the PowerManager.LOCATION_MODE_* values (API 28+), only meaningful while
 * [isPowerSaveMode] is true.
 */
fun evaluateLocationIssue(
    isLocationEnabled: Boolean,
    isGpsProviderEnabled: Boolean,
    isPowerSaveMode: Boolean,
    locationPowerSaveMode: Int
): LocationIssue {
    if (!isLocationEnabled || !isGpsProviderEnabled) return LocationIssue.LOCATION_DISABLED
    if (!isPowerSaveMode) return LocationIssue.NONE
    return when (locationPowerSaveMode) {
        LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF,
        LOCATION_MODE_ALL_DISABLED_WHEN_SCREEN_OFF -> LocationIssue.BATTERY_SAVER_GPS_OFF
        LOCATION_MODE_FOREGROUND_ONLY,
        LOCATION_MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF -> LocationIssue.BATTERY_SAVER_THROTTLED
        else -> LocationIssue.NONE
    }
}

// Mirrors of PowerManager.LOCATION_MODE_* (API 28) so the pure function compiles and tests on any API.
internal const val LOCATION_MODE_NO_CHANGE = 0
internal const val LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF = 1
internal const val LOCATION_MODE_ALL_DISABLED_WHEN_SCREEN_OFF = 2
internal const val LOCATION_MODE_FOREGROUND_ONLY = 3
internal const val LOCATION_MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF = 4

/**
 * Reads location availability from the platform, and runs the Play services settings check that the
 * Live screen uses before starting a ride.
 */
@Singleton
class LocationSettingsHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val locationManager: LocationManager? by lazy {
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }
    private val powerManager: PowerManager? by lazy {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    fun isLocationEnabled(): Boolean {
        val lm = locationManager ?: return false
        return try {
            LocationManagerCompat.isLocationEnabled(lm)
        } catch (_: Exception) {
            true
        }
    }

    /** Current issue, read synchronously (cheap enough to poll every few seconds). */
    fun currentIssue(): LocationIssue {
        val lm = locationManager
        val enabled = isLocationEnabled()
        val gpsEnabled = try {
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) ?: enabled
        } catch (_: Exception) {
            enabled
        }
        val pm = powerManager
        val powerSave = try { pm?.isPowerSaveMode == true } catch (_: Exception) { false }
        val mode = if (powerSave && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try { pm?.locationPowerSaveMode ?: LOCATION_MODE_NO_CHANGE } catch (_: Exception) { LOCATION_MODE_NO_CHANGE }
        } else {
            LOCATION_MODE_NO_CHANGE
        }
        return evaluateLocationIssue(enabled, gpsEnabled, powerSave, mode)
    }

    /**
     * Asks Play services whether high-accuracy location is usable. Falls back to the platform switch
     * when Play services is missing or the check fails for another reason.
     */
    suspend fun checkLocationSettings(): LocationSettingsCheck {
        val request = LocationSettingsRequest.Builder()
            .addLocationRequest(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L).build()
            )
            .setAlwaysShow(true)
            .build()
        val playResult: LocationSettingsCheck? = try {
            suspendCancellableCoroutine { cont ->
                LocationServices.getSettingsClient(context)
                    .checkLocationSettings(request)
                    .addOnCompleteListener { task ->
                        val result: LocationSettingsCheck? = if (task.isSuccessful) {
                            LocationSettingsCheck.Satisfied
                        } else {
                            (task.exception as? ResolvableApiException)?.let {
                                LocationSettingsCheck.Resolvable(it.resolution)
                            }
                        }
                        if (cont.isActive) cont.resume(result)
                    }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (playResult != null) {
            // Play services can report success while Battery Saver still turns GPS off with the screen.
            if (playResult is LocationSettingsCheck.Satisfied) {
                val issue = currentIssue()
                if (issue.isBlocking) return LocationSettingsCheck.Unavailable(issue)
            }
            return playResult
        }
        val issue = currentIssue()
        return if (issue.isBlocking) LocationSettingsCheck.Unavailable(issue) else LocationSettingsCheck.Satisfied
    }
}
