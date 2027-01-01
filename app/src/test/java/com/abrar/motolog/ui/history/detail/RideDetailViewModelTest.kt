package com.abrar.motolog.ui.history.detail

import androidx.lifecycle.SavedStateHandle
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.repository.FakeRideRepository
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.util.RideNameGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.map.MapLibreMapProvider
import com.abrar.motolog.data.map.OpenFreeMapStyleProvider
import com.abrar.motolog.data.settings.SettingsRepository
import kotlinx.coroutines.test.TestScope

@OptIn(ExperimentalCoroutinesApi::class)
class RideDetailViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeRepository: FakeRideRepository
    private lateinit var fakeRideDao: FakeRideDao
    private lateinit var fakeBikeDao: FakeBikeDao

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepository = FakeRideRepository()
        fakeRideDao = FakeRideDao()
        fakeBikeDao = FakeBikeDao()
    }

    @After
    fun tearDown() {
        try {
            Dispatchers.resetMain()
        } catch (_: Throwable) {
            // Android Looper might not be mocked in JVM unit tests
        }
    }

    @Test
    fun loadRideDetail_loadsRideAndComputesSplits() = runTest(testDispatcher) {
        val ride = RideEntity(
            id = 42L,
            name = "Morning ride",
            startTime = 1000L,
            endTime = 1000L + 120_000L,
            distanceMeters = 2050.0,
            movingTimeMs = 120_000L,
            elapsedTimeMs = 120_000L,
            status = RideStatus.COMPLETED
        )
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[42L] = ride

        val points = mutableListOf<GpsPoint>()
        var time = 1000L
        var lat = 12.9716
        val latPerKm = 0.009
        // 102 one-second steps at 20 m/s = 2,040 m: two full km splits plus a 40 m partial.
        // (Previously 100 steps relied on 0.009 deg/km being 1.5 m long per km to produce a
        // 1.5 m partial split; segment distance now follows the 20 m/s Doppler, i.e. exactly 2,000 m.)
        for (i in 0 until 102) {
            points.add(
                GpsPoint(
                    timestampEpochMs = time,
                    latitude = lat,
                    longitude = 77.5946,
                    speedMps = 20f,
                    accuracyMeters = 5f
                )
            )
            time += 1000L
            lat += latPerKm / 50.0
        }
        points.add(
            GpsPoint(
                timestampEpochMs = time,
                latitude = lat,
                longitude = 77.5946,
                speedMps = 20f,
                accuracyMeters = 5f
            )
        )
        fakeRepository.pointsMap[42L] = points

        val savedStateHandle = SavedStateHandle(mapOf("rideId" to 42L))
        val viewModel = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, savedStateHandle, testDispatcher)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isSplitsLoading)
        assertNotNull(state.ride)
        assertEquals(42L, state.ride?.id)
        assertEquals(3, state.splits.size)
        assertEquals(1, state.splits[0].splitNumber)
        assertEquals(2, state.splits[1].splitNumber)
    }

    @Test
    fun toggleStatsMode_togglesBetweenMovingAndOverall() = runTest(testDispatcher) {
        val ride = RideEntity(id = 10L, startTime = 1000L, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[10L] = ride

        val viewModel = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, SavedStateHandle(mapOf("rideId" to 10L)), testDispatcher)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showOverallStats)

        viewModel.toggleStatsMode()
        assertTrue(viewModel.uiState.value.showOverallStats)

        viewModel.toggleStatsMode()
        assertFalse(viewModel.uiState.value.showOverallStats)
    }

    @Test
    fun renameRide_updatesNameSuccessfully() = runTest(testDispatcher) {
        val ride = RideEntity(id = 10L, name = "Morning ride", startTime = 1000L, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[10L] = ride

        val viewModel = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, SavedStateHandle(mapOf("rideId" to 10L)), testDispatcher)
        advanceUntilIdle()

        viewModel.openRenameDialog()
        assertTrue(viewModel.uiState.value.isRenameDialogOpen)

        viewModel.onRenameCandidateChanged("Mountain Loop")
        viewModel.confirmRename()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isRenameDialogOpen)
        assertEquals("Mountain Loop", viewModel.uiState.value.ride?.name)
        assertEquals("Mountain Loop", fakeRepository.getRideById(10L)?.name)
    }

    @Test
    fun renameRide_blankOrWhitespace_fallsBackToDefaultName() = runTest(testDispatcher) {
        val ride = RideEntity(id = 10L, name = "Old Name", startTime = 1000L, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[10L] = ride

        val viewModel = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, SavedStateHandle(mapOf("rideId" to 10L)), testDispatcher)
        advanceUntilIdle()

        viewModel.openRenameDialog()
        viewModel.onRenameCandidateChanged("    ")
        viewModel.confirmRename()
        advanceUntilIdle()

        val defaultExpected = RideNameGenerator.defaultNameForTimestamp(1000L)
        assertEquals(defaultExpected, viewModel.uiState.value.ride?.name)
    }

    @Test
    fun reassignBike_updatesAssignedBikeAndRide() = runTest(testDispatcher) {
        val bike = BikeEntity(id = 1L, name = "Honda CB300R")
        fakeBikeDao.bikes.add(bike)

        val ride = RideEntity(id = 10L, bikeId = null, name = "Unassigned", startTime = 1000L, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[10L] = ride

        val viewModel = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, SavedStateHandle(mapOf("rideId" to 10L)), testDispatcher)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.assignedBike)

        viewModel.selectBikeForRide(1L)
        advanceUntilIdle()

        assertEquals(1L, viewModel.uiState.value.ride?.bikeId)
        assertEquals("Honda CB300R", viewModel.uiState.value.assignedBike?.name)

        // Now unassign
        viewModel.selectBikeForRide(null)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.ride?.bikeId)
        assertNull(viewModel.uiState.value.assignedBike)
    }

    @Test
    fun longRide_splitsAndMapCoverWholeRideBeyondDisplayCap() = runTest(testDispatcher) {
        val ride = RideEntity(id = 77L, startTime = 1_000L, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[77L] = ride
        val pointDao = FakeRidePointDao()
        // 30,000 points at 1 s / 20 m: 600 km, well past the 20,000-point display cap.
        pointDao.points += (0 until 30_000).map { i ->
            RidePointEntity(
                id = i + 1L,
                rideId = 77L,
                timestamp = 1_000L + i * 1_000L,
                latitude = 12.0 + i * (20.0 / 111_320.0),
                longitude = 77.0,
                speedMs = 20.0,
                accuracyMeters = 5f
            )
        }

        val viewModel = viewModelWith(rideId = 77L, pointDao = pointDao)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isSplitsLoading)
        val totalKm = state.splits.sumOf { it.distanceMeters } / 1000.0
        assertEquals(599.98, totalKm, 2.0)

        viewModel.setSplitInterval(SplitInterval.SPLIT_100KM)
        assertEquals(6, viewModel.uiState.value.splits.size)
        assertNotNull(state.routeMap)
    }

    @Test
    fun writeRideCsv_appliesGpxPrivacyZoneFromSettings() = runTest(testDispatcher) {
        val ride = RideEntity(id = 5L, startTime = 1_000L, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(ride))
        fakeRideDao.rides[5L] = ride
        val pointDao = FakeRidePointDao()
        pointDao.points += (0..20).map { i ->
            RidePointEntity(
                id = i + 1L, rideId = 5L, timestamp = 1_000L + i * 1_000L,
                latitude = 12.0 + i * 0.001, longitude = 77.0, speedMs = 10.0, accuracyMeters = 5f
            )
        }
        val settings = newSettings()
        settings.setGpxPrivacyZoneEnabled(true)
        settings.setGpxPrivacyRadiusMeters(500)

        val viewModel = viewModelWith(rideId = 5L, pointDao = pointDao, settings = settings)
        advanceUntilIdle()

        val out = java.io.ByteArrayOutputStream()
        viewModel.writeRideCsv(ride, out)
        val latitudes = out.toString(Charsets.UTF_8.name()).trim().lines().drop(1).map { it.split(",")[2].toDouble() }
        assertTrue(latitudes.isNotEmpty())
        assertTrue("start/end within 500 m must be redacted: $latitudes", latitudes.all { it > 12.0045 && it < 12.0155 })
    }

    private fun newSettings(): SettingsRepository = SettingsRepository(
        PreferenceDataStoreFactory.create(
            scope = TestScope(testDispatcher),
            produceFile = { tempFolder.newFile("detail_${System.nanoTime()}.preferences_pb") }
        )
    )

    private fun viewModelWith(
        rideId: Long,
        pointDao: RidePointDao,
        settings: SettingsRepository = newSettings()
    ) = RideDetailViewModel(
        fakeRepository,
        fakeRideDao,
        fakeBikeDao,
        SavedStateHandle(mapOf("rideId" to rideId)),
        MapLibreMapProvider(OpenFreeMapStyleProvider()),
        settings,
        pointDao,
        testDispatcher
    )

    @Test
    fun unlockedAchievements_listsWhatThisRideUnlocked() = runTest(testDispatcher) {
        val day = 86_400_000L
        val first = RideEntity(id = 1L, startTime = 1_700_000_000_000L, distanceMeters = 20_000.0, status = RideStatus.COMPLETED)
        val long = RideEntity(id = 2L, startTime = first.startTime + day, distanceMeters = 150_000.0, status = RideStatus.COMPLETED)
        fakeRepository.seedRides(listOf(first, long))
        fakeRideDao.rides[1L] = first
        fakeRideDao.rides[2L] = long

        val longVm = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, SavedStateHandle(mapOf("rideId" to 2L)), testDispatcher)
        advanceUntilIdle()
        val titles = longVm.uiState.value.unlockedAchievements
        assertTrue(titles.contains("100 km in one ride"))
        assertTrue(titles.contains("100 km in total"))
        assertFalse(titles.contains("First ride"))

        val firstVm = RideDetailViewModel(fakeRepository, fakeRideDao, fakeBikeDao, SavedStateHandle(mapOf("rideId" to 1L)), testDispatcher)
        advanceUntilIdle()
        assertTrue(firstVm.uiState.value.unlockedAchievements.contains("First ride"))
    }

    private class FakeRidePointDao : RidePointDao {
        val points = mutableListOf<RidePointEntity>()
        override suspend fun insertAll(points: List<RidePointEntity>) { this.points.addAll(points) }
        override suspend fun insert(point: RidePointEntity): Long { points.add(point); return point.id }
        override fun getPointsForRide(rideId: Long): Flow<List<RidePointEntity>> = MutableStateFlow(points.filter { it.rideId == rideId })
        override suspend fun getPointsForRideOnce(rideId: Long): List<RidePointEntity> = points.filter { it.rideId == rideId }
        override suspend fun getPointsForRidePaged(rideId: Long, limit: Int, offset: Int): List<RidePointEntity> =
            points.asSequence().filter { it.rideId == rideId }.drop(offset).take(limit).toList()
        override suspend fun getPointCount(rideId: Long): Int = points.count { it.rideId == rideId }
        override suspend fun deletePointsForRide(rideId: Long) { points.removeAll { it.rideId == rideId } }
        override suspend fun deletePointsAfter(rideId: Long, afterMs: Long) { points.removeAll { it.rideId == rideId && it.timestamp > afterMs } }
        override suspend fun getAllPointsOnce(): List<RidePointEntity> = points.toList()
        override suspend fun getTotalPointCount(): Int = points.size
        override suspend fun getPointsPaged(limit: Int, offset: Int): List<RidePointEntity> = points.drop(offset).take(limit)
        override suspend fun deleteAllPoints() { points.clear() }
    }

    private class FakeRideDao : RideDao {
        val rides = mutableMapOf<Long, RideEntity>()

        override suspend fun insert(ride: RideEntity): Long { rides[ride.id] = ride; return ride.id }
        override suspend fun update(ride: RideEntity) { rides[ride.id] = ride }
        override suspend fun delete(ride: RideEntity) { rides.remove(ride.id) }
        override fun getAllRides(): Flow<List<RideEntity>> = MutableStateFlow(rides.values.toList())
        override suspend fun getRideById(rideId: Long): RideEntity? = rides[rideId]
        override suspend fun getRidesByStatus(status: RideStatus): List<RideEntity> = rides.values.filter { it.status == status }
        override fun getRidesForBike(bikeId: Long): Flow<List<RideEntity>> = MutableStateFlow(rides.values.filter { it.bikeId == bikeId })
        override suspend fun findActiveRide(): RideEntity? = rides.values.find { it.status == RideStatus.ACTIVE }
        override fun getFinishedRides(): Flow<List<RideEntity>> = MutableStateFlow(rides.values.toList())
        override fun getFinishedRidesPaged(limit: Int, offset: Int): Flow<List<RideEntity>> =
            MutableStateFlow(rides.values.toList().drop(offset).take(limit))
        override suspend fun updateRideName(rideId: Long, name: String) {
            rides[rideId] = rides[rideId]?.copy(name = name) ?: return
        }
        override suspend fun updateRideBike(rideId: Long, bikeId: Long?) {
            rides[rideId] = rides[rideId]?.copy(bikeId = bikeId) ?: return
        }
        override fun getTotalDistanceMetersForBike(bikeId: Long): Flow<Double?> =
            MutableStateFlow(rides.values.filter { it.bikeId == bikeId }.sumOf { it.distanceMeters })
        override suspend fun getTotalDistanceMetersForBikeOnce(bikeId: Long): Double? =
            rides.values.filter { it.bikeId == bikeId }.sumOf { it.distanceMeters }
        override suspend fun findDuplicateRide(minStartTime: Long, maxStartTime: Long, minDistance: Double, maxDistance: Double): RideEntity? = null
        override suspend fun getAllRidesOnce(): List<RideEntity> = rides.values.toList()
        override suspend fun insertAll(ridesList: List<RideEntity>) {
            ridesList.forEach { rides[it.id] = it }
        }
        override suspend fun deleteAllRides() {
            rides.clear()
        }
    }

    private class FakeBikeDao : BikeDao {
        val bikes = mutableListOf<BikeEntity>()

        override suspend fun insert(bike: BikeEntity): Long { bikes.add(bike); return bike.id }
        override suspend fun update(bike: BikeEntity) {}
        override suspend fun delete(bike: BikeEntity) { bikes.remove(bike) }
        override fun getAllBikes(): Flow<List<BikeEntity>> = MutableStateFlow(bikes)
        override fun getActiveBikes(): Flow<List<BikeEntity>> = MutableStateFlow(bikes.filter { !it.isArchived })
        override suspend fun getActiveBikesOnce(): List<BikeEntity> = bikes.filter { !it.isArchived }
        override fun getArchivedBikes(): Flow<List<BikeEntity>> = MutableStateFlow(bikes.filter { it.isArchived })
        override suspend fun getBikeById(bikeId: Long): BikeEntity? = bikes.find { it.id == bikeId }
        override suspend fun getActiveBikeCount(): Int = bikes.count { !it.isArchived }
        override suspend fun getRideCountForBike(bikeId: Long): Int = 0
        override suspend fun setArchived(bikeId: Long, isArchived: Boolean) {}
        override suspend fun updateOdometerOffset(bikeId: Long, offsetKm: Double) {}
        override suspend fun updateMileageReset(bikeId: Long, resetOdoKm: Double?, resetEpochMs: Long?) {
            val bike = bikes.find { it.id == bikeId } ?: return
            bikes.remove(bike)
            bikes.add(bike.copy(mileageResetOdometerKm = resetOdoKm, mileageResetEpochMs = resetEpochMs))
        }
        override suspend fun getAllBikesOnce(): List<BikeEntity> = bikes.toList()
        override suspend fun insertAll(bikesList: List<BikeEntity>) {
            bikes.addAll(bikesList)
        }
        override suspend fun deleteAllBikes() {
            bikes.clear()
        }
    }
}
