package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.PlannedRoute
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Heading helpers for rerouting: which way a route leaves its start, and which of several candidate
 * routes continues in the rider's direction of travel instead of turning them around.
 */
object RouteHeading {

    /** Routes whose first [START_LOOKAHEAD_METERS] point more than this far from the heading turn the rider around. */
    const val MAX_START_HEADING_DIFF_DEGREES: Double = 100.0

    /** Distance along the route used to measure its initial direction (skips the snap-to-road stub). */
    const val START_LOOKAHEAD_METERS: Double = 40.0

    /** A U-turn instruction within this distance of the start counts as "turn around". */
    const val EARLY_U_TURN_METERS: Double = 150.0

    /** Initial great-circle bearing from [from] to [to], 0-360 clockwise from north. */
    fun bearingDegrees(from: LocationPoint, to: LocationPoint): Double {
        val lat1 = from.latitude * PI / 180.0
        val lat2 = to.latitude * PI / 180.0
        val dLon = (to.longitude - from.longitude) * PI / 180.0
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return normalize(atan2(y, x) * 180.0 / PI)
    }

    /** Smallest absolute difference between two bearings, 0-180. */
    fun angleDifference(a: Double, b: Double): Double {
        val d = abs(normalize(a) - normalize(b)) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    fun normalize(degrees: Double): Double {
        val r = degrees % 360.0
        return if (r < 0.0) r + 360.0 else r
    }

    /**
     * Direction the route leaves its first point, measured to the first geometry point at least
     * [START_LOOKAHEAD_METERS] along it (or the last point of a shorter route). Null for a route
     * with fewer than two distinct points.
     */
    fun initialBearing(route: PlannedRoute, lookaheadMeters: Double = START_LOOKAHEAD_METERS): Double? {
        val geometry = route.geometry
        if (geometry.size < 2) return null
        val start = geometry.first()
        var travelled = 0.0
        var target: LocationPoint? = null
        for (i in 1 until geometry.size) {
            travelled += RideCalculator.haversineDistanceMeters(
                geometry[i - 1].latitude, geometry[i - 1].longitude,
                geometry[i].latitude, geometry[i].longitude
            )
            target = geometry[i]
            if (travelled >= lookaheadMeters) break
        }
        if (target == null || travelled < 1.0) return null
        return bearingDegrees(start, target)
    }

    /** True when the route turns the rider around near its start, judged by geometry or by an early U-turn step. */
    fun turnsRiderAround(route: PlannedRoute, headingDegrees: Double): Boolean {
        val early = route.instructions.firstOrNull { it.maneuverType != ManeuverType.DEPART }
        if (early != null && early.maneuverType == ManeuverType.U_TURN) {
            val distanceBefore = route.instructions
                .takeWhile { it !== early }
                .sumOf { it.distanceMeters }
            if (distanceBefore <= EARLY_U_TURN_METERS) return true
        }
        val start = initialBearing(route) ?: return false
        return angleDifference(start, headingDegrees) > MAX_START_HEADING_DIFF_DEGREES
    }

    /**
     * Picks the first candidate that continues in the rider's direction of travel. Falls back to the
     * provider's first choice when the heading is unknown or every candidate turns around (a dead end
     * or a one-way the rider entered against its direction really does need a U-turn).
     */
    fun pickRouteForHeading(routes: List<PlannedRoute>, headingDegrees: Double?): PlannedRoute? {
        if (routes.isEmpty()) return null
        if (headingDegrees == null || !headingDegrees.isFinite()) return routes.first()
        return routes.firstOrNull { !turnsRiderAround(it, headingDegrees) } ?: routes.first()
    }
}
