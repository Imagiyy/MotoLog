package com.abrar.motolog.data.routing

import com.abrar.motolog.data.routing.offline.PhoneRouter
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.engine.RouteHeading
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingError
import com.abrar.motolog.shared.domain.model.RoutingMode
import com.abrar.motolog.shared.domain.repository.RoutingRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's router.
 *
 * Default ([RoutingMode.ONLINE_WITH_PHONE_BACKUP]): the free public OSRM server answers in about
 * a second, even for 400 km. When it cannot be reached (no internet, server down or busy), the
 * phone plans the route itself with BRouter over downloaded road data.
 *
 * [RoutingMode.ON_PHONE_ONLY]: always the phone; nothing about the trip leaves it.
 *
 * Planning on the phone is slow for long trips (a 400 km search visits millions of road
 * nodes), so the phone computes just the main route there: each alternative would be a full
 * second and third search.
 */
@Singleton
class HybridRoutingRepository @Inject constructor(
    private val onPhone: PhoneRouter,
    private val osrm: OsrmRoutingRepository,
    private val settingsRepository: SettingsRepository
) : RoutingRepository, RoadPathFinder {

    @Volatile private var lastSuccessfulRequest: RouteRequest? = null

    override suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>> {
        val result = if (onlineAllowed()) {
            val online = osrm.calculateRoute(request).map { orderByHeading(it, request) }
            if (online.isSuccess) online else phoneRoute(request).takeIf { it.isSuccess } ?: preferUseful(online, request)
        } else {
            phoneRoute(request)
        }
        if (result.isSuccess) lastSuccessfulRequest = request
        return result
    }

    override suspend fun refreshRoute(
        routeId: String,
        currentOrigin: LocationPoint,
        remainingWaypoints: List<LocationPoint>?
    ): Result<PlannedRoute> {
        val last = lastSuccessfulRequest
            ?: return Result.failure(RoutingError.NoRouteFound("No active route session to refresh"))
        val reroute = last.copy(
            origin = currentOrigin,
            waypoints = remainingWaypoints ?: last.waypoints,
            alternatives = false,
            originHeadingDegrees = currentOrigin.bearingDegrees?.toDouble(),
            requestTimestamp = System.currentTimeMillis()
        )
        return calculateRoute(reroute).mapCatching {
            it.firstOrNull() ?: throw RoutingError.NoRouteFound("Recalculation produced empty routes")
        }
    }

    override fun cancelActiveRequests() {
        onPhone.cancelActiveRequests()
        osrm.cancelActiveRequests()
    }

    /**
     * Road distances for search results. Online: one OSRM table request for all of them. On the
     * phone each distance is a full route search, so only places within [PHONE_DISTANCE_RADIUS_M]
     * get one; farther ones keep their straight-line distance.
     */
    override suspend fun calculateRoadDistances(
        origin: LocationPoint,
        destinations: List<LocationPoint>
    ): Result<List<Double?>> {
        if (onlineAllowed()) {
            val online = osrm.calculateRoadDistances(origin, destinations)
            if (online.isSuccess) return online
        }
        val near = destinations.map { dest ->
            RideCalculator.haversineDistanceMeters(origin.latitude, origin.longitude, dest.latitude, dest.longitude) <=
                PHONE_DISTANCE_RADIUS_M
        }
        val nearDestinations = destinations.filterIndexed { i, _ -> near[i] }
        if (nearDestinations.isEmpty()) return Result.success(List(destinations.size) { null })
        return onPhone.calculateRoadDistances(origin, nearDestinations).map { distances ->
            var k = 0
            destinations.indices.map { i -> if (near[i]) distances.getOrNull(k++) else null }
        }
    }

    /**
     * Same order as routes, but without touching the navigation session ([refreshRoute]).
     * The phone only takes short gaps: a long search would hold the engine for seconds.
     */
    override suspend fun roadPath(from: LocationPoint, to: LocationPoint): List<LocationPoint>? {
        val request = RouteRequest(origin = from, destination = to, alternatives = false)
        if (onlineAllowed()) {
            osrm.calculateRoute(request).getOrNull()?.firstOrNull()?.let { return it.geometry }
        }
        val chord = RideCalculator.haversineDistanceMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        if (chord > PHONE_PATH_MAX_M || onPhone.missingRoadData(from, to).isNotEmpty()) return null
        return onPhone.calculateRoute(request).getOrNull()?.firstOrNull()?.geometry
    }

    private suspend fun phoneRoute(request: RouteRequest): Result<List<PlannedRoute>> =
        onPhone.calculateRoute(request.copy(alternatives = false))

    /**
     * Both failed. If the phone lacks the area's road data, say so (that is what the rider can
     * fix); otherwise report the online error.
     */
    private fun preferUseful(online: Result<List<PlannedRoute>>, request: RouteRequest): Result<List<PlannedRoute>> {
        val missing = request.allPoints.zipWithNext { a, b -> onPhone.missingRoadData(a, b) }.flatten().distinct()
        return if (missing.isNotEmpty()) Result.failure(RoutingError.RoadDataMissing(missing)) else online
    }

    /** Puts the candidate that continues in the riding direction first (no U-turn). */
    private fun orderByHeading(routes: List<PlannedRoute>, request: RouteRequest): List<PlannedRoute> {
        val heading = request.originHeadingDegrees?.takeIf { it.isFinite() } ?: return routes
        val best = RouteHeading.pickRouteForHeading(routes, heading) ?: return routes
        return listOf(best) + routes.filter { it !== best }
    }

    private suspend fun onlineAllowed(): Boolean =
        settingsRepository.routingMode.first() == RoutingMode.ONLINE_WITH_PHONE_BACKUP

    private companion object {
        const val PHONE_DISTANCE_RADIUS_M = 50_000.0
        const val PHONE_PATH_MAX_M = 30_000.0
    }
}
