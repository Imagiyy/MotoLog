package com.abrar.motolog.shared.domain.repository

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteRequest

/**
 * Provider-agnostic interface for motorcycle route calculation and rerouting.
 */
interface RoutingRepository : RoutingProvider {

    /**
     * Calculate route alternatives between origin and destination based on request parameters.
     *
     * Returns a list of candidate routes with the primary route as the first element.
     */
    override suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>>

    /**
     * Request a fast recalculation / reroute from the current position towards the original destination.
     *
     * @param remainingWaypoints The stops still ahead of the rider, in order. Stops already reached
     *   must be left out, or the new route would send the rider back to them. Null keeps the stops of
     *   the last planned route.
     */
    suspend fun refreshRoute(
        routeId: String,
        currentOrigin: LocationPoint,
        remainingWaypoints: List<LocationPoint>? = null
    ): Result<PlannedRoute>

    /**
     * Cancel any currently active or pending routing network requests.
     */
    fun cancelActiveRequests()

    /**
     * Calculate driving road distances in meters from [origin] to each location in [destinations].
     * Returns a list with the corresponding road distance for each destination, or null if unreachable.
     */
    suspend fun calculateRoadDistances(
        origin: LocationPoint,
        destinations: List<LocationPoint>
    ): Result<List<Double?>> = Result.success(emptyList())
}
