package com.abrar.motolog.ui.live

import android.net.Uri
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.domain.repository.PhotoImportResult
import com.abrar.motolog.domain.repository.SpotRepository
import com.abrar.motolog.fake.FakeTrackingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MarkSpotViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val saved = mutableListOf<RideSpotEntity>()

    private val tracking = FakeTrackingRepository()

    private val spots = object : SpotRepository {
        override fun observeSpots(rideId: Long): Flow<List<RideSpotEntity>> = emptyFlow()
        override suspend fun markSpot(rideId: Long?, latitude: Double, longitude: Double, timestampMs: Long): Long {
            saved += RideSpotEntity(
                id = saved.size + 1L, rideId = rideId, latitude = latitude, longitude = longitude,
                timestampMs = timestampMs, createdAt = timestampMs
            )
            return saved.size.toLong()
        }
        override suspend fun updateNote(spotId: Long, note: String) {}
        override suspend fun deleteSpot(spotId: Long) {}
        override suspend fun addPhotos(rideId: Long, uris: List<Uri>) = PhotoImportResult(0, 0, 0)
        override suspend fun deleteAllForRide(rideId: Long) {}
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun markSpot_savesCurrentPositionAndTime() = runTest(dispatcher) {
        tracking.updateState(TrackingSessionState.Tracking(rideId = 7L, latitude = 12.97, longitude = 77.59))
        val vm = MarkSpotViewModel(tracking, spots).apply { nowMs = { 1_700_000_000_000L } }

        vm.markSpot()

        assertEquals(MarkSpotViewModel.Result.SAVED, vm.results.first())
        assertEquals(1, saved.size)
        assertEquals(7L, saved[0].rideId)
        assertEquals(12.97, saved[0].latitude!!, 0.0)
        assertEquals(77.59, saved[0].longitude!!, 0.0)
        assertEquals(1_700_000_000_000L, saved[0].timestampMs)
    }

    @Test
    fun markSpot_withoutFixSavesNothing() = runTest(dispatcher) {
        tracking.updateState(TrackingSessionState.Tracking(rideId = 7L))
        val vm = MarkSpotViewModel(tracking, spots)
        vm.markSpot()
        assertEquals(MarkSpotViewModel.Result.NO_LOCATION, vm.results.first())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun markSpot_whenNotRecordingSavesNothing() = runTest(dispatcher) {
        val vm = MarkSpotViewModel(tracking, spots)
        vm.markSpot()
        assertEquals(MarkSpotViewModel.Result.NOT_RECORDING, vm.results.first())
        assertTrue(saved.isEmpty())
    }
}
