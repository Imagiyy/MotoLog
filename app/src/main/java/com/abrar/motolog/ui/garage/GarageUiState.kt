package com.abrar.motolog.ui.garage

import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.domain.repository.BikeDataCounts
import com.abrar.motolog.shared.domain.model.FuelMileageStats
import com.abrar.motolog.shared.domain.model.FuelUnit
import com.abrar.motolog.shared.domain.model.MaintenanceEvaluation
import com.abrar.motolog.shared.domain.model.MaintenanceStatus

data class BikeListItem(
    val bike: BikeEntity,
    val currentOdometerKm: Double,
    val isCurrentBike: Boolean,
    val maintenanceEvaluations: List<MaintenanceEvaluation> = emptyList(),
    val fuelStats: FuelMileageStats = FuelMileageStats(),
    val fuelLogsCount: Int = 0,
    val latestFuelLogOdometerKm: Double? = null
) {
    val overdueCount: Int get() = maintenanceEvaluations.count { it.status == MaintenanceStatus.OVERDUE }
    val dueSoonCount: Int get() = maintenanceEvaluations.count { it.status == MaintenanceStatus.DUE_SOON }
}

data class GarageUiState(
    val isLoading: Boolean = true,
    val bikes: List<BikeListItem> = emptyList(),
    val currentBikeId: Long? = null,
    val isAddBikeDialogOpen: Boolean = false,
    val bikeToArchiveOrDelete: BikeEntity? = null,
    /** History attached to [bikeToArchiveOrDelete]; null while it is being counted. */
    val bikeDataCounts: BikeDataCounts? = null,
    val archivedBikes: List<BikeEntity> = emptyList(),
    val useMetricUnits: Boolean = true,
    val fuelUnit: FuelUnit = FuelUnit.KM_PER_LITER,
    val currencySymbol: String = "$"
)

/** The archive/delete dialog archives unless the bike is known to have no history at all. */
val GarageUiState.bikeRequiresArchive: Boolean
    get() = bikeDataCounts?.requiresArchive ?: true

val GarageUiState.bikeHasRides: Boolean
    get() = (bikeDataCounts?.rides ?: 0) > 0
