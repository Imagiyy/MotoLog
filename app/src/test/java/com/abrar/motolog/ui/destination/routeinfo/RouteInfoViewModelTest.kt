package com.abrar.motolog.ui.destination.routeinfo

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.routeinfo.FuelStationRepository
import com.abrar.motolog.data.routeinfo.RouteInfoFakeTransport
import com.abrar.motolog.data.routeinfo.RouteWeatherRepository
import com.abrar.motolog.data.routing.HttpResponse
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RoutingMode
import com.abrar.motolog.shared.domain.routeinfo.RouteSampler
import com.abrar.motolog.shared.domain.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RouteInfoViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val testScope = TestScope(dispatcher)
    private val transport = RouteInfoFakeTransport()
    private val range = MutableStateFlow<Double?>(null)
    private val departure = 1_798_770_600_000L // 2027-01-01 08:00 IST
    private lateinit var settings: SettingsRepository
    private lateinit var viewModel: RouteInfoViewModel

    /** ~111 km due north in 100 steps, 2 hours. */
    private val route = PlannedRoute(
        id = "route-1",
        geometry = (0..100).map { LocationPoint(latitude = 11.0 + it * 0.01, longitude = 77.0) },
        totalDistanceMeters = 111_195.0,
        expectedDurationSeconds = 2 * 3600
    )

    private val overpassReply = """{"elements":[
        {"type":"node","id":1,"lat":11.1,"lon":77.001,"tags":{"amenity":"fuel","name":"Sri Murugan Agencies","brand":"Indian Oil","opening_hours":"24/7"}},
        {"type":"node","id":2,"lat":11.3,"lon":77.0005,"tags":{"amenity":"fuel","brand":"HP"}},
        {"type":"node","id":3,"lat":11.3,"lon":77.2,"tags":{"amenity":"fuel","brand":"Far Away"}}
    ]}"""

    private fun weatherReply(rainFromHour: Int = 99): String {
        val samples = RouteSampler.sample(
            route.geometry.map { Coordinates(it.latitude, it.longitude) }, route.expectedDurationSeconds, departure
        )
        val start = departure / 1000
        val times = (0 until 4).map { start + it * 3600 }
        val probs = (0 until 4).map { if (it >= rainFromHour) 80 else 10 }
        val place = """{"utc_offset_seconds":19800,"hourly":{"time":$times,"temperature_2m":[26.0,29.0,31.0,32.0],
            "precipitation_probability":$probs,"precipitation":[0,0,0,0],"weather_code":[1,1,1,1],"wind_speed_10m":[5,5,5,5]}}"""
        return samples.joinToString(",", "[", "]") { place }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val store = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("route_info.preferences_pb") }
        )
        settings = SettingsRepository(store)
        viewModel = RouteInfoViewModel(
            fuelRepository = FuelStationRepository(transport, "MotoLog/test (Android)"),
            weatherRepository = RouteWeatherRepository(transport, "MotoLog/test (Android)", Clock { departure }),
            settingsRepository = settings,
            bikeRangeSource = { range },
            clock = Clock { departure }
        ).also { it.computeDispatcher = dispatcher }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun noRouteShowsNothing() = runTest(dispatcher) {
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.hidden)
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun loadsFuelAndWeatherForTheRoute() = runTest(dispatcher) {
        transport.postResponse = HttpResponse(200, overpassReply)
        transport.getResponse = HttpResponse(200, weatherReply())
        viewModel.onRouteChanged(route)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.hidden)
        assertFalse(state.fuelLoading)
        assertEquals(listOf("Sri Murugan Agencies", "HP"), state.stations.map { it.name })
        assertEquals("At km 11", state.stations[0].along)
        assertEquals("200 m detour", state.stations[0].detour)
        assertEquals("2 fuel stations on the way · longest gap 78 km (after km 33)", state.fuelSummary)
        assertEquals("Dry all the way · 26–31 °C", state.weatherSummary)
        assertEquals("Start", state.weatherChips.first().place)
        assertEquals("8 am", state.weatherChips.first().time)
        assertEquals("End", state.weatherChips.last().place)
        assertNull(state.rangeWarning)
        assertEquals(2, state.stationPoints.size)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun rainAndShortRangeAreCalledOut() = runTest(dispatcher) {
        transport.postResponse = HttpResponse(200, overpassReply)
        transport.getResponse = HttpResponse(200, weatherReply(rainFromHour = 1))
        range.value = 90.0 // longest gap 78 km > 80 % of 90 km
        viewModel.onRouteChanged(route)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Rain likely around km 74 at 9 am (80%) · 26–31 °C", state.weatherSummary)
        assertTrue(state.weatherChips.any { it.rainLikely })
        assertNotNull(state.rangeWarning)
    }

    @Test
    fun phoneOnlyModeSendsNothing() = runTest(dispatcher) {
        settings.setRoutingMode(RoutingMode.ON_PHONE_ONLY)
        viewModel.onRouteChanged(route)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.needsOnlineNote)
        assertFalse(viewModel.uiState.value.hidden)
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun switchedOffSendsNothing() = runTest(dispatcher) {
        settings.setRouteFuelWeatherEnabled(false)
        viewModel.onRouteChanged(route)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.hidden)
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun failuresStayQuiet() = runTest(dispatcher) {
        transport.postError = IOException("offline")
        transport.getError = IOException("offline")
        viewModel.onRouteChanged(route)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.unavailable)
        assertNull(state.fuelSummary)
        assertNull(state.weatherSummary)
        assertTrue(state.stations.isEmpty())
    }

    @Test
    fun clearingTheRouteHidesTheSection() = runTest(dispatcher) {
        transport.getResponse = HttpResponse(200, weatherReply())
        viewModel.onRouteChanged(route)
        advanceUntilIdle()
        viewModel.onRouteChanged(null)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.hidden)
    }
}
