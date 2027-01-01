package com.abrar.motolog.shared.domain.model

/** Pure route data prepared for map rendering. */
data class RouteMapData(
    val segments: List<RouteMapSegment>,
    val start: RouteMapPoint?,
    val end: RouteMapPoint?,
    val minSpeedKmh: Double,
    val maxSpeedKmh: Double,
    /**
     * The whole track as continuous lines (recorded stretches joined across bridged gaps),
     * drawn under the speed colours so the route never looks broken when zoomed out.
     */
    val outline: List<List<RouteMapPoint>> = emptyList()
)

data class RouteMapSegment(
    val speedBucket: Int,
    val points: List<RouteMapPoint>
)

data class RouteMapPoint(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Double
)
