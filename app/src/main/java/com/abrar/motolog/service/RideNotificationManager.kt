package com.abrar.motolog.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.abrar.motolog.MainActivity
import com.abrar.motolog.R
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages notification channel creation and ongoing notifications for the TrackingService.
 *
 * Configured with:
 * - Low importance channel (no sound/vibration churn)
 * - Persistent notification with live speed, distance, and moving time
 * - Quick Pause/Resume lock-screen action
 * - Safe Stop action opening the in-app 2-second Hold-to-Stop screen
 */
@Singleton
class RideNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                TrackingConstants.NOTIFICATION_CHANNEL_ID,
                "Ride Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live motorcycle ride tracking stats and controls"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun buildNotification(
        stats: RideStats,
        isPaused: Boolean = false,
        accuracyMeters: Float = 0f,
        isWaitingGps: Boolean = false,
        pauseState: PauseState = if (isPaused) PauseState.MANUALLY_PAUSED else PauseState.RECORDING,
        isGpsLost: Boolean = false,
        isMetric: Boolean = true,
        destinationName: String? = null,
        remainingDistanceMeters: Double? = null,
        nextInstructionText: String? = null,
        locationIssueText: String? = null
    ): Notification {
        // Content Intent: Open MainActivity
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val effectivelyPaused = isPaused || pauseState.isPaused
        val isManuallyPaused = pauseState == PauseState.MANUALLY_PAUSED || isPaused

        // Pause/Resume Intent
        val pauseResumeAction = if (isManuallyPaused) {
            val resumeIntent = Intent(context, TrackingService::class.java).apply {
                action = TrackingService.ACTION_RESUME
            }
            val resumePendingIntent = PendingIntent.getService(
                context,
                1,
                resumeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_media_play,
                "Resume",
                resumePendingIntent
            ).build()
        } else {
            val pauseIntent = Intent(context, TrackingService::class.java).apply {
                action = TrackingService.ACTION_PAUSE
            }
            val pausePendingIntent = PendingIntent.getService(
                context,
                2,
                pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_media_pause,
                "Pause",
                pausePendingIntent
            ).build()
        }

        // Stop Intent: Opens MainActivity so rider can perform the 2-second Hold-to-Stop gesture
        val stopAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("EXTRA_REQUEST_STOP", true)
        }
        val stopPendingIntent = PendingIntent.getActivity(
            context,
            3,
            stopAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop (In-App)",
            stopPendingIntent
        ).build()

        val title = when {
            locationIssueText != null && !isWaitingGps -> "MotoLog: Location problem"
            locationIssueText != null -> "MotoLog: Location is off"
            destinationName != null -> "To $destinationName"
            isWaitingGps -> "MotoLog: Waiting for GPS"
            isGpsLost -> "MotoLog: GPS Signal Lost"
            pauseState == PauseState.AUTO_PAUSED -> "MotoLog: AUTO-PAUSED"
            isManuallyPaused -> "MotoLog: PAUSED"
            else -> "MotoLog: Recording Ride"
        }

        val totalSec = stats.movingTimeMs / 1000
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        val hrs = totalSec / 3600
        val timeStr = if (hrs > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }

        val distStr = com.abrar.motolog.shared.domain.engine.UnitConverter.formatDistanceWithUnit(stats.totalDistanceMeters, isMetric)
        val speedStr = com.abrar.motolog.shared.domain.engine.UnitConverter.formatSpeedWithUnit(stats.currentSpeedKmh, isMetric)

        val contentText = when {
            locationIssueText != null -> locationIssueText
            destinationName != null && !nextInstructionText.isNullOrBlank() -> {
                val remDistStr = remainingDistanceMeters?.let {
                    com.abrar.motolog.shared.domain.engine.UnitConverter.formatDistanceWithUnit(it, isMetric)
                } ?: "--"
                "$nextInstructionText • Rem: $remDistStr"
            }
            isWaitingGps -> {
                val acc = if (accuracyMeters < Float.MAX_VALUE) "${accuracyMeters.toInt()}m" else "--"
                "Waiting for precise fix (current accuracy: ±$acc)"
            }
            isGpsLost -> {
                "Searching for satellites... (Stats preserved)"
            }
            pauseState == PauseState.AUTO_PAUSED -> {
                "Auto-paused • Dist: $distStr  •  Time: $timeStr"
            }
            else -> {
                "Speed: $speedStr  •  Dist: $distStr  •  Time: $timeStr"
            }
        }

        val builder = NotificationCompat.Builder(context, TrackingConstants.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            // Public: speed/distance/turn text is not sensitive, and PRIVATE hides the Pause/Stop
            // actions on secure lockscreens, which is exactly where gloved riders need them.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (!isWaitingGps) {
            builder.addAction(pauseResumeAction)
            builder.addAction(stopAction)
        }

        return builder.build()
    }

    /**
     * Shown when the service died mid-ride and could not restart itself (OEM kill, background
     * foreground-service restrictions). Opens the app, where the recovery prompt offers to continue,
     * save, or discard the ride.
     */
    fun showRideInterrupted(rideId: Long) {
        ensureAlertChannel()
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_INTERRUPTED_RIDE_ID, rideId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            4,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Ride interrupted")
            .setContentText("Recording stopped unexpectedly. Tap to resume or save your ride.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Your phone stopped MotoLog in the background. Tap to resume or save your ride. " +
                        "Allowing MotoLog to run unrestricted in battery settings prevents this."
                )
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        try {
            notificationManager.notify(INTERRUPTED_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS revoked; the in-app recovery prompt still appears on next launch.
        }
    }

    /** After auto stop: the bike stood still long enough that the ride was saved on its own. */
    fun showRideAutoSaved(rideId: Long, distanceMeters: Double, isMetric: Boolean) {
        ensureAlertChannel()
        val distance = if (isMetric) {
            String.format(java.util.Locale.US, "%.1f km", distanceMeters / 1000.0)
        } else {
            String.format(java.util.Locale.US, "%.1f mi", distanceMeters / 1609.344)
        }
        val openApp = PendingIntent.getActivity(
            context,
            5,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Ride saved")
            .setContentText("$distance. You stopped moving, so the ride was saved automatically.")
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            notificationManager.notify(AUTO_SAVED_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    /**
     * Auto start without "Allow all the time" location: Android will not let a location
     * recording start from the background, so ask the rider with a one-tap Start.
     */
    fun showAutoStartPrompt() {
        ensureAlertChannel()
        val start = PendingIntent.getActivity(
            context,
            6,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_START_RIDE, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Riding? Start recording")
            .setContentText("Looks like you set off. Tap to start recording this ride.")
            .setContentIntent(start)
            .addAction(0, "Start ride", start)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            notificationManager.notify(AUTO_START_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelAutoStartPrompt() {
        notificationManager.cancel(AUTO_START_NOTIFICATION_ID)
    }

    fun cancelRideInterrupted() {
        notificationManager.cancel(INTERRUPTED_NOTIFICATION_ID)
    }

    private fun ensureAlertChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (notificationManager.getNotificationChannel(ALERT_CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Ride Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when ride recording is interrupted"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ALERT_CHANNEL_ID = "motolog_ride_alerts_channel"
        const val INTERRUPTED_NOTIFICATION_ID = 1002
        const val EXTRA_INTERRUPTED_RIDE_ID = "EXTRA_INTERRUPTED_RIDE_ID"
        const val AUTO_SAVED_NOTIFICATION_ID = 1003
        const val AUTO_START_NOTIFICATION_ID = 1004
        /** MainActivity starts a ride when opened with this extra (auto start prompt). */
        const val EXTRA_START_RIDE = "EXTRA_START_RIDE"
    }
}
