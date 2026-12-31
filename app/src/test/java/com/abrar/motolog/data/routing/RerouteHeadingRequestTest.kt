package com.abrar.motolog.data.routing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.RouteRequest
import com.abrar.motolog.shared.domain.model.RoutingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Reroutes send the rider's heading so the router continues forward instead of proposing a U-turn. */
@OptIn(ExperimentalCoroutinesApi::class)
class RerouteHeadingRequestTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = TestScope(UnconfinedTestDispatcher())

    private class RecordingTransport : HttpTransport {
        val urls = mutableListOf<String>()
        val responses = ArrayDeque<HttpResponse>()
        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            urls += url
            return responses.removeFirstOrNull() ?: HttpResponse(500, "{}")
        }
    }

    private lateinit var settings: SettingsRepository
    private lateinit var transport: RecordingTransport
    private lateinit var repository: GraphHopperRoutingRepository

    private val ghOk = """{"paths":[{"distance":1250.0,"time":90000,"points":"_p~iF~ps|U_ulLnnqC_mqNvxq`@",
        "instructions":[{"text":"Go","distance":1250.0,"time":90000,"interval":[0,2],"sign":0},
        {"text":"Arrive","distance":0.0,"time":0,"interval":[2,2],"sign":4}]}]}"""

    private fun request(heading: Double?) = RouteRequest(
        origin = LocationPoint(38.5, -120.2, accuracyMeters = 5f),
        destination = LocationPoint(43.252, -126.453, accuracyMeters = 5f),
        originHeadingDegrees = heading
    )

    @Before
    fun setUp() {
        val store = PreferenceDataStoreFactory.create(scope = testScope, produceFile = { tempFolder.newFile("s.preferences_pb") })
        settings = SettingsRepository(store)
        kotlinx.coroutines.runBlocking {
            settings.setRoutingMode(RoutingMode.GRAPH_HOPPER_CLOUD)
            settings.setRoutingApiKey("k")
        }
        transport = RecordingTransport()
        repository = GraphHopperRoutingRepository(transport, settings)
    }

    @Test
    fun graphHopper_sendsHeadingWithFlexibleMode() = runTest {
        transport.responses += HttpResponse(200, ghOk)
        assertTrue(repository.calculateRoute(request(271.6)).isSuccess)
        val url = transport.urls.single()
        assertTrue(url, url.contains("heading=272"))
        assertTrue(url, url.contains("heading_penalty="))
        assertTrue(url, url.contains("ch.disable=true"))
    }

    @Test
    fun graphHopper_withoutHeading_keepsFastMode() = runTest {
        transport.responses += HttpResponse(200, ghOk)
        assertTrue(repository.calculateRoute(request(null)).isSuccess)
        val url = transport.urls.single()
        assertFalse(url, url.contains("heading="))
        assertFalse(url, url.contains("ch.disable=true"))
    }

    @Test
    fun graphHopper_rejectsHeading_retriesWithout() = runTest {
        transport.responses += HttpResponse(400, """{"message":"Cannot find point 0"}""")
        transport.responses += HttpResponse(200, ghOk)
        assertTrue(repository.calculateRoute(request(90.0)).isSuccess)
        assertEquals(2, transport.urls.size)
        assertTrue(transport.urls[0].contains("heading=90"))
        assertFalse(transport.urls[1].contains("heading="))
    }

    @Test
    fun osrm_sendsBearingAndAsksForAlternatives() = runTest {
        settings.setRoutingMode(RoutingMode.KEYLESS_GRAPH_HOPPER)
        settings.setRoutingSelfHostedUrl("http://localhost:8989")
        transport.responses += HttpResponse(
            200,
            """{"code":"Ok","routes":[{"distance":3200.0,"duration":240.0,"geometry":"aqdnA{erxMCJEPABUv@GPA@GT",
            "legs":[{"distance":3200.0,"duration":240.0,"steps":[{"distance":3200.0,"duration":240.0,"name":"A",
            "maneuver":{"type":"depart","bearing_after":90.0}}]}]}]}"""
        )
        assertTrue(repository.calculateRoute(request(45.0)).isSuccess)
        val url = transport.urls.single()
        assertTrue(url, url.contains("router.project-osrm.org"))
        assertTrue(url, url.contains("bearings=45,60;"))
        assertTrue(url, url.contains("alternatives=true"))
    }
}
