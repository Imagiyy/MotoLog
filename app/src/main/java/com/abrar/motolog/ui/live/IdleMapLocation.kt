package com.abrar.motolog.ui.live

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** Rider position for the map before a ride is recording (nothing is stored). */
data class IdleMapFix(val latitude: Double, val longitude: Double, val bearingDegrees: Double?, val speedKmh: Double)

/**
 * Light location feed for the live map while no ride is recording, so the map opens on the rider and
 * Re-centre has somewhere to go. Uses its own Fused client callback (never the ride's location
 * source, whose stop would end a recording) and only while [enabled] and permission is granted.
 */
@SuppressLint("MissingPermission")
@Composable
fun rememberIdleMapFix(enabled: Boolean): IdleMapFix? {
    val context = LocalContext.current
    var fix by remember { mutableStateOf<IdleMapFix?>(null) }
    DisposableEffect(enabled) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!enabled || !granted) return@DisposableEffect onDispose { }
        val client = LocationServices.getFusedLocationProviderClient(context)
        fun accept(location: android.location.Location?) {
            if (location == null) return
            fix = IdleMapFix(
                latitude = location.latitude,
                longitude = location.longitude,
                bearingDegrees = if (location.hasBearing()) location.bearing.toDouble() else null,
                speedKmh = if (location.hasSpeed()) location.speed * 3.6 else 0.0
            )
        }
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) = accept(result.lastLocation)
        }
        try {
            client.lastLocation.addOnSuccessListener { if (fix == null) accept(it) }
            client.requestLocationUpdates(
                LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L).build(),
                callback,
                Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
        }
        onDispose { client.removeLocationUpdates(callback) }
    }
    return if (enabled) fix else null
}
