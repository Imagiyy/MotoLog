package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.model.FuelFill
import kotlin.math.roundToInt

/** A fuel station (petrol bunk) from OpenStreetMap. */
data class FuelStation(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val name: String? = null,
    val brand: String? = null,
    val operator: String? = null,
    val openingHours: String? = null
) {
    val coordinates: Coordinates get() = Coordinates(latitude, longitude)

    /** What to call it in a list: its name, else its brand, else a plain "Fuel station". */
    val displayName: String
        get() = name?.takeIf { it.isNotBlank() }
            ?: brand?.takeIf { it.isNotBlank() }
            ?: operator?.takeIf { it.isNotBlank() }
            ?: "Fuel station"

    /** The brand, shown under the name, when it adds something the name doesn't already say. */
    val brandLabel: String?
        get() {
            val b = brand?.takeIf { it.isNotBlank() } ?: return null
            val n = name ?: return null
            return if (n.contains(b, ignoreCase = true)) null else b
        }
}

/** A station placed on the route. */
data class StationOnRoute(
    val station: FuelStation,
    /** Distance from the route start to where the station sits beside the route. */
    val alongMeters: Double,
    /** Straight-line distance off the route; the detour is roughly twice this. */
    val offsetMeters: Double
) {
    /** There-and-back distance to leave the route, reach the station and return. */
    val detourMeters: Double get() = offsetMeters * 2
}

/** A stretch of route with no fuel station. */
data class FuelGap(val startMeters: Double, val endMeters: Double) {
    val lengthMeters: Double get() = endMeters - startMeters
}

/** Fuel stations along one route and the longest stretch without one. */
data class FuelAlongRoute(
    val stations: List<StationOnRoute>,
    val routeLengthMeters: Double,
    val longestGap: FuelGap
) {
    /** The first station at least [aheadOfMeters] along the route, if any. */
    fun nextStationAfter(aheadOfMeters: Double): StationOnRoute? =
        stations.firstOrNull { it.alongMeters >= aheadOfMeters }
}

object FuelAlongRouteCalculator {

    /** Stations further than this from the route are not "on the way". */
    const val DEFAULT_MAX_OFFSET_METERS = 500.0

    /** Two results closer than this are the same bunk (OSM often maps it as a node and an area). */
    private const val SAME_STATION_METERS = 60.0

    fun compute(
        route: List<Coordinates>,
        stations: List<FuelStation>,
        maxOffsetMeters: Double = DEFAULT_MAX_OFFSET_METERS
    ): FuelAlongRoute {
        val cumulative = RouteGeometry.cumulativeDistances(route)
        val length = cumulative.lastOrNull() ?: 0.0

        val placed = stations
            .distinctBy { it.id }
            .mapNotNull { station ->
                val p = RouteGeometry.project(station.coordinates, route, cumulative) ?: return@mapNotNull null
                if (p.offsetMeters > maxOffsetMeters) null
                else StationOnRoute(station, p.alongMeters, p.offsetMeters)
            }
            .sortedBy { it.alongMeters }

        val deduped = mutableListOf<StationOnRoute>()
        for (candidate in placed) {
            val duplicate = deduped.indexOfLast {
                RouteGeometry.distanceMeters(it.station.coordinates, candidate.station.coordinates) < SAME_STATION_METERS
            }
            if (duplicate < 0) {
                deduped += candidate
            } else if (deduped[duplicate].station.name.isNullOrBlank() && !candidate.station.name.isNullOrBlank()) {
                // Keep whichever copy has a name.
                deduped[duplicate] = candidate
            }
        }

        return FuelAlongRoute(
            stations = deduped,
            routeLengthMeters = length,
            longestGap = longestGap(deduped.map { it.alongMeters }, length)
        )
    }

    /** Longest stretch between stations, counting start → first station and last station → end. */
    fun longestGap(stationAlongMeters: List<Double>, routeLengthMeters: Double): FuelGap {
        val marks = buildList {
            add(0.0)
            stationAlongMeters.sorted().forEach { add(it.coerceIn(0.0, routeLengthMeters)) }
            add(routeLengthMeters)
        }
        var best = FuelGap(0.0, 0.0)
        for (i in 1 until marks.size) {
            val gap = FuelGap(marks[i - 1], marks[i])
            if (gap.lengthMeters > best.lengthMeters) best = gap
        }
        return best
    }
}

/**
 * Rough range of the rider's bike from their own fuel log: the biggest full-tank fill they have
 * logged (a lower bound for the tank size) times their average km per litre. Null when the log
 * doesn't say enough.
 */
object FuelRangeEstimator {
    private const val MIN_SENSIBLE_FILL_LITRES = 3.0

    fun estimateRangeKm(fills: List<FuelFill>, averageKmPerLitre: Double?): Double? {
        val kmpl = averageKmPerLitre?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val biggestFill = fills.filter { it.isFullTank }.maxOfOrNull { it.litres } ?: return null
        if (biggestFill < MIN_SENSIBLE_FILL_LITRES) return null
        return biggestFill * kmpl
    }

    /** True when the longest gap uses more than [share] of the range. */
    fun gapTooLong(longestGapMeters: Double, rangeKm: Double?, share: Double = 0.8): Boolean =
        rangeKm != null && longestGapMeters / 1000.0 > rangeKm * share
}

object FuelSummaryText {

    fun summary(fuel: FuelAlongRoute, useMetric: Boolean = true): String {
        val count = fuel.stations.size
        if (count == 0) return "No fuel stations found near this route"
        val stations = if (count == 1) "1 fuel station on the way" else "$count fuel stations on the way"
        val gap = fuel.longestGap
        val where = when {
            gap.startMeters <= 0.0 -> "from the start"
            else -> "after ${distanceLabel(gap.startMeters, useMetric)}"
        }
        return "$stations · longest gap ${distanceLabel(gap.lengthMeters, useMetric, prefix = false)} ($where)"
    }

    fun rangeWarning(rangeKm: Double, useMetric: Boolean = true): String {
        val range = if (useMetric) "${rangeKm.roundToInt()} km" else "${(rangeKm * KM_TO_MI).roundToInt()} mi"
        return "The longest gap is close to your bike's range (about $range). Fill up before it."
    }

    /** "km 120" (a position along the route) or, with [prefix] false, "120 km" (a length). */
    fun distanceLabel(meters: Double, useMetric: Boolean, prefix: Boolean = true): String {
        val value = if (useMetric) meters / 1000.0 else meters / 1000.0 * KM_TO_MI
        val unit = if (useMetric) "km" else "mi"
        val rounded = if (value < 10) ((value * 10).roundToInt() / 10.0).let { trimZero(it) } else value.roundToInt().toString()
        return if (prefix) "$unit $rounded" else "$rounded $unit"
    }

    private fun trimZero(v: Double): String {
        val s = v.toString()
        return if (s.endsWith(".0")) s.dropLast(2) else s
    }

    private const val KM_TO_MI = 0.621371
}
