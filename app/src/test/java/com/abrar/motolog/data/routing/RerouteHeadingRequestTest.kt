package com.abrar.motolog.data.routing

import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.RouteRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Reroutes send the rider's heading so the online router continues forward instead of proposing a
 * U-turn. (The on-phone router gets the same heading as BRouter's "heading" parameter.)
 */
class RerouteHeadingRequestTest {

    private class RecordingTransport : HttpTransport {
        val urls = mutableListOf<String>()
        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            urls += url
            return HttpResponse(
                200,
                """{"code":"Ok","routes":[{"distance":3200.0,"duration":240.0,"geometry":"aqdnA{erxMCJEPABUv@GPA@GT",
                "legs":[{"distance":3200.0,"duration":240.0,"steps":[{"distance":3200.0,"duration":240.0,"name":"A",
                "maneuver":{"type":"depart","bearing_after":90.0}}]}]}]}"""
            )
        }
    }

    private lateinit var transport: RecordingTransport
    private lateinit var repository: OsrmRoutingRepository

    private fun request(heading: Double?, alternatives: Boolean = false) = RouteRequest(
        origin = LocationPoint(38.5, -120.2, accuracyMeters = 5f),
        destination = LocationPoint(43.252, -126.453, accuracyMeters = 5f),
        originHeadingDegrees = heading,
        alternatives = alternatives
    )

    @Before
    fun setUp() {
        transport = RecordingTransport()
        repository = OsrmRoutingRepository(transport)
    }

    @Test
    fun osrm_sendsBearingAndAsksForAlternatives() = runTest {
        assertTrue(repository.calculateRoute(request(45.0)).isSuccess)
        val url = transport.urls.single()
        assertTrue(url, url.contains("router.project-osrm.org"))
        assertTrue(url, url.contains("bearings=45,60;"))
        assertTrue(url, url.contains("alternatives=true"))
    }

    @Test
    fun osrm_withoutHeading_sendsNoBearing() = runTest {
        assertTrue(repository.calculateRoute(request(null)).isSuccess)
        val url = transport.urls.single()
        assertFalse(url, url.contains("bearings="))
        assertFalse(url, url.contains("alternatives=true"))
    }
}
