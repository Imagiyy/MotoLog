package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.model.RouteInstruction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A point along the route where we look at the weather, and when the rider gets there. */
data class RouteSample(
    val alongMeters: Double,
    val coordinates: Coordinates,
    val etaEpochMs: Long,
    /** Road name from the route's turn instructions at this point, if known. */
    val roadName: String? = null
)

object RouteSampler {

    const val DEFAULT_SPACING_METERS = 40_000.0
    const val MAX_SAMPLES = 10

    /**
     * Picks points every [spacingMeters] (widened so there are at most [maxSamples]), always
     * including the start and the end. The ETA at each point follows the route's own timing:
     * the turn instructions' durations when they are there, else an even pace.
     */
    fun sample(
        route: List<Coordinates>,
        totalDurationSeconds: Long,
        departureEpochMs: Long,
        instructions: List<RouteInstruction> = emptyList(),
        spacingMeters: Double = DEFAULT_SPACING_METERS,
        maxSamples: Int = MAX_SAMPLES
    ): List<RouteSample> {
        if (route.isEmpty()) return emptyList()
        val cumulative = RouteGeometry.cumulativeDistances(route)
        val length = cumulative.last()
        val intervals = if (length <= 0.0) 0 else
            kotlin.math.ceil(length / spacingMeters).toInt().coerceIn(1, (maxSamples - 1).coerceAtLeast(1))
        val timeline = Timeline.build(length, totalDurationSeconds, instructions, cumulative)

        val distances = if (intervals == 0) listOf(0.0) else (0..intervals).map { length * it / intervals }
        return distances.map { d ->
            RouteSample(
                alongMeters = d,
                coordinates = RouteGeometry.pointAtDistance(route, d, cumulative)!!,
                etaEpochMs = departureEpochMs + (timeline.secondsAt(d) * 1000).roundToLong(),
                roadName = roadNameAt(d, instructions, cumulative)
            )
        }
    }

    private fun roadNameAt(alongMeters: Double, instructions: List<RouteInstruction>, cumulative: DoubleArray): String? =
        instructions
            .filter { !it.streetName.isNullOrBlank() }
            .lastOrNull { cumulative[it.pointIndex.coerceIn(0, cumulative.lastIndex)] <= alongMeters + 1.0 }
            ?.streetName

    /** Maps distance along the route to seconds since departure. */
    private class Timeline(private val meters: DoubleArray, private val seconds: DoubleArray) {
        fun secondsAt(d: Double): Double {
            if (meters.size < 2) return 0.0
            for (i in 1 until meters.size) {
                if (d <= meters[i]) {
                    val span = meters[i] - meters[i - 1]
                    val t = if (span <= 0.0) 1.0 else (d - meters[i - 1]) / span
                    return seconds[i - 1] + (seconds[i] - seconds[i - 1]) * t
                }
            }
            return seconds.last()
        }

        companion object {
            fun build(length: Double, total: Long, instructions: List<RouteInstruction>, cumulative: DoubleArray): Timeline {
                val usable = instructions.sortedBy { it.pointIndex }
                val sumDuration = usable.sumOf { it.durationSeconds }
                if (usable.size >= 2 && sumDuration > 0) {
                    // Each instruction's duration covers the road from its vertex to the next one's.
                    val m = mutableListOf(0.0)
                    val s = mutableListOf(0.0)
                    var elapsed = 0.0
                    val scale = if (total > 0) total.toDouble() / sumDuration else 1.0
                    for (i in usable.indices) {
                        elapsed += usable[i].durationSeconds * scale
                        val endIndex = usable.getOrNull(i + 1)?.pointIndex ?: cumulative.lastIndex
                        val endMeters = cumulative[endIndex.coerceIn(0, cumulative.lastIndex)]
                        if (endMeters >= m.last()) {
                            m += endMeters
                            s += elapsed
                        }
                    }
                    if (m.last() < length) {
                        m += length
                        s += s.last()
                    }
                    return Timeline(m.toDoubleArray(), s.toDoubleArray())
                }
                return Timeline(doubleArrayOf(0.0, length), doubleArrayOf(0.0, total.toDouble()))
            }
        }
    }
}

/** The forecast for one hour at one place. */
data class HourlyForecast(
    val timeEpochMs: Long,
    val temperatureC: Double?,
    val precipitationProbability: Int?,
    val precipitationMm: Double?,
    val weatherCode: Int?,
    val windSpeedKmh: Double?
)

/** All forecast hours for one place, plus its UTC offset (for showing local times). */
data class PlaceForecast(
    val utcOffsetSeconds: Int,
    val hours: List<HourlyForecast>
) {
    /** The hour the rider is in at [epochMs]; null when the time is outside the forecast. */
    fun hourAt(epochMs: Long): HourlyForecast? {
        if (hours.isEmpty()) return null
        val sorted = hours.sortedBy { it.timeEpochMs }
        if (epochMs < sorted.first().timeEpochMs) {
            return sorted.first().takeIf { it.timeEpochMs - epochMs <= HOUR_MS }
        }
        val hour = sorted.last { it.timeEpochMs <= epochMs }
        return hour.takeIf { epochMs - it.timeEpochMs < HOUR_MS }
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}

/** Weather where and when the rider will be at one sample point. */
data class SampleWeather(
    val sample: RouteSample,
    val forecast: HourlyForecast,
    val utcOffsetSeconds: Int
) {
    val rainLikely: Boolean get() = WeatherCodes.rainLikely(forecast)
    val thunder: Boolean get() = forecast.weatherCode?.let { it in 95..99 } == true
}

object WeatherCodes {
    /** WMO codes for drizzle, rain, freezing rain, showers and thunderstorms. */
    fun isWet(code: Int?): Boolean = code != null &&
        (code in 51..67 || code in 80..82 || code in 95..99)

    /** Rain is "likely" when the chance is at least 50 %, or no chance is given but the code is wet. */
    fun rainLikely(f: HourlyForecast): Boolean {
        val p = f.precipitationProbability
        return if (p != null) p >= 50 else isWet(f.weatherCode)
    }
}

object OpenMeteoRequest {
    const val BASE_URL = "https://api.open-meteo.com/v1/forecast"
    const val HOURLY = "temperature_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m"

    /** One request for all points; coordinates are rounded to about 1 km. */
    fun url(points: List<Coordinates>, baseUrl: String = BASE_URL): String {
        val lats = points.joinToString(",") { coord(it.latitude) }
        val lons = points.joinToString(",") { coord(it.longitude) }
        return "$baseUrl?latitude=$lats&longitude=$lons&hourly=$HOURLY&timezone=auto&forecast_days=2&timeformat=unixtime"
    }

    private fun coord(value: Double): String {
        val s = OverpassFuelQuery.coord(value)
        // Two decimals is ~1 km: plenty for weather and keeps the exact route private-ish.
        val dot = s.indexOf('.')
        return if (dot < 0 || s.length - dot - 1 <= 2) s else s.substring(0, dot + 3)
    }
}

@Serializable
internal data class OpenMeteoResponseDto(
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int = 0,
    val hourly: OpenMeteoHourlyDto? = null
)

@Serializable
internal data class OpenMeteoHourlyDto(
    val time: List<Long> = emptyList(),
    @SerialName("temperature_2m") val temperature: List<Double?> = emptyList(),
    @SerialName("precipitation_probability") val precipitationProbability: List<Int?> = emptyList(),
    val precipitation: List<Double?> = emptyList(),
    @SerialName("weather_code") val weatherCode: List<Int?> = emptyList(),
    @SerialName("wind_speed_10m") val windSpeed: List<Double?> = emptyList()
)

object OpenMeteoParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Parses a forecast reply: an array (several places) or a single object (one place).
     * Times must be unix seconds (`timeformat=unixtime`). Throws on malformed JSON.
     */
    fun parse(body: String): List<PlaceForecast> {
        val root = json.parseToJsonElement(body)
        val items: List<JsonElement> = when (root) {
            is JsonArray -> root
            is JsonObject -> listOf(root)
            else -> throw IllegalArgumentException("Unexpected forecast reply")
        }
        return items.map { item ->
            val dto = json.decodeFromJsonElement(OpenMeteoResponseDto.serializer(), item)
            val h = dto.hourly ?: OpenMeteoHourlyDto()
            PlaceForecast(
                utcOffsetSeconds = dto.utcOffsetSeconds,
                hours = h.time.mapIndexed { i, t ->
                    HourlyForecast(
                        timeEpochMs = t * 1000,
                        temperatureC = h.temperature.getOrNull(i),
                        precipitationProbability = h.precipitationProbability.getOrNull(i),
                        precipitationMm = h.precipitation.getOrNull(i),
                        weatherCode = h.weatherCode.getOrNull(i),
                        windSpeedKmh = h.windSpeed.getOrNull(i)
                    )
                }
            )
        }
    }
}

object RouteWeatherCalculator {
    /** Pairs each sample with the forecast hour at its ETA; samples with no forecast are dropped. */
    fun combine(samples: List<RouteSample>, forecasts: List<PlaceForecast>): List<SampleWeather> =
        samples.zip(forecasts).mapNotNull { (sample, place) ->
            place.hourAt(sample.etaEpochMs)?.let { SampleWeather(sample, it, place.utcOffsetSeconds) }
        }
}

object WeatherSummaryText {

    /**
     * One line for the whole ride: where and when rain is likely, or "Dry all the way" with the
     * temperature range.
     */
    fun summary(
        weather: List<SampleWeather>,
        departureEpochMs: Long,
        useMetric: Boolean = true
    ): String? {
        if (weather.isEmpty()) return null
        val range = temperatureRange(weather, useMetric)
        val wet = weather.firstOrNull { it.rainLikely }
        if (wet == null) {
            return listOfNotNull("Dry all the way", range).joinToString(" · ")
        }
        val what = if (wet.thunder) "Thunderstorms likely" else "Rain likely"
        val where = placeLabel(wet, weather, useMetric)
        val time = timeLabel(wet.forecast.timeEpochMs, wet.utcOffsetSeconds, departureEpochMs)
        val chance = wet.forecast.precipitationProbability?.let { " ($it%)" } ?: ""
        return listOfNotNull("$what $where at $time$chance", range).joinToString(" · ")
    }

    fun temperatureRange(weather: List<SampleWeather>, useMetric: Boolean): String? {
        val temps = weather.mapNotNull { it.forecast.temperatureC }
        if (temps.isEmpty()) return null
        val lo = temperature(temps.min(), useMetric)
        val hi = temperature(temps.max(), useMetric)
        val unit = if (useMetric) "°C" else "°F"
        return if (lo == hi) "$lo $unit" else "$lo–$hi $unit"
    }

    fun temperature(celsius: Double, useMetric: Boolean): Int =
        if (useMetric) celsius.roundToInt() else (celsius * 9 / 5 + 32).roundToInt()

    fun placeLabel(w: SampleWeather, all: List<SampleWeather>, useMetric: Boolean): String = when {
        w == all.first() && w.sample.alongMeters <= 0.0 -> "at the start"
        w == all.last() && all.size > 1 -> "near the end"
        else -> "around ${FuelSummaryText.distanceLabel(w.sample.alongMeters, useMetric)}"
    }

    /** "4 pm", "12 am", or "tomorrow 7 am" when it falls on the next local day. */
    fun timeLabel(epochMs: Long, utcOffsetSeconds: Int, departureEpochMs: Long): String {
        val localMs = epochMs + utcOffsetSeconds * 1000L
        val msOfDay = localMs.mod(86_400_000L)
        val hour = (msOfDay / 3_600_000L).toInt()
        val minute = ((msOfDay / 60_000L) % 60).toInt()
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val suffix = if (hour < 12) "am" else "pm"
        val clock = if (minute == 0) "$h12 $suffix" else "$h12:${minute.toString().padStart(2, '0')} $suffix"
        val day = localMs.floorDiv(86_400_000L)
        val departDay = (departureEpochMs + utcOffsetSeconds * 1000L).floorDiv(86_400_000L)
        return if (day > departDay) "tomorrow $clock" else clock
    }
}
