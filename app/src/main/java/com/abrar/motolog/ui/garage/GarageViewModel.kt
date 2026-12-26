package com.abrar.motolog.ui.garage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.local.dao.MaintenanceDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.domain.engine.evaluate
import com.abrar.motolog.shared.domain.engine.MaintenanceCalculator
import com.abrar.motolog.shared.domain.engine.OdometerCalculator
import com.abrar.motolog.domain.repository.BikeDataCounts
import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.domain.engine.calculate
import com.abrar.motolog.shared.domain.model.FuelUnit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class GarageViewModel @Inject constructor(
    private val garageRepository: GarageRepository,
    private val rideDao: RideDao,
    private val maintenanceDao: MaintenanceDao,
    private val settingsRepository: com.abrar.motolog.data.settings.SettingsRepository
) : ViewModel() {

    private data class BikeComputedRow(
        val bike: BikeEntity,
        val currentOdometerKm: Double,
        val maintenanceItems: List<com.abrar.motolog.data.local.entity.MaintenanceItemEntity>,
        val fuelStats: com.abrar.motolog.shared.domain.model.FuelMileageStats,
        val fuelLogsCount: Int,
        val latestFuelLogOdometerKm: Double?
    )

    private val _dialogState = MutableStateFlow(DialogState())

    private data class DialogState(
        val isAddBikeDialogOpen: Boolean = false,
        val bikeToArchiveOrDelete: BikeEntity? = null,
        val bikeDataCounts: BikeDataCounts? = null
    )

    private val _uiState = MutableStateFlow(GarageUiState())
    val uiState: StateFlow<GarageUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val garageDataFlow = combine(
                garageRepository.activeBikes,
                garageRepository.currentBikeId
            ) { bikes, currentBikeId ->
                bikes to currentBikeId
            }.flatMapLatest { (bikes, currentBikeId) ->
                if (bikes.isEmpty()) {
                    flowOf(currentBikeId to emptyList())
                } else {
                    combine(
                        bikes.map { bike ->
                            combine(
                                rideDao.getTotalDistanceMetersForBike(bike.id),
                                maintenanceDao.getItemsForBike(bike.id),
                                garageRepository.observeFuelStats(bike.id),
                                garageRepository.observeFuelLogCount(bike.id),
                                garageRepository.observeLatestFuelLog(bike.id)
                            ) { totalDistMeters, maintItems, stats, count, latestLog ->
                                val currentOdo = OdometerCalculator.calculateCurrentOdometerKm(
                                    initialOdometerKm = bike.initialOdometerKm,
                                    recordedDistanceMeters = totalDistMeters ?: 0.0,
                                    odometerOffsetKm = bike.odometerOffsetKm
                                )
                                BikeComputedRow(
                                    bike = bike,
                                    currentOdometerKm = currentOdo,
                                    maintenanceItems = maintItems,
                                    fuelStats = stats,
                                    fuelLogsCount = count,
                                    latestFuelLogOdometerKm = latestLog?.odometerKm
                                )
                            }
                        }
                    ) { rows ->
                        currentBikeId to rows.toList()
                    }
                }
            }

            val settingsFlow = combine(
                settingsRepository.useMetricUnits,
                settingsRepository.fuelUnit,
                settingsRepository.currencySymbol
            ) { metric, fuel, currency ->
                Triple(metric, fuel, currency)
            }

            combine(
                garageDataFlow,
                settingsFlow,
                _dialogState,
                garageRepository.archivedBikes
            ) { (currentBikeId, rows), (useMetricUnits, fuelUnit, currencySymbol), dialogState, archivedBikes ->
                val now = System.currentTimeMillis()
                val bikeItems = rows.map { row ->
                    val evaluations = row.maintenanceItems.map { item ->
                        MaintenanceCalculator.evaluate(item, row.currentOdometerKm, now, isMetric = useMetricUnits)
                    }
                    BikeListItem(
                        bike = row.bike,
                        currentOdometerKm = row.currentOdometerKm,
                        isCurrentBike = row.bike.id == currentBikeId,
                        maintenanceEvaluations = evaluations,
                        fuelStats = row.fuelStats,
                        fuelLogsCount = row.fuelLogsCount,
                        latestFuelLogOdometerKm = row.latestFuelLogOdometerKm
                    )
                }

                GarageUiState(
                    isLoading = false,
                    bikes = bikeItems,
                    currentBikeId = currentBikeId,
                    isAddBikeDialogOpen = dialogState.isAddBikeDialogOpen,
                    bikeToArchiveOrDelete = dialogState.bikeToArchiveOrDelete,
                    bikeDataCounts = dialogState.bikeDataCounts,
                    archivedBikes = archivedBikes,
                    useMetricUnits = useMetricUnits,
                    fuelUnit = fuelUnit,
                    currencySymbol = currencySymbol
                )
            }.collect {
                _uiState.value = it
            }
        }
    }

    fun selectCurrentBike(bikeId: Long) {
        viewModelScope.launch {
            garageRepository.setCurrentBikeId(bikeId)
        }
    }

    fun clearCurrentBike() {
        viewModelScope.launch {
            garageRepository.setCurrentBikeId(null)
        }
    }

    fun toggleCurrentBike(bikeId: Long) {
        viewModelScope.launch {
            if (_uiState.value.currentBikeId == bikeId) {
                garageRepository.setCurrentBikeId(null)
            } else {
                garageRepository.setCurrentBikeId(bikeId)
            }
        }
    }

    fun openAddBikeDialog() {
        _dialogState.update { it.copy(isAddBikeDialogOpen = true) }
    }

    fun dismissAddBikeDialog() {
        _dialogState.update { it.copy(isAddBikeDialogOpen = false) }
    }

    fun addBike(
        name: String,
        makeModel: String,
        initialOdometerKm: Double,
        registrationNumber: String = ""
    ) {
        viewModelScope.launch {
            garageRepository.addBike(
                name = name.trim(),
                makeModel = makeModel.trim(),
                initialOdometerKm = initialOdometerKm,
                registrationNumber = registrationNumber.trim()
            )
            _dialogState.update { it.copy(isAddBikeDialogOpen = false) }
        }
    }

    fun requestArchiveOrDelete(bike: BikeEntity) {
        viewModelScope.launch {
            val counts = garageRepository.getBikeDataCounts(bike.id)
            _dialogState.update {
                it.copy(
                    bikeToArchiveOrDelete = bike,
                    bikeDataCounts = counts
                )
            }
        }
    }

    fun dismissArchiveOrDeleteDialog() {
        _dialogState.update {
            it.copy(bikeToArchiveOrDelete = null, bikeDataCounts = null)
        }
    }

    fun confirmArchiveOrDelete() {
        val bike = _dialogState.value.bikeToArchiveOrDelete ?: return
        viewModelScope.launch {
            garageRepository.archiveOrDeleteBike(bike.id)
            dismissArchiveOrDeleteDialog()
        }
    }

    fun restoreBike(bikeId: Long) {
        viewModelScope.launch {
            garageRepository.restoreBike(bikeId)
        }
    }
}
