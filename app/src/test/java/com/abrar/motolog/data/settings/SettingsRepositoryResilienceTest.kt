package com.abrar.motolog.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.di.settingsCorruptionHandler
import com.abrar.motolog.shared.domain.model.TrackingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * Covers the stale current_bike_id that a cloud restore or reinstall can bring back, and
 * DataStore read failures.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryResilienceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private fun newDataStore(name: String = "settings.preferences_pb"): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile(name) }
        )

    @Test
    fun currentBikeId_staleIdForMissingBike_yieldsNull() = runTest(testDispatcher) {
        val bikeDao = FakeBikeDao()
        val repository = SettingsRepository(newDataStore(), bikeDao)

        // Simulates preferences restored from the cloud while the database was not.
        repository.setCurrentBikeId(42L)

        assertNull(repository.currentBikeId.first())
    }

    @Test
    fun currentBikeId_existingBike_isReturnedAndClearsWhenBikeIsDeleted() = runTest(testDispatcher) {
        val bikeDao = FakeBikeDao()
        bikeDao.bikesFlow.value = listOf(BikeEntity(id = 7L, name = "Duke"))
        val repository = SettingsRepository(newDataStore(), bikeDao)

        repository.setCurrentBikeId(7L)
        assertEquals(7L, repository.currentBikeId.first())

        bikeDao.bikesFlow.value = emptyList()
        assertNull(repository.currentBikeId.first())
    }

    @Test
    fun clearStaleCurrentBikeId_removesMissingBikeButKeepsValidOne() = runTest(testDispatcher) {
        val bikeDao = FakeBikeDao()
        val dataStore = newDataStore()
        val repository = SettingsRepository(dataStore, bikeDao)

        repository.setCurrentBikeId(42L)
        assertTrue(repository.clearStaleCurrentBikeId())
        // The stored value itself is gone, not just hidden.
        assertNull(SettingsRepository(dataStore).currentBikeId.first())

        bikeDao.bikesFlow.value = listOf(BikeEntity(id = 3L, name = "MT-07"))
        repository.setCurrentBikeId(3L)
        assertFalse(repository.clearStaleCurrentBikeId())
        assertEquals(3L, repository.currentBikeId.first())
    }

    @Test
    fun settingsFlows_ioErrorOnRead_fallBackToDefaults() = runTest(testDispatcher) {
        val repository = SettingsRepository(IoFailingDataStore())

        assertEquals(TrackingMode.HIGH_ACCURACY, repository.trackingMode.first())
        assertTrue(repository.useMetricUnits.first())
        assertNull(repository.currentBikeId.first())
    }

    @Test
    fun corruptSettingsFile_isReplacedWithDefaults() = runTest(testDispatcher) {
        val file = File(tempFolder.root, "corrupt.preferences_pb")
        file.writeBytes(byteArrayOf(0x7F, 0x00, 0x13, 0x37, 0x42, 0x01, 0x02))
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = settingsCorruptionHandler(),
            scope = testScope,
            produceFile = { file }
        )
        val repository = SettingsRepository(dataStore)

        assertTrue(repository.useMetricUnits.first())
        repository.setUseMetricUnits(false)
        assertFalse(repository.useMetricUnits.first())
    }

    @Test
    fun backupRules_excludeDataStoreFromCloudBackup() {
        val xmlDir = listOf(File("src/main/res/xml"), File("app/src/main/res/xml")).first { it.isDirectory }
        val fullBackup = File(xmlDir, "backup_rules.xml").readText()
        val extraction = File(xmlDir, "data_extraction_rules.xml").readText()
        val cloudSection = extraction.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")

        val exclusion = Regex("""<exclude\s+domain="file"\s+path="datastore/"\s*/>""")
        assertTrue("backup_rules.xml must exclude datastore/", exclusion.containsMatchIn(fullBackup))
        assertTrue("cloud-backup must exclude datastore/", exclusion.containsMatchIn(cloudSection))
    }

    private class IoFailingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("disk read failed") }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("disk write failed")
    }

    private class FakeBikeDao : BikeDao {
        val bikesFlow = MutableStateFlow<List<BikeEntity>>(emptyList())
        override suspend fun insert(bike: BikeEntity): Long { bikesFlow.value = bikesFlow.value + bike; return bike.id }
        override suspend fun update(bike: BikeEntity) {}
        override suspend fun delete(bike: BikeEntity) { bikesFlow.value = bikesFlow.value - bike }
        override fun getAllBikes(): Flow<List<BikeEntity>> = bikesFlow
        override fun getActiveBikes(): Flow<List<BikeEntity>> = bikesFlow.map { list -> list.filter { !it.isArchived } }
        override suspend fun getActiveBikesOnce(): List<BikeEntity> = bikesFlow.value.filter { !it.isArchived }
        override fun getArchivedBikes(): Flow<List<BikeEntity>> = bikesFlow.map { list -> list.filter { it.isArchived } }
        override suspend fun getBikeById(bikeId: Long): BikeEntity? = bikesFlow.value.find { it.id == bikeId }
        override suspend fun getActiveBikeCount(): Int = bikesFlow.value.count { !it.isArchived }
        override suspend fun getRideCountForBike(bikeId: Long): Int = 0
        override suspend fun setArchived(bikeId: Long, isArchived: Boolean) {}
        override suspend fun updateOdometerOffset(bikeId: Long, offsetKm: Double) {}
        override suspend fun updateMileageReset(bikeId: Long, resetOdoKm: Double?, resetEpochMs: Long?) {}
        override suspend fun getAllBikesOnce(): List<BikeEntity> = bikesFlow.value
        override suspend fun insertAll(bikes: List<BikeEntity>) { bikesFlow.value = bikesFlow.value + bikes }
        override suspend fun deleteAllBikes() { bikesFlow.value = emptyList() }
    }
}
