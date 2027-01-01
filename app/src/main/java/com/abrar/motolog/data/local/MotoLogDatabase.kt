package com.abrar.motolog.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.DocumentDao
import com.abrar.motolog.data.local.dao.FuelLogDao
import com.abrar.motolog.data.local.dao.MaintenanceDao
import com.abrar.motolog.data.local.dao.MileageCycleDao
import com.abrar.motolog.data.local.dao.NavigationSessionDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.dao.RestoreJournalDao
import com.abrar.motolog.data.local.dao.SavedDestinationDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.DocumentEntity
import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.data.local.entity.MileageCycleEntity
import com.abrar.motolog.data.local.entity.NavigationSessionEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.entity.RestoreJournalEntity
import com.abrar.motolog.data.local.entity.SavedDestinationEntity

/**
 * Room database for MotoLog.
 *
 * Schema is exported to the schemas/ directory for migration testing.
 * Version starts at 1 — increment and provide migrations for any
 * schema changes in later stages.
 */
@Database(
    entities = [
        BikeEntity::class,
        RideEntity::class,
        RidePointEntity::class,
        MaintenanceItemEntity::class,
        FuelLogEntity::class,
        MileageCycleEntity::class,
        SavedDestinationEntity::class,
        NavigationSessionEntity::class,
        RestoreJournalEntity::class,
        DocumentEntity::class,
        com.abrar.motolog.data.local.entity.RideSpotEntity::class
    ],
    version = 13,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class MotoLogDatabase : RoomDatabase() {
    abstract fun bikeDao(): BikeDao
    abstract fun rideDao(): RideDao
    abstract fun ridePointDao(): RidePointDao
    abstract fun maintenanceDao(): MaintenanceDao
    abstract fun fuelLogDao(): FuelLogDao
    abstract fun mileageCycleDao(): MileageCycleDao
    abstract fun savedDestinationDao(): SavedDestinationDao
    abstract fun navigationSessionDao(): NavigationSessionDao
    abstract fun restoreJournalDao(): RestoreJournalDao
    abstract fun rideQueryDao(): com.abrar.motolog.data.local.dao.RideQueryDao
    abstract fun widgetDao(): com.abrar.motolog.data.local.dao.WidgetDao
    abstract fun documentDao(): DocumentDao
    abstract fun rideSpotDao(): com.abrar.motolog.data.local.dao.RideSpotDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add new columns to bikes
                db.execSQL("ALTER TABLE `bikes` ADD COLUMN `initialOdometerKm` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `bikes` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0")

                // Create maintenance_items table and index
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `maintenance_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bikeId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `intervalKm` REAL,
                        `intervalDays` INTEGER,
                        `lastDoneOdometerKm` REAL NOT NULL,
                        `lastDoneDateEpochMs` INTEGER NOT NULL,
                        `lastNotifiedDueEpochMs` INTEGER,
                        FOREIGN KEY(`bikeId`) REFERENCES `bikes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_maintenance_items_bikeId` ON `maintenance_items` (`bikeId`)")

                // Create fuel_logs table and index
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `fuel_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bikeId` INTEGER NOT NULL,
                        `timestampEpochMs` INTEGER NOT NULL,
                        `odometerKm` REAL NOT NULL,
                        `litres` REAL NOT NULL,
                        `totalCost` REAL NOT NULL,
                        `isFullTank` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        FOREIGN KEY(`bikeId`) REFERENCES `bikes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fuel_logs_bikeId` ON `fuel_logs` (`bikeId`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add elevation tracking columns to rides
                db.execSQL("ALTER TABLE `rides` ADD COLUMN `elevationLossMeters` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `rides` ADD COLUMN `elevationSource` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add import tracking and odometer attribution columns to rides
                db.execSQL("ALTER TABLE `rides` ADD COLUMN `isImported` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `rides` ADD COLUMN `countsTowardOdometer` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add composite index for fast ride point retrieval and export
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ride_points_rideId_timestamp` ON `ride_points` (`rideId`, `timestamp`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add vehicle registration number column to bikes
                db.execSQL("ALTER TABLE `bikes` ADD COLUMN `registrationNumber` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add mileage reset tracking columns to bikes
                db.execSQL("ALTER TABLE `bikes` ADD COLUMN `mileageResetOdometerKm` REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE `bikes` ADD COLUMN `mileageResetEpochMs` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `mileage_cycles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bikeId` INTEGER NOT NULL,
                        `resetTimestampEpochMs` INTEGER NOT NULL,
                        `startOdometerKm` REAL NOT NULL,
                        `endOdometerKm` REAL NOT NULL,
                        `distanceKm` REAL NOT NULL,
                        `totalLitres` REAL NOT NULL,
                        `totalCost` REAL NOT NULL,
                        `averageMileageKml` REAL,
                        `notes` TEXT NOT NULL,
                        FOREIGN KEY(`bikeId`) REFERENCES `bikes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mileage_cycles_bikeId` ON `mileage_cycles` (`bikeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mileage_cycles_resetTimestampEpochMs` ON `mileage_cycles` (`resetTimestampEpochMs`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_destinations` (
                        `id` TEXT PRIMARY KEY NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `providerPlaceId` TEXT,
                        `sourceType` TEXT NOT NULL,
                        `createdAtTimestamp` INTEGER NOT NULL,
                        `isFavorite` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `navigation_sessions` (
                        `sessionId` TEXT PRIMARY KEY NOT NULL,
                        `plannedRouteId` TEXT NOT NULL,
                        `rideId` INTEGER,
                        `status` TEXT NOT NULL,
                        `startedAtTimestamp` INTEGER NOT NULL,
                        `endedAtTimestamp` INTEGER,
                        `lastKnownProgressJson` TEXT,
                        `routeSnapshotJson` TEXT,
                        `rerouteCount` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_navigation_sessions_rideId` ON `navigation_sessions` (`rideId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_navigation_sessions_startedAtTimestamp` ON `navigation_sessions` (`startedAtTimestamp`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `restore_journal` (
                        `id` INTEGER NOT NULL,
                        `settingsJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        /** Lean angle: per point, and the ride's deepest lean each way. */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ride_points` ADD COLUMN `leanDeg` REAL")
                db.execSQL("ALTER TABLE `rides` ADD COLUMN `maxLeanLeftDeg` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `rides` ADD COLUMN `maxLeanRightDeg` REAL NOT NULL DEFAULT 0")
            }
        }

        /** Rider documents (licence, RC, insurance, PUC...) with expiry reminders. */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `documents` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`type` TEXT NOT NULL, " +
                        "`customName` TEXT NOT NULL DEFAULT '', " +
                        "`bikeId` INTEGER, " +
                        "`number` TEXT NOT NULL DEFAULT '', " +
                        "`issuedDateEpochDay` INTEGER, " +
                        "`expiryDateEpochDay` INTEGER, " +
                        "`provider` TEXT NOT NULL DEFAULT '', " +
                        "`notes` TEXT NOT NULL DEFAULT '', " +
                        "`attachmentPaths` TEXT NOT NULL DEFAULT '', " +
                        "`lastReminderStage` INTEGER NOT NULL DEFAULT 0, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`bikeId`) REFERENCES `bikes`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_bikeId` ON `documents` (`bikeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_expiryDateEpochDay` ON `documents` (`expiryDateEpochDay`)")
            }
        }

        /** Spots marked during a ride and photos added to it. */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ride_spots` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`rideId` INTEGER, " +
                        "`latitude` REAL, " +
                        "`longitude` REAL, " +
                        "`timestampMs` INTEGER NOT NULL, " +
                        "`note` TEXT NOT NULL DEFAULT '', " +
                        "`photoPath` TEXT, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`rideId`) REFERENCES `rides`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ride_spots_rideId` ON `ride_spots` (`rideId`)")
            }
        }
    }
}
