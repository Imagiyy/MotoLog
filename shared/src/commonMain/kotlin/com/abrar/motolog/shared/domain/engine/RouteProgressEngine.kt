package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteProgress
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure Kotlin deterministic route progress and off-route state machine.
 *
 * Implements:
 * 1. Nearest-segment matching using local equirectangular planar projection.
 * 2. Forward-compatible search window to avoid backwards jumps or cross-talk on parallel roads.
 * 3. Monotonic along-route distance tracking with GPS jitter suppression.
 * 4. Dual-mode arrival detection (immediate close proximity + confirmed arrival with low speed).
 * 5. Time-sustained off-route warning (40m for 5s) and automatic reroute trigger (80m for 10s).
 * 6. Reroute cooldown to prevent request loops and provider quota waste.
 * 7. Graceful handling of degraded GPS fixes and signal loss.
 * 8. Multi-stop routes: tracks which stop is next ([passedStopCount]); a stop counts as reached when
 *    the rider gets close to it or rides past it along the route, and the destination only counts
 *    once every stop is behind the rider (so a round trip does not "arrive" at the start).
 *
 * No Android dependencies — fully unit-testable across JVM and iOS.
 */
class RouteProgressEngine(
    private val arrivalRadiusMeters: Double = TrackingConstants.NAV_ARRIVAL_RADIUS_METERS,
    private val arrivalSpeedConfirmationKmh: Double = TrackingConstants.NAV_ARRIVAL_SPEED_CONFIRMATION_KMH,
    private val immediateArrivalRadiusMeters: Double = TrackingConstants.NAV_IMMEDIATE_ARRIVAL_RADIUS_METERS,
    private val offRouteWarningMeters: Double = TrackingConstants.NAV_OFF_ROUTE_WARNING_METERS,
    private val offRouteWarningDelaySeconds: Int = TrackingConstants.NAV_OFF_ROUTE_WARNING_DELAY_SECONDS,
    private val offRouteRerouteMeters: Double = TrackingConstants.NAV_OFF_ROUTE_REROUTE_METERS,
    private val offRouteRerouteDelaySeconds: Int = TrackingConstants.NAV_OFF_ROUTE_REROUTE_DELAY_SECONDS,
    private val rerouteCooldownSeconds: Long = TrackingConstants.NAV_REROUTE_COOLDOWN_SECONDS,
    private val lookaheadSegments: Int = TrackingConstants.NAV_SEGMENT_LOOKAHEAD_COUNT,
    private val jitterToleranceMeters: Double = TrackingConstants.NAV_PROGRESS_JITTER_TOLERANCE_METERS
) {

    var currentRoute: PlannedRoute? = null
        private set

    var lastProgress: RouteProgress? = null
        private set

    private var cumulativeDistances: DoubleArray = DoubleArray(0)
    private var totalDistanceMeters: Double = 0.0

    /** Geometric (polyline) length of the active route in meters. */
    private var geometryLengthMeters: Double = 0.0

    /**
     * Ratio between the provider-reported route length and the polyline length. Provider
     * distances follow the road network, the polyline is a chord approximation, so the two
     * differ by a percent or so. All rider-facing distances are scaled by this factor so that
     * "remaining" reaches exactly zero at the destination and matches the provider total at the start.
     */
    private var distanceScale: Double = 1.0

    /** Along-route (geometric) distance of each instruction's maneuver point. */
    private var instructionDistances: DoubleArray = DoubleArray(0)

    private var lastMatchedSegmentIndex: Int = 0
    private var maxDistanceAlongRouteMeters: Double = 0.0

    private var warningStartTimeMs: Long? = null
    private var rerouteStartTimeMs: Long? = null
    private var lastRerouteTimestampMs: Long? = null

    /** Along-route (geometric) distance of each stop, and the geometry vertex it sits on. */
    private var stopDistances: DoubleArray = DoubleArray(0)
    private var stopPointIndices: IntArray = IntArray(0)

    /** Index of each stop's ARRIVE instruction, or -1 when the route has none for it. */
    private var stopArriveInstruction: IntArray = IntArray(0)

    /** Stops of [currentRoute] behind the rider (reached or skipped). */
    var passedStopCount: Int = 0
        private set

    /** Number of stops on [currentRoute] (not counting the destination). */
    val stopCount: Int
        get() = stopDistances.size

    /** Index in [PlannedRoute.stops] of the next stop, or null when every stop is behind the rider. */
    val nextStopIndex: Int?
        get() = passedStopCount.takeIf { it < stopCount }

    /**
     * Set or replace the active navigation route.
     * Precomputes cumulative segment distances and initializes tracking state.
     *
     * @param isReroute When true, preserves active reroute cooldown to avoid immediate retrigger loops.
     * @param passedStops Stops already behind the rider, e.g. from [RouteProgress.passedStopCount] of a
     *   session restored after the app was killed.
     */
    fun setRoute(route: PlannedRoute, isReroute: Boolean = false, passedStops: Int = 0) {
        currentRoute = route
        val geometry = route.geometry
        if (geometry.size < 2) {
            cumulativeDistances = DoubleArray(geometry.size) { 0.0 }
            totalDistanceMeters = route.totalDistanceMeters
        } else {
            cumulativeDistances = DoubleArray(geometry.size)
            cumulativeDistances[0] = 0.0
            for (i in 0 until geometry.size - 1) {
                val segLen = RideCalculator.haversineDistanceMeters(
                    geometry[i].latitude, geometry[i].longitude,
                    geometry[i + 1].latitude, geometry[i + 1].longitude
                )
                cumulativeDistances[i + 1] = cumulativeDistances[i] + segLen
            }
            totalDistanceMeters = if (route.totalDistanceMeters > 0.0) {
                route.totalDistanceMeters
            } else {
                cumulativeDistances.last()
            }
        }

        geometryLengthMeters = cumulativeDistances.lastOrNull() ?: 0.0
        distanceScale = if (geometryLengthMeters > 1.0 && totalDistanceMeters > 0.0) {
            // Guard against nonsense provider totals: only accept a modest correction.
            (totalDistanceMeters / geometryLengthMeters).coerceIn(0.5, 2.0)
        } else {
            1.0
        }

        // Normalize instruction → geometry index mapping. Indices outside the polyline are clamped,
        // and indices are forced non-decreasing so a single bad index cannot make the "upcoming
        // maneuver" search skip straight to the final instruction.
        val lastPointIndex = (geometry.size - 1).coerceAtLeast(0)
        instructionDistances = DoubleArray(route.instructions.size)
        var previousIndex = 0
        route.instructions.forEachIndexed { i, instruction ->
            val clamped = instruction.pointIndex.coerceIn(0, lastPointIndex).coerceAtLeast(previousIndex)
            instructionDistances[i] = if (clamped in cumulativeDistances.indices) cumulativeDistances[clamped] else 0.0
            previousIndex = clamped
        }

        setUpStops(route, lastPointIndex)
        passedStopCount = passedStops.coerceIn(0, stopCount)

        lastMatchedSegmentIndex = 0
        maxDistanceAlongRouteMeters = 0.0
        warningStartTimeMs = null
        rerouteStartTimeMs = null
        if (!isReroute) {
            lastRerouteTimestampMs = null
        }

        lastProgress = RouteProgress(
            nearestPointIndex = 0,
            distanceAlongRouteMeters = 0.0,
            remainingDistanceMeters = totalDistanceMeters,
            progressFraction = 0f,
            crossTrackDistanceMeters = 0.0,
            status = NavigationStatus.ON_ROUTE,
            currentInstructionIndex = findUpcomingInstructionIndex(0.0),
            timestamp = route.calculatedAtTimestamp,
            passedStopCount = passedStopCount
        )
    }

    /**
     * Where each stop is on the polyline. The router's leg ends are exact; without them (or when
     * they don't match the stop list) the nearest vertex is searched forward, stop by stop.
     */
    private fun setUpStops(route: PlannedRoute, lastPointIndex: Int) {
        val count = if (route.stops.isNotEmpty()) route.stops.size else (route.legs.size - 1).coerceAtLeast(0)
        val indices = when {
            count == 0 -> emptyList()
            route.legs.size == count + 1 -> route.legs.take(count).map { it.endPointIndex }
            else -> com.abrar.motolog.shared.domain.model.legEndIndices(
                route.geometry,
                route.stops.map { it.toLocationPoint() }
            )
        }
        var previous = 0
        stopPointIndices = IntArray(count) { k ->
            indices[k].coerceIn(0, lastPointIndex).coerceAtLeast(previous).also { previous = it }
        }
        stopDistances = DoubleArray(count) { k -> cumulativeDistances.getOrElse(stopPointIndices[k]) { 0.0 } }
        stopArriveInstruction = IntArray(count) { k ->
            route.instructions.indexOfFirst { it.maneuverType == ManeuverType.ARRIVE && it.stopIndex == k }
                .takeIf { it >= 0 }
                ?: route.instructions.indices.firstOrNull { i ->
                    route.instructions[i].maneuverType == ManeuverType.ARRIVE &&
                        i < route.instructions.lastIndex &&
                        instructionDistances[i] >= stopDistances[k] - 1.0
                }
                ?: -1
        }
    }

    /**
     * Rider chose to skip the next stop: it counts as passed from now on (no "reached" announcement,
     * and the destination can be reached without it). Returns the updated progress.
     */
    fun skipNextStop(): RouteProgress? {
        if (passedStopCount >= stopCount) return lastProgress
        passedStopCount++
        lastProgress = lastProgress?.let {
            it.copy(
                passedStopCount = passedStopCount,
                currentInstructionIndex = findUpcomingInstructionIndex(it.distanceAlongRouteMeters)
            )
        }
        return lastProgress
    }

    /** Distance along the route from the rider to the next stop (scaled like every rider-facing distance). */
    fun getDistanceToNextStop(): Double? {
        val k = nextStopIndex ?: return null
        val along = lastProgress?.distanceAlongRouteMeters ?: 0.0
        return max(0.0, stopDistances[k] - along) * distanceScale
    }

    /** Provider time model from the rider to the next stop, like [getRemainingModelDurationSeconds]. */
    fun getModelDurationToNextStopSeconds(): Long? {
        val k = nextStopIndex ?: return null
        val along = lastProgress?.distanceAlongRouteMeters ?: 0.0
        return modelDurationSeconds(along, stopDistances[k])
    }

    /**
     * Index of the step the rider is currently travelling on: the last instruction whose maneuver
     * point is at or behind the rider. Its street name is the road being ridden right now
     * (e.g. "NH44"). Null when the route has no instructions.
     */
    fun getCurrentStepIndex(): Int? {
        val route = currentRoute ?: return null
        if (route.instructions.isEmpty()) return null
        val along = lastProgress?.distanceAlongRouteMeters ?: 0.0
        var result = 0
        for (i in instructionDistances.indices) {
            if (instructionDistances[i] <= along + INSTRUCTION_PASSED_EPSILON_METERS) result = i else break
        }
        return result
    }

    /**
     * Remaining travel time to the destination according to the routing provider's own time model:
     * per-step durations, pro-rated for the step the rider is on. Falls back to the route's total
     * expected duration scaled by the remaining fraction when steps carry no durations.
     */
    fun getRemainingModelDurationSeconds(): Long {
        val route = currentRoute ?: return 0L
        val progress = lastProgress
        if (progress?.status == NavigationStatus.ARRIVED) return 0L
        val along = progress?.distanceAlongRouteMeters ?: 0.0
        return modelDurationSeconds(along, geometryLengthMeters)
    }

    /** Provider time model for the stretch between two along-route (geometric) distances. */
    private fun modelDurationSeconds(fromAlong: Double, toAlong: Double): Long {
        val route = currentRoute ?: return 0L
        if (toAlong <= fromAlong) return 0L
        val instructions = route.instructions
        val stepDurationSum = instructions.sumOf { it.durationSeconds }
        if (instructions.isNotEmpty() && stepDurationSum > 0L && geometryLengthMeters > 0.0) {
            var remaining = 0.0
            for (i in instructions.indices) {
                val start = instructionDistances[i]
                val end = if (i + 1 < instructions.size) instructionDistances[i + 1] else geometryLengthMeters
                val duration = instructions[i].durationSeconds.toDouble()
                if (duration <= 0.0) continue
                // Overlap of this step [start, end] with the stretch [fromAlong, toAlong].
                val lo = max(start, fromAlong)
                val hi = min(end, toAlong)
                val length = end - start
                if (hi <= lo) {
                    // A zero-length step (e.g. at the start) counts only if it is inside the stretch.
                    if (length <= 0.0 && start >= fromAlong && start < toAlong) remaining += duration
                    continue
                }
                remaining += if (length > 0.0) duration * (hi - lo) / length else 0.0
            }
            return remaining.toLong().coerceAtLeast(0L)
        }
        val fraction = if (geometryLengthMeters > 0.0) {
            ((toAlong.coerceAtMost(geometryLengthMeters) - fromAlong) / geometryLengthMeters).coerceIn(0.0, 1.0)
        } else 1.0
        return (route.expectedDurationSeconds * fraction).toLong().coerceAtLeast(0L)
    }

    /**
     * Compute remaining distance along route to a specific instruction maneuver.
     */
    fun getDistanceToInstruction(instructionIndex: Int): Double {
        val route = currentRoute ?: return 0.0
        if (instructionIndex !in route.instructions.indices) return 0.0
        val targetDist = instructionDistances.getOrElse(instructionIndex) { 0.0 }
        val currentDist = lastProgress?.distanceAlongRouteMeters ?: 0.0
        return max(0.0, targetDist - currentDist) * distanceScale
    }

    /**
     * Process an incoming GPS location fix and return updated [RouteProgress].
     */
    fun onLocationUpdate(point: LocationPoint): RouteProgress {
        val route = currentRoute
        if (route == null || route.geometry.isEmpty()) {
            return RouteProgress(
                nearestPointIndex = 0,
                distanceAlongRouteMeters = 0.0,
                remainingDistanceMeters = 0.0,
                progressFraction = 1f,
                crossTrackDistanceMeters = 0.0,
                status = NavigationStatus.ARRIVED,
                timestamp = point.timestamp
            )
        }

        val nowMs = point.elapsedTimestampMs ?: point.timestamp

        // Filter: Reject low-accuracy fixes from affecting route progress
        if (point.accuracyMeters > TrackingConstants.MIN_GPS_ACCURACY_METERS) {
            val previous = lastProgress
            return if (previous != null) {
                val paused = previous.copy(
                    status = NavigationStatus.PAUSED_NO_GPS,
                    timestamp = point.timestamp
                )
                lastProgress = paused
                paused
            } else {
                val initial = RouteProgress(
                    nearestPointIndex = 0,
                    distanceAlongRouteMeters = 0.0,
                    remainingDistanceMeters = totalDistanceMeters,
                    progressFraction = 0f,
                    crossTrackDistanceMeters = 0.0,
                    status = NavigationStatus.PAUSED_NO_GPS,
                    timestamp = point.timestamp
                )
                lastProgress = initial
                initial
            }
        }

        val geometry = route.geometry

        // 1. Arrival Check
        val destination = geometry.last()
        val distanceToDest = RideCalculator.haversineDistanceMeters(
            point.latitude, point.longitude,
            destination.latitude, destination.longitude
        )
        val speedKmh = if (point.speedMps != null) point.speedMps * 3.6 else 0.0

        // A stop counts as reached when the rider gets close to it, like the destination.
        while (passedStopCount < stopCount) {
            val stop = geometry[stopPointIndices[passedStopCount]]
            val toStop = RideCalculator.haversineDistanceMeters(point.latitude, point.longitude, stop.latitude, stop.longitude)
            if (toStop <= arrivalRadiusMeters) passedStopCount++ else break
        }

        val hasArrived = passedStopCount >= stopCount && (
            distanceToDest <= immediateArrivalRadiusMeters ||
                (distanceToDest <= arrivalRadiusMeters && speedKmh <= arrivalSpeedConfirmationKmh)
            )

        if (hasArrived) {
            val arrivedProgress = RouteProgress(
                nearestPointIndex = geometry.size - 1,
                distanceAlongRouteMeters = if (geometryLengthMeters > 0.0) geometryLengthMeters else totalDistanceMeters,
                remainingDistanceMeters = 0.0,
                progressFraction = 1.0f,
                crossTrackDistanceMeters = distanceToDest,
                status = NavigationStatus.ARRIVED,
                currentInstructionIndex = if (route.instructions.isNotEmpty()) route.instructions.size - 1 else null,
                timestamp = point.timestamp,
                passedStopCount = passedStopCount
            )
            lastProgress = arrivedProgress
            return arrivedProgress
        }

        // If previously arrived, remain arrived
        if (lastProgress?.status == NavigationStatus.ARRIVED) {
            return lastProgress!!
        }

        // 2. Segment Matching
        val segmentCount = geometry.size - 1
        val matchResult: SegmentMatchResult = if (segmentCount <= 0) {
            SegmentMatchResult(0, 0.0, distanceToDest, 0.0)
        } else {
            val startSearch = max(0, lastMatchedSegmentIndex - 1)
            // Look ahead by segment count AND by distance: dense polylines (curves, junctions) can
            // pack 20 segments into < 200 m, which a rider at 100 km/h covers between two sparse fixes.
            var endSearch = min(segmentCount - 1, lastMatchedSegmentIndex + lookaheadSegments)
            val baseDistance = cumulativeDistances.getOrElse(lastMatchedSegmentIndex) { 0.0 }
            while (endSearch < segmentCount - 1 &&
                cumulativeDistances.getOrElse(endSearch) { 0.0 } - baseDistance < LOOKAHEAD_MIN_DISTANCE_METERS
            ) {
                endSearch++
            }

            var best = findBestSegmentInRange(point, geometry, startSearch..endSearch)

            // If the windowed candidate is already beyond the warning threshold, the window may have
            // lost the rider (GPS gap, restored session); confirm against the whole route.
            if (best.crossTrackDistanceMeters > offRouteWarningMeters) {
                val fullBest = findBestSegmentInRange(point, geometry, 0 until segmentCount)
                if (fullBest.crossTrackDistanceMeters < best.crossTrackDistanceMeters) {
                    best = fullBest
                }
            }
            best
        }

        lastMatchedSegmentIndex = matchResult.segmentIndex

        // 3. Distance Calculation & Jitter Resistance
        var distanceAlongRoute = matchResult.distanceAlongRouteMeters
        if (distanceAlongRoute >= maxDistanceAlongRouteMeters) {
            maxDistanceAlongRouteMeters = distanceAlongRoute
        } else if (distanceAlongRoute >= maxDistanceAlongRouteMeters - jitterToleranceMeters) {
            // Minor backward GPS jitter: clamp to highest achieved progress
            distanceAlongRoute = maxDistanceAlongRouteMeters
        } else if (matchResult.crossTrackDistanceMeters <= offRouteWarningMeters) {
            // Sustained backward movement on route: update max
            maxDistanceAlongRouteMeters = distanceAlongRoute
        }

        // A stop the rider has ridden past on the route is behind them too (they may not slow down).
        while (passedStopCount < stopCount &&
            matchResult.crossTrackDistanceMeters <= offRouteWarningMeters &&
            distanceAlongRoute >= stopDistances[passedStopCount]
        ) {
            passedStopCount++
        }

        // Remaining is measured along the polyline from the snapped position, scaled to the provider total.
        val remainingDistance = if (geometryLengthMeters > 0.0) {
            max(0.0, geometryLengthMeters - distanceAlongRoute) * distanceScale
        } else {
            max(0.0, totalDistanceMeters - distanceAlongRoute)
        }
        val progressFraction = if (geometryLengthMeters > 0.0) {
            (distanceAlongRoute / geometryLengthMeters).toFloat().coerceIn(0f, 1f)
        } else {
            1f
        }

        // 4. Instruction Matching: the first maneuver strictly ahead of the snapped position.
        val currentInstructionIdx = findUpcomingInstructionIndex(distanceAlongRoute)

        // 5. Off-Route Evaluation and Hysteresis
        val crossTrack = matchResult.crossTrackDistanceMeters
        val status: NavigationStatus = when {
            crossTrack <= offRouteWarningMeters -> {
                warningStartTimeMs = null
                rerouteStartTimeMs = null
                NavigationStatus.ON_ROUTE
            }

            crossTrack > offRouteRerouteMeters -> {
                warningStartTimeMs = null
                val rerouteStart = rerouteStartTimeMs
                if (rerouteStart == null) {
                    rerouteStartTimeMs = nowMs
                    NavigationStatus.OFF_ROUTE_WARNING
                } else if (nowMs - rerouteStart >= offRouteRerouteDelaySeconds * 1000L) {
                    // Check reroute cooldown
                    val lastReroute = lastRerouteTimestampMs
                    if (lastReroute == null || nowMs - lastReroute >= rerouteCooldownSeconds * 1000L) {
                        NavigationStatus.OFF_ROUTE_REROUTE_NEEDED
                    } else {
                        NavigationStatus.OFF_ROUTE_WARNING
                    }
                } else {
                    NavigationStatus.OFF_ROUTE_WARNING
                }
            }

            else -> {
                // Between 40m and 80m
                rerouteStartTimeMs = null
                val warningStart = warningStartTimeMs
                if (warningStart == null) {
                    warningStartTimeMs = nowMs
                    NavigationStatus.ON_ROUTE
                } else if (nowMs - warningStart >= offRouteWarningDelaySeconds * 1000L) {
                    NavigationStatus.OFF_ROUTE_WARNING
                } else {
                    NavigationStatus.ON_ROUTE
                }
            }
        }

        val progress = RouteProgress(
            nearestPointIndex = matchResult.segmentIndex,
            distanceAlongRouteMeters = distanceAlongRoute,
            remainingDistanceMeters = remainingDistance,
            progressFraction = progressFraction,
            crossTrackDistanceMeters = crossTrack,
            status = status,
            currentInstructionIndex = currentInstructionIdx,
            timestamp = point.timestamp,
            passedStopCount = passedStopCount
        )

        lastProgress = progress
        return progress
    }

    /**
     * Mark that a reroute was triggered or completed at [timestampMs].
     * Starts the reroute cooldown and clears deviation timers.
     */
    fun markRerouteTriggered(timestampMs: Long) {
        lastRerouteTimestampMs = timestampMs
        rerouteStartTimeMs = null
        warningStartTimeMs = null
    }

    /**
     * Notify that GPS signal was lost. Pauses progress updates.
     */
    fun onGpsLost(timestampMs: Long): RouteProgress {
        val previous = lastProgress
        val updated = if (previous != null) {
            previous.copy(
                status = NavigationStatus.PAUSED_NO_GPS,
                timestamp = timestampMs
            )
        } else {
            RouteProgress(
                nearestPointIndex = 0,
                distanceAlongRouteMeters = 0.0,
                remainingDistanceMeters = totalDistanceMeters,
                progressFraction = 0f,
                crossTrackDistanceMeters = 0.0,
                status = NavigationStatus.PAUSED_NO_GPS,
                timestamp = timestampMs
            )
        }
        lastProgress = updated
        return updated
    }

    /**
     * Reset the progress engine state.
     */
    fun reset() {
        currentRoute = null
        lastProgress = null
        cumulativeDistances = DoubleArray(0)
        totalDistanceMeters = 0.0
        geometryLengthMeters = 0.0
        distanceScale = 1.0
        instructionDistances = DoubleArray(0)
        lastMatchedSegmentIndex = 0
        maxDistanceAlongRouteMeters = 0.0
        warningStartTimeMs = null
        rerouteStartTimeMs = null
        lastRerouteTimestampMs = null
        stopDistances = DoubleArray(0)
        stopPointIndices = IntArray(0)
        stopArriveInstruction = IntArray(0)
        passedStopCount = 0
    }

    private fun findBestSegmentInRange(
        point: LocationPoint,
        geometry: List<LocationPoint>,
        range: IntProgression
    ): SegmentMatchResult {
        var bestIndex = range.first
        var bestFactor = 0.0
        var minCrossTrack = Double.MAX_VALUE
        var bestDistanceAlongRoute = 0.0

        for (i in range) {
            if (i < 0 || i >= geometry.size - 1) continue
            val p1 = geometry[i]
            val p2 = geometry[i + 1]

            val proj = projectPointOnSegment(
                pointLat = point.latitude, pointLon = point.longitude,
                startLat = p1.latitude, startLon = p1.longitude,
                endLat = p2.latitude, endLon = p2.longitude
            )

            // Favor forward progression slightly if distances are nearly equal
            val isSlightlyBetter = proj.crossTrackDistanceMeters < minCrossTrack - 0.5 ||
                    (proj.crossTrackDistanceMeters <= minCrossTrack + 0.5 && i >= lastMatchedSegmentIndex)

            if (isSlightlyBetter) {
                minCrossTrack = proj.crossTrackDistanceMeters
                bestIndex = i
                bestFactor = proj.factor
                val segLen = if (i + 1 < cumulativeDistances.size) {
                    cumulativeDistances[i + 1] - cumulativeDistances[i]
                } else {
                    proj.distanceAlongSegmentMeters
                }
                bestDistanceAlongRoute = (if (i < cumulativeDistances.size) cumulativeDistances[i] else 0.0) +
                        bestFactor * segLen
            }
        }

        return SegmentMatchResult(
            segmentIndex = bestIndex,
            factor = bestFactor,
            crossTrackDistanceMeters = minCrossTrack,
            distanceAlongRouteMeters = bestDistanceAlongRoute
        )
    }

    /**
     * The upcoming maneuver: the first instruction whose maneuver point lies ahead of
     * [distanceAlongRoute]. A maneuver the rider has just executed (its point is behind them on the
     * current segment) is never returned, and neither is the DEPART instruction once under way.
     * Falls back to the final instruction (normally ARRIVE) when nothing else is ahead.
     */
    private fun findUpcomingInstructionIndex(distanceAlongRoute: Double): Int? {
        if (instructionDistances.isEmpty()) return null
        for (i in firstInstructionAfterPassedStops() until instructionDistances.size) {
            if (instructionDistances[i] > distanceAlongRoute + INSTRUCTION_PASSED_EPSILON_METERS) {
                return i
            }
        }
        return instructionDistances.size - 1
    }

    /**
     * Once a stop is behind the rider its "Arrive at Stop" instruction (and the "Depart" that follows
     * it) are done, even if the rider stopped a little short of the exact point.
     */
    private fun firstInstructionAfterPassedStops(): Int {
        if (passedStopCount == 0) return 0
        val arrive = stopArriveInstruction.getOrElse(passedStopCount - 1) { -1 }
        if (arrive < 0) return 0
        var next = arrive + 1
        val instructions = currentRoute?.instructions.orEmpty()
        if (instructions.getOrNull(next)?.maneuverType == ManeuverType.DEPART) next++
        return next.coerceAtMost(instructionDistances.size - 1)
    }

    companion object {
        private const val EARTH_RADIUS = 6_371_000.0

        /** A maneuver within this distance behind/ahead of the rider counts as passed. */
        private const val INSTRUCTION_PASSED_EPSILON_METERS = 1.0

        /** Minimum along-route distance covered by the segment search window. */
        private const val LOOKAHEAD_MIN_DISTANCE_METERS = 600.0

        private fun toRadians(deg: Double): Double = deg / 180.0 * PI

        /**
         * Project a point onto a line segment in local equirectangular planar coordinates.
         */
        fun projectPointOnSegment(
            pointLat: Double, pointLon: Double,
            startLat: Double, startLon: Double,
            endLat: Double, endLon: Double
        ): ProjectionResult {
            val avgLat = toRadians((startLat + endLat) / 2.0)
            val cosLat = cos(avgLat)

            val x = toRadians(pointLon - startLon) * cosLat * EARTH_RADIUS
            val y = toRadians(pointLat - startLat) * EARTH_RADIUS

            val x2 = toRadians(endLon - startLon) * cosLat * EARTH_RADIUS
            val y2 = toRadians(endLat - startLat) * EARTH_RADIUS

            val lineLenSq = x2 * x2 + y2 * y2
            val segLen = sqrt(lineLenSq)

            if (lineLenSq < 1e-10) {
                // Degenerate segment: start and end are identical
                val dist = sqrt(x * x + y * y)
                return ProjectionResult(
                    factor = 0.0,
                    projectedLat = startLat,
                    projectedLon = startLon,
                    crossTrackDistanceMeters = dist,
                    distanceAlongSegmentMeters = 0.0
                )
            }

            val t = ((x * x2 + y * y2) / lineLenSq).coerceIn(0.0, 1.0)
            val qx = t * x2
            val qy = t * y2

            val crossTrack = sqrt((x - qx) * (x - qx) + (y - qy) * (y - qy))
            val projLat = startLat + t * (endLat - startLat)
            val projLon = startLon + t * (endLon - startLon)

            return ProjectionResult(
                factor = t,
                projectedLat = projLat,
                projectedLon = projLon,
                crossTrackDistanceMeters = crossTrack,
                distanceAlongSegmentMeters = t * segLen
            )
        }
    }

    data class ProjectionResult(
        val factor: Double,
        val projectedLat: Double,
        val projectedLon: Double,
        val crossTrackDistanceMeters: Double,
        val distanceAlongSegmentMeters: Double
    )

    private data class SegmentMatchResult(
        val segmentIndex: Int,
        val factor: Double,
        val crossTrackDistanceMeters: Double,
        val distanceAlongRouteMeters: Double
    )
}
