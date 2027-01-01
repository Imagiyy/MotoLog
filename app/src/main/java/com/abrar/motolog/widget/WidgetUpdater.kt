package com.abrar.motolog.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.abrar.motolog.data.local.dao.WidgetDao
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** The coarse ride state the widget redraws on. Live stats in between come from [LIVE_REFRESH_MS] ticks. */
enum class WidgetPhase {
    IDLE, WAITING_FOR_GPS, RECORDING, AUTO_PAUSED, PAUSED;

    /** Only a moving ride needs periodic redraws; paused and idle numbers do not change. */
    val needsTicks: Boolean get() = this == RECORDING

    companion object {
        fun of(state: TrackingSessionState): WidgetPhase = when (state) {
            TrackingSessionState.Idle, is TrackingSessionState.Stopped -> IDLE
            is TrackingSessionState.WaitingForGps -> WAITING_FOR_GPS
            is TrackingSessionState.Tracking -> when {
                state.pauseState == PauseState.MANUALLY_PAUSED -> PAUSED
                state.pauseState == PauseState.AUTO_PAUSED -> AUTO_PAUSED
                state.isPaused -> PAUSED
                else -> RECORDING
            }
        }
    }
}

/**
 * Pushes fresh content to the home-screen widget from the app process: right away when a ride
 * starts, pauses, resumes or stops, when the units setting changes, when finished rides change,
 * and every [LIVE_REFRESH_MS] while a ride is moving. Does nothing when no widget is placed.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackingRepository: TrackingRepository,
    private val settingsRepository: SettingsRepository,
    private val widgetDao: WidgetDao,
    private val store: WidgetModelStore
) {
    private val pushLock = Mutex()
    private var started = false

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            val ticks: Flow<Unit> = trackingRepository.sessionState
                .map { WidgetPhase.of(it) }
                .distinctUntilChanged()
                .flatMapLatest { phase ->
                    if (phase.needsTicks) {
                        flow {
                            while (true) {
                                emit(Unit)
                                delay(LIVE_REFRESH_MS)
                            }
                        }
                    } else {
                        flowOf(Unit)
                    }
                }
            val units = settingsRepository.useMetricUnits.distinctUntilChanged().map { }
            val rides = widgetDao.observeFinishedRidesFingerprint().distinctUntilChanged().map { }
            merge(ticks, units, rides)
                .debounce(BURST_DEBOUNCE_MS)
                .conflate()
                .collect { pushNow() }
        }
    }

    /** Rebuilds the widget content and redraws every placed widget. Safe to call from anywhere. */
    suspend fun pushNow() {
        pushLock.withLock {
            try {
                val ids = GlanceAppWidgetManager(context).getGlanceIds(MotoLogWidget::class.java)
                if (ids.isEmpty()) return
                store.refresh()
                MotoLogWidget().updateAll(context)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Could not update the home-screen widget", e)
            }
        }
    }

    companion object {
        private const val TAG = "WidgetUpdater"
        const val LIVE_REFRESH_MS = 20_000L
        private const val BURST_DEBOUNCE_MS = 300L
    }
}
