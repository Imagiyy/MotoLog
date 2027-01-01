package com.abrar.motolog.ui.destination.routeinfo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.routeinfo.BikeRangeSource
import com.abrar.motolog.data.routeinfo.FuelStationRepository
import com.abrar.motolog.data.routeinfo.RouteWeatherRepository
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RoutingMode
import com.abrar.motolog.shared.domain.routeinfo.FuelAlongRoute
import com.abrar.motolog.shared.domain.routeinfo.FuelAlongRouteCalculator
import com.abrar.motolog.shared.domain.routeinfo.FuelRangeEstimator
import com.abrar.motolog.shared.domain.routeinfo.FuelSummaryText
import com.abrar.motolog.shared.domain.routeinfo.RouteSampler
import com.abrar.motolog.shared.domain.routeinfo.RouteWeatherCalculator
import com.abrar.motolog.shared.domain.routeinfo.SampleWeather
import com.abrar.motolog.shared.domain.routeinfo.WeatherSummaryText
import com.abrar.motolog.shared.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.roundToInt

/** What the route preview shows about fuel and weather. */
data class RouteInfoUiState(
    /** Nothing to show: no route, or the rider turned the feature off. */
    val hidden: Boolean = true,
    /** Phone-only routing: explain that fuel and weather need the online mode. */
    val needsOnlineNote: Boolean = false,
    val fuelLoading: Boolean = false,
    val fuelSummary: String? = null,
    val rangeWarning: String? = null,
    val stations: List<StationRow> = emptyList(),
    val weatherLoading: Boolean = false,
    val weatherSummary: String? = null,
    val weatherChips: List<WeatherChip> = emptyList(),
    /** Both lookups failed (offline, server busy); one quiet line instead of two. */
    val unavailable: Boolean = false
) {
    val stationPoints: List<Coordinates> get() = stations.map { it.coordinates }
}

data class StationRow(
    val id: String,
    val name: String,
    val brand: String?,
    val along: String,
    val detour: String,
    val openingHours: String?,
    val coordinates: Coordinates
)

data class WeatherChip(
    val time: String,
    val place: String,
    val temperature: String?,
    val rain: String?,
    val rainLikely: Boolean
)

/**
 * Loads fuel stations and weather for the route shown in the route preview. Runs beside
 * [com.abrar.motolog.ui.destination.DestinationViewModel]; the screen passes it the selected
 * route. Never blocks the route itself, and any failure just leaves the section empty.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RouteInfoViewModel @Inject constructor(
    private val fuelRepository: FuelStationRepository,
    private val weatherRepository: RouteWeatherRepository,
    settingsRepository: SettingsRepository,
    bikeRangeSource: BikeRangeSource,
    private val clock: Clock
) : ViewModel() {

    private sealed interface Load<out T> {
        data object Idle : Load<Nothing>
        data object Loading : Load<Nothing>
        data object Failed : Load<Nothing>
        data class Done<T>(val value: T) : Load<T>
    }

    private data class WeatherData(val samples: List<SampleWeather>, val departureMs: Long)

    private data class Raw(
        val hidden: Boolean = true,
        val needsOnline: Boolean = false,
        val fuel: Load<FuelAlongRoute> = Load.Idle,
        val weather: Load<WeatherData> = Load.Idle
    )

    /** Where station placement runs (it walks the whole route for every station). */
    internal var computeDispatcher: CoroutineDispatcher = Dispatchers.Default

    private val route = MutableStateFlow<PlannedRoute?>(null)
    private val raw = MutableStateFlow(Raw())

    val uiState: StateFlow<RouteInfoUiState> = combine(
        raw,
        settingsRepository.useMetricUnits,
        bikeRangeSource.rangeKm()
    ) { r, metric, rangeKm -> present(r, metric, rangeKm) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RouteInfoUiState())

    init {
        viewModelScope.launch {
            combine(route, settingsRepository.routingMode, settingsRepository.routeFuelWeatherEnabled) { r, mode, on ->
                Triple(r, mode, on)
            }
                .distinctUntilChanged()
                .collectLatest { (r, mode, on) -> load(r, mode, on) }
        }
    }

    /** Called by the screen whenever the selected route changes (null when there is none). */
    fun onRouteChanged(newRoute: PlannedRoute?) {
        route.value = newRoute
    }

    private suspend fun load(r: PlannedRoute?, mode: RoutingMode, enabled: Boolean) {
        if (r == null || r.geometry.size < 2 || !enabled) {
            raw.value = Raw(hidden = true)
            return
        }
        if (mode == RoutingMode.ON_PHONE_ONLY) {
            raw.value = Raw(hidden = false, needsOnline = true)
            return
        }
        raw.value = Raw(hidden = false, fuel = Load.Loading, weather = Load.Loading)
        val line = r.geometry.map { Coordinates(it.latitude, it.longitude) }
        coroutineScope {
            launch {
                val result = fuelRepository.stationsNear(routeKey(r), line)
                val fuel = result.getOrNull()?.let { stations ->
                    withContext(computeDispatcher) { FuelAlongRouteCalculator.compute(line, stations) }
                }
                raw.update { it.copy(fuel = if (fuel != null) Load.Done(fuel) else Load.Failed) }
            }
            launch {
                val departure = clock.currentTimeMillis()
                val samples = RouteSampler.sample(line, r.expectedDurationSeconds, departure, r.instructions)
                val result = weatherRepository.forecasts(samples.map { it.coordinates })
                val weather = result.getOrNull()?.let { WeatherData(RouteWeatherCalculator.combine(samples, it), departure) }
                raw.update {
                    it.copy(weather = if (weather != null && weather.samples.isNotEmpty()) Load.Done(weather) else Load.Failed)
                }
            }
        }
    }

    private fun routeKey(r: PlannedRoute): String {
        val first = r.geometry.first()
        val last = r.geometry.last()
        return "${r.id}|${r.geometry.size}|${r.totalDistanceMeters.roundToInt()}|${first.latitude},${first.longitude}|${last.latitude},${last.longitude}"
    }

    private fun present(r: Raw, metric: Boolean, rangeKm: Double?): RouteInfoUiState {
        if (r.hidden) return RouteInfoUiState()
        if (r.needsOnline) return RouteInfoUiState(hidden = false, needsOnlineNote = true)

        val fuel = (r.fuel as? Load.Done)?.value
        val weather = (r.weather as? Load.Done)?.value
        return RouteInfoUiState(
            hidden = false,
            fuelLoading = r.fuel == Load.Loading,
            fuelSummary = fuel?.let { FuelSummaryText.summary(it, metric) },
            rangeWarning = if (fuel != null && rangeKm != null &&
                FuelRangeEstimator.gapTooLong(fuel.longestGap.lengthMeters, rangeKm)
            ) {
                FuelSummaryText.rangeWarning(rangeKm, metric)
            } else {
                null
            },
            stations = fuel?.stations.orEmpty().map { s ->
                StationRow(
                    id = s.station.id,
                    name = s.station.displayName,
                    brand = s.station.brandLabel,
                    along = "At ${FuelSummaryText.distanceLabel(s.alongMeters, metric)}",
                    detour = detourLabel(s.detourMeters, metric),
                    openingHours = s.station.openingHours,
                    coordinates = s.station.coordinates
                )
            },
            weatherLoading = r.weather == Load.Loading,
            weatherSummary = weather?.let { WeatherSummaryText.summary(it.samples, it.departureMs, metric) },
            weatherChips = weather?.let { chips(it, metric) }.orEmpty(),
            unavailable = r.fuel == Load.Failed && r.weather == Load.Failed
        )
    }

    private fun chips(w: WeatherData, metric: Boolean): List<WeatherChip> = w.samples.map { s ->
        WeatherChip(
            time = WeatherSummaryText.timeLabel(s.sample.etaEpochMs, s.utcOffsetSeconds, w.departureMs),
            place = when {
                s === w.samples.first() && s.sample.alongMeters <= 0.0 -> "Start"
                s === w.samples.last() -> "End"
                else -> FuelSummaryText.distanceLabel(s.sample.alongMeters, metric)
            },
            temperature = s.forecast.temperatureC?.let { "${WeatherSummaryText.temperature(it, metric)}°" },
            rain = s.forecast.precipitationProbability?.let { "$it%" },
            rainLikely = s.rainLikely
        )
    }

    private fun detourLabel(meters: Double, metric: Boolean): String {
        if (!metric) {
            val mi = meters / 1609.344
            return if (mi < 0.1) "Right on the route" else "${(mi * 10).roundToInt() / 10.0} mi detour"
        }
        return when {
            meters < 100 -> "Right on the route"
            meters < 1000 -> "${(meters / 50).roundToInt() * 50} m detour"
            else -> "${(meters / 100).roundToInt() / 10.0} km detour"
        }
    }
}
