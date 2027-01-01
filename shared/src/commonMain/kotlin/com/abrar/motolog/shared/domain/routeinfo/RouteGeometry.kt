package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Small geometry helpers for looking at things along a planned route: distances along the
 * polyline, simplifying it, projecting a point onto it and finding the point at a given distance.
 *
 * Distances are in metres. Projection uses a local flat approximation per segment, which is
 * accurate to well under a metre for the short segments of a road route.
 */
object RouteGeometry {

    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(a: Coordinates, b: Coordinates): Double {
        val dLat = (b.latitude - a.latitude).toRadians()
        val dLon = (b.longitude - a.longitude).toRadians()
        val lat1 = a.latitude.toRadians()
        val lat2 = b.latitude.toRadians()
        val h = (sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2))
            .coerceIn(0.0, 1.0)
        return 2 * EARTH_RADIUS_METERS * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Distance from the start of [points] to each vertex; the first entry is 0. */
    fun cumulativeDistances(points: List<Coordinates>): DoubleArray {
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) {
            out[i] = out[i - 1] + distanceMeters(points[i - 1], points[i])
        }
        return out
    }

    /**
     * Douglas-Peucker simplification. Returns the kept vertex indices (always including the first
     * and last), in order.
     */
    fun simplifyIndices(points: List<Coordinates>, toleranceMeters: Double): List<Int> {
        if (points.size <= 2) return points.indices.toList()
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to points.lastIndex)
        while (stack.isNotEmpty()) {
            val (start, end) = stack.removeLast()
            if (end - start < 2) continue
            var maxDist = -1.0
            var maxIndex = -1
            for (i in start + 1 until end) {
                val d = offsetFromSegment(points[i], points[start], points[end])
                if (d > maxDist) {
                    maxDist = d
                    maxIndex = i
                }
            }
            if (maxDist > toleranceMeters && maxIndex > 0) {
                keep[maxIndex] = true
                stack.addLast(start to maxIndex)
                stack.addLast(maxIndex to end)
            }
        }
        return keep.indices.filter { keep[it] }
    }

    /**
     * Simplifies [points] to at most [maxPoints] vertices, starting at [startToleranceMeters]
     * and doubling the tolerance until the result fits.
     */
    fun simplify(
        points: List<Coordinates>,
        maxPoints: Int,
        startToleranceMeters: Double = 25.0
    ): List<Coordinates> {
        if (points.size <= maxPoints || points.size <= 2) return points
        var tolerance = startToleranceMeters
        var kept = simplifyIndices(points, tolerance)
        var guard = 0
        while (kept.size > maxPoints && guard < 30) {
            tolerance *= 2
            kept = simplifyIndices(points, tolerance)
            guard++
        }
        return kept.map { points[it] }
    }

    /** Where a point lies relative to a route. */
    data class Projection(
        /** Distance along the route from its start to the closest point on it. */
        val alongMeters: Double,
        /** Straight-line distance from the point to that closest point. */
        val offsetMeters: Double
    )

    /**
     * Projects [point] onto the polyline [route] (with [cumulative] from [cumulativeDistances]).
     * Returns null for an empty route.
     */
    fun project(
        point: Coordinates,
        route: List<Coordinates>,
        cumulative: DoubleArray = cumulativeDistances(route)
    ): Projection? {
        if (route.isEmpty()) return null
        if (route.size == 1) return Projection(0.0, distanceMeters(point, route[0]))
        var best: Projection? = null
        for (i in 0 until route.lastIndex) {
            val a = route[i]
            val b = route[i + 1]
            val t = segmentFraction(point, a, b)
            val closest = lerp(a, b, t)
            val offset = distanceMeters(point, closest)
            if (best == null || offset < best.offsetMeters) {
                val segLen = cumulative[i + 1] - cumulative[i]
                best = Projection(alongMeters = cumulative[i] + segLen * t, offsetMeters = offset)
            }
        }
        return best
    }

    /** The point [alongMeters] from the start of [route], clamped to the route's ends. */
    fun pointAtDistance(
        route: List<Coordinates>,
        alongMeters: Double,
        cumulative: DoubleArray = cumulativeDistances(route)
    ): Coordinates? {
        if (route.isEmpty()) return null
        if (alongMeters <= 0.0) return route.first()
        if (alongMeters >= cumulative.last()) return route.last()
        // Binary search for the segment containing alongMeters.
        var lo = 0
        var hi = route.lastIndex
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (cumulative[mid] <= alongMeters) lo = mid else hi = mid
        }
        val segLen = cumulative[hi] - cumulative[lo]
        val t = if (segLen <= 0.0) 0.0 else (alongMeters - cumulative[lo]) / segLen
        return lerp(route[lo], route[hi], t)
    }

    private fun offsetFromSegment(p: Coordinates, a: Coordinates, b: Coordinates): Double =
        distanceMeters(p, lerp(a, b, segmentFraction(p, a, b)))

    /** Fraction 0..1 along a→b of the point closest to p, in a local flat projection. */
    private fun segmentFraction(p: Coordinates, a: Coordinates, b: Coordinates): Double {
        val cosLat = cos(a.latitude.toRadians())
        val bx = (b.longitude - a.longitude) * cosLat
        val by = b.latitude - a.latitude
        val px = (p.longitude - a.longitude) * cosLat
        val py = p.latitude - a.latitude
        val len2 = bx * bx + by * by
        if (len2 <= 0.0) return 0.0
        return ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
    }

    private fun lerp(a: Coordinates, b: Coordinates, t: Double): Coordinates = Coordinates(
        latitude = a.latitude + (b.latitude - a.latitude) * t,
        longitude = a.longitude + (b.longitude - a.longitude) * t
    )

    private fun Double.toRadians(): Double = this / 180.0 * PI
}
