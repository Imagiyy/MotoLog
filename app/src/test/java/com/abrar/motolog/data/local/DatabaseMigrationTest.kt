package com.abrar.motolog.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RideStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DatabaseMigrationTest {

    @Test
    fun `migration from version 1 to 2 executes non-destructive schema upgrades`() {
        val executedSql = mutableListOf<String>()

        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args[0] as String
                executedSql.add(sql)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_1_2.migrate(mockDb)

        // 1. Version numbers
        assertEquals(1, MotoLogDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, MotoLogDatabase.MIGRATION_1_2.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Alters bikes table with new columns having safe defaults
        assertTrue(
            "Must add initialOdometerKm with default 0.0",
            executedSql.any { it.contains("ALTER TABLE `bikes` ADD COLUMN `initialOdometerKm` REAL NOT NULL DEFAULT 0.0") }
        )
        assertTrue(
            "Must add isArchived with default 0",
            executedSql.any { it.contains("ALTER TABLE `bikes` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0") }
        )

        // 4. Creates maintenance_items table and index
        assertTrue(
            "Must create maintenance_items table",
            executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `maintenance_items`") }
        )
        assertTrue(
            "Must index maintenance_items bikeId",
            executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_maintenance_items_bikeId` ON `maintenance_items` (`bikeId`)") }
        )

        // 5. Creates fuel_logs table and index
        assertTrue(
            "Must create fuel_logs table",
            executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `fuel_logs`") }
        )
        assertTrue(
            "Must index fuel_logs bikeId",
            executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_fuel_logs_bikeId` ON `fuel_logs` (`bikeId`)") }
        )

        // 6. Verify existing ride entities from previous stages survive with null or assigned bikeId
        val existingUnassignedRide = RideEntity(
            id = 101L,
            bikeId = null, // from Stage 3/4/5
            name = "Stage 5 Ride",
            startTime = 1700000000L,
            endTime = 1700003600L,
            distanceMeters = 25000.0,
            status = RideStatus.COMPLETED
        )
        assertNull(existingUnassignedRide.bikeId)
        assertEquals(25000.0, existingUnassignedRide.distanceMeters, 0.001)

        val existingAssignedRide = existingUnassignedRide.copy(bikeId = 1L)
        assertEquals(1L, existingAssignedRide.bikeId)

        // 7. Verify new entities can be instantiated with foreign keys
        val bike = BikeEntity(id = 1L, name = "Honda CB300R", makeModel = "Honda", initialOdometerKm = 5000.0)
        assertEquals(0.0, bike.odometerOffsetKm, 0.001)
        assertFalse(bike.isArchived)

        val maintenanceItem = MaintenanceItemEntity(
            id = 1L,
            bikeId = bike.id,
            name = "Oil Change",
            intervalKm = 3000.0,
            lastDoneOdometerKm = 5000.0
        )
        assertNotNull(maintenanceItem)
        assertEquals(1L, maintenanceItem.bikeId)

        val fuelLog = FuelLogEntity(
            id = 1L,
            bikeId = bike.id,
            odometerKm = 5300.0,
            litres = 10.0,
            totalCost = 25.0,
            isFullTank = true
        )
        assertNotNull(fuelLog)
        assertEquals(1L, fuelLog.bikeId)
    }

    @Test
    fun `migration from version 2 to 3 executes non-destructive schema upgrades`() {
        val executedSql = mutableListOf<String>()

        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args[0] as String
                executedSql.add(sql)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_2_3.migrate(mockDb)

        // 1. Version numbers
        assertEquals(2, MotoLogDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, MotoLogDatabase.MIGRATION_2_3.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Adds elevation columns with safe defaults
        assertTrue(
            "Must add elevationLossMeters with default 0.0",
            executedSql.any { it.contains("ALTER TABLE `rides` ADD COLUMN `elevationLossMeters` REAL NOT NULL DEFAULT 0.0") }
        )
        assertTrue(
            "Must add elevationSource with default ''",
            executedSql.any { it.contains("ALTER TABLE `rides` ADD COLUMN `elevationSource` TEXT NOT NULL DEFAULT ''") }
        )

        // 4. Verify RideEntity defaults
        val defaultRide = RideEntity(id = 1L)
        assertEquals(0.0, defaultRide.elevationGainMeters, 0.001)
        assertEquals(0.0, defaultRide.elevationLossMeters, 0.001)
        assertEquals("", defaultRide.elevationSource)
    }

    @Test
    fun `migration from version 3 to 4 executes non-destructive schema upgrades`() {
        val executedSql = mutableListOf<String>()

        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args[0] as String
                executedSql.add(sql)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_3_4.migrate(mockDb)

        // 1. Version numbers
        assertEquals(3, MotoLogDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, MotoLogDatabase.MIGRATION_3_4.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Adds isImported and countsTowardOdometer columns with safe defaults (0 / false)
        assertTrue(
            "Must add isImported with default 0",
            executedSql.any { it.contains("ALTER TABLE `rides` ADD COLUMN `isImported` INTEGER NOT NULL DEFAULT 0") }
        )
        assertTrue(
            "Must add countsTowardOdometer with default 0",
            executedSql.any { it.contains("ALTER TABLE `rides` ADD COLUMN `countsTowardOdometer` INTEGER NOT NULL DEFAULT 0") }
        )

        // 4. Verify RideEntity defaults
        val defaultRide = RideEntity(id = 1L)
        assertFalse("isImported should default to false", defaultRide.isImported)
        assertFalse("countsTowardOdometer should default to false", defaultRide.countsTowardOdometer)
    }

    @Test
    fun `migration from version 4 to 5 creates composite index on ride_points`() {
        val executedSql = mutableListOf<String>()

        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args[0] as String
                executedSql.add(sql)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_4_5.migrate(mockDb)

        // 1. Version numbers
        assertEquals(4, MotoLogDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, MotoLogDatabase.MIGRATION_4_5.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Creates composite index
        assertTrue(
            "Must create composite index on ride_points(rideId, timestamp)",
            executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_ride_points_rideId_timestamp` ON `ride_points` (`rideId`, `timestamp`)") }
        )
    }

    @Test
    fun `migration from version 5 to 6 adds registrationNumber column to bikes`() {
        val executedSql = mutableListOf<String>()

        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL") {
                val sql = args[0] as String
                executedSql.add(sql)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_5_6.migrate(mockDb)

        // 1. Version numbers
        assertEquals(5, MotoLogDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, MotoLogDatabase.MIGRATION_5_6.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Adds registrationNumber column
        assertTrue(
            "Must add registrationNumber column to bikes",
            executedSql.any { it.contains("ALTER TABLE `bikes` ADD COLUMN `registrationNumber` TEXT NOT NULL DEFAULT ''") }
        )

        // 4. Verify default BikeEntity contains registrationNumber
        val defaultBike = BikeEntity(id = 1L, name = "Ninja 400")
        assertEquals("", defaultBike.registrationNumber)

        val bikeWithPlate = BikeEntity(id = 2L, name = "Ninja 400", registrationNumber = "KA-01-AB-1234")
        assertEquals("KA-01-AB-1234", bikeWithPlate.registrationNumber)
    }

    @Test
    fun migration_6_to_7_addsMileageResetColumnsToBikes() {
        val executedSql = mutableListOf<String>()
        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_6_7.migrate(mockDb)

        // 1. Version numbers
        assertEquals(6, MotoLogDatabase.MIGRATION_6_7.startVersion)
        assertEquals(7, MotoLogDatabase.MIGRATION_6_7.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Adds mileageReset columns
        assertTrue(
            "Must add mileageResetOdometerKm column to bikes",
            executedSql.any { it.contains("ALTER TABLE `bikes` ADD COLUMN `mileageResetOdometerKm` REAL DEFAULT NULL") }
        )
        assertTrue(
            "Must add mileageResetEpochMs column to bikes",
            executedSql.any { it.contains("ALTER TABLE `bikes` ADD COLUMN `mileageResetEpochMs` INTEGER DEFAULT NULL") }
        )

        // 4. Verify default BikeEntity contains null reset fields
        val defaultBike = BikeEntity(id = 1L, name = "Ninja 400")
        assertNull(defaultBike.mileageResetOdometerKm)
        assertNull(defaultBike.mileageResetEpochMs)
    }

    @Test
    fun migration_7_to_8_createsMileageCyclesTable() {
        val executedSql = mutableListOf<String>()
        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_7_8.migrate(mockDb)

        // 1. Version numbers
        assertEquals(7, MotoLogDatabase.MIGRATION_7_8.startVersion)
        assertEquals(8, MotoLogDatabase.MIGRATION_7_8.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Creates mileage_cycles table
        assertTrue(
            "Must create mileage_cycles table",
            executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `mileage_cycles`") }
        )
        assertTrue(
            "Must create index on bikeId",
            executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_mileage_cycles_bikeId`") }
        )
    }

    @Test
    fun migration_8_to_9_createsSavedDestinationsAndNavigationSessionsTables() {
        val executedSql = mutableListOf<String>()
        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        // Execute migration
        MotoLogDatabase.MIGRATION_8_9.migrate(mockDb)

        // 1. Version numbers
        assertEquals(8, MotoLogDatabase.MIGRATION_8_9.startVersion)
        assertEquals(9, MotoLogDatabase.MIGRATION_8_9.endVersion)

        // 2. No destructive fallback (DROP TABLE)
        assertFalse("Migration must not contain DROP TABLE", executedSql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // 3. Creates saved_destinations table
        assertTrue(
            "Must create saved_destinations table",
            executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `saved_destinations`") }
        )

        // 4. Creates navigation_sessions table and indices
        assertTrue(
            "Must create navigation_sessions table",
            executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `navigation_sessions`") }
        )
        assertTrue(
            "Must create index on navigation_sessions rideId",
            executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_navigation_sessions_rideId`") }
        )
        assertTrue(
            "Must create index on navigation_sessions startedAtTimestamp",
            executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_navigation_sessions_startedAtTimestamp`") }
        )
    }

    /** Runs [migration] against a recording fake database and returns the SQL it executed. */
    private fun sqlOf(migration: androidx.room.migration.Migration): List<String> {
        val executedSql = mutableListOf<String>()
        val mockDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) executedSql.add(args[0] as String)
            null
        } as SupportSQLiteDatabase
        migration.migrate(mockDb)
        return executedSql
    }

    @Test
    fun migration_10_to_11_addsLeanAngleColumns() {
        val sql = sqlOf(MotoLogDatabase.MIGRATION_10_11)
        assertEquals(10, MotoLogDatabase.MIGRATION_10_11.startVersion)
        assertEquals(11, MotoLogDatabase.MIGRATION_10_11.endVersion)
        assertFalse(sql.any { it.contains("DROP TABLE", ignoreCase = true) })
        assertTrue(sql.contains("ALTER TABLE `ride_points` ADD COLUMN `leanDeg` REAL"))
        assertTrue(sql.contains("ALTER TABLE `rides` ADD COLUMN `maxLeanLeftDeg` REAL NOT NULL DEFAULT 0"))
        assertTrue(sql.contains("ALTER TABLE `rides` ADD COLUMN `maxLeanRightDeg` REAL NOT NULL DEFAULT 0"))
    }

    @Test
    fun migration_11_to_12_createsDocumentsTableMatchingRoomSchema() {
        val sql = sqlOf(MotoLogDatabase.MIGRATION_11_12)
        assertEquals(11, MotoLogDatabase.MIGRATION_11_12.startVersion)
        assertEquals(12, MotoLogDatabase.MIGRATION_11_12.endVersion)
        assertFalse(sql.any { it.contains("DROP TABLE", ignoreCase = true) })
        assertFalse("Must not alter existing tables", sql.any { it.contains("ALTER TABLE", ignoreCase = true) })

        // The SQL must be exactly what Room generated for version 12, or Room's schema
        // validation fails on first open after the upgrade.
        val schemaFile = listOf(
            java.io.File("schemas/com.abrar.motolog.data.local.MotoLogDatabase/12.json"),
            java.io.File("app/schemas/com.abrar.motolog.data.local.MotoLogDatabase/12.json")
        ).first { it.exists() }
        val schema = kotlinx.serialization.json.Json.parseToJsonElement(schemaFile.readText())
        val entities = schema.jsonObjectAt("database").getValue("entities") as kotlinx.serialization.json.JsonArray
        val documents = entities.map { it as kotlinx.serialization.json.JsonObject }
            .first { it.stringAt("tableName") == "documents" }
        val expectedTable = documents.stringAt("createSql").replace("\${TABLE_NAME}", "documents")
        val expectedIndices = (documents.getValue("indices") as kotlinx.serialization.json.JsonArray)
            .map { (it as kotlinx.serialization.json.JsonObject).stringAt("createSql").replace("\${TABLE_NAME}", "documents") }

        assertEquals(expectedTable, sql.first())
        assertEquals(expectedIndices.toSet(), sql.drop(1).toSet())
        assertTrue(expectedTable.contains("ON DELETE SET NULL"))
    }

    private fun kotlinx.serialization.json.JsonElement.jsonObjectAt(key: String) =
        (this as kotlinx.serialization.json.JsonObject).getValue(key) as kotlinx.serialization.json.JsonObject

    @Test
    fun migration_12_to_13_createsRideSpotsTableMatchingRoomSchema() {
        val sql = sqlOf(MotoLogDatabase.MIGRATION_12_13)
        assertEquals(12, MotoLogDatabase.MIGRATION_12_13.startVersion)
        assertEquals(13, MotoLogDatabase.MIGRATION_12_13.endVersion)
        assertFalse(sql.any { it.contains("DROP TABLE", ignoreCase = true) })

        // Must be exactly the table Room validates on open for version 13.
        val schemaFile = listOf(
            java.io.File("schemas/com.abrar.motolog.data.local.MotoLogDatabase/13.json"),
            java.io.File("app/schemas/com.abrar.motolog.data.local.MotoLogDatabase/13.json")
        ).first { it.exists() }
        val schema = kotlinx.serialization.json.Json.parseToJsonElement(schemaFile.readText())
        val entity = (schema.jsonObjectAt("database").getValue("entities") as kotlinx.serialization.json.JsonArray)
            .map { it as kotlinx.serialization.json.JsonObject }
            .first { it.stringAt("tableName") == "ride_spots" }
        val expectedTable = entity.stringAt("createSql").replace("\${TABLE_NAME}", "ride_spots")
        val expectedIndices = (entity.getValue("indices") as kotlinx.serialization.json.JsonArray)
            .map { (it as kotlinx.serialization.json.JsonObject).stringAt("createSql").replace("\${TABLE_NAME}", "ride_spots") }
        assertEquals(expectedTable, sql[0])
        assertEquals(expectedIndices, sql.drop(1))
    }

    private fun kotlinx.serialization.json.JsonObject.stringAt(key: String): String =
        (getValue(key) as kotlinx.serialization.json.JsonPrimitive).content
}
