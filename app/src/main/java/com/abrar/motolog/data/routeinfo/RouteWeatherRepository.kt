package com.abrar.motolog.data.routeinfo

import com.abrar.motolog.data.routing.HttpTransport
import com.abrar.motolog.di.RouteInfoModule
import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.routeinfo.OpenMeteoParser
import com.abrar.motolog.shared.domain.routeinfo.OpenMeteoRequest
import com.abrar.motolog.shared.domain.routeinfo.PlaceForecast
import com.abrar.motolog.shared.domain.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Hourly forecasts for points along a route from Open-Meteo (free, no key), all points in one
 * request. Answers are kept for [CACHE_MS] so switching between route options doesn't ask again.
 * Any failure comes back as [Result.failure].
 */
@Singleton
class RouteWeatherRepository @Inject constructor(
    private val httpTransport: HttpTransport,
    @Named(RouteInfoModule.USER_AGENT) private val userAgent: String,
    private val clock: Clock
) {
    private data class Entry(val atMs: Long, val forecasts: List<PlaceForecast>)

    private val cache = object : LinkedHashMap<String, Entry>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 8
    }
    private val cacheLock = Mutex()

    /** One forecast per point, in the same order. */
    suspend fun forecasts(points: List<Coordinates>): Result<List<PlaceForecast>> {
        if (points.isEmpty()) return Result.success(emptyList())
        val url = OpenMeteoRequest.url(points)
        cacheLock.withLock { cache[url] }
            ?.takeIf { clock.currentTimeMillis() - it.atMs < CACHE_MS }
            ?.let { return Result.success(it.forecasts) }
        return try {
            val response = withTimeout(TIMEOUT_MS) {
                httpTransport.get(url, headers = mapOf("User-Agent" to userAgent))
            }
            if (response.statusCode !in 200..299) {
                return Result.failure(IllegalStateException("Open-Meteo HTTP ${response.statusCode}"))
            }
            val forecasts = OpenMeteoParser.parse(response.body)
            if (forecasts.size != points.size) {
                return Result.failure(IllegalStateException("Open-Meteo returned ${forecasts.size} places for ${points.size}"))
            }
            cacheLock.withLock { cache[url] = Entry(clock.currentTimeMillis(), forecasts) }
            Result.success(forecasts)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val TIMEOUT_MS = 25_000L
        private const val CACHE_MS = 30 * 60_000L
    }
}
