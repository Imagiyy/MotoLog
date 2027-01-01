package com.abrar.motolog.data.routing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.routing.offline.PhoneRouter
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingError
import com.abrar.motolog.shared.domain.model.RoutingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

private fun route(id: String) = PlannedRoute(id = id, geometry = emptyList(), totalDistanceMeters = 1.0, expectedDurationSeconds = 1L)

/** Online (OSRM) first, the phone when OSRM cannot be reached; "Phone only" never goes online. */
@OptIn(ExperimentalCoroutinesApi::class)
class HybridRoutingRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = TestScope(UnconfinedTestDispatcher())

    private val osrmOk = """{"code":"Ok","routes":[{"distance":3200.0,"duration":240.0,"geometry":"aqdnA{erxMCJEPABUv@GPA@GT",
        "legs":[{"distance":3200.0,"duration":240.0,"steps":[{"distance":3200.0,"duration":240.0,"name":"A",
        "maneuver":{"type":"depart","bearing_after":90.0}}]}]}]}"""

    private class FakeTransport : HttpTransport {
        val urls = mutableListOf<String>()
        var respond: (String) -> HttpResponse = { HttpResponse(500, "{}") }
        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            urls += url
            return respond(url)
        }
    }

    private class FakePhone : PhoneRouter {
        val requests = mutableListOf<RouteRequest>()
        val distanceRequests = mutableListOf<List<LocationPoint>>()
        var result: Result<List<PlannedRoute>> = Result.success(listOf(route("phone")))
        var missing: List<String> = emptyList()
        override suspend fun calculateRoute(request: RouteRequest): Result<List<PlannedRoute>> {
            requests += request
            return result
        }
        override suspend fun calculateRoadDistances(origin: LocationPoint, destinations: List<LocationPoint>): Result<List<Double?>> {
            distanceRequests += destinations
            return Result.success(destinations.map { 1234.0 })
        }
        override fun cancelActiveRequests() {}
        override fun missingRoadData(from: LocationPoint, to: LocationPoint) = missing
    }

    private lateinit var transport: FakeTransport
    private lateinit var phone: FakePhone
    private lateinit var settings: SettingsRepository
    private lateinit var repository: HybridRoutingRepository

    private val request = RouteRequest(
        origin = LocationPoint(11.0, 76.9),
        destination = LocationPoint(12.97, 77.59),
        alternatives = true
    )

    @Before
    fun setUp() {
        val store = PreferenceDataStoreFactory.create(scope = testScope, produceFile = { tempFolder.newFile("h.preferences_pb") })
        settings = SettingsRepository(store)
        transport = FakeTransport()
        phone = FakePhone()
        repository = HybridRoutingRepository(phone, OsrmRoutingRepository(transport), settings)
    }

    @Test
    fun onlineIsTriedFirstAndThePhoneIsNotUsedWhenItWorks() = runTest {
        transport.respond = { HttpResponse(200, osrmOk) }
        val routes = repository.calculateRoute(request).getOrThrow()
        assertTrue(transport.urls.single().contains("router.project-osrm.org"))
        assertTrue(phone.requests.isEmpty())
        assertEquals(3200.0, routes.first().totalDistanceMeters, 0.1)
    }

    @Test
    fun noInternetFallsBackToThePhoneWithoutAlternatives() = runTest {
        transport.respond = { throw IOException("offline") }
        val routes = repository.calculateRoute(request).getOrThrow()
        assertEquals("phone", routes.single().id)
        // Alternatives would be two more full searches on the phone.
        assertFalse(phone.requests.single().alternatives)
    }

    @Test
    fun bothFailingWithoutRoadDataAsksForTheDownload() = runTest {
        transport.respond = { throw IOException("offline") }
        phone.result = Result.failure(RoutingError.RoadDataMissing(listOf("E75_N10")))
        phone.missing = listOf("E75_N10")
        val error = repository.calculateRoute(request).exceptionOrNull()
        assertEquals(listOf("E75_N10"), (error as RoutingError.RoadDataMissing).missingAreas)
    }

    @Test
    fun bothFailingWithRoadDataReportsTheOnlineError() = runTest {
        transport.respond = { throw IOException("offline") }
        phone.result = Result.failure(RoutingError.NoRouteFound())
        assertTrue(repository.calculateRoute(request).exceptionOrNull() is RoutingError.NetworkError)
    }

    @Test
    fun phoneOnlyNeverGoesOnline() = runTest {
        settings.setRoutingMode(RoutingMode.ON_PHONE_ONLY)
        transport.respond = { HttpResponse(200, osrmOk) }
        assertEquals("phone", repository.calculateRoute(request).getOrThrow().single().id)
        assertTrue(transport.urls.isEmpty())
    }

    @Test
    fun rerouteUsesTheLastDestinationAndTheRidersHeading() = runTest {
        transport.respond = { HttpResponse(200, osrmOk) }
        repository.calculateRoute(request).getOrThrow()
        repository.refreshRoute("r", LocationPoint(11.5, 77.0, bearingDegrees = 45f)).getOrThrow()
        val url = transport.urls.last()
        assertTrue(url, url.contains("77.0,11.5;77.59,12.97"))
        assertTrue(url, url.contains("bearings=45,60;"))
    }

    @Test
    fun offlineRoadDistancesOnlyForNearbyPlaces() = runTest {
        transport.respond = { throw IOException("offline") }
        val near = LocationPoint(11.05, 76.95)    // ~8 km
        val far = LocationPoint(12.97, 77.59)     // ~230 km
        val distances = repository.calculateRoadDistances(LocationPoint(11.0, 76.9), listOf(far, near)).getOrThrow()
        assertEquals(listOf(near), phone.distanceRequests.single())
        assertNull(distances[0])
        assertEquals(1234.0, distances[1]!!, 0.1)
    }

    @Test
    fun rerouteGoesOnlyThroughTheRemainingStops() = runTest {
        transport.respond = { HttpResponse(200, osrmOk) }
        val stop1 = LocationPoint(11.5, 76.95)
        val stop2 = LocationPoint(12.0, 77.2)
        repository.calculateRoute(request.copy(waypoints = listOf(stop1, stop2))).getOrThrow()
        assertTrue(transport.urls.last(), transport.urls.last().contains("76.9,11.0;76.95,11.5;77.2,12.0;77.59,12.97"))

        // Stop 1 is behind the rider: the reroute goes through Stop 2 only.
        repository.refreshRoute("r", LocationPoint(11.6, 77.0, bearingDegrees = 10f), remainingWaypoints = listOf(stop2))
            .getOrThrow()
        val url = transport.urls.last()
        assertTrue(url, url.contains("77.0,11.6;77.2,12.0;77.59,12.97?"))
        assertTrue(url, url.contains("bearings=10,60;;&") || url.endsWith("bearings=10,60;;"))

        // Without a list the last planned stops are kept.
        repository.refreshRoute("r", LocationPoint(11.7, 77.0)).getOrThrow()
        assertTrue(transport.urls.last(), transport.urls.last().contains("77.0,11.7;77.2,12.0;77.59,12.97?"))
    }

    @Test
    fun stopsAreSentToThePhoneWhenOffline() = runTest {
        transport.respond = { throw IOException("offline") }
        val stop = LocationPoint(11.5, 76.95)
        repository.calculateRoute(request.copy(waypoints = listOf(stop))).getOrThrow()
        assertEquals(listOf(stop), phone.requests.single().waypoints)
    }
}
