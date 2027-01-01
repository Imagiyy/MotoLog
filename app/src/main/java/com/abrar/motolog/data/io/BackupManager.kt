package com.abrar.motolog.data.io

import android.util.Log
import androidx.room.withTransaction
import com.abrar.motolog.data.local.MotoLogDatabase
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.FuelLogDao
import com.abrar.motolog.data.local.dao.MaintenanceDao
import com.abrar.motolog.data.local.dao.DocumentDao
import com.abrar.motolog.data.local.dao.MileageCycleDao
import com.abrar.motolog.data.local.dao.NavigationSessionDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.dao.RideQueryDao
import com.abrar.motolog.data.local.dao.RestoreJournalDao
import com.abrar.motolog.data.local.dao.SavedDestinationDao
import com.abrar.motolog.data.local.dao.RideSpotDao
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.data.local.entity.DocumentEntity
import com.abrar.motolog.data.local.entity.MileageCycleEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.entity.RideStatus
import com.abrar.motolog.data.local.entity.RestoreJournalEntity
import com.abrar.motolog.data.local.entity.SavedDestinationEntity
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.model.FuelUnit
import com.abrar.motolog.shared.domain.model.SpeedAlertStyle
import com.abrar.motolog.shared.domain.model.TrackingMode
import com.abrar.motolog.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupManifest(
    val formatVersion: Int,
    val appVersion: String,
    val createdAtEpochMs: Long,
    val bikeCount: Int,
    val rideCount: Int,
    val pointCount: Int,
    val maintenanceCount: Int,
    val fuelLogCount: Int,
    val mileageCycleCount: Int = 0,
    val savedDestinationCount: Int = 0,
    val documentCount: Int = 0,
    val spotCount: Int = 0,
    val checksums: Map<String, String> = emptyMap()
)

@Serializable
data class BackupSettings(
    val useMetricUnits: Boolean = true,
    val fuelUnit: String = "KM_PER_LITER",
    val currencySymbol: String = "$",
    val trackingMode: String = "HIGH_ACCURACY",
    val speedAlertEnabled: Boolean = false,
    val speedAlertThresholdKmh: Double = 100.0,
    val speedAlertStyle: String = "ALL",
    val themeMode: String = "SUMI_SHU",
    val defaultMapTheme: String = "DARK",
    val autoPauseEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val currentBikeId: Long? = null,
    val voiceAnnouncementsEnabled: Boolean = false,
    val thermalEcoMode: Boolean = false,
    val dashboardTextColor: Long? = null,
    val dashboardBgColor: Long? = null,
    val dashboardAccentColor: Long? = null,
    val dashboardComponentColor: Long? = null,
    val gpxPrivacyZoneEnabled: Boolean = false,
    val gpxPrivacyRadiusMeters: Int = 500
)

/**
 * Manages full ZIP backup and atomic restore of MotoLog database tables and settings.
 */
@Singleton
class BackupManager @Inject constructor(
    private val bikeDao: BikeDao,
    private val rideDao: RideDao,
    private val ridePointDao: RidePointDao,
    private val maintenanceDao: MaintenanceDao,
    private val fuelLogDao: FuelLogDao,
    private val mileageCycleDao: MileageCycleDao,
    private val settingsRepository: SettingsRepository,
    private val database: MotoLogDatabase? = null,
    private val restoreJournalDao: RestoreJournalDao? = null,
    private val savedDestinationDao: SavedDestinationDao? = null,
    private val navigationSessionDao: NavigationSessionDao? = null,
    rideQueryDao: RideQueryDao? = null,
    private val documentDao: DocumentDao? = null,
    /**
     * Ride spots and photo entries. Only the rows are backed up: the photo files themselves
     * stay in app storage and are not in the backup, so a restore on another phone lists the
     * photos without their pictures.
     */
    private val rideSpotDao: RideSpotDao? = null
) {
    /** Keyset point paging for consistent snapshots; resolved from the database if not given. */
    private val rideQueryDao: RideQueryDao? = rideQueryDao ?: database?.rideQueryDao()

    companion object {
        const val CURRENT_FORMAT_VERSION: Int = 2
        const val APP_VERSION: String = "2.1.0"

        private const val MAX_MANIFEST_SIZE_BYTES: Long = 1L * 1024 * 1024
        private const val MAX_ENTRY_SIZE_BYTES: Long = 256L * 1024 * 1024
        private const val MAX_TOTAL_SIZE_BYTES: Long = 512L * 1024 * 1024
        private const val MAX_ENTRY_COUNT: Int = 20

        private val LEGACY_THEME_MODES = setOf(
            "RACING_TFT", "DARK", "LIGHT", "AMOLED", "SYSTEM", "RETRO", "NEON", "RALLY", "CAFE",
            "HIGH_CONTRAST", "RETRO_MECH", "NIGHT_AMOLED", "TFT"
        )

        private val KNOWN_ENTRIES = setOf(
            "manifest.json", "settings.json",
            "bikes.json", "rides.json", "points.json",
            "maintenance.json", "fuel.json", "mileage_cycles.json",
            "saved_destinations.json", "documents.json", "spots.json"
        )

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = false
        }
    }

    /**
     * Creates a ZIP backup containing all database tables and settings inside a snapshot transaction.
     */
    suspend fun createBackup(
        outputStream: OutputStream,
        onProgress: ((Float) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        data class Snapshot(
            val bikes: List<BikeEntity>,
            val rides: List<RideEntity>,
            val pointCount: Int,
            val maxPointId: Long?,
            val maintenance: List<MaintenanceItemEntity>,
            val fuel: List<FuelLogEntity>,
            val mileageCycles: List<MileageCycleEntity>,
            val savedDestinations: List<SavedDestinationEntity>,
            val documents: List<DocumentEntity>,
            val spots: List<RideSpotEntity>
        )

        val readSnapshot: suspend () -> Snapshot = {
            Snapshot(
                bikes = bikeDao.getAllBikesOnce(),
                // A ride still recording cannot be restored (restore rejects ACTIVE rides), so it
                // is left out of the backup together with its points.
                rides = rideDao.getAllRidesOnce().filter { it.status != RideStatus.ACTIVE },
                pointCount = ridePointDao.getTotalPointCount(),
                maxPointId = rideQueryDao?.getMaxPointId(),
                maintenance = maintenanceDao.getAllItemsOnce(),
                fuel = fuelLogDao.getAllLogsOnce(),
                mileageCycles = mileageCycleDao.getAllOnce(),
                savedDestinations = savedDestinationDao?.getAllDestinationsOnce() ?: emptyList(),
                // Document rows only: attached photos / PDFs in filesDir/documents/ are not
                // copied into the backup, so a restore on another phone keeps the details
                // but not the attachments.
                documents = documentDao?.getAllOnce() ?: emptyList(),
                spots = rideSpotDao?.getAllOnce().orEmpty()
            )
        }

        val snapshot = if (database != null) {
            database.withTransaction { readSnapshot() }
        } else {
            readSnapshot()
        }

        val settings = BackupSettings(
            useMetricUnits = settingsRepository.useMetricUnits.first(),
            fuelUnit = settingsRepository.fuelUnit.first().name,
            currencySymbol = settingsRepository.currencySymbol.first(),
            trackingMode = settingsRepository.trackingMode.first().name,
            speedAlertEnabled = settingsRepository.speedAlertEnabled.first(),
            speedAlertThresholdKmh = settingsRepository.speedAlertThresholdKmh.first(),
            speedAlertStyle = settingsRepository.speedAlertStyle.first().name,
            themeMode = settingsRepository.themeMode.first().name,
            defaultMapTheme = settingsRepository.defaultMapTheme.first().name,
            autoPauseEnabled = settingsRepository.autoPauseEnabled.first(),
            keepScreenOn = settingsRepository.keepScreenOn.first(),
            currentBikeId = settingsRepository.currentBikeId.first(),
            voiceAnnouncementsEnabled = settingsRepository.voiceAnnouncementsEnabled.first(),
            thermalEcoMode = settingsRepository.thermalEcoMode.first(),
            dashboardTextColor = settingsRepository.dashboardTextColor.first(),
            dashboardBgColor = settingsRepository.dashboardBgColor.first(),
            dashboardAccentColor = settingsRepository.dashboardAccentColor.first(),
            dashboardComponentColor = settingsRepository.dashboardComponentColor.first(),
            gpxPrivacyZoneEnabled = settingsRepository.gpxPrivacyZoneEnabled.first(),
            gpxPrivacyRadiusMeters = settingsRepository.gpxPrivacyRadiusMeters.first()
        )

        val settingsJson = json.encodeToString(settings)
        val bikesJson = json.encodeToString(snapshot.bikes)
        val ridesJson = json.encodeToString(snapshot.rides)
        val maintenanceJson = json.encodeToString(snapshot.maintenance)
        val fuelJson = json.encodeToString(snapshot.fuel)
        val cyclesJson = json.encodeToString(snapshot.mileageCycles)
        val savedDestinationsJson = json.encodeToString(snapshot.savedDestinations)
        val documentsJson = json.encodeToString(snapshot.documents)
        // Spots of a ride left out above (still recording) are left out too.
        val backedUpRideIds = snapshot.rides.mapTo(HashSet()) { it.id }
        val spots = snapshot.spots.filter { it.rideId == null || it.rideId in backedUpRideIds }
        val spotsJson = json.encodeToString(spots)

        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "settings.json", settingsJson)
            onProgress?.invoke(0.10f)

            writeZipEntry(zip, "bikes.json", bikesJson)
            onProgress?.invoke(0.20f)

            writeZipEntry(zip, "rides.json", ridesJson)
            onProgress?.invoke(0.35f)

            val pointsResult = writePointsStreaming(
                zip = zip,
                rideIds = snapshot.rides.mapTo(HashSet()) { it.id },
                expectedPoints = snapshot.pointCount,
                maxPointId = snapshot.maxPointId,
                onProgress = onProgress
            )
            val pointsChecksum = pointsResult.checksum

            writeZipEntry(zip, "maintenance.json", maintenanceJson)
            onProgress?.invoke(0.80f)

            writeZipEntry(zip, "fuel.json", fuelJson)
            onProgress?.invoke(0.85f)

            writeZipEntry(zip, "mileage_cycles.json", cyclesJson)
            onProgress?.invoke(0.90f)

            writeZipEntry(zip, "saved_destinations.json", savedDestinationsJson)
            writeZipEntry(zip, "documents.json", documentsJson)
            writeZipEntry(zip, "spots.json", spotsJson)
            onProgress?.invoke(0.95f)

            val checksums = mapOf(
                "settings.json" to sha256Hex(settingsJson.toByteArray(StandardCharsets.UTF_8)),
                "bikes.json" to sha256Hex(bikesJson.toByteArray(StandardCharsets.UTF_8)),
                "rides.json" to sha256Hex(ridesJson.toByteArray(StandardCharsets.UTF_8)),
                "points.json" to pointsChecksum,
                "maintenance.json" to sha256Hex(maintenanceJson.toByteArray(StandardCharsets.UTF_8)),
                "fuel.json" to sha256Hex(fuelJson.toByteArray(StandardCharsets.UTF_8)),
                "mileage_cycles.json" to sha256Hex(cyclesJson.toByteArray(StandardCharsets.UTF_8)),
                "saved_destinations.json" to sha256Hex(savedDestinationsJson.toByteArray(StandardCharsets.UTF_8)),
                "documents.json" to sha256Hex(documentsJson.toByteArray(StandardCharsets.UTF_8)),
                "spots.json" to sha256Hex(spotsJson.toByteArray(StandardCharsets.UTF_8))
            )

            val manifest = BackupManifest(
                formatVersion = CURRENT_FORMAT_VERSION,
                appVersion = APP_VERSION,
                createdAtEpochMs = System.currentTimeMillis(),
                bikeCount = snapshot.bikes.size,
                rideCount = snapshot.rides.size,
                // The number of points actually written, which restore checks against points.json.
                pointCount = pointsResult.pointCount,
                maintenanceCount = snapshot.maintenance.size,
                fuelLogCount = snapshot.fuel.size,
                mileageCycleCount = snapshot.mileageCycles.size,
                savedDestinationCount = snapshot.savedDestinations.size,
                documentCount = snapshot.documents.size,
                spotCount = spots.size,
                checksums = checksums
            )

            writeZipEntry(zip, "manifest.json", json.encodeToString(manifest))
            onProgress?.invoke(1.0f)
        }
    }

    private data class PointsWriteResult(val checksum: String, val pointCount: Int)

    /**
     * Streams points.json. Only points of rides in the snapshot are written, and the count
     * returned is what was actually emitted, so the manifest always matches the file even if a
     * ride is deleted or recorded while the backup runs.
     *
     * With [rideQueryDao] available, pages are read by id (keyset) up to [maxPointId] captured in
     * the snapshot transaction, so concurrent deletes or inserts cannot shift the window and
     * skip or duplicate points the way OFFSET paging could.
     */
    private suspend fun writePointsStreaming(
        zip: ZipOutputStream,
        rideIds: Set<Long>,
        expectedPoints: Int,
        maxPointId: Long?,
        onProgress: ((Float) -> Unit)?
    ): PointsWriteResult {
        val entry = java.util.zip.ZipEntry("points.json")
        zip.putNextEntry(entry)
        val digest = java.security.MessageDigest.getInstance("SHA-256")

        val countingStream = object : OutputStream() {
            override fun write(b: Int) {
                digest.update(b.toByte())
                zip.write(b)
            }
            override fun write(b: ByteArray, off: Int, len: Int) {
                digest.update(b, off, len)
                zip.write(b, off, len)
            }
            override fun flush() {
                zip.flush()
            }
            override fun close() {
                // Do not close zip
            }
        }
        val writer = OutputStreamWriter(countingStream, StandardCharsets.UTF_8)
        writer.write("[")
        val pageSize = 1000
        var written = 0
        var scanned = 0

        suspend fun emitPage(chunk: List<RidePointEntity>) {
            for (pt in chunk) {
                if (pt.rideId !in rideIds) continue
                if (written > 0) writer.write(",")
                writer.write(json.encodeToString(pt))
                written++
            }
            writer.flush()
            scanned += chunk.size
            if (expectedPoints > 0) {
                val progress = 0.35f + 0.40f * (scanned.toFloat() / expectedPoints.toFloat()).coerceAtMost(1f)
                onProgress?.invoke(progress)
            }
        }

        val queryDao = rideQueryDao
        if (queryDao != null) {
            if (maxPointId != null) {
                var afterId = 0L
                while (true) {
                    val chunk = queryDao.getPointsAfterId(afterId = afterId, maxId = maxPointId, limit = pageSize)
                    if (chunk.isEmpty()) break
                    emitPage(chunk)
                    afterId = chunk.last().id
                    if (chunk.size < pageSize) break
                }
            }
        } else {
            // Fallback without keyset support (test doubles): OFFSET paging, still filtered and
            // counted so the manifest matches what was written.
            var offset = 0
            while (offset < expectedPoints) {
                val chunk = ridePointDao.getPointsPaged(limit = pageSize, offset = offset)
                if (chunk.isEmpty()) break
                emitPage(chunk)
                offset += chunk.size
            }
        }
        writer.write("]")
        writer.flush()
        zip.closeEntry()
        return PointsWriteResult(
            checksum = digest.digest().joinToString("") { "%02x".format(it) },
            pointCount = written
        )
    }

    /**
     * Inspects a backup file and returns its manifest without modifying the database.
     * Fix #11: Uses bounded reads.
     */
    suspend fun inspectBackup(inputStream: InputStream): BackupManifest = withContext(Dispatchers.IO) {
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            var entryCount = 0
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ENTRY_COUNT) {
                    throw IllegalArgumentException("Backup contains too many entries (max $MAX_ENTRY_COUNT).")
                }
                if (entry.name == "manifest.json") {
                    val bytes = readBoundedEntry(zip, entry, MAX_MANIFEST_SIZE_BYTES)
                    val manifestStr = String(bytes, StandardCharsets.UTF_8)
                    val manifest = json.decodeFromString<BackupManifest>(manifestStr)
                    if (manifest.formatVersion > CURRENT_FORMAT_VERSION) {
                        throw IllegalArgumentException(
                            "Backup was created with a newer version of MotoLog (format v${manifest.formatVersion}). Please update the app first."
                        )
                    }
                    return@withContext manifest
                }
                entry = zip.nextEntry
            }
        }
        throw IllegalArgumentException("Invalid backup file: manifest.json is missing.")
    }

    /**
     * Atomically restores database and settings from a backup archive.
     * Validates all entries and streams points via temporary storage before modifying the database.
     */
    suspend fun restoreBackup(inputStream: InputStream): BackupManifest = withContext(Dispatchers.IO) {
        val activeRide = rideDao.findActiveRide()
        if (activeRide != null) {
            throw IllegalStateException("Cannot restore data while a ride is active or recording.")
        }

        var manifest: BackupManifest? = null
        var settings: BackupSettings? = null
        var bikes: List<BikeEntity>? = null
        var rides: List<RideEntity>? = null
        var maintenance: List<MaintenanceItemEntity>? = null
        var fuel: List<FuelLogEntity>? = null
        var mileageCycles: List<MileageCycleEntity>? = null
        var savedDestinations: List<SavedDestinationEntity>? = null
        var documents: List<DocumentEntity>? = null
        var spots: List<RideSpotEntity>? = null
        var totalBytesRead = 0L
        var entryCount = 0
        val seenEntries = mutableSetOf<String>()
        val entryChecksums = mutableMapOf<String, String>()
        var pointsTempFile: File? = null

        try {
            ZipInputStream(inputStream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ENTRY_COUNT) {
                        throw IllegalArgumentException("Backup contains too many entries (max $MAX_ENTRY_COUNT).")
                    }
                    if (entry.name in seenEntries) {
                        throw IllegalArgumentException("Duplicate entry '${entry.name}' in backup.")
                    }
                    seenEntries.add(entry.name)

                    if (entry.name !in KNOWN_ENTRIES) {
                        Log.w("BackupManager", "Unknown entry '${entry.name}' in backup, skipping")
                        entry = zip.nextEntry
                        continue
                    }

                    if (entry.name == "points.json") {
                        val tempFile = File.createTempFile("motolog_restore_pts_", ".json")
                        pointsTempFile = tempFile
                        val (bytesRead, shaHex) = copyBoundedEntryToFile(zip, entry, tempFile, MAX_ENTRY_SIZE_BYTES)
                        totalBytesRead += bytesRead
                        if (totalBytesRead > MAX_TOTAL_SIZE_BYTES) {
                            throw IllegalArgumentException(
                                "Backup total decompressed size exceeds maximum allowed (${MAX_TOTAL_SIZE_BYTES / (1024 * 1024)} MB). File may be corrupted."
                            )
                        }
                        entryChecksums[entry.name] = shaHex
                    } else {
                        val limit = if (entry.name == "manifest.json") MAX_MANIFEST_SIZE_BYTES else MAX_ENTRY_SIZE_BYTES
                        val rawBytes = readBoundedEntry(zip, entry, limit)
                        totalBytesRead += rawBytes.size
                        if (totalBytesRead > MAX_TOTAL_SIZE_BYTES) {
                            throw IllegalArgumentException(
                                "Backup total decompressed size exceeds maximum allowed (${MAX_TOTAL_SIZE_BYTES / (1024 * 1024)} MB). File may be corrupted."
                            )
                        }
                        entryChecksums[entry.name] = sha256Hex(rawBytes)

                        val content = String(rawBytes, StandardCharsets.UTF_8)
                        when (entry.name) {
                            "manifest.json" -> manifest = json.decodeFromString(content)
                            "settings.json" -> settings = json.decodeFromString(content)
                            "bikes.json" -> bikes = json.decodeFromString(content)
                            "rides.json" -> rides = json.decodeFromString(content)
                            "maintenance.json" -> maintenance = json.decodeFromString(content)
                            "fuel.json" -> fuel = json.decodeFromString(content)
                            "mileage_cycles.json" -> mileageCycles = json.decodeFromString(content)
                            "saved_destinations.json" -> savedDestinations = json.decodeFromString(content)
                            "documents.json" -> documents = json.decodeFromString(content)
                            "spots.json" -> spots = json.decodeFromString(content)
                        }
                    }
                    entry = zip.nextEntry
                }
            }

            val parsedManifest = manifest ?: throw IllegalArgumentException("Missing manifest.json in backup.")
            if (parsedManifest.formatVersion > CURRENT_FORMAT_VERSION) {
                throw IllegalArgumentException("Backup format v${parsedManifest.formatVersion} is newer than supported v$CURRENT_FORMAT_VERSION.")
            }

            val errors = mutableListOf<String>()
            if (parsedManifest.bikeCount < 0 || parsedManifest.rideCount < 0 || parsedManifest.pointCount < 0 ||
                parsedManifest.maintenanceCount < 0 || parsedManifest.fuelLogCount < 0 ||
                parsedManifest.mileageCycleCount < 0 || parsedManifest.savedDestinationCount < 0 ||
                parsedManifest.documentCount < 0 ||
                parsedManifest.spotCount < 0
            ) {
                errors.add("Manifest contains negative entity counts.")
            }

            if (parsedManifest.checksums.isNotEmpty()) {
                for ((entryName, expectedHash) in parsedManifest.checksums) {
                    val actualHash = entryChecksums[entryName]
                    if (actualHash == null) {
                        errors.add("Integrity check failed: '$entryName' is missing from backup.")
                    } else if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                        errors.add("Integrity check failed for '$entryName' (checksum mismatch).")
                    }
                }
                for (entryName in entryChecksums.keys) {
                    if (entryName != "manifest.json" && entryName !in parsedManifest.checksums) {
                        errors.add("Integrity check failed: '$entryName' has no manifest checksum.")
                    }
                }
            }

            val actualBikes = bikes ?: emptyList()
            val actualRides = rides ?: emptyList()
            val actualMaintenance = maintenance ?: emptyList()
            val actualFuel = fuel ?: emptyList()
            val actualMileageCycles = mileageCycles ?: emptyList()
            val actualSavedDestinations = savedDestinations ?: emptyList()
            val actualDocuments = documents ?: emptyList()
            val actualSpots = spots ?: emptyList()

            if (parsedManifest.bikeCount != actualBikes.size) {
                errors.add("Manifest declares ${parsedManifest.bikeCount} bikes but found ${actualBikes.size}.")
            }
            if (parsedManifest.rideCount != actualRides.size) {
                errors.add("Manifest declares ${parsedManifest.rideCount} rides but found ${actualRides.size}.")
            }
            if (parsedManifest.maintenanceCount != actualMaintenance.size) {
                errors.add("Manifest declares ${parsedManifest.maintenanceCount} maintenance items but found ${actualMaintenance.size}.")
            }
            if (parsedManifest.fuelLogCount != actualFuel.size) {
                errors.add("Manifest declares ${parsedManifest.fuelLogCount} fuel logs but found ${actualFuel.size}.")
            }
            if ("mileage_cycles.json" in seenEntries || parsedManifest.mileageCycleCount > 0) {
                if (parsedManifest.mileageCycleCount != actualMileageCycles.size) {
                    errors.add("Manifest declares ${parsedManifest.mileageCycleCount} mileage cycles but found ${actualMileageCycles.size}.")
                }
            }
            if ("saved_destinations.json" in seenEntries || parsedManifest.savedDestinationCount > 0) {
                if (parsedManifest.savedDestinationCount != actualSavedDestinations.size) {
                    errors.add("Manifest declares ${parsedManifest.savedDestinationCount} saved destinations but found ${actualSavedDestinations.size}.")
                }
            }

            if ("spots.json" in seenEntries || parsedManifest.spotCount > 0) {
                if (parsedManifest.spotCount != actualSpots.size) {
                    errors.add("Manifest declares ${parsedManifest.spotCount} spots but found ${actualSpots.size}.")
                }
            }

            validateUniqueIds(actualBikes.map { it.id }, "bikes", errors)
            validateUniqueIds(actualRides.map { it.id }, "rides", errors)
            validateUniqueIds(actualMaintenance.map { it.id }, "maintenance items", errors)
            validateUniqueIds(actualFuel.map { it.id }, "fuel logs", errors)
            if ("documents.json" in seenEntries || parsedManifest.documentCount > 0) {
                if (parsedManifest.documentCount != actualDocuments.size) {
                    errors.add("Manifest declares ${parsedManifest.documentCount} documents but found ${actualDocuments.size}.")
                }
            }

            validateUniqueIds(actualMileageCycles.map { it.id }, "mileage cycles", errors)
            validateUniqueIds(actualDocuments.map { it.id }, "documents", errors)
            if (actualSavedDestinations.distinctBy { it.id }.size != actualSavedDestinations.size) {
                errors.add("Backup contains duplicate IDs in saved destinations.")
            }

            for (bike in actualBikes) {
                if (!bike.initialOdometerKm.isFinite() || bike.initialOdometerKm < 0.0 ||
                    !bike.odometerOffsetKm.isFinite() ||
                    (bike.mileageResetOdometerKm != null && (!bike.mileageResetOdometerKm.isFinite() || bike.mileageResetOdometerKm < 0.0))
                ) {
                    errors.add("Bike '${bike.name}' has invalid odometer values.")
                    break
                }
            }

            val bikeIds = actualBikes.map { it.id }.toSet()
            for (ride in actualRides) {
                if (ride.status == RideStatus.ACTIVE) {
                    errors.add("Backup contains an ACTIVE ride (ID ${ride.id}).")
                    break
                }
                if (!ride.distanceMeters.isFinite() || ride.distanceMeters < 0.0 ||
                    ride.elapsedTimeMs < 0L || ride.movingTimeMs < 0L ||
                    !ride.avgMovingSpeedMs.isFinite() || ride.avgMovingSpeedMs < 0.0 ||
                    !ride.overallAvgSpeedMs.isFinite() || ride.overallAvgSpeedMs < 0.0 ||
                    !ride.maxSpeedMs.isFinite() || ride.maxSpeedMs < 0.0 ||
                    !ride.elevationGainMeters.isFinite() || !ride.elevationLossMeters.isFinite()
                ) {
                    errors.add("Ride '${ride.name.ifEmpty { ride.id.toString() }}' contains invalid metrics.")
                    break
                }
                if (ride.bikeId != null && ride.bikeId !in bikeIds) {
                    errors.add("Ride '${ride.name.ifEmpty { ride.id.toString() }}' references non-existent bike ID ${ride.bikeId}.")
                }
            }

            val rideIds = actualRides.map { it.id }.toSet()
            for (item in actualMaintenance) {
                if (item.bikeId !in bikeIds) {
                    errors.add("Maintenance item '${item.name}' references non-existent bike ID ${item.bikeId}.")
                }
                if ((item.intervalKm != null && (!item.intervalKm.isFinite() || item.intervalKm <= 0.0)) ||
                    (item.intervalDays != null && item.intervalDays <= 0) ||
                    !item.lastDoneOdometerKm.isFinite() || item.lastDoneOdometerKm < 0.0
                ) {
                    errors.add("Maintenance item '${item.name}' contains invalid intervals.")
                }
            }
            for (log in actualFuel) {
                if (log.bikeId !in bikeIds) {
                    errors.add("Fuel log references non-existent bike ID ${log.bikeId}.")
                    break
                }
                if (!log.odometerKm.isFinite() || log.odometerKm < 0.0 ||
                    !log.litres.isFinite() || log.litres <= 0.0 ||
                    !log.totalCost.isFinite() || log.totalCost < 0.0
                ) {
                    errors.add("Fuel log contains invalid numerical values.")
                    break
                }
            }
            for (cycle in actualMileageCycles) {
                if (cycle.bikeId !in bikeIds) {
                    errors.add("Mileage cycle references non-existent bike ID ${cycle.bikeId}.")
                    break
                }
                if (!cycle.startOdometerKm.isFinite() || cycle.startOdometerKm < 0.0 ||
                    !cycle.endOdometerKm.isFinite() || cycle.endOdometerKm < 0.0
                ) {
                    errors.add("Mileage cycle contains invalid odometer values.")
                    break
                }
            }
            for (dest in actualSavedDestinations) {
                if (!dest.latitude.isFinite() || dest.latitude !in -90.0..90.0 ||
                    !dest.longitude.isFinite() || dest.longitude !in -180.0..180.0
                ) {
                    errors.add("Saved destination '${dest.displayName}' has invalid coordinates.")
                    break
                }
            }

            for (doc in actualDocuments) {
                if (doc.bikeId != null && doc.bikeId !in bikeIds) {
                    errors.add("A document references non-existent bike ID ${doc.bikeId}.")
                    break
                }
            }
            validateUniqueIds(actualSpots.map { it.id }, "spots", errors)
            for (spot in actualSpots) {
                if (spot.rideId != null && spot.rideId !in rideIds) {
                    errors.add("Spot references non-existent ride ID ${spot.rideId}.")
                    break
                }
                val lat = spot.latitude
                val lon = spot.longitude
                if ((lat == null) != (lon == null) ||
                    (lat != null && (!lat.isFinite() || lat !in -90.0..90.0)) ||
                    (lon != null && (!lon.isFinite() || lon !in -180.0..180.0))
                ) {
                    errors.add("Spot has invalid coordinates.")
                    break
                }
            }

            var actualPointCount = 0
            val ptsFile = pointsTempFile
            if (ptsFile != null) {
                var reportedInvalidCoord = false
                var reportedMissingRide = false
                var reportedDuplicateId = false
                val seenPointIds = HashSet<Long>()

                forEachPointsBatch(ptsFile, batchSize = 500) { batch ->
                    for (point in batch) {
                        actualPointCount++
                        if (!reportedMissingRide && point.rideId !in rideIds) {
                            errors.add("Point references non-existent ride ID ${point.rideId}.")
                            reportedMissingRide = true
                        }
                        if (!reportedInvalidCoord && (
                            !point.latitude.isFinite() || point.latitude !in -90.0..90.0 ||
                            !point.longitude.isFinite() || point.longitude !in -180.0..180.0 ||
                            !point.speedMs.isFinite() || point.speedMs < 0.0 ||
                            !point.accuracyMeters.isFinite() || point.accuracyMeters < 0f ||
                            !point.altitudeMeters.isFinite()
                        )) {
                            errors.add("Backup contains points with invalid GPS coordinates or telemetry.")
                            reportedInvalidCoord = true
                        }
                        if (!reportedDuplicateId && point.id > 0L && !seenPointIds.add(point.id)) {
                            errors.add("Backup contains duplicate IDs in ride points.")
                            reportedDuplicateId = true
                        }
                    }
                }
            }

            if (parsedManifest.pointCount != actualPointCount) {
                errors.add("Manifest declares ${parsedManifest.pointCount} points but found $actualPointCount.")
            }

            if (errors.isNotEmpty()) {
                throw IllegalArgumentException(
                    "Backup validation failed:\n${errors.joinToString("\n• ", prefix = "• ")}"
                )
            }

            val validatedSettings = settings?.let { validateSettings(it) }
            val settingsJson = validatedSettings?.let { json.encodeToString(it.source) }

            val executeRestore: suspend () -> Unit = {
                if (settingsJson != null) {
                    restoreJournalDao?.insert(RestoreJournalEntity(settingsJson = settingsJson))
                }
                navigationSessionDao?.clearAll()
                savedDestinationDao?.clearAll()
                documentDao?.deleteAll()
                rideSpotDao?.clearAll()
                ridePointDao.deleteAllPoints()
                rideDao.deleteAllRides()
                maintenanceDao.deleteAllMaintenance()
                fuelLogDao.deleteAllFuelLogs()
                mileageCycleDao.deleteAll()
                bikeDao.deleteAllBikes()

                if (actualBikes.isNotEmpty()) bikeDao.insertAll(actualBikes)
                if (actualRides.isNotEmpty()) rideDao.insertAll(actualRides)
                if (ptsFile != null) {
                    forEachPointsBatch(ptsFile, batchSize = 500) { batch ->
                        if (batch.isNotEmpty()) ridePointDao.insertAll(batch)
                    }
                }
                if (actualMaintenance.isNotEmpty()) maintenanceDao.insertAll(actualMaintenance)
                if (actualFuel.isNotEmpty()) fuelLogDao.insertAll(actualFuel)
                if (actualMileageCycles.isNotEmpty()) mileageCycleDao.insertAll(actualMileageCycles)
                if (actualSavedDestinations.isNotEmpty()) savedDestinationDao?.insertAll(actualSavedDestinations)
                if (actualDocuments.isNotEmpty()) documentDao?.insertAll(actualDocuments)
                // Photo files are not in the backup; on the same phone the restored rows find
                // their pictures again, elsewhere they show as missing.
                if (actualSpots.isNotEmpty()) rideSpotDao?.insertAll(actualSpots)
            }

            if (database != null) {
                database.withTransaction { executeRestore() }
            } else {
                executeRestore()
            }

            validatedSettings?.let {
                applySettings(it.source, bikeIds)
                restoreJournalDao?.delete()
            }

            parsedManifest
        } finally {
            pointsTempFile?.delete()
        }
    }

    /**
     * Completes settings for a restore that committed before the process stopped.
     * Safe to call at every application startup; a successful completion removes
     * the journal, while any DataStore failure leaves it for a later retry.
     */
    suspend fun recoverPendingRestore() = withContext(Dispatchers.IO) {
        val journal = restoreJournalDao?.get() ?: return@withContext
        val pendingSettings = json.decodeFromString<BackupSettings>(journal.settingsJson)
        val bikeIds = bikeDao.getAllBikesOnce().map { it.id }.toSet()
        applySettings(pendingSettings, bikeIds)
        restoreJournalDao.delete()
    }

    private suspend fun applySettings(settings: BackupSettings, bikeIds: Set<Long>) {
        val validated = validateSettings(settings)
        settingsRepository.setUseMetricUnits(settings.useMetricUnits)
        settingsRepository.setFuelUnit(validated.fuelUnit)
        settingsRepository.setCurrencySymbol(settings.currencySymbol)
        settingsRepository.setTrackingMode(validated.trackingMode)
        settingsRepository.setSpeedAlertEnabled(settings.speedAlertEnabled)
        settingsRepository.setSpeedAlertThresholdKmh(settings.speedAlertThresholdKmh)
        settingsRepository.setSpeedAlertStyle(validated.speedAlertStyle)
        settingsRepository.setThemeMode(validated.themeMode)
        settingsRepository.setDefaultMapTheme(validated.defaultMapTheme)
        settingsRepository.setAutoPauseEnabled(settings.autoPauseEnabled)
        settingsRepository.setKeepScreenOn(settings.keepScreenOn)
        settingsRepository.setVoiceAnnouncementsEnabled(settings.voiceAnnouncementsEnabled)
        settingsRepository.setThermalEcoMode(settings.thermalEcoMode)
        settingsRepository.setDashboardColors(
            textColor = settings.dashboardTextColor ?: SettingsRepository.DEFAULT_DASHBOARD_TEXT_COLOR,
            backgroundColor = settings.dashboardBgColor ?: SettingsRepository.DEFAULT_DASHBOARD_BG_COLOR,
            accentColor = settings.dashboardAccentColor ?: SettingsRepository.DEFAULT_DASHBOARD_ACCENT_COLOR,
            componentColor = settings.dashboardComponentColor ?: SettingsRepository.DEFAULT_DASHBOARD_COMPONENT_COLOR
        )
        settingsRepository.setGpxPrivacyZoneEnabled(settings.gpxPrivacyZoneEnabled)
        settingsRepository.setGpxPrivacyRadiusMeters(settings.gpxPrivacyRadiusMeters)
        settingsRepository.setCurrentBikeId(settings.currentBikeId?.takeIf { it in bikeIds })
    }

    private data class ValidatedSettings(
        val source: BackupSettings,
        val fuelUnit: FuelUnit,
        val trackingMode: TrackingMode,
        val speedAlertStyle: SpeedAlertStyle,
        val themeMode: ThemeMode,
        val defaultMapTheme: com.abrar.motolog.shared.domain.model.MapThemePreference
    )

    private inline fun <reified T : Enum<T>> enumSettingOrError(value: String, label: String): T =
        try {
            enumValueOf<T>(value)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid $label '$value' in backup.")
        }

    private fun validateSettings(s: BackupSettings): ValidatedSettings {
        val fuelUnit = enumSettingOrError<FuelUnit>(s.fuelUnit, "fuel unit")
        val trackingMode = enumSettingOrError<TrackingMode>(s.trackingMode, "tracking mode")
        val speedAlertStyle = enumSettingOrError<SpeedAlertStyle>(s.speedAlertStyle, "speed alert style")
        val themeMode = when {
            ThemeMode.entries.any { it.name == s.themeMode } -> ThemeMode.valueOf(s.themeMode)
            s.themeMode in LEGACY_THEME_MODES -> ThemeMode.fromSerialized(s.themeMode)
            else -> throw IllegalArgumentException("Invalid theme mode '${s.themeMode}' in backup.")
        }
        val defaultMapTheme = enumSettingOrError<com.abrar.motolog.shared.domain.model.MapThemePreference>(
            s.defaultMapTheme,
            "map theme"
        )
        require(s.speedAlertThresholdKmh.isFinite() && s.speedAlertThresholdKmh >= 0.0) {
            "Invalid speed alert threshold '${s.speedAlertThresholdKmh}'."
        }
        return ValidatedSettings(s, fuelUnit, trackingMode, speedAlertStyle, themeMode, defaultMapTheme)
    }

    private fun validateUniqueIds(ids: List<Long>, tableName: String, errors: MutableList<String>) {
        val seen = HashSet<Long>(ids.size)
        for (id in ids) {
            if (id > 0L && !seen.add(id)) {
                errors.add("Backup contains duplicate IDs in $tableName.")
                return
            }
        }
    }

    private fun copyBoundedEntryToFile(
        zip: ZipInputStream,
        entry: ZipEntry,
        targetFile: File,
        maxSizeBytes: Long
    ): Pair<Long, String> {
        val declaredSize = entry.size
        if (declaredSize > maxSizeBytes) {
            throw IllegalArgumentException(
                "Backup entry '${entry.name}' declares size ${declaredSize / (1024 * 1024)} MB, exceeding limit."
            )
        }

        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var totalRead = 0L

        FileOutputStream(targetFile).use { out ->
            while (true) {
                val bytesRead = zip.read(buffer)
                if (bytesRead == -1) break
                totalRead += bytesRead
                if (totalRead > maxSizeBytes) {
                    throw IllegalArgumentException(
                        "Backup entry '${entry.name}' exceeds maximum allowed size (${maxSizeBytes / (1024 * 1024)} MB)."
                    )
                }
                digest.update(buffer, 0, bytesRead)
                out.write(buffer, 0, bytesRead)
            }
        }

        val hex = digest.digest().joinToString("") { String.format(Locale.US, "%02x", it) }
        return totalRead to hex
    }

    private suspend fun forEachPointsBatch(
        file: File,
        batchSize: Int = 500,
        onBatch: suspend (List<RidePointEntity>) -> Unit
    ) {
        BufferedReader(InputStreamReader(FileInputStream(file), StandardCharsets.UTF_8)).use { reader ->
            val first = readNonWhitespace(reader)
            if (first == -1) return
            if (first.toChar() != '[') {
                throw IllegalArgumentException("Malformed points.json: expected JSON array.")
            }

            val batchBuilder = StringBuilder(batchSize * 160)
            var countInBatch = 0

            while (true) {
                val next = readNonWhitespace(reader)
                if (next == -1) throw IllegalArgumentException("Malformed points.json: unexpected EOF.")
                val ch = next.toChar()
                if (ch == ']') break
                if (ch == ',') continue
                if (ch != '{') {
                    throw IllegalArgumentException("Malformed points.json: expected JSON object.")
                }

                if (countInBatch == 0) batchBuilder.append('[') else batchBuilder.append(',')
                batchBuilder.append('{')

                var depth = 1
                var inString = false
                var escaped = false
                while (depth > 0) {
                    val code = reader.read()
                    if (code == -1) throw IllegalArgumentException("Malformed points.json: unterminated object.")
                    val c = code.toChar()
                    batchBuilder.append(c)
                    if (inString) {
                        if (escaped) {
                            escaped = false
                        } else if (c == '\\') {
                            escaped = true
                        } else if (c == '"') {
                            inString = false
                        }
                    } else {
                        when (c) {
                            '"' -> inString = true
                            '{' -> depth++
                            '}' -> depth--
                        }
                    }
                }

                countInBatch++
                if (countInBatch >= batchSize) {
                    emitPointsBatch(batchBuilder, onBatch)
                    countInBatch = 0
                }
            }
            if (countInBatch > 0) {
                emitPointsBatch(batchBuilder, onBatch)
            }
        }
    }

    private fun readNonWhitespace(reader: BufferedReader): Int {
        while (true) {
            val c = reader.read()
            if (c == -1 || !c.toChar().isWhitespace()) return c
        }
    }

    private suspend fun emitPointsBatch(
        batchBuilder: StringBuilder,
        onBatch: suspend (List<RidePointEntity>) -> Unit
    ) {
        batchBuilder.append(']')
        val decoded = json.decodeFromString<List<RidePointEntity>>(batchBuilder.toString())
        onBatch(decoded)
        batchBuilder.setLength(0)
    }

    /**
     * Reads a ZIP entry incrementally while enforcing [maxSizeBytes].
     */
    private fun readBoundedEntry(
        zip: ZipInputStream,
        entry: ZipEntry,
        maxSizeBytes: Long
    ): ByteArray {
        val declaredSize = entry.size
        if (declaredSize > maxSizeBytes) {
            throw IllegalArgumentException(
                "Backup entry '${entry.name}' declares size ${declaredSize / (1024 * 1024)} MB, exceeding limit."
            )
        }

        val buffer = ByteArray(8192)
        val output = ByteArrayOutputStream()
        var totalRead = 0L

        while (true) {
            val bytesRead = zip.read(buffer)
            if (bytesRead == -1) break
            totalRead += bytesRead
            if (totalRead > maxSizeBytes) {
                throw IllegalArgumentException(
                    "Backup entry '${entry.name}' exceeds maximum allowed size (${maxSizeBytes / (1024 * 1024)} MB)."
                )
            }
            output.write(buffer, 0, bytesRead)
        }

        return output.toByteArray()
    }

    private fun writeZipEntry(zip: ZipOutputStream, entryName: String, data: String) {
        val entry = ZipEntry(entryName)
        zip.putNextEntry(entry)
        zip.write(data.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
