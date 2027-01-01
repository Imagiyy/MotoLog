package com.abrar.motolog.data.routing

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.SocketTimeoutException

class OsrmRoutingRepositoryTest {

    private class FakeHttpTransport : HttpTransport {
        var requestedUrl: String? = null
        var responseToReturn: HttpResponse = HttpResponse(200, "{}")
        var exceptionToThrow: Throwable? = null

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            requestedUrl = url
            exceptionToThrow?.let { throw it }
            return responseToReturn
        }
    }

    private lateinit var fakeTransport: FakeHttpTransport
    private lateinit var repository: OsrmRoutingRepository

    private fun createPoint(lat: Double, lon: Double) = LocationPoint(
        latitude = lat,
        longitude = lon,
        speedMps = 0f,
        accuracyMeters = 5f,
        timestamp = 1000L
    )

    private val request = RouteRequest(origin = createPoint(12.0, 77.0), destination = createPoint(12.5, 77.5))

    @Before
    fun setUp() {
        fakeTransport = FakeHttpTransport()
        repository = OsrmRoutingRepository(fakeTransport)
    }

    @Test
    fun osrmRouteParsesGeometryStepsAndStreetNames() = runTest {

        val osrmSample = """
            {
              "code": "Ok",
              "routes": [
                {
                  "distance": 3200.0,
                  "duration": 240.0,
                  "geometry": "aqdnA{erxMCJEPABUv@GPA@GT",
                  "legs": [
                    {
                      "distance": 3200.0,
                      "duration": 240.0,
                      "steps": [
                        {
                          "distance": 500.0,
                          "duration": 45.0,
                          "name": "Avinashi Road",
                          "maneuver": {
                            "type": "depart",
                            "modifier": null,
                            "bearing_after": 90.0
                          }
                        },
                        {
                          "distance": 2700.0,
                          "duration": 195.0,
                          "name": "Trichy Road",
                          "maneuver": {
                            "type": "turn",
                            "modifier": "right",
                            "bearing_after": 180.0
                          }
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        fakeTransport.responseToReturn = HttpResponse(200, osrmSample)

        val request = RouteRequest(
            origin = createPoint(11.0168, 76.9558),
            destination = createPoint(10.9900, 76.9700)
        )

        val result = repository.calculateRoute(request)
        assertTrue(result.isSuccess)

        val routes = result.getOrThrow()
        assertEquals(1, routes.size)
        val route = routes.first()

        assertEquals(3200.0, route.totalDistanceMeters, 0.01)
        assertEquals(240L, route.expectedDurationSeconds)
        assertTrue(route.geometry.isNotEmpty())
        assertEquals(2, route.instructions.size)
        assertEquals(ManeuverType.DEPART, route.instructions[0].maneuverType)
        assertEquals("Avinashi Road", route.instructions[0].streetName)
        assertEquals(ManeuverType.TURN_RIGHT, route.instructions[1].maneuverType)
        assertEquals("Trichy Road", route.instructions[1].streetName)
        assertTrue(fakeTransport.requestedUrl!!.contains("router.project-osrm.org"))
        assertFalse(fakeTransport.requestedUrl!!.contains("key="))
    }

    @Test
    fun calculateRouteOsrm_resolvesMonotonicPointIndexFromManeuverLocation() = runTest {

        // Geometry points: 0=(38.5,-120.2), 1=(40.7,-120.95), 2=(43.252,-126.453)
        val osrmSample = """
            {
              "code": "Ok",
              "routes": [
                {
                  "distance": 5000.0,
                  "duration": 300.0,
                  "geometry": "_p~iF~ps|U_ulLnnqC_mqNvxq`@",
                  "legs": [
                    {
                      "distance": 5000.0,
                      "duration": 300.0,
                      "steps": [
                        {
                          "distance": 2500.0,
                          "duration": 150.0,
                          "name": "First Rd",
                          "maneuver": {
                            "type": "depart",
                            "location": [-120.2, 38.5],
                            "bearing_after": 0.0
                          }
                        },
                        {
                          "distance": 2500.0,
                          "duration": 150.0,
                          "name": "End Rd",
                          "maneuver": {
                            "type": "arrive",
                            "location": [-126.453, 43.252],
                            "bearing_after": 0.0
                          }
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        fakeTransport.responseToReturn = HttpResponse(200, osrmSample)

        val request = RouteRequest(
            origin = createPoint(38.5, -120.2),
            destination = createPoint(43.252, -126.453)
        )

        val route = repository.calculateRoute(request).getOrThrow().single()
        assertEquals(3, route.geometry.size)
        assertEquals(0, route.instructions[0].pointIndex)
        assertEquals(2, route.instructions[1].pointIndex)
    }

    @Test
    fun noRouteResponseBecomesNoRouteFound() = runTest {
        fakeTransport.responseToReturn = HttpResponse(200, """{"code":"NoRoute","message":"Impossible route","routes":[]}""")
        val error = repository.calculateRoute(request).exceptionOrNull()
        assertTrue(error is RoutingError.NoRouteFound)
        assertEquals("Impossible route", error!!.message)
    }

    @Test
    fun httpErrorUsesOsrmMessage() = runTest {
        fakeTransport.responseToReturn = HttpResponse(400, """{"code":"InvalidQuery","message":"Query string malformed"}""")
        val error = repository.calculateRoute(request).exceptionOrNull() as RoutingError.ProviderError
        assertEquals(400, error.statusCode)
        assertTrue(error.message!!.contains("Query string malformed"))
    }

    @Test
    fun timeoutAndOfflineAreReportedAsSuch() = runTest {
        fakeTransport.exceptionToThrow = SocketTimeoutException("slow")
        assertTrue(repository.calculateRoute(request).exceptionOrNull() is RoutingError.Timeout)
        fakeTransport.exceptionToThrow = java.io.IOException("offline")
        assertTrue(repository.calculateRoute(request).exceptionOrNull() is RoutingError.NetworkError)
    }

    @Test
    fun roadDistancesReadTheTableRow() = runTest {
        fakeTransport.responseToReturn = HttpResponse(200, """{"code":"Ok","distances":[[1200.5, null]]}""")
        val distances = repository.calculateRoadDistances(
            createPoint(12.0, 77.0),
            listOf(createPoint(12.01, 77.0), createPoint(12.2, 77.3))
        ).getOrThrow()
        assertEquals(1200.5, distances[0]!!, 0.01)
        assertNull(distances[1])
        assertTrue(fakeTransport.requestedUrl!!.startsWith("https://router.project-osrm.org/table/v1/driving/77.0,12.0;"))
        assertFalse(fakeTransport.requestedUrl!!.contains("key="))
    }

    // ============================================================
    // Stops (multi-leg routes)
    // ============================================================

    @Test
    fun urlWithStopsListsEveryPointAndGivesOnlyTheStartTheHeading() {
        val withStops = RouteRequest(
            origin = createPoint(12.0, 77.0),
            destination = createPoint(12.5, 77.5),
            waypoints = listOf(createPoint(12.1, 77.1), createPoint(12.2, 77.2)),
            alternatives = true,
            originHeadingDegrees = 45.0
        )
        val url = repository.buildRouteUrl(withStops)
        assertTrue(url, url.contains("/route/v1/driving/77.0,12.0;77.1,12.1;77.2,12.2;77.5,12.5?"))
        // One bearing per coordinate: the start gets the heading, the other three are empty.
        assertTrue(url, url.contains("bearings=45,60;;;"))
        assertFalse(url, url.contains("bearings=45,60;;;;"))
        // OSRM gives no alternatives through stops.
        assertFalse(url, url.contains("alternatives"))
    }

    @Test
    fun urlWithStopsAndNoHeadingHasNoBearings() {
        val url = repository.buildRouteUrl(
            RouteRequest(
                origin = createPoint(12.0, 77.0),
                destination = createPoint(12.5, 77.5),
                waypoints = listOf(createPoint(12.1, 77.1)),
                alternatives = true
            )
        )
        assertTrue(url, url.contains("77.0,12.0;77.1,12.1;77.5,12.5?"))
        assertFalse(url, url.contains("bearings"))
        assertFalse(url, url.contains("alternatives"))
    }

    @Test
    fun urlWithoutStopsIsUnchanged() {
        val url = repository.buildRouteUrl(request.copy(originHeadingDegrees = 45.0))
        assertTrue(url, url.contains("77.0,12.0;77.5,12.5?"))
        assertTrue(url, url.contains("bearings=45,60;&alternatives=true"))
    }

    @Test
    fun multiLegResponseBecomesOneRouteWithLegBoundaries() = runTest {
        val a = createPoint(12.000, 77.0)
        val b = createPoint(12.001, 77.0)
        val stop = createPoint(12.002, 77.0)
        val d = createPoint(12.003, 77.0)
        val e = createPoint(12.004, 77.0)
        fun poly(vararg p: LocationPoint) = HighwayRouteFixture.encode(p.toList())
        fun loc(p: LocationPoint) = "[${p.longitude},${p.latitude}]"
        val body = """
            {"code":"Ok","routes":[{"distance":450.0,"duration":60.0,"geometry":"${poly(a, b, stop, d, e)}",
              "legs":[
                {"distance":222.0,"duration":30.0,"steps":[
                  {"distance":222.0,"duration":30.0,"name":"First Road","geometry":"${poly(a, b, stop)}",
                   "maneuver":{"type":"depart","location":${loc(a)}}},
                  {"distance":0.0,"duration":0.0,"name":"First Road","geometry":"${poly(stop, stop)}",
                   "maneuver":{"type":"arrive","location":${loc(stop)}}}]},
                {"distance":228.0,"duration":30.0,"steps":[
                  {"distance":228.0,"duration":30.0,"name":"Second Road","geometry":"${poly(stop, d, e)}",
                   "maneuver":{"type":"depart","location":${loc(stop)}}},
                  {"distance":0.0,"duration":0.0,"name":"Second Road","geometry":"${poly(e, e)}",
                   "maneuver":{"type":"arrive","location":${loc(e)}}}]}
              ]}]}
        """.trimIndent()
        fakeTransport.responseToReturn = HttpResponse(200, body)

        val route = repository.calculateRoute(
            RouteRequest(origin = a, destination = e, waypoints = listOf(stop))
        ).getOrThrow().single()

        assertEquals(5, route.geometry.size)
        assertEquals(450.0, route.totalDistanceMeters, 0.1)
        assertEquals(2, route.legs.size)
        assertEquals(2, route.legs[0].endPointIndex)
        assertEquals(4, route.legs[1].endPointIndex)
        assertEquals(222.0, route.legs[0].distanceMeters, 0.1)
        assertEquals(30L, route.legs[1].durationSeconds)

        val arrivals = route.instructions.filter { it.maneuverType == ManeuverType.ARRIVE }
        assertEquals(listOf("Arrive at Stop 1", "Arrive at destination"), arrivals.map { it.instructionText })
        assertEquals(listOf(0, null), arrivals.map { it.stopIndex })
        assertEquals(listOf(0, 2, 2, 4), route.instructions.map { it.pointIndex })
    }

    @Test
    fun singleLegResponseHasNoLegs() = runTest {
        fakeTransport.responseToReturn = HttpResponse(
            200,
            """{"code":"Ok","routes":[{"distance":10.0,"duration":1.0,"geometry":"aqdnA{erxMCJEPABUv@GPA@GT",
               "legs":[{"distance":10.0,"duration":1.0,"steps":[]}]}]}"""
        )
        val route = repository.calculateRoute(request).getOrThrow().single()
        assertTrue(route.legs.isEmpty())
    }
}
