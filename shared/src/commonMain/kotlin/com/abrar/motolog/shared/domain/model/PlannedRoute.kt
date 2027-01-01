package com.abrar.motolog.shared.domain.model

import kotlinx.serialization.Serializable

/**
 * A calculated motorcycle navigation route returned by a routing provider.
 *
 * @property id Unique identifier for the route session.
 * @property geometry Ordered list of route coordinates.
 * @property totalDistanceMeters Total route distance in meters.
 * @property expectedDurationSeconds Estimated travel time in seconds.
 * @property bounds Bounding box covering the entire route geometry for map camera framing.
 * @property instructions Turn-by-turn guidance maneuvers along the route.
 * @property providerAttribution Attribution or copyright string required by the routing provider.
 * @property calculatedAtTimestamp UTC timestamp (ms) when route was computed.
 * @property legs One entry per stretch between consecutive points (origin, stops, destination) when
 *   the router reports them; empty when unknown. A route with N stops has N + 1 legs.
 * @property stops The stops this route rides through, in order (not the origin or destination).
 */
@Serializable
data class PlannedRoute(
    val id: String,
    val geometry: List<LocationPoint>,
    val totalDistanceMeters: Double,
    val expectedDurationSeconds: Long,
    val bounds: RouteBoundingBox? = null,
    val instructions: List<RouteInstruction> = emptyList(),
    val providerAttribution: String? = null,
    val calculatedAtTimestamp: Long = 0L,
    val legs: List<RouteLeg> = emptyList(),
    val stops: List<RouteStop> = emptyList()
)

/**
 * One stretch of a multi-stop route.
 *
 * @property endPointIndex Index in [PlannedRoute.geometry] where this leg ends (a stop or the destination).
 */
@Serializable
data class RouteLeg(
    val distanceMeters: Double,
    val durationSeconds: Long,
    val endPointIndex: Int
)

/**
 * A stop on the way to the destination.
 *
 * @property number The rider-facing number ("Stop 2"). It stays the same after a reroute drops
 *   stops already reached, so the remaining stops keep their names.
 */
@Serializable
data class RouteStop(
    val number: Int,
    val name: String,
    val latitude: Double,
    val longitude: Double
) {
    val label: String get() = "Stop $number"

    fun toLocationPoint(): LocationPoint = LocationPoint(latitude = latitude, longitude = longitude)
}

/**
 * Attaches the rider's [stops] to a route a router planned through them, and names each stop's
 * arrival instruction after it ("Arrive at Stop 2"). Routers only know coordinates; the names come
 * from the destination screen (or from the previous route on a reroute).
 */
fun PlannedRoute.withStops(stops: List<RouteStop>): PlannedRoute = copy(
    stops = stops,
    instructions = instructions.map { instruction ->
        val stop = instruction.stopIndex?.let { stops.getOrNull(it) }
        if (instruction.maneuverType == ManeuverType.ARRIVE && stop != null) {
            instruction.copy(instructionText = "Arrive at ${stop.label}")
        } else instruction
    }
)

/**
 * Index in [geometry] of each of [points], searched in order and only forward from the previous
 * match, so a route that comes back past an earlier stop still places each stop on the right pass.
 */
fun legEndIndices(geometry: List<LocationPoint>, points: List<LocationPoint>): List<Int> {
    if (geometry.isEmpty()) return points.map { 0 }
    var from = 0
    return points.map { p ->
        var best = from
        var bestD = Double.MAX_VALUE
        for (i in from..geometry.lastIndex) {
            val dLat = geometry[i].latitude - p.latitude
            val dLon = (geometry[i].longitude - p.longitude) * kotlin.math.cos(p.latitude * kotlin.math.PI / 180.0)
            val d = dLat * dLat + dLon * dLon
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        from = best
        best
    }
}

/**
 * Latitude/Longitude bounding box encompassing a route.
 */
@Serializable
data class RouteBoundingBox(
    val minLatitude: Double,
    val minLongitude: Double,
    val maxLatitude: Double,
    val maxLongitude: Double
)

/**
 * A discrete navigation maneuver / instruction along a route.
 *
 * @property maneuverType Classification of the maneuver (e.g. turn, continue, roundabout).
 * @property streetName Name of the road or street being entered.
 * @property distanceMeters Distance in meters from this instruction to the next.
 * @property durationSeconds Expected duration in seconds to traverse this step.
 * @property instructionText Human-readable guidance text (e.g., "Turn right onto Ring Road").
 * @property pointIndex Index in [PlannedRoute.geometry] where this maneuver occurs.
 * @property bearingDegrees Expected heading/bearing after executing this maneuver (0..360°).
 * @property stopIndex For an ARRIVE at one of the route's stops: its index in [PlannedRoute.stops].
 *   Null for the final destination and for every other maneuver.
 */
@Serializable
data class RouteInstruction(
    val maneuverType: ManeuverType,
    val streetName: String? = null,
    val distanceMeters: Double = 0.0,
    val durationSeconds: Long = 0L,
    val instructionText: String = "",
    val pointIndex: Int = 0,
    val bearingDegrees: Double? = null,
    val stopIndex: Int? = null
)

/**
 * Categorization of turn-by-turn maneuvers.
 */
@Serializable
enum class ManeuverType {
    DEPART,
    CONTINUE,
    TURN_SLIGHT_LEFT,
    TURN_LEFT,
    TURN_SHARP_LEFT,
    TURN_SLIGHT_RIGHT,
    TURN_RIGHT,
    TURN_SHARP_RIGHT,
    U_TURN,
    ROUNDABOUT,
    MERGE,
    RAMP,
    FORK,
    ARRIVE,
    UNKNOWN
}

/**
 * Returns a copy of this route with at most roughly [maxPoints] geometry vertices, keeping the
 * first and last vertex and every instruction's maneuver vertex, and remapping each
 * [RouteInstruction.pointIndex] onto the reduced geometry.
 *
 * Any code that thins a planned route's polyline (for rendering, storage or transfer) must go
 * through this function: thinning the geometry alone leaves instruction indices pointing at the
 * old vertex numbering, which makes progress matching treat every maneuver as already passed and
 * report the final "Arrive at destination" instruction as the next one.
 */
fun PlannedRoute.withSimplifiedGeometry(maxPoints: Int): PlannedRoute {
    if (geometry.size <= maxPoints || maxPoints < 2) return this
    val lastIndex = geometry.lastIndex
    val keep = mutableSetOf(0, lastIndex)
    instructions.forEach { keep.add(it.pointIndex.coerceIn(0, lastIndex)) }
    legs.forEach { keep.add(it.endPointIndex.coerceIn(0, lastIndex)) }
    val stride = ((geometry.size + maxPoints - 1) / maxPoints).coerceAtLeast(1)
    for (i in 0..lastIndex step stride) keep.add(i)

    val kept = keep.sorted()
    val newIndexOf = HashMap<Int, Int>(kept.size)
    kept.forEachIndexed { newIdx, oldIdx -> newIndexOf[oldIdx] = newIdx }

    return copy(
        geometry = kept.map { geometry[it] },
        instructions = instructions.map { instruction ->
            instruction.copy(pointIndex = newIndexOf.getValue(instruction.pointIndex.coerceIn(0, lastIndex)))
        },
        legs = legs.map { leg -> leg.copy(endPointIndex = newIndexOf.getValue(leg.endPointIndex.coerceIn(0, lastIndex))) }
    )
}
