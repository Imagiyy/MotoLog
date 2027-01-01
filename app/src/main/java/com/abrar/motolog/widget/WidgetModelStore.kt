package com.abrar.motolog.widget

import com.abrar.motolog.data.local.dao.WidgetDao
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds what the widget shows. The widget's composition collects [model]; [refresh] rebuilds it
 * from the live ride state, the units setting and (only when no ride is being recorded) the
 * ride database.
 */
@Singleton
class WidgetModelStore @Inject constructor(
    private val trackingRepository: TrackingRepository,
    private val settingsRepository: SettingsRepository,
    private val widgetDao: WidgetDao,
    private val clock: Clock
) {
    private val _model = MutableStateFlow<WidgetModel?>(null)
    val model: StateFlow<WidgetModel?> = _model.asStateFlow()

    suspend fun refresh(): WidgetModel {
        val metric = settingsRepository.useMetricUnits.first()
        val model = WidgetFormatter.recording(trackingRepository.sessionState.value, metric)
            ?: idleModel(metric)
        _model.value = model
        return model
    }

    private suspend fun idleModel(metric: Boolean): WidgetModel.Idle {
        val now = clock.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val locale = Locale.getDefault()
        val weekStart = WeekMath.startOfWeekMillis(now, zone, locale)
        val totals = WeekMath.totals(widgetDao.getFinishedRidesSince(weekStart), weekStart, now)
        val last = widgetDao.getLastFinishedRide()
        val summary = WidgetRideSummary(
            weekDistanceMeters = totals.distanceMeters,
            weekRideCount = totals.rideCount,
            lastRide = last?.let { WidgetRideSummary.LastRide(it.name, it.startTime, it.distanceMeters) }
        )
        return WidgetFormatter.idle(summary, metric, now, zone, locale)
    }
}
