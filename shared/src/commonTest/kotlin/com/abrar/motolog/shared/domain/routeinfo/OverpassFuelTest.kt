package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OverpassFuelTest {

    @Test
    fun queryUsesPolylineAroundForNodesAndWays() {
        val q = OverpassFuelQuery.query(listOf(Coordinates(11.0168, 76.9558), Coordinates(11.02, 76.96)), radiusMeters = 400)
        assertEquals(
            "[out:json][timeout:25];" +
                "(node[\"amenity\"=\"fuel\"](around:400,11.0168,76.9558,11.02,76.96);" +
                "way[\"amenity\"=\"fuel\"](around:400,11.0168,76.9558,11.02,76.96););" +
                "out center tags;",
            q
        )
    }

    @Test
    fun coordinatesAreFormattedWithoutLocaleOrExponents() {
        assertEquals("0.00001", OverpassFuelQuery.coord(0.00001))
        assertEquals("-12.5", OverpassFuelQuery.coord(-12.5))
        assertEquals("77", OverpassFuelQuery.coord(77.0))
        assertEquals("10.12346", OverpassFuelQuery.coord(10.123456))
    }

    @Test
    fun shortRouteIsOneSmallQuery() {
        // ~50 km with 5000 vertices: simplified to one chunk of at most 150 points.
        val route = (0 until 5000).map { Coordinates(11.0 + it * 0.0001, 77.0 + (it % 7) * 0.00002) }
        val chunks = OverpassFuelQuery.chunks(route)
        assertEquals(1, chunks.size)
        assertTrue(chunks.single().size <= OverpassFuelQuery.MAX_POINTS_PER_QUERY)
        assertEquals(route.first(), chunks.single().first())
        assertEquals(route.last(), chunks.single().last())
    }

    @Test
    fun longRouteIsSplitIntoJoinedChunks() {
        // ~700 km zig-zag so simplification cannot drop everything.
        val route = (0..7000).map { Coordinates(8.0 + it * 0.0009, 77.0 + if ((it / 10) % 2 == 0) 0.0 else 0.01) }
        val chunks = OverpassFuelQuery.chunks(route)
        assertTrue(chunks.size in 3..OverpassFuelQuery.MAX_CHUNKS * 2, "got ${chunks.size}")
        chunks.forEach { assertTrue(it.size in 2..OverpassFuelQuery.MAX_POINTS_PER_QUERY) }
        for (i in 1 until chunks.size) assertEquals(chunks[i - 1].last(), chunks[i].first())
        assertEquals(route.first(), chunks.first().first())
        assertEquals(route.last(), chunks.last().last())
    }

    @Test
    fun parsesNodesAndWayCentres() {
        val body = """
            {"version":0.6,"generator":"Overpass API","elements":[
              {"type":"node","id":101,"lat":11.0171,"lon":76.9561,
               "tags":{"amenity":"fuel","name":"Sri Murugan Agencies","brand":"Indian Oil","opening_hours":"24/7"}},
              {"type":"way","id":202,"center":{"lat":11.03,"lon":76.97},
               "tags":{"amenity":"fuel","brand":"HP","operator":"HPCL"}},
              {"type":"way","id":303,"tags":{"amenity":"fuel"}}
            ]}
        """.trimIndent()
        val stations = OverpassFuelParser.parse(body)
        assertEquals(2, stations.size)
        assertEquals("node/101", stations[0].id)
        assertEquals("Sri Murugan Agencies", stations[0].name)
        assertEquals("Indian Oil", stations[0].brand)
        assertEquals("24/7", stations[0].openingHours)
        assertEquals("way/202", stations[1].id)
        assertEquals(11.03, stations[1].latitude)
        assertEquals("HP", stations[1].displayName)
    }

    @Test
    fun emptyAndBrokenReplies() {
        assertEquals(emptyList(), OverpassFuelParser.parse("""{"elements":[]}"""))
        assertFailsWith<Exception> { OverpassFuelParser.parse("<html>rate limited</html>") }
    }
}
