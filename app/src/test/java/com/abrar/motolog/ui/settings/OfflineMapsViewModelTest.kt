package com.abrar.motolog.ui.settings

import com.abrar.motolog.data.map.offline.DeviceConditions
import com.abrar.motolog.data.map.offline.OfflineArea
import com.abrar.motolog.data.map.offline.OfflineAreaRequest
import com.abrar.motolog.data.map.offline.OfflineAreaShape
import com.abrar.motolog.data.map.offline.OfflineAreaStatus
import com.abrar.motolog.data.map.offline.OfflineMapMath
import com.abrar.motolog.data.map.offline.OfflineMapStore
import com.abrar.motolog.fake.FakeNavigationSessionRepository
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.NavigationSession
import com.abrar.motolog.shared.domain.model.PlannedRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineMapsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private class FakeStore : OfflineMapStore {
        override val isSupported = true
        val areasFlow = MutableStateFlow<List<OfflineArea>>(emptyList())
        override val areas: StateFlow<List<OfflineArea>> = areasFlow
        var started = 0
        val downloads = mutableListOf<OfflineAreaRequest>()
        val paused = mutableListOf<String>()
        val resumed = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        var failDownload = false

        override fun start() { started++ }
        override suspend fun download(request: OfflineAreaRequest) {
            if (failDownload) throw IllegalStateException("Could not start the download")
            downloads += request
        }
        override fun pause(id: String) { paused += id }
        override fun resume(id: String) { resumed += id }
        override suspend fun delete(id: String) { deleted += id }
    }

    private class FakeConditions(var metered: Boolean = false, var location: Pair<Double, Double>? = 11.0 to 77.0) :
        DeviceConditions {
        override fun isOnMeteredNetwork() = metered
        override fun lastKnownLocation() = location
    }

    private lateinit var store: FakeStore
    private lateinit var conditions: FakeConditions
    private lateinit var navigation: FakeNavigationSessionRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        store = FakeStore()
        conditions = FakeConditions()
        navigation = FakeNavigationSessionRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun area(key: String) = OfflineArea(
        id = "id-$key", key = key, name = key, status = OfflineAreaStatus.Complete,
        downloadedBytes = 1, fraction = 1f
    )

    @Test
    fun `opens the store and offers around me and both states`() = runTest(dispatcher) {
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        assertEquals(1, store.started)
        val offers = vm.offers.value
        assertEquals(listOf("around_me", "state_tn", "state_kl"), offers.map { it.key })
        assertTrue(offers.none { it.alreadyDownloaded })
        // The first area also brings the map's fonts and icons.
        val bounds = (offers[0].request.shape as OfflineAreaShape.Box).bounds
        assertEquals(
            OfflineMapMath.estimateBytes(bounds, 0, 14) + OfflineMapMath.FIRST_AREA_EXTRA_BYTES,
            offers[0].estimateBytes
        )
        assertEquals(14, offers[1].request.maxZoom)
    }

    @Test
    fun `without a location there is no around me offer`() = runTest(dispatcher) {
        conditions.location = null
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        assertEquals(listOf("state_tn", "state_kl"), vm.offers.value.map { it.key })
    }

    @Test
    fun `downloaded states show as taken and drop the font allowance`() = runTest(dispatcher) {
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        backgroundScope.launch { vm.offers.collect {} }
        store.areasFlow.value = listOf(area("state_tn"))
        advanceUntilIdle()
        val tn = vm.offers.value.first { it.key == "state_tn" }
        val kl = vm.offers.value.first { it.key == "state_kl" }
        assertTrue(tn.alreadyDownloaded)
        assertFalse(kl.alreadyDownloaded)
        val klBounds = (kl.request.shape as OfflineAreaShape.Box).bounds
        assertEquals(OfflineMapMath.estimateBytes(klBounds, 0, 14), kl.estimateBytes)

        vm.choose(tn)
        assertNull(vm.pending.value)
    }

    @Test
    fun `an active route adds an offer along it`() = runTest(dispatcher) {
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        backgroundScope.launch { vm.offers.collect {} }
        val route = PlannedRoute(
            id = "r1",
            geometry = listOf(LocationPoint(13.08, 80.27), LocationPoint(12.92, 79.13)),
            totalDistanceMeters = 130_000.0,
            expectedDurationSeconds = 7_200
        )
        navigation.saveActiveSession(NavigationSession(sessionId = "s1", plannedRouteId = "r1"), route)
        advanceUntilIdle()
        val offer = vm.offers.value.first { it.key == "route:r1" }
        assertTrue(offer.request.shape is OfflineAreaShape.Line)
        assertEquals("Route (130 km)", offer.request.name)
    }

    @Test
    fun `download waits for confirmation and records mobile data consent`() = runTest(dispatcher) {
        conditions.metered = true
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        val tn = vm.offers.value.first { it.key == "state_tn" }
        vm.choose(tn)
        assertTrue(vm.pending.value!!.onMobileData)
        assertTrue(store.downloads.isEmpty())

        vm.confirmDownload()
        advanceUntilIdle()
        assertNull(vm.pending.value)
        assertEquals(1, store.downloads.size)
        assertEquals("Tamil Nadu", store.downloads[0].name)
        assertTrue(store.downloads[0].allowMobileData)
    }

    @Test
    fun `cancel drops the pending download`() = runTest(dispatcher) {
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        vm.choose(vm.offers.value.first())
        assertFalse(vm.pending.value!!.onMobileData)
        vm.cancelDownload()
        advanceUntilIdle()
        assertNull(vm.pending.value)
        assertTrue(store.downloads.isEmpty())
    }

    @Test
    fun `a failed download is reported`() = runTest(dispatcher) {
        store.failDownload = true
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        vm.choose(vm.offers.value.first())
        vm.confirmDownload()
        advanceUntilIdle()
        assertEquals("Could not start the download", vm.messages.first())
    }

    @Test
    fun `pause resume and delete go to the store`() = runTest(dispatcher) {
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        vm.pause("a")
        vm.resume("b")
        vm.delete("c")
        advanceUntilIdle()
        assertEquals(listOf("a"), store.paused)
        assertEquals(listOf("b"), store.resumed)
        assertEquals(listOf("c"), store.deleted)
    }

    @Test
    fun `refreshing location moves the around me area`() = runTest(dispatcher) {
        val vm = OfflineMapsViewModel(store, conditions, navigation)
        backgroundScope.launch { vm.offers.collect {} }
        conditions.location = 13.08 to 80.27
        vm.refreshLocation()
        advanceUntilIdle()
        val around = vm.offers.value.first { it.key == "around_me" }
        assertEquals("Around 13.08° N, 80.27° E", around.request.name)
    }
}
