package com.abrar.motolog.data.routing.offline

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteBoundingBox
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteLeg
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.legEndIndices
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * Turns BRouter's GeoJSON output (FormatJson, turn-instruction mode 9) into a [PlannedRoute].
 *
 * The parts used:
 * - `geometry.coordinates`: `[lon, lat, elevation]` per track point.
 * - `properties.track-length` (m) and `properties.total-time` (s).
 * - `properties.voicehints`: `[pointIndex, command, roundaboutExit, metersToNextHint, angle, ...]`,
 *   one per junction, with BRouter's command codes (see [maneuverFor]).
 *
 * BRouter's road data has no street names, so instructions name the maneuver only.
 */
object BRouterRouteParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** BRouter's `lonlats` value: origin, each stop, destination as `lon,lat` joined by `|`. */
    fun lonLats(request: RouteRequest): String =
        request.allPoints.joinToString("|") { "${it.longitude},${it.latitude}" }

    /**
     * @param stops The request's stops, in order. BRouter returns one track through them all; each
     *   stop is placed on it and gets an "Arrive at Stop n" instruction and a leg boundary.
     */
    fun parse(geoJson: String, routeId: String, nowMs: Long, stops: List<LocationPoint> = emptyList()): PlannedRoute {
        val feature = json.parseToJsonElement(geoJson).jsonObject["features"]!!.jsonArray.first().jsonObject
        val properties = feature["properties"]!!.jsonObject
        val coordinates = feature["geometry"]!!.jsonObject["coordinates"]!!.jsonArray

        val geometry = coordinates.map { c ->
            val p = c.jsonArray
            LocationPoint(
                latitude = p[1].jsonPrimitive.doubleOrNull ?: 0.0,
                longitude = p[0].jsonPrimitive.doubleOrNull ?: 0.0,
                altitudeMeters = p.getOrNull(2)?.jsonPrimitive?.doubleOrNull
            )
        }
        require(geometry.size >= 2) { "BRouter returned an empty track" }

        val totalDistance = properties.number("track-length") ?: 0.0
        val totalSeconds = properties.number("total-time") ?: 0.0
        val secondsPerMeter = if (totalDistance > 0) totalSeconds / totalDistance else 0.0

        val hints = (properties["voicehints"] as? JsonArray).orEmpty().mapNotNull { h ->
            val a = h.jsonArray
            val index = a.getOrNull(0)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val command = a.getOrNull(1)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            Hint(
                pointIndex = index.coerceIn(0, geometry.lastIndex),
                command = command,
                exit = a.getOrNull(2)?.jsonPrimitive?.intOrNull ?: 0
            )
        }

        // "Continue straight" hints (command 1) mark junctions the route goes straight through;
        // announcing each would be noise, so only real maneuvers become instructions.
        val stopIndices = if (stops.isEmpty()) emptyList() else legEndIndices(geometry, stops)
            .map { it.coerceIn(1, (geometry.lastIndex - 1).coerceAtLeast(1)) }
        val turnManeuvers = hints
            .mapNotNull { h -> maneuverFor(h.command)?.takeIf { h.command != 1 }?.let { h to it } }
            .filter { (h, _) -> h.pointIndex in 1 until geometry.lastIndex }
            .distinctBy { (h, _) -> h.pointIndex }
        // Stop arrivals join the maneuvers, in order along the track (an arrival before a turn at the same point).
        val stopManeuvers = stopIndices.mapIndexed { k, index ->
            Hint(pointIndex = index, command = STOP_COMMAND, exit = k) to ManeuverType.ARRIVE
        }
        val maneuvers = (turnManeuvers + stopManeuvers)
            .sortedWith(compareBy({ it.first.pointIndex }, { if (it.first.command == STOP_COMMAND) 0 else 1 }))

        val starts = listOf(0) + maneuvers.map { it.first.pointIndex }
        val legMeters = starts.mapIndexed { k, from ->
            distanceAlong(geometry, from, starts.getOrElse(k + 1) { geometry.lastIndex })
        }

        val instructions = buildList {
            add(
                RouteInstruction(
                    maneuverType = ManeuverType.DEPART,
                    distanceMeters = legMeters[0],
                    durationSeconds = (legMeters[0] * secondsPerMeter).toLong(),
                    instructionText = "Start riding",
                    pointIndex = 0
                )
            )
            maneuvers.forEachIndexed { k, (hint, type) ->
                val meters = legMeters[k + 1]
                val isStop = hint.command == STOP_COMMAND
                add(
                    RouteInstruction(
                        maneuverType = type,
                        distanceMeters = meters,
                        durationSeconds = (meters * secondsPerMeter).toLong(),
                        instructionText = if (isStop) "Arrive at Stop ${hint.exit + 1}" else textFor(hint.command, hint.exit),
                        pointIndex = hint.pointIndex,
                        stopIndex = if (isStop) hint.exit else null
                    )
                )
            }
            add(
                RouteInstruction(
                    maneuverType = ManeuverType.ARRIVE,
                    instructionText = "Arrive at destination",
                    pointIndex = geometry.lastIndex
                )
            )
        }

        return PlannedRoute(
            id = routeId,
            geometry = geometry,
            totalDistanceMeters = totalDistance,
            expectedDurationSeconds = totalSeconds.toLong(),
            bounds = RouteBoundingBox(
                minLatitude = geometry.minOf { it.latitude },
                minLongitude = geometry.minOf { it.longitude },
                maxLatitude = geometry.maxOf { it.latitude },
                maxLongitude = geometry.maxOf { it.longitude }
            ),
            instructions = instructions,
            legs = legsFor(geometry, stopIndices, totalDistance, secondsPerMeter),
            providerAttribution = "BRouter · © OpenStreetMap contributors",
            calculatedAtTimestamp = nowMs
        )
    }

    private data class Hint(val pointIndex: Int, val command: Int, val exit: Int)

    /** Not a BRouter code: marks a stop arrival among the maneuvers ([Hint.exit] holds the stop index). */
    private const val STOP_COMMAND = -1

    /** Legs split at the stops, their lengths scaled so they add up to BRouter's track length. */
    private fun legsFor(
        geometry: List<LocationPoint>,
        stopIndices: List<Int>,
        totalDistance: Double,
        secondsPerMeter: Double
    ): List<RouteLeg> {
        if (stopIndices.isEmpty()) return emptyList()
        val ends = stopIndices + geometry.lastIndex
        val polylineTotal = distanceAlong(geometry, 0, geometry.lastIndex)
        val scale = if (polylineTotal > 0 && totalDistance > 0) totalDistance / polylineTotal else 1.0
        var from = 0
        return ends.map { end ->
            val meters = distanceAlong(geometry, from, end) * scale
            from = end
            RouteLeg(distanceMeters = meters, durationSeconds = (meters * secondsPerMeter).toLong(), endPointIndex = end)
        }
    }

    /** BRouter VoiceHint command codes. END (100) and off-route (12) produce no instruction. */
    internal fun maneuverFor(command: Int): ManeuverType? = when (command) {
        1 -> ManeuverType.CONTINUE            // C: straight on
        2 -> ManeuverType.TURN_LEFT           // TL
        3 -> ManeuverType.TURN_SLIGHT_LEFT    // TSLL
        4 -> ManeuverType.TURN_SHARP_LEFT     // TSHL
        5 -> ManeuverType.TURN_RIGHT          // TR
        6 -> ManeuverType.TURN_SLIGHT_RIGHT   // TSLR
        7 -> ManeuverType.TURN_SHARP_RIGHT    // TSHR
        8 -> ManeuverType.FORK                // KL: keep left
        9 -> ManeuverType.FORK                // KR: keep right
        10, 11, 15 -> ManeuverType.U_TURN     // TLU, TRU, TU
        13, 14 -> ManeuverType.ROUNDABOUT     // RNDB, RNLB
        16 -> ManeuverType.CONTINUE           // BL: beeline (no road data)
        17 -> ManeuverType.RAMP               // EL: exit left
        18 -> ManeuverType.RAMP               // ER: exit right
        else -> null
    }

    internal fun textFor(command: Int, exit: Int): String = when (command) {
        1 -> "Continue straight"
        2 -> "Turn left"
        3 -> "Turn slightly left"
        4 -> "Turn sharp left"
        5 -> "Turn right"
        6 -> "Turn slightly right"
        7 -> "Turn sharp right"
        8 -> "Keep left"
        9 -> "Keep right"
        10, 11, 15 -> "Make a U-turn"
        13, 14 -> if (exit != 0) "At the roundabout, take the ${ordinal(abs(exit))} exit" else "Enter the roundabout"
        16 -> "Continue"
        17 -> "Take the exit on the left"
        18 -> "Take the exit on the right"
        else -> "Continue"
    }

    private fun ordinal(n: Int): String = when {
        n % 100 in 11..13 -> "${n}th"
        n % 10 == 1 -> "${n}st"
        n % 10 == 2 -> "${n}nd"
        n % 10 == 3 -> "${n}rd"
        else -> "${n}th"
    }

    private fun JsonObject.number(key: String): Double? =
        this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()

    private fun distanceAlong(points: List<LocationPoint>, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in (from + 1)..to.coerceAtMost(points.lastIndex)) sum += haversine(points[i - 1], points[i])
        return sum
    }

    private fun haversine(a: LocationPoint, b: LocationPoint): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(a.latitude)) * Math.cos(Math.toRadians(b.latitude)) *
            Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(h))
    }
}
