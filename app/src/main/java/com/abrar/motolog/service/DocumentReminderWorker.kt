package com.abrar.motolog.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Daily WorkManager job for document expiry reminders, a sibling of [MaintenanceCheckWorker].
 * No battery constraint: an expiry-day reminder should not wait for a charge.
 */
class DocumentReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface DocumentReminderEntryPoint {
        fun documentReminderManager(): DocumentReminderManager
    }

    override suspend fun doWork(): Result {
        return try {
            EntryPointAccessors.fromApplication(applicationContext, DocumentReminderEntryPoint::class.java)
                .documentReminderManager()
                .checkAndNotify()
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "motolog_daily_document_reminders"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DocumentReminderWorker>(24, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
