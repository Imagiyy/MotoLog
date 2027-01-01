package com.abrar.motolog.data.routing

import com.abrar.motolog.shared.domain.model.LocationPoint

/** Finds the road between two points, e.g. to redraw where GPS dropped out during a ride. */
interface RoadPathFinder {
    /** The road's shape from [from] to [to], or null when no router could answer. */
    suspend fun roadPath(from: LocationPoint, to: LocationPoint): List<LocationPoint>?
}
