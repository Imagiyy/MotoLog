package com.abrar.motolog.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.abrar.motolog.MainActivity
import com.abrar.motolog.R
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.DocumentDao
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.engine.DocumentExpiryCalculator
import com.abrar.motolog.shared.domain.model.DocumentType
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Daily check for documents nearing expiry. Notifies once per stage (30 days, 7 days, 1 day,
 * expiry day) and records the stage on the document so a stage is never repeated.
 */
@Singleton
class DocumentReminderManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val documentDao: DocumentDao,
    private val bikeDao: BikeDao,
    private val trackingRepository: TrackingRepository,
    private val settingsRepository: SettingsRepository
) {

    init {
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Document reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Reminds you before your licence, insurance, PUC or other papers expire."
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    suspend fun checkAndNotify(today: LocalDate = LocalDate.now()) {
        if (!settingsRepository.documentRemindersEnabled.first()) return
        // Never during a ride. A missed day is caught by the next check (see reminderDecision).
        val state = trackingRepository.sessionState.value
        if (state is TrackingSessionState.Tracking || state is TrackingSessionState.WaitingForGps) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val todayEpochDay = today.toEpochDay()
        for (doc in documentDao.getWithExpiryOnce()) {
            val expiry = doc.expiryDateEpochDay ?: continue
            val decision = DocumentExpiryCalculator.reminderDecision(expiry, todayEpochDay, doc.lastReminderStage)
            if (decision.newStage == doc.lastReminderStage) continue
            if (decision.notify) {
                val bikeName = doc.bikeId?.let { bikeDao.getBikeById(it)?.name }
                val label = DocumentType.fromName(doc.type).labelFor(doc.customName)
                val shown = show(
                    documentId = doc.id,
                    title = DocumentExpiryCalculator.reminderTitle(label, expiry, todayEpochDay),
                    text = DocumentExpiryCalculator.reminderText(bikeName, expiry, todayEpochDay)
                )
                if (!shown) continue
            }
            documentDao.updateReminderStage(doc.id, decision.newStage)
        }
    }

    private fun show(documentId: Long, title: String, text: String): Boolean {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAV_DOCUMENT_ID, documentId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (REQUEST_CODE_BASE + documentId % 10000).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context)
                .notify((NOTIFICATION_ID_BASE + documentId % 10000).toInt(), notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    companion object {
        const val CHANNEL_ID = "motolog_document_reminders"
        const val EXTRA_NAV_DOCUMENT_ID = "EXTRA_NAV_DOCUMENT_ID"
        private const val NOTIFICATION_ID_BASE = 30_000
        private const val REQUEST_CODE_BASE = 30_000
    }
}
