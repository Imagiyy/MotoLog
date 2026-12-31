package com.abrar.motolog.data.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.location.LocationSource
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.TrackingMode
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import android.util.Log
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [LocationSource] backed by Google Play Services [FusedLocationProviderClient]
 * with a direct [LocationManager.GPS_PROVIDER] watchdog fallback when Play Services
 * stalls or fails in open air.
 *
 * Removes all location callbacks immediately upon cancellation or explicit stop
 * to release hardware GNSS resources.
 */
@Singleton
class FusedLocationSource internal constructor(
    private val fusedLocationClient: FusedLocationProviderClient,
    private val locationManager: LocationManager? = null
) : LocationSource {

    @Inject
    constructor(
        fusedLocationClient: FusedLocationProviderClient,
        @ApplicationContext context: Context
    ) : this(
        fusedLocationClient = fusedLocationClient,
        locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    )

    private val activeCallback = AtomicReference<LocationCallback?>(null)
    private val activeGpsListener = AtomicReference<LocationListener?>(null)
    private val _isLocationAvailable = MutableStateFlow(true)
    private val currentIntervalMs = AtomicLong(TrackingConstants.LOCATION_UPDATE_INTERVAL_MS)
    private val lastFusedGoodFixElapsedMs = AtomicLong(0L)
    private val lastBackupEmitElapsedMs = AtomicLong(0L)
    private val lastEmittedElapsedMs = AtomicLong(0L)
    private val fusedFailed = AtomicBoolean(false)

    private fun currentStallThresholdMs(): Long = maxOf(
        currentIntervalMs.get() * FUSED_STALL_FALLBACK_MULTIPLIER,
        MIN_FUSED_STALL_THRESHOLD_MS
    )

    override fun getLocationAvailability(): Flow<Boolean> = _isLocationAvailable

    @SuppressLint("MissingPermission")
    override fun getLocationUpdates(trackingMode: TrackingMode): Flow<LocationPoint> = callbackFlow {
        val (intervalMs, fastestMs) = when (trackingMode) {
            TrackingMode.HIGH_ACCURACY ->
                TrackingConstants.LOCATION_UPDATE_INTERVAL_MS to TrackingConstants.LOCATION_FASTEST_INTERVAL_MS
            TrackingMode.BATTERY_SAVER ->
                TrackingConstants.BATTERY_SAVER_UPDATE_INTERVAL_MS to TrackingConstants.BATTERY_SAVER_FASTEST_INTERVAL_MS
        }

        val startElapsedMs = SystemClock.elapsedRealtime()
        currentIntervalMs.set(intervalMs)
        lastFusedGoodFixElapsedMs.set(0L)
        lastBackupEmitElapsedMs.set(0L)
        lastEmittedElapsedMs.set(0L)
        fusedFailed.set(false)
        _isLocationAvailable.value = true

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                _isLocationAvailable.value = true
                val nowElapsed = SystemClock.elapsedRealtime()
                val stallThresholdMs = currentStallThresholdMs()
                for (location in result.locations) {
                    val point = toLocationPoint(location) ?: continue
                    val elapsedMs = point.elapsedTimestampMs ?: 0L
                    if (point.accuracyMeters <= TrackingConstants.MIN_GPS_ACCURACY_METERS) {
                        lastFusedGoodFixElapsedMs.set(nowElapsed)
                    } else {
                        val lastBackup = lastBackupEmitElapsedMs.get()
                        if (lastBackup > 0L && nowElapsed - lastBackup < stallThresholdMs) {
                            // Let hardware GNSS backup keep feeding accurate fixes until Fused recovers.
                            continue
                        }
                    }
                    if (tryAdvanceEmittedElapsed(elapsedMs)) {
                        sendOrCount(point)
                    }
                }
            }

            override fun onLocationAvailability(availability: LocationAvailability) {
                _isLocationAvailable.value = availability.isLocationAvailable
            }
        }

        val gpsBackupListener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val lastFused = lastFusedGoodFixElapsedMs.get()
                val referenceElapsed = if (lastFused > 0L) lastFused else startElapsedMs
                val stallThresholdMs = currentStallThresholdMs()
                if (!fusedFailed.get() && nowElapsed - referenceElapsed < stallThresholdMs) {
                    return
                }
                val point = toLocationPoint(location) ?: return
                val elapsedMs = point.elapsedTimestampMs ?: 0L
                if (point.accuracyMeters <= TrackingConstants.MIN_GPS_ACCURACY_METERS ||
                    fusedFailed.get() ||
                    lastFused == 0L
                ) {
                    if (tryAdvanceEmittedElapsed(elapsedMs)) {
                        lastBackupEmitElapsedMs.set(nowElapsed)
                        _isLocationAvailable.value = true
                        sendOrCount(point)
                    }
                }
            }

            @Deprecated("Deprecated in Android framework")
            @Suppress("DEPRECATION")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

            override fun onProviderEnabled(provider: String) {}

            override fun onProviderDisabled(provider: String) {}
        }

        val gpsBackupRegistered = registerGpsBackup(gpsBackupListener, intervalMs)

        activeCallback.getAndSet(callback)?.let { previous ->
            fusedLocationClient.removeLocationUpdates(previous)
        }

        fusedLocationClient.requestLocationUpdates(
            buildLocationRequest(intervalMs, fastestMs),
            callback,
            Looper.getMainLooper()
        ).addOnFailureListener { exception ->
            fusedFailed.set(true)
            if (!gpsBackupRegistered) {
                close(exception)
            }
        }

        awaitClose {
            if (activeCallback.compareAndSet(callback, null)) {
                fusedLocationClient.removeLocationUpdates(callback)
            }
            if (activeGpsListener.compareAndSet(gpsBackupListener, null)) {
                locationManager?.removeUpdates(gpsBackupListener)
            }
        }
    }
        // Unlimited buffer: callbackFlow's default 64-slot buffer silently dropped fixes (trySend fails)
        // whenever the collector was suspended for a while, and a run of dropped fixes becomes a >10 s gap.
        // At 1 Hz the buffer only grows while the collector is stalled, so memory stays bounded in practice.
        .buffer(Channel.UNLIMITED)

    /** Count of fixes that could not be delivered to the collector (should stay 0). */
    val droppedFixCount: Long get() = droppedFixes.get()
    private val droppedFixes = AtomicLong(0L)

    private fun kotlinx.coroutines.channels.ProducerScope<LocationPoint>.sendOrCount(point: LocationPoint) {
        val result = trySend(point)
        if (result.isFailure && !result.isClosed) {
            val dropped = droppedFixes.incrementAndGet()
            Log.w("FusedLocationSource", "Location fix dropped before reaching the tracker (total $dropped)")
        }
    }

    override fun stopLocationUpdates() {
        activeCallback.getAndSet(null)?.let { callback ->
            fusedLocationClient.removeLocationUpdates(callback)
        }
        activeGpsListener.getAndSet(null)?.let { listener ->
            locationManager?.removeUpdates(listener)
        }
    }

    @SuppressLint("MissingPermission")
    override fun updateSamplingRate(intervalMs: Long, fastestIntervalMs: Long) {
        currentIntervalMs.set(intervalMs)
        val callback = activeCallback.get() ?: return
        try {
            fusedLocationClient.requestLocationUpdates(
                buildLocationRequest(intervalMs, fastestIntervalMs),
                callback,
                Looper.getMainLooper()
            )
            activeGpsListener.get()?.let { listener ->
                registerGpsBackup(listener, intervalMs)
            }
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }

    private fun buildLocationRequest(intervalMs: Long, fastestMs: Long): LocationRequest {
        return LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(fastestMs)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(0L)
            .setWaitForAccurateLocation(false)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun registerGpsBackup(listener: LocationListener, intervalMs: Long): Boolean {
        val manager = locationManager ?: return false
        return try {
            if (!manager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                return false
            }
            val previous = activeGpsListener.getAndSet(listener)
            if (previous != null && previous !== listener) {
                manager.removeUpdates(previous)
            }
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                intervalMs,
                0f,
                listener,
                Looper.getMainLooper()
            )
            true
        } catch (_: SecurityException) {
            activeGpsListener.compareAndSet(listener, null)
            false
        } catch (_: Exception) {
            activeGpsListener.compareAndSet(listener, null)
            false
        }
    }

    private fun tryAdvanceEmittedElapsed(elapsedMs: Long): Boolean {
        if (elapsedMs <= 0L) return true
        while (true) {
            val prev = lastEmittedElapsedMs.get()
            if (elapsedMs <= prev) return false
            if (lastEmittedElapsedMs.compareAndSet(prev, elapsedMs)) return true
        }
    }

    private fun toLocationPoint(location: Location): LocationPoint? {
        val lat = location.latitude
        val lon = location.longitude
        if (!lat.isFinite() || lat !in -90.0..90.0 ||
            !lon.isFinite() || lon !in -180.0..180.0
        ) {
            return null
        }

        val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            @Suppress("DEPRECATION")
            location.isFromMockProvider
        }
        val isEmulator = Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu") ||
            Build.PRODUCT.contains("sdk") ||
            Build.FINGERPRINT.contains("generic")

        val speedMps = if (location.hasSpeed() && location.speed.isFinite() && location.speed >= 0f) {
            if (location.speed <= 0.05f && (isMock || isEmulator)) null else location.speed
        } else {
            null
        }

        val speedAccuracyMps = if (
            location.hasSpeedAccuracy() &&
            location.speedAccuracyMetersPerSecond.isFinite() &&
            location.speedAccuracyMetersPerSecond >= 0f
        ) {
            location.speedAccuracyMetersPerSecond
        } else {
            null
        }

        val accuracyMeters = if (location.hasAccuracy() && location.accuracy.isFinite() && location.accuracy > 0f) {
            location.accuracy
        } else if (isMock || isEmulator) {
            5.0f
        } else {
            Float.MAX_VALUE
        }

        val altitudeMeters = if (location.hasAltitude() && location.altitude.isFinite()) {
            location.altitude
        } else {
            null
        }

        val bearingDegrees = if (location.hasBearing() && location.bearing.isFinite()) {
            location.bearing
        } else {
            null
        }

        return LocationPoint(
            latitude = lat,
            longitude = lon,
            speedMps = speedMps,
            accuracyMeters = accuracyMeters,
            timestamp = if (location.time > 0L) location.time else System.currentTimeMillis(),
            altitudeMeters = altitudeMeters,
            elapsedTimestampMs = location.elapsedRealtimeNanos / 1_000_000L,
            bearingDegrees = bearingDegrees,
            speedAccuracyMps = speedAccuracyMps
        )
    }

    private companion object {
        const val FUSED_STALL_FALLBACK_MULTIPLIER = 3L
        const val MIN_FUSED_STALL_THRESHOLD_MS = 3_500L
    }
}
