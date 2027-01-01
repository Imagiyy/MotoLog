package com.abrar.motolog.data.routing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.DestinationSourceType
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.RoutingError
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

@OptIn(ExperimentalCoroutinesApi::class)
class PhotonGeocodingRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = TestScope(UnconfinedTestDispatcher())

    private class FakeHttpTransport : HttpTransport {
        val requestedUrls = mutableListOf<String>()
        var responseToReturn: HttpResponse = HttpResponse(200, """{"features":[]}""")

        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            requestedUrls += url
            return responseToReturn
        }
    }

    private lateinit var transport: FakeHttpTransport
    private lateinit var repository: PhotonGeocodingRepository

    @Before
    fun setUp() {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings.preferences_pb") }
        )
        transport = FakeHttpTransport()
        repository = PhotonGeocodingRepository(transport, SettingsRepository(dataStore))
    }

    private fun feature(lon: Double, lat: Double, name: String, city: String, id: Long = 1) = """
        {"type":"Feature","geometry":{"type":"Point","coordinates":[$lon,$lat]},
         "properties":{"osm_id":$id,"name":"$name","city":"$city","state":"Karnataka","country":"India"}}
    """.trimIndent()

    @Test
    fun searchParsesPhotonFeatures() = runTest {
        transport.responseToReturn = HttpResponse(200, """{"features":[${feature(77.6412, 12.9784, "Indiranagar 100ft Road", "Bengaluru", 987654)}]}""")

        val places = repository.searchPlaces("Indiranagar").getOrThrow()

        assertTrue(transport.requestedUrls.single().startsWith("https://photon.komoot.io/api/?q=Indiranagar"))
        assertEquals(1, places.size)
        assertEquals("Indiranagar 100ft Road", places[0].name)
        assertEquals(12.9784, places[0].latitude, 0.001)
        assertEquals(77.6412, places[0].longitude, 0.001)
        assertEquals("Bengaluru, Karnataka, India", places[0].formattedAddress)
        assertEquals("987654", places[0].id)
        assertEquals("OpenStreetMap", places[0].provider)
    }

    @Test
    fun searchSendsRiderPositionForNearbyResults() = runTest {
        repository.searchPlaces("cafe", nearLocation = LocationPoint(12.97, 77.59))
        val url = transport.requestedUrls.single()
        assertTrue(url.contains("lat=12.97"))
        assertTrue(url.contains("lon=77.59"))
    }

    @Test
    fun emptyQueryMakesNoRequest() = runTest {
        assertTrue(repository.searchDestinations("   ").getOrThrow().isEmpty())
        assertTrue(transport.requestedUrls.isEmpty())
    }

    @Test
    fun nearbyResultsRankAboveFartherMatches() = runTest {
        transport.responseToReturn = HttpResponse(
            200,
            """{"features":[${feature(80.2707, 13.0827, "Central Cafe", "Chennai")},${feature(77.5950, 12.9720, "Central Cafe", "Bengaluru", 2)}]}"""
        )

        val places = repository.searchPlaces("Central Cafe", nearLocation = LocationPoint(12.9716, 77.5946)).getOrThrow()

        assertEquals(2, places.size)
        assertTrue(places[0].formattedAddress.startsWith("Bengaluru"))
        assertFalse(places[0].isFartherMatch)
        assertTrue(places[1].isFartherMatch)
        assertTrue(places[1].distanceFromUserMeters!! > 200_000.0)
    }

    @Test
    fun serverErrorBecomesProviderError() = runTest {
        transport.responseToReturn = HttpResponse(503, "busy")
        val error = repository.searchDestinations("Cafe").exceptionOrNull()
        assertTrue(error is RoutingError.ProviderError)
    }

    @Test
    fun reverseGeocodeNamesThePin() = runTest {
        transport.responseToReturn = HttpResponse(200, """{"features":[${feature(77.6, 12.9, "MG Road", "Bengaluru")}]}""")

        val pin = repository.reverseGeocode(12.9, 77.6).getOrThrow()

        assertTrue(transport.requestedUrls.single().startsWith("https://photon.komoot.io/reverse?lat=12.9&lon=77.6"))
        assertEquals("MG Road, Bengaluru, India", pin.displayName)
        assertEquals(DestinationSourceType.MAP_PIN, pin.sourceType)
        assertEquals(12.9, pin.latitude, 1e-9)
    }

    @Test
    fun reverseGeocodeWithoutResultFallsBackToCoordinates() = runTest {
        transport.responseToReturn = HttpResponse(500, "down")
        val pin = repository.reverseGeocode(12.5, 77.25).getOrThrow()
        assertEquals("Dropped Pin (12.5000, 77.2500)", pin.displayName)
        assertNull(pin.providerPlaceId)
    }

    @Test
    fun reverseGeocodeRejectsInvalidCoordinates() = runTest {
        assertTrue(repository.reverseGeocode(123.0, 0.0).exceptionOrNull() is RoutingError.InvalidCoordinates)
        assertTrue(transport.requestedUrls.isEmpty())
    }
}
