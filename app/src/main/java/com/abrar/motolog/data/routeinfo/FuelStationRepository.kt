package com.abrar.motolog.data.routeinfo

import com.abrar.motolog.data.routing.HttpTransport
import com.abrar.motolog.di.RouteInfoModule
import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.routeinfo.FuelStation
import com.abrar.motolog.shared.domain.routeinfo.OverpassFuelParser
import com.abrar.motolog.shared.domain.routeinfo.OverpassFuelQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Fuel stations near a route, from the free public Overpass API (OpenStreetMap data, no key).
 *
 * Fair use: one query per route preview (a few for very long routes), answers kept in memory
 * per route, a User-Agent naming the app (Overpass refuses requests without one). Any failure
 * comes back as [Result.failure]; the screen simply shows nothing.
 */
@Singleton
class FuelStationRepository @Inject constructor(
    private val httpTransport: HttpTransport,
    @Named(RouteInfoModule.USER_AGENT) private val userAgent: String
) {
    private val cache = object : LinkedHashMap<String, List<FuelStation>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<FuelStation>>?) = size > 8
    }
    private val cacheLock = Mutex()

    suspend fun stationsNear(routeKey: String, route: List<Coordinates>): Result<List<FuelStation>> {
        cacheLock.withLock { cache[routeKey] }?.let { return Result.success(it) }
        if (route.size < 2) return Result.success(emptyList())
        return try {
            val stations = mutableListOf<FuelStation>()
            for (query in OverpassFuelQuery.queriesFor(route)) {
                val response = withTimeout(TIMEOUT_MS) {
                    httpTransport.postForm(
                        url = OVERPASS_URL,
                        form = mapOf("data" to query),
                        headers = mapOf("User-Agent" to userAgent)
                    )
                }
                if (response.statusCode !in 200..299) {
                    // A partial answer would show false gaps, so give up on the whole route.
                    return Result.failure(IllegalStateException("Overpass HTTP ${response.statusCode}"))
                }
                stations += OverpassFuelParser.parse(response.body)
            }
            val unique = stations.distinctBy { it.id }
            cacheLock.withLock { cache[routeKey] = unique }
            Result.success(unique)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"
        private const val TIMEOUT_MS = 35_000L
    }
}
