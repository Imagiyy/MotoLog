package com.abrar.motolog

import android.app.Application
import android.util.Log
import com.abrar.motolog.data.io.BackupManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * MotoLog Application class.
 * Annotated with @HiltAndroidApp to trigger Hilt's code generation
 * and serve as the application-level dependency container.
 */
@HiltAndroidApp
class MotoLogApp : Application() {
    @Inject lateinit var backupManager: BackupManager
    @Inject lateinit var settingsRepository: com.abrar.motolog.data.settings.SettingsRepository
    @Inject lateinit var autoStartManager: com.abrar.motolog.service.autostart.AutoStartManager
    @Inject lateinit var widgetUpdater: com.abrar.motolog.widget.WidgetUpdater
    @Inject lateinit var offlineMapStore: com.abrar.motolog.data.map.offline.OfflineMapStore

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _isStartupReady = MutableStateFlow(false)
    val isStartupReady: StateFlow<Boolean> = _isStartupReady.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        // Before any map exists: one shared map database that also holds downloaded areas.
        val mapRuntimeConfigured = com.abrar.motolog.data.map.offline.OfflineMapRuntime.configure(this)
        appScope.launch {
            try {
                if (mapRuntimeConfigured) com.abrar.motolog.data.map.offline.OfflineMapRuntime.removeOldCache(this@MotoLogApp)
                // Picks up map downloads that were cut short when the app last closed.
                if (com.abrar.motolog.data.map.offline.OfflineMapRuntime.hasAreas()) offlineMapStore.start()
            } catch (e: Exception) {
                Log.e("MotoLogApp", "Could not check offline maps", e)
            }
        }
        // Keeps the home-screen widget in step with the ride; idle when no widget is placed.
        widgetUpdater.start(appScope)
        appScope.launch {
            try {
                try {
                    com.abrar.motolog.service.MaintenanceCheckWorker.schedule(this@MotoLogApp)
                } catch (e: Exception) {
                    Log.e("MotoLogApp", "Could not schedule maintenance worker", e)
                }
                try {
                    com.abrar.motolog.service.DocumentReminderWorker.schedule(this@MotoLogApp)
                } catch (e: Exception) {
                    Log.e("MotoLogApp", "Could not schedule document reminders", e)
                }
                try {
                    settingsRepository.removeRetiredRoutingSettings()
                } catch (e: Exception) {
                    Log.e("MotoLogApp", "Could not clear old routing settings", e)
                }
                try {
                    autoStartManager.sync()
                } catch (e: Exception) {
                    Log.e("MotoLogApp", "Could not set up auto start", e)
                }
                try {
                    backupManager.recoverPendingRestore()
                } catch (e: Exception) {
                    Log.e("MotoLogApp", "Pending backup restore could not finish; it will be retried", e)
                }
            } finally {
                _isStartupReady.value = true
            }
        }
    }
}
