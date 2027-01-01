package com.abrar.motolog.data.routeinfo

import com.abrar.motolog.data.routing.HttpResponse
import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.time.Clock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class RouteWeatherRepositoryTest {

    private val transport = RouteInfoFakeTransport()
    private var now = 1_798_770_600_000L
    private val repository = RouteWeatherRepository(transport, "MotoLog/2.1.0 (Android)", Clock { now })
    private val points = listOf(Coordinates(11.0168, 76.9558), Coordinates(9.9252, 78.1198))

    private val place = """{"utc_offset_seconds":19800,"hourly":{"time":[1798770600],"temperature_2m":[27.0],
        "precipitation_probability":[20],"precipitation":[0.0],"weather_code":[1],"wind_speed_10m":[9.0]}}"""

    @Test
    fun oneGetForAllPointsWithUserAgent() = runTest {
        transport.getResponse = HttpResponse(200, "[$place,$place]")
        val result = repository.forecasts(points).getOrThrow()
        assertEquals(2, result.size)
        val call = transport.calls.single()
        assertEquals("GET", call.method)
        assertTrue(call.url, call.url.contains("latitude=11.01,9.92&longitude=76.95,78.11"))
        assertEquals("MotoLog/2.1.0 (Android)", call.headers["User-Agent"])
    }

    @Test
    fun cachedForHalfAnHour() = runTest {
        transport.getResponse = HttpResponse(200, "[$place,$place]")
        repository.forecasts(points)
        now += 10 * 60_000L
        repository.forecasts(points)
        assertEquals(1, transport.calls.size)
        now += 31 * 60_000L
        repository.forecasts(points)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun errorsFailQuietly() = runTest {
        transport.getResponse = HttpResponse(500, "oops")
        assertTrue(repository.forecasts(points).isFailure)
        transport.getResponse = HttpResponse(200, "[$place]") // wrong count
        assertTrue(repository.forecasts(points).isFailure)
        transport.getError = SocketTimeoutException()
        assertTrue(repository.forecasts(points).isFailure)
        transport.getError = IOException("offline")
        assertTrue(repository.forecasts(points).isFailure)
    }
}
