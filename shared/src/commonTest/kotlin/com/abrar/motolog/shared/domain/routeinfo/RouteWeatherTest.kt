package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.RouteInstruction
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteWeatherTest {

    /** ~222 km due north, a vertex every ~1.1 km. */
    private val route = (0..200).map { Coordinates(10.0 + it * 0.01, 78.0) }
    private val lengthMeters = RouteGeometry.cumulativeDistances(route).last()

    /** 2027-01-01 08:00 IST, in UTC millis. */
    private val departure = 1_798_770_600_000L
    private val ist = 19_800

    @Test
    fun samplesEveryFortyKmIncludingEnds() {
        val samples = RouteSampler.sample(route, totalDurationSeconds = 4 * 3600, departureEpochMs = departure)
        assertEquals(7, samples.size) // 222 km / 40 -> 6 stretches
        assertEquals(0.0, samples.first().alongMeters)
        assertEquals(departure, samples.first().etaEpochMs)
        assertEquals(route.last(), samples.last().coordinates)
        assertEquals(departure + 4 * 3_600_000L, samples.last().etaEpochMs)
        // Even pace without instructions: half way is two hours in.
        val mid = samples[3]
        assertTrue(abs(mid.alongMeters - lengthMeters / 2) < 1.0)
        assertEquals(departure + 2 * 3_600_000L, mid.etaEpochMs)
    }

    @Test
    fun veryLongRoutesAreCappedAtTenSamples() {
        val long = (0..1000).map { Coordinates(8.0 + it * 0.01, 78.0) } // ~1100 km
        val samples = RouteSampler.sample(long, 20 * 3600, departure)
        assertEquals(RouteSampler.MAX_SAMPLES, samples.size)
    }

    @Test
    fun etaFollowsInstructionTiming() {
        // First half is slow (3 h), second half fast (1 h).
        val instructions = listOf(
            RouteInstruction(ManeuverType.DEPART, streetName = "Madurai Road", durationSeconds = 3 * 3600, pointIndex = 0),
            RouteInstruction(ManeuverType.CONTINUE, streetName = "NH 44", durationSeconds = 3600, pointIndex = 100),
            RouteInstruction(ManeuverType.ARRIVE, durationSeconds = 0, pointIndex = 200)
        )
        val samples = RouteSampler.sample(route, 4 * 3600, departure, instructions, spacingMeters = lengthMeters / 2)
        assertEquals(3, samples.size)
        assertEquals(departure + 3 * 3_600_000L, samples[1].etaEpochMs)
        assertEquals(departure + 4 * 3_600_000L, samples[2].etaEpochMs)
        assertEquals("Madurai Road", samples[0].roadName)
        assertEquals("NH 44", samples[1].roadName)
    }

    private fun hours(startUtcSec: Long, probs: List<Int?>, temps: List<Double> = probs.map { 30.0 }, codes: List<Int> = probs.map { 1 }) =
        PlaceForecast(ist, probs.indices.map { i ->
            HourlyForecast(
                timeEpochMs = (startUtcSec + i * 3600) * 1000,
                temperatureC = temps[i],
                precipitationProbability = probs[i],
                precipitationMm = 0.0,
                weatherCode = codes[i],
                windSpeedKmh = 10.0
            )
        })

    @Test
    fun forecastHourPickedAtEta() {
        val f = hours(departure / 1000, listOf(10, 20, 30))
        assertEquals(20, f.hourAt(departure + 90 * 60_000L)?.precipitationProbability)
        assertEquals(10, f.hourAt(departure)?.precipitationProbability)
        assertEquals(30, f.hourAt(departure + 2 * 3_600_000L + 59 * 60_000L)?.precipitationProbability)
        assertNull(f.hourAt(departure + 3 * 3_600_000L + 1))
        assertEquals(10, f.hourAt(departure - 10 * 60_000L)?.precipitationProbability)
        assertNull(f.hourAt(departure - 2 * 3_600_000L))
    }

    @Test
    fun parsesArrayAndSingleObjectReplies() {
        val one = """{"latitude":11.0,"longitude":77.0,"utc_offset_seconds":19800,"timezone":"Asia/Kolkata",
            "hourly":{"time":[1798772400,1798776000],"temperature_2m":[24.1,null],
            "precipitation_probability":[10,70],"precipitation":[0.0,1.2],"weather_code":[2,61],"wind_speed_10m":[8.0,12.5]}}"""
        val single = OpenMeteoParser.parse(one)
        assertEquals(1, single.size)
        assertEquals(19800, single[0].utcOffsetSeconds)
        assertEquals(1_798_772_400_000L, single[0].hours[0].timeEpochMs)
        assertNull(single[0].hours[1].temperatureC)
        assertEquals(61, single[0].hours[1].weatherCode)

        val many = OpenMeteoParser.parse("[$one,$one]")
        assertEquals(2, many.size)
    }

    @Test
    fun rainLikelyRules() {
        fun h(p: Int?, code: Int) = HourlyForecast(0, 30.0, p, null, code, null)
        assertTrue(WeatherCodes.rainLikely(h(50, 3)))
        assertTrue(!WeatherCodes.rainLikely(h(40, 61)))
        assertTrue(WeatherCodes.rainLikely(h(null, 63)))
        assertTrue(!WeatherCodes.rainLikely(h(null, 3)))
    }

    @Test
    fun summaryDryAndRainy() {
        val samples = RouteSampler.sample(route, 4 * 3600, departure)
        val dryForecasts = samples.map { hours(departure / 1000, listOf(10, 10, 20, 20, 10), temps = listOf(24.0, 27.0, 30.0, 33.2, 31.0)) }
        val dry = RouteWeatherCalculator.combine(samples, dryForecasts)
        assertEquals(7, dry.size)
        assertEquals("Dry all the way · 24–33 °C", WeatherSummaryText.summary(dry, departure))
        assertEquals("Dry all the way · 75–92 °F", WeatherSummaryText.summary(dry, departure, useMetric = false))

        // Rain from the fourth hour (08:00 IST + 3 h = 11 am local) onwards.
        val wetForecasts = samples.map { hours(departure / 1000, listOf(10, 10, 20, 70, 80)) }
        val wet = RouteWeatherCalculator.combine(samples, wetForecasts)
        val text = assertNotNull(WeatherSummaryText.summary(wet, departure))
        // Sample 5 (~148 km) is reached at 2 h 40 min, still dry; sample 6 (~185 km) at 3 h 20 min.
        assertEquals("Rain likely around km 185 at 11 am (70%) · 30 °C", text)

        val thunder = samples.map { hours(departure / 1000, listOf(90, 90, 90, 90, 90), codes = listOf(95, 95, 95, 95, 95)) }
        assertEquals(
            "Thunderstorms likely at the start at 8 am (90%) · 30 °C",
            WeatherSummaryText.summary(RouteWeatherCalculator.combine(samples, thunder), departure)
        )
        assertNull(WeatherSummaryText.summary(emptyList(), departure))
    }

    @Test
    fun timeLabels() {
        assertEquals("8 am", WeatherSummaryText.timeLabel(departure, ist, departure))
        assertEquals("4 pm", WeatherSummaryText.timeLabel(departure + 8 * 3_600_000L, ist, departure))
        assertEquals("12 pm", WeatherSummaryText.timeLabel(departure + 4 * 3_600_000L, ist, departure))
        assertEquals("tomorrow 12 am", WeatherSummaryText.timeLabel(departure + 16 * 3_600_000L, ist, departure))
    }

    @Test
    fun requestUrlListsAllPoints() {
        val url = OpenMeteoRequest.url(listOf(Coordinates(11.01684, 76.95583), Coordinates(9.9252, 78.1198)))
        assertEquals(
            "https://api.open-meteo.com/v1/forecast?latitude=11.01,9.92&longitude=76.95,78.11" +
                "&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m" +
                "&timezone=auto&forecast_days=2&timeformat=unixtime",
            url
        )
    }
}
