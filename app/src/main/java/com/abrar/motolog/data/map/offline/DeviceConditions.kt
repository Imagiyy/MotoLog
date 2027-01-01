package com.abrar.motolog.data.map.offline

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.net.ConnectivityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The phone facts offline map downloads depend on. */
interface DeviceConditions {
    /** True on mobile data or a hotspot that the phone treats as metered. */
    fun isOnMeteredNetwork(): Boolean

    /** The freshest position any location provider remembers, as (latitude, longitude). */
    fun lastKnownLocation(): Pair<Double, Double>?
}

@Singleton
class AndroidDeviceConditions @Inject constructor(
    @ApplicationContext private val context: Context
) : DeviceConditions {

    override fun isOnMeteredNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return try {
            cm.isActiveNetworkMetered
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    override fun lastKnownLocation(): Pair<Double, Double>? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return try {
            lm.getProviders(true)
                .mapNotNull { lm.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
                ?.let { it.latitude to it.longitude }
        } catch (_: SecurityException) {
            null
        }
    }
}
