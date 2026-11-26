package com.abrar.motolog.data.location

import android.annotation.SuppressLint
import android.os.Looper
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.location.LocationSource
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fused Location Provider implementation of [LocationSource].
 *
 * Configured with:
 * - Update interval: 1s
 * - Fastest interval: 1s
 * - Priority: High Accuracy (GPS)
 *
 * Removes location updates immediately upon cancellation or explicit stop
 * to release hardware GPS resources.
 */
@Singleton
class FusedLocationSource @Inject constructor(
    private val fusedLocationClient: FusedLocationProviderClient
) : LocationSource {

    private val activeCallback = AtomicReference<LocationCallback?>(null)
    private val _isLocationAvailable = kotlinx.coroutines.flow.MutableStateFlow(true)

    override fun getLocationAvailability(): Flow<Boolean> = _isLocationAvailable

    @SuppressLint("MissingPermission")
    override fun getLocationUpdates(trackingMode: com.abrar.motolog.shared.domain.model.TrackingMode): Flow<LocationPoint> = callbackFlow {
        val (intervalMs, fastestMs) = when (trackingMode) {
            com.abrar.motolog.shared.domain.model.TrackingMode.HIGH_ACCURACY ->
                TrackingConstants.LOCATION_UPDATE_INTERVAL_MS to TrackingConstants.LOCATION_FASTEST_INTERVAL_MS
            com.abrar.motolog.shared.domain.model.TrackingMode.BATTERY_SAVER ->
                TrackingConstants.BATTERY_SAVER_UPDATE_INTERVAL_MS to TrackingConstants.BATTERY_SAVER_FASTEST_INTERVAL_MS
        }

        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            intervalMs
        ).apply {
            setMinUpdateIntervalMillis(fastestMs)
            setWaitForAccurateLocation(false)
        }.build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                _isLocationAvailable.value = true
                for (location in result.locations) {
                    val lat = location.latitude
                    val lon = location.longitude
                    if (!lat.isFinite() || lat !in -90.0..90.0 ||
                        !lon.isFinite() || lon !in -180.0..180.0) {
                        continue
                    }

                    val isMock = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        location.isMock
                    } else {
                        @Suppress("DEPRECATION")
                        location.isFromMockProvider
                    }
                    val isEmulator = android.os.Build.HARDWARE.contains("goldfish") ||
                            android.os.Build.HARDWARE.contains("ranchu") ||
                            android.os.Build.PRODUCT.contains("sdk") ||
                            android.os.Build.FINGERPRINT.contains("generic")

                    val speedMps = if (location.hasSpeed() && !location.speed.isNaN() && !location.speed.isInfinite() && location.speed >= 0f) {
                        if (location.speed <= 0.05f && (isMock || isEmulator)) null else location.speed
                    } else null

                    val accuracyMeters = if (location.hasAccuracy() && !location.accuracy.isNaN() && !location.accuracy.isInfinite() && location.accuracy > 0f) {
                        location.accuracy
                    } else if (isMock || isEmulator) {
                        5.0f
                    } else Float.MAX_VALUE

                    val altitudeMeters = if (location.hasAltitude() && !location.altitude.isNaN() && !location.altitude.isInfinite()) {
                        location.altitude
                    } else null

                    val point = LocationPoint(
                        latitude = lat,
                        longitude = lon,
                        speedMps = speedMps,
                        accuracyMeters = accuracyMeters,
                        timestamp = if (location.time > 0L) location.time else System.currentTimeMillis(),
                        altitudeMeters = altitudeMeters,
                        elapsedTimestampMs = location.elapsedRealtimeNanos / 1_000_000L,
                        bearingDegrees = if (location.hasBearing() && !location.bearing.isNaN() && !location.bearing.isInfinite()) location.bearing else null
                    )
                    trySend(point)
                }
            }

            override fun onLocationAvailability(availability: com.google.android.gms.location.LocationAvailability) {
                _isLocationAvailable.value = availability.isLocationAvailable
            }
        }

        activeCallback.getAndSet(callback)?.let { previous ->
            fusedLocationClient.removeLocationUpdates(previous)
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest,
            callback,
            Looper.getMainLooper()
        ).addOnFailureListener { exception ->
            close(exception)
        }

        awaitClose {
            if (activeCallback.compareAndSet(callback, null)) {
                fusedLocationClient.removeLocationUpdates(callback)
            }
        }
    }

    override fun stopLocationUpdates() {
        val callback = activeCallback.getAndSet(null)
        if (callback != null) {
            fusedLocationClient.removeLocationUpdates(callback)
        }
    }

    @SuppressLint("MissingPermission")
    override fun updateSamplingRate(intervalMs: Long, fastestIntervalMs: Long) {
        val callback = activeCallback.get() ?: return
        try {
            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY,
                intervalMs
            ).apply {
                setMinUpdateIntervalMillis(fastestIntervalMs)
                setWaitForAccurateLocation(false)
            }.build()

            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                callback,
                Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }
}
