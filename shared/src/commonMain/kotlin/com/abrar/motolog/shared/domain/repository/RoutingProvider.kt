package com.abrar.motolog.shared.domain.repository

import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteRequest

/**
 * Domain interface for route planning adapters (on-phone or online).
 */
interface RoutingProvider {
    /**
     * Calculate route alternatives between origin and destination based on request parameters.
     */
    suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>>
}
