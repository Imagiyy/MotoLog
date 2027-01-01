package com.abrar.motolog.data.routing

import com.abrar.motolog.data.routing.offline.BRouterRoutingEngine
import com.abrar.motolog.data.routing.offline.RoadDataStore
import com.abrar.motolog.data.settings.SettingsRepository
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
 * The app's router. Routes are planned on the phone (BRouter over downloaded road data). If that
 * is not possible, usually because the area's road data is not on the phone, and the rider allows
 * it, the free public OSRM server is asked instead.
 */
@Singleton
class HybridRoutingRepository @Inject constructor(
    private val onPhone: BRouterRoutingEngine,
    private val osrm: OsrmRoutingRepository,
    private val roadData: RoadDataStore,
    private val settingsRepository: SettingsRepository
) : RoutingRepository {

    @Volatile private var lastSuccessfulRequest: RouteRequest? = null

    override suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>> {
        val local = onPhone.calculateRoute(request)
        val result = if (local.isSuccess || !onlineBackupAllowed()) {
            local
        } else {
            val heading = request.originHeadingDegrees?.takeIf { it.isFinite() }
            val online = osrm.calculateRoute(request).map { routes ->
                // Put the candidate that continues in the riding direction first (no U-turn).
                val best = heading?.let { RouteHeading.pickRouteForHeading(routes, it) }
                if (best == null) routes else listOf(best) + routes.filter { it !== best }
            }
            when {
                online.isSuccess -> online
                // Offline and no road data: telling the rider what to download helps more.
                local.exceptionOrNull() is RoutingError.RoadDataMissing -> local
                else -> online
            }
        }
        if (result.isSuccess) lastSuccessfulRequest = request
        return result
    }

    override suspend fun refreshRoute(routeId: String, currentOrigin: LocationPoint): Result<PlannedRoute> {
        val last = lastSuccessfulRequest
            ?: return Result.failure(RoutingError.NoRouteFound("No active route session to refresh"))
        val reroute = last.copy(
            origin = currentOrigin,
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

    override suspend fun calculateRoadDistances(
        origin: LocationPoint,
        destinations: List<LocationPoint>
    ): Result<List<Double?>> {
        val allLocal = destinations.all {
            roadData.missingFor(origin.latitude, origin.longitude, it.latitude, it.longitude).isEmpty()
        }
        if (allLocal || !onlineBackupAllowed()) return onPhone.calculateRoadDistances(origin, destinations)
        return osrm.calculateRoadDistances(origin, destinations)
            .recoverCatching { onPhone.calculateRoadDistances(origin, destinations).getOrThrow() }
    }

    private suspend fun onlineBackupAllowed(): Boolean =
        settingsRepository.routingMode.first() == RoutingMode.ON_PHONE_WITH_ONLINE_BACKUP
}
