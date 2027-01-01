package com.abrar.motolog.data.io

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.DocumentDao
import com.abrar.motolog.data.local.dao.FuelLogDao
import com.abrar.motolog.data.local.dao.MaintenanceDao
import com.abrar.motolog.data.local.dao.MileageCycleDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.dao.RideQueryDao
import com.abrar.motolog.data.local.dao.RestoreJournalDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.DocumentEntity
import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.data.local.entity.MileageCycleEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.local.entity.RestoreJournalEntity
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.FuelUnit
import com.abrar.motolog.shared.domain.model.SpeedAlertStyle
import com.abrar.motolog.shared.domain.model.TrackingMode
import com.abrar.motolog.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var bikeDao: FakeBikeDao
    private lateinit var rideDao: FakeRideDao
    private lateinit var ridePointDao: FakeRidePointDao
    private lateinit var maintenanceDao: FakeMaintenanceDao
    private lateinit var fuelLogDao: FakeFuelLogDao
    private lateinit var mileageCycleDao: FakeMileageCycleDao
    private lateinit var restoreJournalDao: FakeRestoreJournalDao
    private lateinit var documentDao: FakeDocumentDao
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setUp() {
        bikeDao = FakeBikeDao()
        rideDao = FakeRideDao()
        ridePointDao = FakeRidePointDao()
        maintenanceDao = FakeMaintenanceDao()
        fuelLogDao = FakeFuelLogDao()
        mileageCycleDao = FakeMileageCycleDao()
        restoreJournalDao = FakeRestoreJournalDao()
        documentDao = FakeDocumentDao()

        val testDataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_backup_settings.preferences_pb") }
        )
        settingsRepository = SettingsRepository(testDataStore)

        backupManager = BackupManager(
            bikeDao = bikeDao,
            rideDao = rideDao,
            ridePointDao = ridePointDao,
            maintenanceDao = maintenanceDao,
            fuelLogDao = fuelLogDao,
            mileageCycleDao = mileageCycleDao,
            settingsRepository = settingsRepository,
            database = null,
            restoreJournalDao = restoreJournalDao,
            documentDao = documentDao
        )
    }

    @Test
    fun backupAndRestore_roundTripsDocuments() = runTest(testDispatcher) {
        bikeDao.insertAll(listOf(BikeEntity(id = 1L, name = "Pulsar")))
        val docs = listOf(
            DocumentEntity(id = 1L, type = "LICENCE", number = "TN01 20200001234", expiryDateEpochDay = 21000L),
            DocumentEntity(
                id = 2L, type = "INSURANCE", bikeId = 1L, provider = "Acme General",
                expiryDateEpochDay = 20500L, attachmentPaths = "a.jpg\nb.pdf", lastReminderStage = 2
            )
        )
        documentDao.insertAll(docs)

        val out = ByteArrayOutputStream()
        backupManager.createBackup(out)
        assertEquals(2, backupManager.inspectBackup(ByteArrayInputStream(out.toByteArray())).documentCount)

        documentDao.deleteAll()
        bikeDao.deleteAllBikes()
        val manifest = backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))

        assertEquals(2, manifest.documentCount)
        assertEquals(docs, documentDao.getAllOnce())
        assertEquals(listOf("a.jpg", "b.pdf"), documentDao.getAllOnce()[1].attachments)
    }

    @Test
    fun restoreBackup_documentWithUnknownBike_isRejected() = runTest(testDispatcher) {
        bikeDao.insertAll(listOf(BikeEntity(id = 1L, name = "Pulsar")))
        documentDao.insertAll(listOf(DocumentEntity(id = 1L, type = "PUC", bikeId = 99L)))
        val out = ByteArrayOutputStream()
        backupManager.createBackup(out)
        documentDao.deleteAll()

        val ex = assertThrows(IllegalArgumentException::class.java) {
            runTest(testDispatcher) {
                backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
            }
        }
        assertTrue(ex.message?.contains("non-existent bike ID 99") == true)
        assertEquals(0, documentDao.getAllOnce().size)
    }

    @Test
    fun backupAndRestore_keepsSpotsAndPhotoEntries() = runTest(testDispatcher) {
        val spotDao = com.abrar.motolog.fake.FakeRideSpotDao()
        val manager = BackupManager(
            bikeDao = bikeDao,
            rideDao = rideDao,
            ridePointDao = ridePointDao,
            maintenanceDao = maintenanceDao,
            fuelLogDao = fuelLogDao,
            mileageCycleDao = mileageCycleDao,
            settingsRepository = settingsRepository,
            database = null,
            restoreJournalDao = restoreJournalDao,
            rideSpotDao = spotDao
        )
        rideDao.insertAll(listOf(RideEntity(id = 10L, startTime = 1700000000000L, status = RideStatus.COMPLETED)))
        spotDao.insertAll(
            listOf(
                com.abrar.motolog.data.local.entity.RideSpotEntity(
                    id = 1L, rideId = 10L, latitude = 12.9, longitude = 77.5,
                    timestampMs = 1700000100000L, note = "Tea stop", createdAt = 1L
                ),
                com.abrar.motolog.data.local.entity.RideSpotEntity(
                    id = 2L, rideId = 10L, latitude = null, longitude = null,
                    timestampMs = 1700000200000L, photoPath = "a.jpg", createdAt = 2L
                )
            )
        )

        val out = ByteArrayOutputStream()
        manager.createBackup(out)
        assertEquals(2, manager.inspectBackup(ByteArrayInputStream(out.toByteArray())).spotCount)

        spotDao.clearAll()
        rideDao.deleteAllRides()
        manager.restoreBackup(ByteArrayInputStream(out.toByteArray()))

        val restored = spotDao.getAllOnce()
        assertEquals(2, restored.size)
        assertEquals("Tea stop", restored[0].note)
        assertEquals("a.jpg", restored[1].photoPath)
        assertEquals(null, restored[1].latitude)
    }

    @Test
    fun createBackupAndInspect_returnsCorrectManifestAndSummary() = runTest(testDispatcher) {
        val bikes = listOf(BikeEntity(id = 1L, name = "Ninja 400", makeModel = "Kawasaki"))
        val rides = listOf(
            RideEntity(
                id = 10L,
                startTime = 1700000000000L,
                endTime = 1700003600000L,
                distanceMeters = 50000.0,
                elapsedTimeMs = 3600000L,
                movingTimeMs = 3000000L,
                avgMovingSpeedMs = 16.6,
                overallAvgSpeedMs = 13.8,
                maxSpeedMs = 25.0,
                name = "Weekend Loop",
                status = RideStatus.COMPLETED
            )
        )
        val points = listOf(
            RidePointEntity(1L, 10L, 1700000000000L, 12.9716, 77.5946, 20.0, 4f, 900.0, false, false)
        )

        bikeDao.insertAll(bikes)
        rideDao.insertAll(rides)
        ridePointDao.insertAll(points)

        settingsRepository.setUseMetricUnits(false)
        settingsRepository.setCurrencySymbol("€")
        settingsRepository.setSpeedAlertThresholdKmh(120.0)

        val out = ByteArrayOutputStream()
        backupManager.createBackup(out)

        val bytes = out.toByteArray()
        assertTrue(bytes.isNotEmpty())

        val inspectedManifest = backupManager.inspectBackup(ByteArrayInputStream(bytes))
        assertEquals(BackupManager.CURRENT_FORMAT_VERSION, inspectedManifest.formatVersion)
        assertEquals(1, inspectedManifest.bikeCount)
        assertEquals(1, inspectedManifest.rideCount)
        assertEquals(1, inspectedManifest.pointCount)
    }

    @Test
    fun restoreBackup_restoresAllEntitiesAndSettings() = runTest(testDispatcher) {
        val bikes = listOf(BikeEntity(id = 1L, name = "Ninja 400", makeModel = "Kawasaki"))
        val rides = listOf(
            RideEntity(
                id = 10L,
                startTime = 1700000000000L,
                endTime = 1700003600000L,
                distanceMeters = 50000.0,
                elapsedTimeMs = 3600000L,
                movingTimeMs = 3000000L,
                name = "Weekend Loop",
                status = RideStatus.COMPLETED
            )
        )
        val points = listOf(
            RidePointEntity(1L, 10L, 1700000000000L, 12.9716, 77.5946, 20.0, 4f, 900.0, false, false)
        )
        val maintenance = listOf(
            MaintenanceItemEntity(id = 1L, bikeId = 1L, name = "Oil Change", intervalKm = 5000.0)
        )
        val fuel = listOf(
            FuelLogEntity(id = 1L, bikeId = 1L, timestampEpochMs = 1700000000000L, odometerKm = 1500.0, litres = 10.0, totalCost = 20.0, isFullTank = true)
        )

        bikeDao.insertAll(bikes)
        rideDao.insertAll(rides)
        ridePointDao.insertAll(points)
        maintenanceDao.insertAll(maintenance)
        fuelLogDao.insertAll(fuel)

        settingsRepository.setUseMetricUnits(false)
        settingsRepository.setCurrencySymbol("£")
        settingsRepository.setTrackingMode(TrackingMode.BATTERY_SAVER)
        settingsRepository.setThemeMode(ThemeMode.AI_KINCHA)
        settingsRepository.setGpxPrivacyZoneEnabled(true)
        settingsRepository.setGpxPrivacyRadiusMeters(1000)

        val out = ByteArrayOutputStream()
        backupManager.createBackup(out)

        // Wipe all DAOs and reset settings
        bikeDao.deleteAllBikes()
        rideDao.deleteAllRides()
        ridePointDao.deleteAllPoints()
        maintenanceDao.deleteAllMaintenance()
        fuelLogDao.deleteAllFuelLogs()
        settingsRepository.setUseMetricUnits(true)
        settingsRepository.setCurrencySymbol("$")
        settingsRepository.setGpxPrivacyZoneEnabled(false)
        settingsRepository.setGpxPrivacyRadiusMeters(200)

        assertEquals(0, bikeDao.getAllBikesOnce().size)
        assertEquals(0, rideDao.getAllRidesOnce().size)

        // Restore
        val restoredManifest = backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, restoredManifest.bikeCount)
        assertEquals(1, restoredManifest.rideCount)

        // Verify DAOs have restored data
        assertEquals(1, bikeDao.getAllBikesOnce().size)
        assertEquals("Ninja 400", bikeDao.getAllBikesOnce()[0].name)
        assertEquals(1, rideDao.getAllRidesOnce().size)
        assertEquals("Weekend Loop", rideDao.getAllRidesOnce()[0].name)
        assertEquals(1, ridePointDao.getAllPointsOnce().size)
        assertEquals(1, maintenanceDao.getAllItemsOnce().size)
        assertEquals(1, fuelLogDao.getAllLogsOnce().size)

        // Verify settings restored
        assertEquals(false, settingsRepository.useMetricUnits.first())
        assertEquals("£", settingsRepository.currencySymbol.first())
        assertEquals(TrackingMode.BATTERY_SAVER, settingsRepository.trackingMode.first())
        assertEquals(ThemeMode.AI_KINCHA, settingsRepository.themeMode.first())
        assertEquals(true, settingsRepository.gpxPrivacyZoneEnabled.first())
        assertEquals(1000, settingsRepository.gpxPrivacyRadiusMeters.first())
    }

    @Test
    fun inspectFutureVersion_isRejectedGracefully() = runTest(testDispatcher) {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            val futureManifestJson = """
                {
                    "formatVersion": 999,
                    "appVersion": "99.0",
                    "createdAtEpochMs": 1700000000000,
                    "bikeCount": 0,
                    "rideCount": 0,
                    "pointCount": 0,
                    "maintenanceCount": 0,
                    "fuelLogCount": 0
                }
            """.trimIndent()
            zip.write(futureManifestJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        var thrown = false
        try {
            backupManager.inspectBackup(ByteArrayInputStream(out.toByteArray()))
        } catch (e: IllegalArgumentException) {
            thrown = true
            assertTrue(e.message?.contains("newer version") == true)
        }
        assertTrue(thrown)
    }

    @Test
    fun inspectCorruptedFile_throwsError() = runTest(testDispatcher) {
        val corruptedBytes = "This is not a zip file".toByteArray(Charsets.UTF_8)
        var thrown = false
        try {
            backupManager.inspectBackup(ByteArrayInputStream(corruptedBytes))
        } catch (e: Exception) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun restoreActiveRide_throwsIllegalStateException() = runTest(testDispatcher) {
        rideDao.insert(
            RideEntity(
                id = 1L,
                startTime = 1000L,
                status = RideStatus.ACTIVE
            )
        )

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            val manifestJson = """
                {
                    "formatVersion": 1,
                    "appVersion": "1.0.0",
                    "createdAtEpochMs": 1700000000000,
                    "bikeCount": 0,
                    "rideCount": 0,
                    "pointCount": 0,
                    "maintenanceCount": 0,
                    "fuelLogCount": 0
                }
            """.trimIndent()
            zip.write(manifestJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        var thrown = false
        try {
            backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
        } catch (e: IllegalStateException) {
            thrown = true
            assertTrue(e.message?.contains("active") == true)
        }
        assertTrue(thrown)
    }

    @Test
    fun invalidRestoreSettings_leaveExistingDatabaseAndJournalUntouched() = runTest(testDispatcher) {
        val existingBike = BikeEntity(id = 7L, name = "Existing", makeModel = "Test")
        bikeDao.insert(existingBike)

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("settings.json"))
            zip.write("""{"fuelUnit":"INVALID"}""".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("bikes.json"))
            zip.write("""[{"id":1,"name":"Replacement","makeModel":"Test"}]""".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                """{"formatVersion":1,"appVersion":"1.0.0","createdAtEpochMs":1,"bikeCount":1,"rideCount":0,"pointCount":0,"maintenanceCount":0,"fuelLogCount":0}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        assertThrows(IllegalArgumentException::class.java) {
            runTest(testDispatcher) {
                backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
            }
        }

        assertEquals(listOf(existingBike), bikeDao.getAllBikesOnce())
        assertEquals(null, restoreJournalDao.get())
    }

    @Test
    fun recoverPendingRestore_appliesSettingsAndClearsJournal() = runTest(testDispatcher) {
        restoreJournalDao.insert(
            RestoreJournalEntity(
                settingsJson = """{"useMetricUnits":false,"currencySymbol":"£","trackingMode":"BATTERY_SAVER","themeMode":"RACING_TFT"}"""
            )
        )

        backupManager.recoverPendingRestore()

        assertEquals(false, settingsRepository.useMetricUnits.first())
        assertEquals("£", settingsRepository.currencySymbol.first())
        assertEquals(TrackingMode.BATTERY_SAVER, settingsRepository.trackingMode.first())
        assertEquals(ThemeMode.SUMI_SHU, settingsRepository.themeMode.first())
        assertEquals(null, restoreJournalDao.get())
    }

    @Test
    fun restoreDataStoreFailure_keepsJournalForRetry() = runTest(testDispatcher) {
        bikeDao.insert(BikeEntity(id = 1L, name = "Before", makeModel = "Test"))
        val source = ByteArrayOutputStream()
        backupManager.createBackup(source)

        val failingSettings = SettingsRepository(FailingDataStore())
        val failingManager = BackupManager(
            bikeDao = bikeDao,
            rideDao = rideDao,
            ridePointDao = ridePointDao,
            maintenanceDao = maintenanceDao,
            fuelLogDao = fuelLogDao,
            mileageCycleDao = mileageCycleDao,
            settingsRepository = failingSettings,
            database = null,
            restoreJournalDao = restoreJournalDao
        )

        assertThrows(IllegalStateException::class.java) {
            runTest(testDispatcher) {
                failingManager.restoreBackup(ByteArrayInputStream(source.toByteArray()))
            }
        }
        assertNotNull(restoreJournalDao.get())

        val retryStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("restore_retry.preferences_pb") }
        )
        val retryManager = BackupManager(
            bikeDao = bikeDao,
            rideDao = rideDao,
            ridePointDao = ridePointDao,
            maintenanceDao = maintenanceDao,
            fuelLogDao = fuelLogDao,
            mileageCycleDao = mileageCycleDao,
            settingsRepository = SettingsRepository(retryStore),
            database = null,
            restoreJournalDao = restoreJournalDao
        )
        retryManager.recoverPendingRestore()

        assertEquals(null, restoreJournalDao.get())
    }

    @Test
    fun restoreBackup_missingChecksumEntry_isRejected() = runTest(testDispatcher) {
        bikeDao.insert(BikeEntity(id = 1L, name = "SV650", makeModel = "Suzuki"))
        rideDao.insert(
            RideEntity(
                id = 1L,
                startTime = 1700000000000L,
                endTime = 1700001000000L,
                status = RideStatus.COMPLETED
            )
        )
        val source = ByteArrayOutputStream()
        backupManager.createBackup(source)

        val tampered = ByteArrayOutputStream()
        ZipInputStream(ByteArrayInputStream(source.toByteArray())).use { zipIn ->
            ZipOutputStream(tampered).use { zipOut ->
                var entry = zipIn.nextEntry
                while (entry != null) {
                    if (entry.name != "rides.json") {
                        zipOut.putNextEntry(ZipEntry(entry.name))
                        zipIn.copyTo(zipOut)
                        zipOut.closeEntry()
                    }
                    entry = zipIn.nextEntry
                }
            }
        }

        val ex = assertThrows(IllegalArgumentException::class.java) {
            runTest(testDispatcher) {
                backupManager.restoreBackup(ByteArrayInputStream(tampered.toByteArray()))
            }
        }
        assertTrue(ex.message?.contains("Integrity check failed") == true)
    }

    @Test
    fun restoreBackup_countMismatch_isRejected() = runTest(testDispatcher) {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("bikes.json"))
            zip.write("""[{"id":1,"name":"Bike 1","makeModel":"Yamaha"}]""".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                """{"formatVersion":1,"appVersion":"1.0.0","createdAtEpochMs":1,"bikeCount":2,"rideCount":0,"pointCount":0,"maintenanceCount":0,"fuelLogCount":0}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        assertThrows(IllegalArgumentException::class.java) {
            runTest(testDispatcher) {
                backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
            }
        }
    }

    @Test
    fun restoreBackup_activeRideInBackup_isRejected() = runTest(testDispatcher) {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("rides.json"))
            zip.write(
                """[{"id":5,"startTime":1700000000000,"status":"ACTIVE"}]""".toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                """{"formatVersion":1,"appVersion":"1.0.0","createdAtEpochMs":1,"bikeCount":0,"rideCount":1,"pointCount":0,"maintenanceCount":0,"fuelLogCount":0}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val ex = assertThrows(IllegalArgumentException::class.java) {
            runTest(testDispatcher) {
                backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
            }
        }
        assertTrue(ex.message?.contains("ACTIVE") == true)
    }

    @Test
    fun restoreBackup_legacyThemeAndNullColors_normalizesThemeAndResetsDefaults() = runTest(testDispatcher) {
        settingsRepository.setDashboardColors(
            textColor = 0xFF112233L,
            backgroundColor = 0xFF445566L,
            accentColor = 0xFF778899L,
            componentColor = 0xFFAABBCCL
        )

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("settings.json"))
            zip.write(
                """{"themeMode":"DARK","dashboardTextColor":null,"dashboardBgColor":null,"dashboardAccentColor":null,"dashboardComponentColor":null}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(
                """{"formatVersion":1,"appVersion":"1.0.0","createdAtEpochMs":1,"bikeCount":0,"rideCount":0,"pointCount":0,"maintenanceCount":0,"fuelLogCount":0}"""
                    .toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        backupManager.restoreBackup(ByteArrayInputStream(out.toByteArray()))

        val config = settingsRepository.dashboardThemeConfig.first()
        assertEquals(ThemeMode.SUMI_SHU, config.themeMode)
        assertEquals(SettingsRepository.DEFAULT_DASHBOARD_TEXT_COLOR, config.textColor)
        assertEquals(SettingsRepository.DEFAULT_DASHBOARD_BG_COLOR, config.backgroundColor)
        assertEquals(SettingsRepository.DEFAULT_DASHBOARD_ACCENT_COLOR, config.accentColor)
        assertEquals(SettingsRepository.DEFAULT_DASHBOARD_COMPONENT_COLOR, config.componentColor)
    }

    @Test
    fun createBackup_duringActiveRide_skipsActiveRideAndBackupRestores() = runTest(testDispatcher) {
        val queryDao = FakeRideQueryDao(ridePointDao)
        val manager = managerWithQueryDao(queryDao)
        rideDao.insertAll(
            listOf(
                RideEntity(id = 10L, startTime = 1_000L, endTime = 5_000L, status = RideStatus.COMPLETED),
                RideEntity(id = 11L, startTime = 9_000L, status = RideStatus.ACTIVE)
            )
        )
        ridePointDao.insertAll(
            listOf(
                point(id = 1L, rideId = 10L, t = 1_000L),
                point(id = 2L, rideId = 10L, t = 2_000L),
                point(id = 3L, rideId = 11L, t = 9_000L),
                point(id = 4L, rideId = 11L, t = 10_000L)
            )
        )

        val out = ByteArrayOutputStream()
        manager.createBackup(out)
        val manifest = manager.inspectBackup(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, manifest.rideCount)
        assertEquals(2, manifest.pointCount)

        // The ride finishes later; the backup must restore cleanly (no ACTIVE ride, counts match).
        rideDao.rides[11L] = rideDao.rides.getValue(11L).copy(status = RideStatus.COMPLETED)
        val restored = manager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, restored.rideCount)
        assertEquals(listOf(10L), rideDao.rides.keys.toList())
        assertEquals(listOf(1L, 2L), ridePointDao.points.map { it.id })
    }

    @Test
    fun createBackup_concurrentDeleteAndInsert_writesConsistentRestorableSnapshot() = runTest(testDispatcher) {
        val queryDao = FakeRideQueryDao(ridePointDao)
        val manager = managerWithQueryDao(queryDao)
        rideDao.insertAll(
            listOf(
                RideEntity(id = 10L, startTime = 1_000L, endTime = 2_000L, status = RideStatus.COMPLETED),
                RideEntity(id = 20L, startTime = 3_000L, endTime = 4_000L, status = RideStatus.COMPLETED)
            )
        )
        // 1,500 points for ride 10 (ids 1..1500), then 1,500 for ride 20 (ids 1501..3000).
        ridePointDao.insertAll((1..1_500).map { point(id = it.toLong(), rideId = 10L, t = it.toLong()) })
        ridePointDao.insertAll((1_501..3_000).map { point(id = it.toLong(), rideId = 20L, t = it.toLong()) })

        // After the first page is read, a pending delete of ride 10 commits and new points arrive.
        // With OFFSET paging this shifted the window and skipped ride 20's first 1,000 points.
        queryDao.afterFirstPage = {
            ridePointDao.points.removeAll { it.rideId == 10L }
            ridePointDao.points.add(point(id = 3_001L, rideId = 20L, t = 9_999L))
        }

        val out = ByteArrayOutputStream()
        manager.createBackup(out)
        val manifest = manager.inspectBackup(ByteArrayInputStream(out.toByteArray()))
        // 1,000 points of ride 10 written before the delete + all 1,500 of ride 20, nothing past maxId.
        assertEquals(2_500, manifest.pointCount)

        val restored = manager.restoreBackup(ByteArrayInputStream(out.toByteArray()))
        assertEquals(2_500, restored.pointCount)
        assertEquals(1_500, ridePointDao.points.count { it.rideId == 20L })
        assertTrue(ridePointDao.points.none { it.id == 3_001L })
    }

    private fun managerWithQueryDao(queryDao: FakeRideQueryDao) = BackupManager(
        bikeDao = bikeDao,
        rideDao = rideDao,
        ridePointDao = ridePointDao,
        maintenanceDao = maintenanceDao,
        fuelLogDao = fuelLogDao,
        mileageCycleDao = mileageCycleDao,
        settingsRepository = settingsRepository,
        database = null,
        restoreJournalDao = restoreJournalDao,
        rideQueryDao = queryDao
    )

    private fun point(id: Long, rideId: Long, t: Long) =
        RidePointEntity(id, rideId, t, 12.97, 77.59, 10.0, 5f, 900.0, false, false)

    private class FakeRideQueryDao(private val pointDao: FakeRidePointDao) : RideQueryDao {
        var afterFirstPage: (() -> Unit)? = null
        private var pagesServed = 0

        override fun observeFinishedRides(
            pattern: String?,
            defaultNameHours: List<Int>,
            bikeId: Long?,
            sort: String,
            limit: Int,
            offset: Int
        ): Flow<List<RideEntity>> = flowOf(emptyList())

        override fun observeFinishedRideIds(limit: Int): Flow<List<Long>> = flowOf(emptyList())

        override fun observeFinishedRideSummaries(): Flow<List<com.abrar.motolog.data.local.dao.RideSummaryRow>> =
            flowOf(emptyList())

        override suspend fun getMaxPointId(): Long? = pointDao.points.maxOfOrNull { it.id }

        override suspend fun getPointsAfterId(afterId: Long, maxId: Long, limit: Int): List<RidePointEntity> {
            val page = pointDao.points.filter { it.id > afterId && it.id <= maxId }.sortedBy { it.id }.take(limit)
            if (pagesServed++ == 0) afterFirstPage?.invoke()
            return page
        }
    }

    private class FailingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flowOf(androidx.datastore.preferences.core.emptyPreferences())

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences {
            throw IllegalStateException("simulated DataStore failure")
        }
    }

    private class FakeBikeDao : BikeDao {
        val bikes = mutableListOf<BikeEntity>()
        override suspend fun insert(bike: BikeEntity): Long { bikes.add(bike); return bike.id }
        override suspend fun update(bike: BikeEntity) {}
        override suspend fun delete(bike: BikeEntity) { bikes.remove(bike) }
        override fun getAllBikes(): Flow<List<BikeEntity>> = MutableStateFlow(bikes)
        override fun getActiveBikes(): Flow<List<BikeEntity>> = MutableStateFlow(bikes)
        override suspend fun getActiveBikesOnce(): List<BikeEntity> = bikes.toList()
        override fun getArchivedBikes(): Flow<List<BikeEntity>> = MutableStateFlow(emptyList())
        override suspend fun getBikeById(bikeId: Long): BikeEntity? = bikes.find { it.id == bikeId }
        override suspend fun getActiveBikeCount(): Int = bikes.size
        override suspend fun getRideCountForBike(bikeId: Long): Int = 0
        override suspend fun setArchived(bikeId: Long, isArchived: Boolean) {}
        override suspend fun updateOdometerOffset(bikeId: Long, offsetKm: Double) {}
        override suspend fun updateMileageReset(bikeId: Long, resetOdoKm: Double?, resetEpochMs: Long?) {
            val bike = bikes.find { it.id == bikeId } ?: return
            bikes.remove(bike)
            bikes.add(bike.copy(mileageResetOdometerKm = resetOdoKm, mileageResetEpochMs = resetEpochMs))
        }
        override suspend fun getAllBikesOnce(): List<BikeEntity> = bikes.toList()
        override suspend fun insertAll(bikesList: List<BikeEntity>) { bikes.addAll(bikesList) }
        override suspend fun deleteAllBikes() { bikes.clear() }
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
        override suspend fun updateRideName(rideId: Long, name: String) {}
        override suspend fun updateRideBike(rideId: Long, bikeId: Long?) {}
        override fun getTotalDistanceMetersForBike(bikeId: Long): Flow<Double?> = MutableStateFlow(0.0)
        override suspend fun getTotalDistanceMetersForBikeOnce(bikeId: Long): Double? = 0.0
        override suspend fun findDuplicateRide(minStartTime: Long, maxStartTime: Long, minDistance: Double, maxDistance: Double): RideEntity? = null
        override suspend fun getAllRidesOnce(): List<RideEntity> = rides.values.toList()
        override suspend fun insertAll(ridesList: List<RideEntity>) { ridesList.forEach { rides[it.id] = it } }
        override suspend fun deleteAllRides() { rides.clear() }
    }

    private class FakeRidePointDao : RidePointDao {
        val points = mutableListOf<RidePointEntity>()
        override suspend fun insertAll(pointsList: List<RidePointEntity>) { points.addAll(pointsList) }
        override suspend fun insert(point: RidePointEntity): Long { points.add(point); return point.id }
        override fun getPointsForRide(rideId: Long): Flow<List<RidePointEntity>> = MutableStateFlow(points.filter { it.rideId == rideId })
        override suspend fun getPointsForRideOnce(rideId: Long): List<RidePointEntity> = points.filter { it.rideId == rideId }
        override suspend fun getPointsForRidePaged(rideId: Long, limit: Int, offset: Int): List<RidePointEntity> =
            points.filter { it.rideId == rideId }.drop(offset).take(limit)
        override suspend fun getPointCount(rideId: Long): Int = points.count { it.rideId == rideId }
        override suspend fun deletePointsForRide(rideId: Long) { points.removeAll { it.rideId == rideId } }
        override suspend fun deletePointsAfter(rideId: Long, afterMs: Long) { points.removeAll { it.rideId == rideId && it.timestamp > afterMs } }
        override suspend fun getAllPointsOnce(): List<RidePointEntity> = points.toList()
        override suspend fun getTotalPointCount(): Int = points.size
        override suspend fun getPointsPaged(limit: Int, offset: Int): List<RidePointEntity> =
            points.drop(offset).take(limit)
        override suspend fun deleteAllPoints() { points.clear() }
    }

    private class FakeMaintenanceDao : MaintenanceDao {
        val items = mutableListOf<MaintenanceItemEntity>()
        override suspend fun insert(item: MaintenanceItemEntity): Long { items.add(item); return item.id }
        override suspend fun update(item: MaintenanceItemEntity) {}
        override suspend fun delete(item: MaintenanceItemEntity) { items.remove(item) }
        override fun getItemsForBike(bikeId: Long): Flow<List<MaintenanceItemEntity>> = MutableStateFlow(items.filter { it.bikeId == bikeId })
        override suspend fun getItemsForBikeOnce(bikeId: Long): List<MaintenanceItemEntity> = items.filter { it.bikeId == bikeId }
        override suspend fun getAllItemsOnce(): List<MaintenanceItemEntity> = items.toList()
        override suspend fun getItemById(id: Long): MaintenanceItemEntity? = items.find { it.id == id }
        override suspend fun markDone(id: Long, odometerKm: Double, dateEpochMs: Long) {}
        override suspend fun updateLastNotified(id: Long, notifiedEpochMs: Long) {}
        override suspend fun insertAll(itemsList: List<MaintenanceItemEntity>) { items.addAll(itemsList) }
        override suspend fun deleteAllMaintenance() { items.clear() }
    }

    private class FakeFuelLogDao : FuelLogDao {
        val logs = mutableListOf<FuelLogEntity>()
        override suspend fun insert(log: FuelLogEntity): Long { logs.add(log); return log.id }
        override suspend fun update(log: FuelLogEntity) {}
        override suspend fun delete(log: FuelLogEntity) { logs.remove(log) }
        override fun getLogsForBike(bikeId: Long): Flow<List<FuelLogEntity>> = MutableStateFlow(logs.filter { it.bikeId == bikeId })
        override fun getRecentLogsForBike(bikeId: Long, limit: Int): Flow<List<FuelLogEntity>> =
            MutableStateFlow(logs.filter { it.bikeId == bikeId }.take(limit))
        override fun getLogCountForBike(bikeId: Long): Flow<Int> =
            MutableStateFlow(logs.count { it.bikeId == bikeId })
        override fun getAllFuelLogsFlow(): Flow<List<FuelLogEntity>> = MutableStateFlow(logs.toList())
        override suspend fun getLogsForBikeAscending(bikeId: Long): List<FuelLogEntity> = logs.filter { it.bikeId == bikeId }
        override suspend fun getLogById(id: Long): FuelLogEntity? = logs.find { it.id == id }
        override suspend fun getLatestLogForBike(bikeId: Long): FuelLogEntity? = logs.lastOrNull { it.bikeId == bikeId }
        override fun observeLatestLogForBike(bikeId: Long): Flow<FuelLogEntity?> =
            MutableStateFlow(logs.filter { it.bikeId == bikeId }.maxByOrNull { it.odometerKm })
        override suspend fun getAllLogsOnce(): List<FuelLogEntity> = logs.toList()
        override suspend fun insertAll(logsList: List<FuelLogEntity>) { logs.addAll(logsList) }
        override suspend fun deleteAllFuelLogs() { logs.clear() }
        override suspend fun deleteLogsForBike(bikeId: Long) { logs.removeAll { it.bikeId == bikeId } }
    }

    private class FakeMileageCycleDao : MileageCycleDao {
        val cycles = mutableListOf<MileageCycleEntity>()
        override fun observeCyclesForBike(bikeId: Long): Flow<List<MileageCycleEntity>> =
            MutableStateFlow(cycles.filter { it.bikeId == bikeId })
        override suspend fun getCyclesForBike(bikeId: Long): List<MileageCycleEntity> =
            cycles.filter { it.bikeId == bikeId }
        override suspend fun insert(cycle: MileageCycleEntity): Long {
            cycles.add(cycle)
            return cycle.id
        }
        override suspend fun insertAll(cycles: List<MileageCycleEntity>) {
            this.cycles.addAll(cycles)
        }
        override suspend fun delete(cycle: MileageCycleEntity) {
            cycles.remove(cycle)
        }
        override suspend fun deleteCyclesForBike(bikeId: Long) {
            cycles.removeAll { it.bikeId == bikeId }
        }
        override suspend fun deleteAll() {
            cycles.clear()
        }
        override suspend fun getAllOnce(): List<MileageCycleEntity> = cycles.toList()
    }

    private class FakeDocumentDao : DocumentDao {
        val docs = mutableListOf<DocumentEntity>()
        override suspend fun insert(document: DocumentEntity): Long { docs.add(document); return document.id }
        override suspend fun update(document: DocumentEntity) {
            docs.replaceAll { if (it.id == document.id) document else it }
        }
        override suspend fun delete(document: DocumentEntity) { docs.removeAll { it.id == document.id } }
        override fun observeAll(): Flow<List<DocumentEntity>> = MutableStateFlow(docs.toList())
        override fun observeForBike(bikeId: Long): Flow<List<DocumentEntity>> =
            MutableStateFlow(docs.filter { it.bikeId == bikeId })
        override fun observeById(id: Long): Flow<DocumentEntity?> = MutableStateFlow(docs.find { it.id == id })
        override suspend fun getById(id: Long): DocumentEntity? = docs.find { it.id == id }
        override suspend fun getAllOnce(): List<DocumentEntity> = docs.toList()
        override suspend fun getWithExpiryOnce(): List<DocumentEntity> = docs.filter { it.expiryDateEpochDay != null }
        override suspend fun updateReminderStage(id: Long, stage: Int) {
            docs.replaceAll { if (it.id == id) it.copy(lastReminderStage = stage) else it }
        }
        override suspend fun insertAll(documents: List<DocumentEntity>) { docs.addAll(documents) }
        override suspend fun deleteAll() { docs.clear() }
    }

    private class FakeRestoreJournalDao : RestoreJournalDao {
        private var journal: RestoreJournalEntity? = null
        override suspend fun insert(journal: RestoreJournalEntity) {
            this.journal = journal
        }
        override suspend fun get(): RestoreJournalEntity? = journal
        override suspend fun delete() {
            journal = null
        }
    }
}
