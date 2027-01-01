package com.abrar.motolog.data.routing

import com.abrar.motolog.shared.domain.diagnostics.NavigationDiagnostics
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteBoundingBox
import com.abrar.motolog.shared.domain.model.RouteInstruction
import com.abrar.motolog.shared.domain.model.RouteLeg
import com.abrar.motolog.shared.domain.model.legEndIndices
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Online fallback router: the public OSRM server (router.project-osrm.org, OpenStreetMap data,
 * no key). Used only when the phone's own router cannot plan the trip, e.g. road data for the
 * area is not downloaded yet. Needs internet; the server is a free demo with fair-use limits.
 */
@Singleton
class OsrmRoutingRepository @Inject constructor(
    private val httpTransport: HttpTransport,
    private val diagnostics: NavigationDiagnostics = NavigationDiagnostics()
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val activeJobs = Collections.synchronizedSet(mutableSetOf<Job>())

    private suspend inline fun <T> withTrackedRequest(block: () -> T): T {
        val currentJob = coroutineContext[Job]
        if (currentJob != null) activeJobs.add(currentJob)
        return try {
            block()
        } finally {
            if (currentJob != null) activeJobs.remove(currentJob)
        }
    }

    fun cancelActiveRequests() {
        val jobsSnapshot = synchronized(activeJobs) { activeJobs.toList() }
        jobsSnapshot.forEach { it.cancel() }
    }

    suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>> {
        return try {
            val url = buildRouteUrl(request)
            val response = withTrackedRequest { httpTransport.get(url) }

            if (response.statusCode !in 200..299) {
                // OSRM errors look like {"code":"NoRoute","message":"..."}.
                val errorMsg = runCatching {
                    json.parseToJsonElement(response.body).jsonObject["message"]?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: "HTTP ${response.statusCode}"
                diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.OTHER)
                return Result.failure(RoutingError.ProviderError(response.statusCode, errorMsg))
            }

            val dto = try {
                json.decodeFromString<OsrmRouteResponseDto>(response.body)
            } catch (e: Exception) {
                diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.OTHER)
                return Result.failure(
                    RoutingError.ProviderError(response.statusCode, "Failed to parse OSM route: ${e.message}")
                )
            }

            if (dto.routes.isEmpty() || dto.code != "Ok") {
                diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.NO_ROUTE)
                return Result.failure(RoutingError.NoRouteFound(dto.message ?: "No route found between locations"))
            }

            val routes = dto.routes.map { route ->
                mapOsrmRouteToPlannedRoute(route, request)
            }

            diagnostics.recordRouteSuccess()
            Result.success(routes)
        } catch (e: SocketTimeoutException) {
            diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.TIMEOUT)
            Result.failure(RoutingError.Timeout("Routing request timed out"))
        } catch (e: CancellationException) {
            diagnostics.recordCancellation()
            Result.failure(RoutingError.RequestCancelled())
        } catch (e: IOException) {
            diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.NETWORK)
            Result.failure(RoutingError.NetworkError("Network error calculating route: ${e.message}", e))
        } catch (e: Exception) {
            diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.OTHER)
            Result.failure(RoutingError.ProviderError(500, e.message ?: "Unknown routing error"))
        }
    }

    /**
     * `route/v1/driving/lon,lat;lon,lat;...` through the origin, every stop and the destination.
     *
     * bearings=<deg>,<range> restricts which way the start may be snapped and left; OSRM wants one
     * entry per coordinate, so only the origin gets the heading and the others are left empty.
     * Alternatives give a forward-continuing candidate when the best route turns around, but OSRM
     * never returns alternatives for routes with stops, so they are not asked for then.
     */
    internal fun buildRouteUrl(request: RouteRequest): String {
        val points = request.allPoints
        val coordinates = points.joinToString(";") { "${it.longitude},${it.latitude}" }
        val heading = request.originHeadingDegrees?.takeIf { it.isFinite() }
        val hasStops = request.waypoints.isNotEmpty()
        val params = buildString {
            append("?overview=full&geometries=polyline&steps=true")
            if (heading != null) {
                append("&bearings=")
                append("${((heading.roundToInt() % 360) + 360) % 360},$OSRM_BEARING_RANGE_DEGREES")
                append(";".repeat(points.size - 1))
            }
            if (!hasStops && (heading != null || request.alternatives)) append("&alternatives=true")
        }
        return "https://router.project-osrm.org/route/v1/driving/$coordinates$params"
    }

    private fun mapOsrmRouteToPlannedRoute(
        route: OsrmRouteDto,
        request: RouteRequest
    ): PlannedRoute {
        val decodedPoints = if (route.geometry.isNotBlank()) {
            PolylineDecoder.decode(route.geometry)
        } else {
            listOf(request.origin, request.destination)
        }

        val boundingBox = if (decodedPoints.isNotEmpty()) {
            RouteBoundingBox(
                minLatitude = decodedPoints.minOf { it.latitude },
                minLongitude = decodedPoints.minOf { it.longitude },
                maxLatitude = decodedPoints.maxOf { it.latitude },
                maxLongitude = decodedPoints.maxOf { it.longitude }
            )
        } else null

        val steps = route.legs.flatMap { it.steps }
        // Leg of each step: every leg but the last ends at one of the rider's stops.
        val stepLeg = route.legs.flatMapIndexed { legIdx, leg -> List(leg.steps.size) { legIdx } }
        val lastLeg = route.legs.lastIndex
        val stepPointIndices = resolveOsrmStepPointIndices(steps, decodedPoints)
        val instructions = steps.mapIndexed { stepIdx, step ->
            val targetPointIndex = stepPointIndices[stepIdx]
            val leg = stepLeg[stepIdx]
            val stopIndex = leg.takeIf { step.maneuver?.type == "arrive" && it < lastLeg }
            RouteInstruction(
                maneuverType = mapOsrmManeuver(step.maneuver?.type, step.maneuver?.modifier),
                streetName = step.name.takeIf { it.isNotBlank() } ?: step.ref,
                distanceMeters = step.distance,
                durationSeconds = step.duration.toLong(),
                instructionText = if (stopIndex != null) "Arrive at Stop ${stopIndex + 1}" else buildOsrmInstructionText(step),
                pointIndex = targetPointIndex,
                bearingDegrees = step.maneuver?.bearingAfter,
                stopIndex = stopIndex
            )
        }

        // Where each leg ends on the polyline: its last step (the arrival) for a stop, the end for the destination.
        var stepCursor = 0
        val legs = route.legs.mapIndexed { legIdx, leg ->
            stepCursor += leg.steps.size
            val end = if (legIdx == lastLeg || leg.steps.isEmpty() || decodedPoints.isEmpty()) {
                if (legIdx == lastLeg) decodedPoints.lastIndex.coerceAtLeast(0)
                else request.waypoints.getOrNull(legIdx)?.let { legEndIndices(decodedPoints, listOf(it)).first() } ?: 0
            } else {
                stepPointIndices[stepCursor - 1]
            }
            RouteLeg(distanceMeters = leg.distance, durationSeconds = leg.duration.toLong(), endPointIndex = end)
        }.takeIf { it.size > 1 }.orEmpty()

        return PlannedRoute(
            id = UUID.randomUUID().toString(),
            geometry = decodedPoints,
            totalDistanceMeters = route.distance,
            expectedDurationSeconds = route.duration.toLong(),
            bounds = boundingBox,
            instructions = instructions,
            legs = legs,
            providerAttribution = "Routing: OSRM · © OpenStreetMap contributors",
            calculatedAtTimestamp = System.currentTimeMillis()
        )
    }

    private fun mapOsrmManeuver(type: String?, modifier: String?): ManeuverType {
        return when (type) {
            "depart" -> ManeuverType.DEPART
            "arrive" -> ManeuverType.ARRIVE
            "roundabout", "rotary" -> ManeuverType.ROUNDABOUT
            "merge" -> ManeuverType.MERGE
            "fork" -> ManeuverType.FORK
            "ramp", "on ramp", "off ramp" -> ManeuverType.RAMP
            "turn", "end of road" -> when (modifier) {
                "slight left" -> ManeuverType.TURN_SLIGHT_LEFT
                "left" -> ManeuverType.TURN_LEFT
                "sharp left" -> ManeuverType.TURN_SHARP_LEFT
                "slight right" -> ManeuverType.TURN_SLIGHT_RIGHT
                "right" -> ManeuverType.TURN_RIGHT
                "sharp right" -> ManeuverType.TURN_SHARP_RIGHT
                "u turn" -> ManeuverType.U_TURN
                else -> ManeuverType.CONTINUE
            }
            else -> ManeuverType.CONTINUE
        }
    }

    private fun buildOsrmInstructionText(step: OsrmStepDto): String {
        val roadName = step.name.takeIf { it.isNotBlank() } ?: step.ref
        val modifier = step.maneuver?.modifier
        val type = step.maneuver?.type
        return when (type) {
            "arrive" -> "Arrive at destination"
            "depart" -> if (roadName != null) "Depart onto $roadName" else "Depart"
            "roundabout", "rotary" -> "Enter roundabout"
            "turn", "end of road" -> {
                val action = when (modifier) {
                    "slight left" -> "Turn slight left"
                    "left" -> "Turn left"
                    "sharp left" -> "Turn sharp left"
                    "slight right" -> "Turn slight right"
                    "right" -> "Turn right"
                    "sharp right" -> "Turn sharp right"
                    "u turn" -> "Make a U-turn"
                    else -> "Turn"
                }
                if (roadName != null) "$action onto $roadName" else action
            }
            "merge" -> if (roadName != null) "Merge onto $roadName" else "Merge"
            "fork" -> if (modifier != null) "Keep $modifier at fork" else "Keep at fork"
            "ramp", "on ramp", "off ramp" -> if (roadName != null) "Take ramp onto $roadName" else "Take ramp"
            "new name", "continue" -> if (roadName != null) "Continue onto $roadName" else "Continue straight"
            else -> if (roadName != null) "Continue onto $roadName" else "Continue"
        }
    }

    /**
     * Map every OSRM step to the index of its maneuver point in the route's overview polyline.
     *
     * Primary method: with `overview=full` the overview polyline is the concatenation of the step
     * polylines, consecutive steps sharing their boundary vertex, so step k starts at
     * sum(points(step j) - 1) for j < k. Each such index is cross-checked against the step's
     * maneuver location. When a step has no geometry or the check fails, the index is located by
     * searching forward for the maneuver location, taking the first vertex that matches it rather
     * than the global nearest: on divided highways with U-turns the route passes the same spot again
     * later, and jumping to that later pass would skip every instruction in between.
     */
    internal fun resolveOsrmStepPointIndices(
        steps: List<OsrmStepDto>,
        decodedPoints: List<LocationPoint>
    ): IntArray {
        val result = IntArray(steps.size)
        if (decodedPoints.isEmpty()) return result
        val lastIndex = decodedPoints.lastIndex
        var cursor = 0
        var cursorReliable = true
        steps.forEachIndexed { k, step ->
            val loc = step.maneuver?.location
                ?.takeIf { it.size >= 2 && it[0].isFinite() && it[1].isFinite() }
            val candidate = cursor.coerceIn(0, lastIndex)
            val index = when {
                step.maneuver?.type == "arrive" -> {
                    if (loc != null) findManeuverIndex(loc, decodedPoints, candidate) else lastIndex
                }
                loc == null -> if (cursorReliable) {
                    candidate
                } else {
                    // No geometry and no location: spread proportionally as a last resort.
                    maxOf(candidate, (k * lastIndex) / steps.size.coerceAtLeast(1))
                }
                cursorReliable && distanceTo(decodedPoints[candidate], loc) <= STEP_LOCATION_MATCH_METERS -> candidate
                else -> findManeuverIndex(loc, decodedPoints, candidate)
            }
            result[k] = index.coerceIn(0, lastIndex)

            val stepPointCount = step.geometry?.takeIf { it.isNotBlank() }
                ?.let { PolylineDecoder.decode(it).size } ?: 0
            if (step.maneuver?.type == "arrive") {
                // Arriving at a stop: its geometry is the stop point twice, and the next leg's
                // "depart" starts on that same vertex (the overview does not repeat it).
                cursor = result[k]
                cursorReliable = true
            } else if (stepPointCount >= 2) {
                cursor = result[k] + stepPointCount - 1
                cursorReliable = cursor <= lastIndex
            } else {
                cursor = result[k]
                cursorReliable = false
            }
        }
        // Instructions must be ordered along the route.
        for (k in 1 until result.size) {
            if (result[k] < result[k - 1]) result[k] = result[k - 1]
        }
        return result
    }

    private fun findManeuverIndex(loc: List<Double>, points: List<LocationPoint>, startIndex: Int): Int {
        var bestIdx = startIndex
        var bestDist = Double.MAX_VALUE
        for (i in startIndex until points.size) {
            val d = distanceTo(points[i], loc)
            if (d <= STEP_LOCATION_EXACT_METERS) return i
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun distanceTo(point: LocationPoint, loc: List<Double>): Double =
        RideCalculator.haversineDistanceMeters(point.latitude, point.longitude, loc[1], loc[0])

    internal companion object {
        /** OSRM bearing tolerance (+/- degrees) around the rider's heading at the start point. */
        const val OSRM_BEARING_RANGE_DEGREES = 60

        /** OSRM maneuver locations are polyline vertices; 1e-5 polyline precision is ~1.1 m. */
        const val STEP_LOCATION_EXACT_METERS = 3.0
        const val STEP_LOCATION_MATCH_METERS = 10.0
    }

    suspend fun calculateRoadDistances(
        origin: LocationPoint,
        destinations: List<LocationPoint>
    ): Result<List<Double?>> {
        if (destinations.isEmpty()) {
            return Result.success(emptyList())
        }

        if (!origin.latitude.isFinite() || !origin.longitude.isFinite() ||
            origin.latitude !in -90.0..90.0 || origin.longitude !in -180.0..180.0
        ) {
            return Result.failure(RoutingError.InvalidCoordinates())
        }

        val validIndexed = destinations.mapIndexedNotNull { index, dest ->
            if (dest.latitude.isFinite() && dest.longitude.isFinite() &&
                dest.latitude in -90.0..90.0 && dest.longitude in -180.0..180.0
            ) {
                index to dest
            } else null
        }

        if (validIndexed.isEmpty()) {
            return Result.success(List(destinations.size) { null })
        }

        return try {
            val coords = buildString {
                append("${origin.longitude},${origin.latitude}")
                for ((_, dest) in validIndexed) {
                    append(";${dest.longitude},${dest.latitude}")
                }
            }
            val destIndexes = (1..validIndexed.size).joinToString(";")
            val url = "https://router.project-osrm.org/table/v1/driving/$coords?sources=0&destinations=$destIndexes&annotations=distance"

            val response = withTrackedRequest { httpTransport.get(url) }
            if (response.statusCode in 200..299) {
                val jsonObject = json.parseToJsonElement(response.body).jsonObject
                val distancesArray = jsonObject["distances"]?.jsonArray
                if (distancesArray != null && distancesArray.isNotEmpty()) {
                    val firstRow = distancesArray[0].jsonArray
                    val resultList = MutableList<Double?>(destinations.size) { null }
                    validIndexed.forEachIndexed { compactIdx, (origIdx, _) ->
                        resultList[origIdx] = firstRow.getOrNull(compactIdx)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    }
                    Result.success(resultList)
                } else {
                    Result.success(List(destinations.size) { null })
                }
            } else {
                Result.failure(RoutingError.ProviderError(response.statusCode, "Failed to calculate distances: HTTP ${response.statusCode}"))
            }
        } catch (e: SocketTimeoutException) {
            Result.failure(RoutingError.Timeout("Distance calculation timed out"))
        } catch (e: CancellationException) {
            Result.failure(RoutingError.RequestCancelled())
        } catch (e: IOException) {
            Result.failure(RoutingError.NetworkError("Network error calculating distances: ${e.message}", e))
        } catch (e: Exception) {
            Result.failure(RoutingError.ProviderError(500, e.message ?: "Unknown distance calculation error"))
        }
    }
}
