package com.abrar.motolog.domain.repository

import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.shared.domain.model.FuelMileageStats
import com.abrar.motolog.shared.domain.model.MaintenanceEvaluation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * How much history is attached to a bike. Deleting a bike cascades to its fuel logs,
 * maintenance items and mileage cycles, so a bike with any of these is archived instead.
 */
data class BikeDataCounts(
    val rides: Int = 0,
    val fuelLogs: Int = 0,
    val maintenanceItems: Int = 0,
    val mileageCycles: Int = 0
) {
    val hasAnyData: Boolean
        get() = rides > 0 || fuelLogs > 0 || maintenanceItems > 0 || mileageCycles > 0

    /** True when removing the bike must archive it rather than hard-delete it. */
    val requiresArchive: Boolean get() = hasAnyData
}

/**
 * Repository interface for managing garage data:
 * motorcycles, odometer readings, maintenance schedules, and fuel logs.
 */
interface GarageRepository {
    val activeBikes: Flow<List<BikeEntity>>
    val archivedBikes: Flow<List<BikeEntity>>
    val currentBikeId: Flow<Long?>

    suspend fun setCurrentBikeId(bikeId: Long?)
    suspend fun getBikeById(bikeId: Long): BikeEntity?
    fun observeBike(bikeId: Long): Flow<BikeEntity?>
    fun observeBikeOdometer(bikeId: Long): Flow<Double>

    suspend fun addBike(
        name: String,
        makeModel: String,
        initialOdometerKm: Double,
        registrationNumber: String = ""
    ): Long
    suspend fun updateBike(bike: BikeEntity)
    suspend fun setOdometer(bikeId: Long, targetOdometerKm: Double)
    /**
     * Archives the bike when it has any rides, fuel logs, maintenance items or mileage
     * cycles (see [BikeDataCounts.requiresArchive]); hard-deletes it only when it has none.
     * @return true if deleted, false if archived (or not found).
     */
    suspend fun archiveOrDeleteBike(bikeId: Long): Boolean
    suspend fun getBikeDataCounts(bikeId: Long): BikeDataCounts
    suspend fun restoreBike(bikeId: Long)

    // Maintenance
    fun observeMaintenanceItems(bikeId: Long): Flow<List<MaintenanceItemEntity>>
    fun observeMaintenanceEvaluations(bikeId: Long): Flow<List<MaintenanceEvaluation>>
    suspend fun addMaintenanceItem(bikeId: Long, name: String, intervalKm: Double?, intervalDays: Int?): Long
    suspend fun updateMaintenanceItem(item: MaintenanceItemEntity)
    suspend fun deleteMaintenanceItem(item: MaintenanceItemEntity)
    suspend fun markMaintenanceDone(itemId: Long, odometerKm: Double, dateEpochMs: Long = System.currentTimeMillis())

    // Fuel
    fun observeAllFuelLogs(): Flow<List<FuelLogEntity>>
    fun observeFuelLogs(bikeId: Long): Flow<List<FuelLogEntity>>
    fun observeFuelLogsForDisplay(bikeId: Long, limit: Int = 200): Flow<List<FuelLogEntity>> =
        observeFuelLogs(bikeId).map { it.take(limit) }
    fun observeFuelLogCount(bikeId: Long): Flow<Int> =
        observeFuelLogs(bikeId).map { it.size }
    fun observeLatestFuelLog(bikeId: Long): Flow<FuelLogEntity?> =
        observeFuelLogs(bikeId).map { logs -> logs.maxByOrNull { it.odometerKm } }
    fun observeFuelStats(bikeId: Long): Flow<FuelMileageStats>
    suspend fun addFuelLog(
        bikeId: Long,
        odometerKm: Double,
        litres: Double,
        totalCost: Double,
        isFullTank: Boolean,
        notes: String = "",
        timestampEpochMs: Long = System.currentTimeMillis()
    ): Long
    suspend fun updateFuelLog(log: FuelLogEntity)
    suspend fun deleteFuelLog(log: FuelLogEntity)
    suspend fun getLatestFuelLog(bikeId: Long): FuelLogEntity?
    suspend fun resetMileage(
        bikeId: Long,
        currentOdometerKm: Double,
        clearLogs: Boolean = false,
        continueWithCurrentOdometer: Boolean = false
    )
    suspend fun clearMileageReset(bikeId: Long)

    // Mileage Cycles
    fun observeMileageCycles(bikeId: Long): Flow<List<com.abrar.motolog.data.local.entity.MileageCycleEntity>>
    suspend fun deleteMileageCycle(cycle: com.abrar.motolog.data.local.entity.MileageCycleEntity)

    // Ride Reassignment
    suspend fun reassignRideBike(rideId: Long, newBikeId: Long?)
}
