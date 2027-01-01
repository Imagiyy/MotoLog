package com.abrar.motolog.data.routing.offline

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteRequest

/** Plans routes on the phone from downloaded road data ([BRouterRoutingEngine]). */
interface PhoneRouter {
    suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>>
    suspend fun calculateRoadDistances(origin: LocationPoint, destinations: List<LocationPoint>): Result<List<Double?>>
    fun cancelActiveRequests()

    /** Road-data areas a trip between these points needs but the phone does not have. */
    fun missingRoadData(from: LocationPoint, to: LocationPoint): List<String>
}
