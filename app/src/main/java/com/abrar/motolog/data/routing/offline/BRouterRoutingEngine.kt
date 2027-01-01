package com.abrar.motolog.data.routing.offline

import android.app.ActivityManager
import android.content.Context
import btools.router.OsmNodeNamed
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import com.abrar.motolog.shared.domain.diagnostics.NavigationDiagnostics
import com.abrar.motolog.shared.domain.engine.RouteHeading
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteAvoidance
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/**
 * Plans routes on the phone with BRouter over downloaded OpenStreetMap road data
 * ([RoadDataStore]). No routing service is contacted: it works with no internet.
 */
@Singleton
class BRouterRoutingEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val roadData: RoadDataStore,
    private val diagnostics: NavigationDiagnostics
) : PhoneRouter {

    override fun missingRoadData(from: LocationPoint, to: LocationPoint): List<String> =
        roadData.missingFor(from.latitude, from.longitude, to.latitude, to.longitude)

    /** One search at a time: each holds a large road cache, and a phone has little memory to spare. */
    private val engineLock = Mutex()
    private val running = Collections.synchronizedSet(mutableSetOf<RoutingEngine>())

    override suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>> {
        diagnostics.recordRouteRequest()
        if (!request.origin.isValid() || !request.destination.isValid()) {
            return Result.failure(RoutingError.InvalidCoordinates())
        }
        val missing = roadData.missingFor(
            request.origin.latitude, request.origin.longitude,
            request.destination.latitude, request.destination.longitude
        )
        if (missing.isNotEmpty()) return Result.failure(RoutingError.RoadDataMissing(missing))

        return try {
            val heading = request.originHeadingDegrees?.takeIf { it.isFinite() }
            val primary = runOnce(request, alternativeIdx = 0, headingDegrees = heading)
                ?: heading?.let { runOnce(request, alternativeIdx = 0, headingDegrees = null) }
                ?: run {
                    diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.NO_ROUTE)
                    return Result.failure(RoutingError.NoRouteFound())
                }
            val routes = mutableListOf(primary)
            if (request.alternatives) {
                // BRouter finds alternatives one index at a time; keep the ones that really differ.
                for (idx in 1..2) {
                    val alt = runOnce(request, idx, heading) ?: break
                    if (routes.none { sameRoute(it, alt) }) routes += alt
                }
            }
            val ordered = heading?.let { h ->
                RouteHeading.pickRouteForHeading(routes, h)?.let { best -> listOf(best) + routes.filter { it !== best } }
            } ?: routes
            diagnostics.recordRouteSuccess()
            Result.success(ordered)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RoutingError) {
            diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.OTHER)
            Result.failure(e)
        } catch (e: Exception) {
            diagnostics.recordRouteFailure(NavigationDiagnostics.FailureCategory.NO_ROUTE)
            Result.failure(RoutingError.NoRouteFound(e.message ?: "Could not plan a route"))
        }
    }

    override fun cancelActiveRequests() {
        synchronized(running) { running.toList() }.forEach { it.terminate() }
    }

    /**
     * Road distance to each destination (search results). Each is a full route search, so only the
     * first few get one, within a time budget; the rest stay straight-line (null).
     */
    override suspend fun calculateRoadDistances(
        origin: LocationPoint,
        destinations: List<LocationPoint>
    ): Result<List<Double?>> {
        val deadline = System.currentTimeMillis() + ROAD_DISTANCE_BUDGET_MS
        val out = destinations.mapIndexed { i, dest ->
            if (i >= ROAD_DISTANCE_MAX || System.currentTimeMillis() > deadline) return@mapIndexed null
            if (roadData.missingFor(origin.latitude, origin.longitude, dest.latitude, dest.longitude).isNotEmpty()) {
                return@mapIndexed null
            }
            runCatching { runOnce(RouteRequest(origin, dest), 0, null)?.totalDistanceMeters }
                .getOrElse { if (it is CancellationException) throw it else null }
        }
        return Result.success(out)
    }

    /** One BRouter search; null when no route connects the points. */
    private suspend fun runOnce(request: RouteRequest, alternativeIdx: Int, headingDegrees: Double?): PlannedRoute? =
        engineLock.withLock {
            withContext(Dispatchers.Default) {
                roadData.ensureProfiles()
                System.setProperty("segmentBaseDir", roadData.segmentsDir.absolutePath)
                System.setProperty("profileBaseDir", roadData.profilesDir.absolutePath)

                val collector = RoutingParamCollector()
                val waypoints: List<OsmNodeNamed> = collector.getWayPointList(
                    "${request.origin.longitude},${request.origin.latitude}|" +
                        "${request.destination.longitude},${request.destination.latitude}"
                )
                val rc = RoutingContext().apply {
                    localFunction = RoadDataStore.PROFILE
                    memoryclass = memoryClassMb()
                }
                val params = buildString {
                    append("format=geojson&timode=9&alternativeidx=").append(alternativeIdx)
                    // "heading" forces the first road to leave in the riding direction (no U-turn).
                    if (headingDegrees != null) append("&heading=").append(((headingDegrees % 360 + 360) % 360).roundToInt())
                }
                collector.setParams(rc, waypoints, collector.getUrlParams(params))
                collector.setProfileParams(rc, collector.getUrlParams(profileParams(request)))

                val engine = RoutingEngine(null, null, roadData.segmentsDir, waypoints, rc, RoutingEngine.BROUTER_ENGINEMODE_ROUTING)
                engine.quite = true
                runEngine(engine)
                val track = engine.foundTrack
                if (track == null || track.nodes.isNullOrEmpty()) {
                    val message = engine.errorMessage
                    if (message != null && message.contains("datafile", ignoreCase = true)) {
                        throw RoutingError.RoadDataMissing(
                            roadData.areasFor(listOf(request.origin.pair(), request.destination.pair()))
                                .filterNot(roadData::isInstalled)
                        )
                    }
                    return@withContext null
                }
                BRouterRouteParser.parse(
                    geoJson = btools.router.FormatJson(rc).format(track),
                    routeId = UUID.randomUUID().toString(),
                    nowMs = System.currentTimeMillis()
                )
            }
        }

    /** Runs the search on its own thread (BRouter blocks) and stops it if the coroutine is cancelled. */
    private suspend fun runEngine(engine: RoutingEngine) = suspendCancellableCoroutine { cont ->
        running += engine
        cont.invokeOnCancellation { engine.terminate() }
        thread(name = "brouter", isDaemon = true) {
            try {
                engine.doRun(MAX_SEARCH_MS)
                cont.resume(Unit)
            } catch (t: Throwable) {
                if (cont.isActive) cont.resumeWithException(t)
            } finally {
                running -= engine
            }
        }
    }

    private fun profileParams(request: RouteRequest): String = buildList {
        add("vmax=$MOTORCYCLE_VMAX_KMH")
        if (RouteAvoidance.TOLLS in request.avoidances) add("avoid_toll=true")
        if (RouteAvoidance.HIGHWAYS in request.avoidances) add("avoid_motorways=true")
        if (RouteAvoidance.UNPAVED in request.avoidances) add("avoid_unpaved=true")
    }.joinToString("&")

    /** Road cache budget: half the app's heap, so a long search cannot push the app out of memory. */
    private fun memoryClassMb(): Int =
        ((context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.memoryClass?.div(2) ?: 64)
            .coerceIn(48, 160)

    private fun sameRoute(a: PlannedRoute, b: PlannedRoute): Boolean =
        kotlin.math.abs(a.totalDistanceMeters - b.totalDistanceMeters) < 50 &&
            kotlin.math.abs(a.expectedDurationSeconds - b.expectedDurationSeconds) < 30

    private fun LocationPoint.isValid() =
        latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0

    private fun LocationPoint.pair() = latitude to longitude

    companion object {
        /** Typical riding top speed in India; the car profile's 160 km/h default overstates highways. */
        const val MOTORCYCLE_VMAX_KMH = 80
        private const val MAX_SEARCH_MS = 60_000L
        private const val ROAD_DISTANCE_MAX = 5
        private const val ROAD_DISTANCE_BUDGET_MS = 4_000L
    }
}
