package com.abrar.motolog.service.autostart

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.abrar.motolog.data.settings.SettingsRepository
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Auto start: asks Android's motion detection (Google Play services activity recognition) to
 * tell [AutoStartReceiver] when the rider sets off on a vehicle. The registration survives until
 * a reboot or app update, so [sync] runs on app start and after boot.
 */
@Singleton
class AutoStartManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    /** Registers or removes the motion listener to match the setting and permissions. */
    suspend fun sync() {
        val wanted = settingsRepository.autoStartEnabled.first()
        try {
            if (wanted && hasMotionPermission(context)) register() else unregister()
        } catch (e: Exception) {
            // Play services missing or refused; auto start simply stays off.
            Log.w(TAG, "Could not update motion detection (wanted=$wanted)", e)
        }
    }

    @SuppressLint("MissingPermission") // checked in sync()
    private suspend fun register() {
        val transitions = listOf(DetectedActivity.IN_VEHICLE, DetectedActivity.ON_BICYCLE).map {
            ActivityTransition.Builder()
                .setActivityType(it)
                .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                .build()
        }
        ActivityRecognition.getClient(context)
            .requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent())
            .await()
        Log.i(TAG, "Motion detection on")
    }

    @SuppressLint("MissingPermission")
    private suspend fun unregister() {
        if (!hasMotionPermission(context)) return
        ActivityRecognition.getClient(context).removeActivityTransitionUpdates(pendingIntent()).await()
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(context, AutoStartReceiver::class.java).setAction(AutoStartReceiver.ACTION_TRANSITION)
        // Mutable: Play services adds the detected transitions to the intent.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }

    companion object {
        private const val TAG = "AutoStart"
        private const val REQUEST_CODE = 41

        /** The runtime permission motion detection needs (Android 10+). */
        val MOTION_PERMISSION: String? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Manifest.permission.ACTIVITY_RECOGNITION else null

        fun hasMotionPermission(context: Context): Boolean = MOTION_PERMISSION?.let {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        } ?: true

        /**
         * "Allow all the time" location. Only with it may a location recording start while the
         * app is in the background; without it auto start asks with a notification instead.
         */
        fun hasBackgroundLocation(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    }
}

private suspend fun <T> Task<T>.await(): T? = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        if (error != null) cont.resumeWithException(error) else cont.resume(task.result)
    }
}
