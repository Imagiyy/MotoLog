package com.abrar.motolog.data.routeinfo

import com.abrar.motolog.data.routing.HttpResponse
import com.abrar.motolog.data.routing.HttpTransport
import com.abrar.motolog.shared.domain.model.Coordinates
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class FuelStationRepositoryTest {

    private val transport = RouteInfoFakeTransport()
    private val repository = FuelStationRepository(transport, "MotoLog/2.1.0 (Android)")
    private val route = (0..50).map { Coordinates(11.0 + it * 0.01, 77.0) }

    private val reply = """{"elements":[
        {"type":"node","id":1,"lat":11.1,"lon":77.001,"tags":{"amenity":"fuel","name":"Sri Murugan Agencies","brand":"Indian Oil"}},
        {"type":"way","id":2,"center":{"lat":11.3,"lon":77.0},"tags":{"amenity":"fuel","brand":"HP"}}
    ]}"""

    @Test
    fun postsTheQueryWithTheAppUserAgentAndParsesStations() = runTest {
        transport.postResponse = HttpResponse(200, reply)
        val stations = repository.stationsNear("r1", route).getOrThrow()

        assertEquals(listOf("node/1", "way/2"), stations.map { it.id })
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertEquals(FuelStationRepository.OVERPASS_URL, call.url)
        assertEquals("MotoLog/2.1.0 (Android)", call.headers["User-Agent"])
        val query = call.form.getValue("data")
        assertTrue(query, query.startsWith("[out:json][timeout:25];"))
        assertTrue(query, query.contains("node[\"amenity\"=\"fuel\"](around:400,11,77,"))
        assertTrue(query, query.contains("way[\"amenity\"=\"fuel\"]"))
    }

    @Test
    fun answersAreCachedPerRoute() = runTest {
        transport.postResponse = HttpResponse(200, reply)
        repository.stationsNear("r1", route)
        repository.stationsNear("r1", route)
        assertEquals(1, transport.calls.size)
        repository.stationsNear("r2", route)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun httpErrorsFailQuietlyAndAreNotCached() = runTest {
        transport.postResponse = HttpResponse(429, "Too Many Requests")
        assertTrue(repository.stationsNear("r1", route).isFailure)
        transport.postResponse = HttpResponse(406, "Not Acceptable")
        assertTrue(repository.stationsNear("r1", route).isFailure)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun timeoutsAndBadRepliesFailQuietly() = runTest {
        transport.postError = SocketTimeoutException("read timed out")
        assertTrue(repository.stationsNear("r1", route).isFailure)
        transport.postError = null
        transport.postResponse = HttpResponse(200, "<html>busy</html>")
        assertTrue(repository.stationsNear("r1", route).isFailure)
    }

    @Test
    fun transportWithoutPostFailsQuietly() = runTest {
        val getOnly = object : HttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>) = HttpResponse(200, "{}")
        }
        assertTrue(FuelStationRepository(getOnly, "ua").stationsNear("r", route).isFailure)
    }

    @Test
    fun longRoutesAreAskedInSeveralSmallQueries() = runTest {
        val long = (0..7000).map { Coordinates(8.0 + it * 0.0009, 77.0 + if ((it / 10) % 2 == 0) 0.0 else 0.01) }
        repository.stationsNear("long", long).getOrThrow()
        assertTrue(transport.calls.size in 2..12)
    }
}
