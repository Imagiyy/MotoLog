package com.abrar.motolog.ui.garage.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.ui.navigation.BikeDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BikeDetailViewModel @Inject constructor(
    private val garageRepository: GarageRepository,
    private val bikeDao: BikeDao,
    private val rideDao: RideDao,
    private val settingsRepository: com.abrar.motolog.data.settings.SettingsRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val bikeId: Long = runCatching {
        savedStateHandle.toRoute<BikeDetailRoute>().bikeId
    }.getOrElse {
        savedStateHandle.get<Long>("bikeId") ?: -1L
    }

    private val _dialogState = MutableStateFlow(DetailDialogState())

    private data class DetailDialogState(
        val selectedTab: Int = 0,
        val isSetOdometerDialogOpen: Boolean = false,
        val isEditBikeDialogOpen: Boolean = false,
        val isAddMaintenanceDialogOpen: Boolean = false,
        val itemToEdit: MaintenanceItemEntity? = null,
        val itemToDelete: MaintenanceItemEntity? = null,
        val itemToMarkDone: MaintenanceItemEntity? = null,
        val isAddFuelDialogOpen: Boolean = false,
        val fuelLogToEdit: FuelLogEntity? = null,
        val fuelLogToDelete: FuelLogEntity? = null,
        val isResetMileageDialogOpen: Boolean = false
    )

    private data class BikeData(
        val bike: com.abrar.motolog.data.local.entity.BikeEntity?,
        val odo: Double,
        val maintenanceEvals: List<com.abrar.motolog.shared.domain.model.MaintenanceEvaluation>,
        val fuelLogs: List<com.abrar.motolog.data.local.entity.FuelLogEntity>,
        val fuelStats: com.abrar.motolog.shared.domain.model.FuelMileageStats,
        val mileageCycles: List<com.abrar.motolog.data.local.entity.MileageCycleEntity>,
        val fuelLogCount: Int,
        val rideCount: Int,
        val recordedDistanceKm: Double
    )

    private data class DetailSettingsSnapshot(
        val useMetricUnits: Boolean,
        val fuelUnit: com.abrar.motolog.shared.domain.model.FuelUnit,
        val currencySymbol: String,
        val defaultResetContinueOdometer: Boolean,
        val defaultResetClearLogs: Boolean,
        val defaultFuelFullTank: Boolean,
        val defaultFuelSyncOdometer: Boolean
    )

    private val fuelDataFlow = combine(
        garageRepository.observeFuelLogsForDisplay(bikeId),
        garageRepository.observeFuelLogCount(bikeId),
        garageRepository.observeFuelStats(bikeId),
        garageRepository.observeMileageCycles(bikeId)
    ) { logs, count, stats, cycles ->
        FuelData(logs, count, stats, cycles)
    }

    private data class FuelData(
        val logs: List<FuelLogEntity>,
        val count: Int,
        val stats: com.abrar.motolog.shared.domain.model.FuelMileageStats,
        val cycles: List<com.abrar.motolog.data.local.entity.MileageCycleEntity>
    )

    private val bikeDataFlow = combine(
        garageRepository.observeBike(bikeId),
        garageRepository.observeBikeOdometer(bikeId),
        garageRepository.observeMaintenanceEvaluations(bikeId),
        fuelDataFlow,
        rideDao.getTotalDistanceMetersForBike(bikeId)
    ) { bike, odo, maintenanceEvals, fuelData, totalDistanceMeters ->
        val rideCount = if (bike != null) bikeDao.getRideCountForBike(bikeId) else 0
        val distKm = if (bike != null) (totalDistanceMeters ?: 0.0) / 1000.0 else 0.0
        BikeData(
            bike = bike,
            odo = odo,
            maintenanceEvals = maintenanceEvals,
            fuelLogs = fuelData.logs,
            fuelStats = fuelData.stats,
            mileageCycles = fuelData.cycles,
            fuelLogCount = fuelData.count,
            rideCount = rideCount,
            recordedDistanceKm = distKm
        )
    }

    private val settingsFlow = combine(
        settingsRepository.useMetricUnits,
        settingsRepository.fuelUnit,
        settingsRepository.currencySymbol,
        combine(
            settingsRepository.resetMileageContinueOdoDefault,
            settingsRepository.resetMileageClearLogsDefault,
            settingsRepository.fuelFullTankDefault,
            settingsRepository.fuelSyncOdometerDefault
        ) { contOdo, clearLogs, fullTank, syncOdo ->
            listOf(contOdo, clearLogs, fullTank, syncOdo)
        }
    ) { useMetricUnits, fuelUnit, currencySymbol, checkboxDefaults ->
        DetailSettingsSnapshot(
            useMetricUnits = useMetricUnits,
            fuelUnit = fuelUnit,
            currencySymbol = currencySymbol,
            defaultResetContinueOdometer = checkboxDefaults[0],
            defaultResetClearLogs = checkboxDefaults[1],
            defaultFuelFullTank = checkboxDefaults[2],
            defaultFuelSyncOdometer = checkboxDefaults[3]
        )
    }

    private val bikeDetailFlow = combine(
        bikeDataFlow,
        garageRepository.currentBikeId
    ) { data, currentBikeId ->
        data to (currentBikeId == bikeId)
    }

    private val _uiState = MutableStateFlow(BikeDetailUiState())
    val uiState: StateFlow<BikeDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                bikeDetailFlow,
                settingsFlow,
                _dialogState
            ) { (data, isCurrentBike), settings, dialogState ->
                BikeDetailUiState(
                    isLoading = false,
                    bike = data.bike,
                    currentOdometerKm = data.odo,
                    recordedRidesCount = data.rideCount,
                    recordedRidesDistanceKm = data.recordedDistanceKm,
                    maintenanceEvaluations = data.maintenanceEvals,
                    fuelLogs = data.fuelLogs,
                    fuelLogCount = data.fuelLogCount,
                    fuelStats = data.fuelStats,
                    mileageCycles = data.mileageCycles,
                    selectedTab = dialogState.selectedTab,
                    isCurrentBike = isCurrentBike,
                    useMetricUnits = settings.useMetricUnits,
                    fuelUnit = settings.fuelUnit,
                    currencySymbol = settings.currencySymbol,
                    isSetOdometerDialogOpen = dialogState.isSetOdometerDialogOpen,
                    isEditBikeDialogOpen = dialogState.isEditBikeDialogOpen,
                    isAddMaintenanceDialogOpen = dialogState.isAddMaintenanceDialogOpen,
                    itemToEdit = dialogState.itemToEdit,
                    itemToDelete = dialogState.itemToDelete,
                    itemToMarkDone = dialogState.itemToMarkDone,
                    isAddFuelDialogOpen = dialogState.isAddFuelDialogOpen,
                    fuelLogToEdit = dialogState.fuelLogToEdit,
                    fuelLogToDelete = dialogState.fuelLogToDelete,
                    isResetMileageDialogOpen = dialogState.isResetMileageDialogOpen,
                    defaultResetContinueOdometer = settings.defaultResetContinueOdometer,
                    defaultResetClearLogs = settings.defaultResetClearLogs,
                    defaultFuelFullTank = settings.defaultFuelFullTank,
                    defaultFuelSyncOdometer = settings.defaultFuelSyncOdometer
                )
            }.collect {
                _uiState.value = it
            }
        }
    }

    fun deleteMileageCycle(cycle: com.abrar.motolog.data.local.entity.MileageCycleEntity) {
        viewModelScope.launch {
            garageRepository.deleteMileageCycle(cycle)
        }
    }

    fun selectTab(index: Int) {
        _dialogState.update { it.copy(selectedTab = index) }
    }

    fun toggleActiveBike() {
        viewModelScope.launch {
            val currentSelected = garageRepository.currentBikeId.firstOrNull()
            if (currentSelected == bikeId) {
                garageRepository.setCurrentBikeId(null)
            } else {
                garageRepository.setCurrentBikeId(bikeId)
            }
        }
    }

    // Odometer
    fun openSetOdometerDialog() {
        _dialogState.update { it.copy(isSetOdometerDialogOpen = true) }
    }

    fun dismissSetOdometerDialog() {
        _dialogState.update { it.copy(isSetOdometerDialogOpen = false) }
    }

    fun setOdometer(targetOdoKm: Double) {
        viewModelScope.launch {
            garageRepository.setOdometer(bikeId, targetOdoKm)
            dismissSetOdometerDialog()
        }
    }

    // Bike Info Edit
    fun openEditBikeDialog() {
        _dialogState.update { it.copy(isEditBikeDialogOpen = true) }
    }

    fun dismissEditBikeDialog() {
        _dialogState.update { it.copy(isEditBikeDialogOpen = false) }
    }

    fun updateBike(name: String, makeModel: String, registrationNumber: String = "") {
        val currentBike = uiState.value.bike ?: return
        viewModelScope.launch {
            garageRepository.updateBike(
                currentBike.copy(
                    name = name.trim(),
                    makeModel = makeModel.trim(),
                    registrationNumber = registrationNumber.trim()
                )
            )
            dismissEditBikeDialog()
        }
    }

    // Maintenance
    fun openAddMaintenanceDialog() {
        _dialogState.update { it.copy(isAddMaintenanceDialogOpen = true) }
    }

    fun dismissAddMaintenanceDialog() {
        _dialogState.update { it.copy(isAddMaintenanceDialogOpen = false) }
    }

    fun addMaintenanceItem(name: String, intervalKm: Double?, intervalDays: Int?) {
        viewModelScope.launch {
            garageRepository.addMaintenanceItem(bikeId, name.trim(), intervalKm, intervalDays)
            dismissAddMaintenanceDialog()
        }
    }

    fun openEditMaintenanceDialog(item: MaintenanceItemEntity) {
        _dialogState.update { it.copy(itemToEdit = item) }
    }

    fun dismissEditMaintenanceDialog() {
        _dialogState.update { it.copy(itemToEdit = null) }
    }

    fun updateMaintenanceItem(item: MaintenanceItemEntity) {
        viewModelScope.launch {
            garageRepository.updateMaintenanceItem(item)
            dismissEditMaintenanceDialog()
        }
    }

    fun requestDeleteMaintenanceItem(item: MaintenanceItemEntity) {
        _dialogState.update { it.copy(itemToDelete = item) }
    }

    fun dismissDeleteMaintenanceDialog() {
        _dialogState.update { it.copy(itemToDelete = null) }
    }

    fun confirmDeleteMaintenanceItem() {
        val item = _dialogState.value.itemToDelete ?: return
        viewModelScope.launch {
            garageRepository.deleteMaintenanceItem(item)
            dismissDeleteMaintenanceDialog()
        }
    }

    fun requestMarkDone(item: MaintenanceItemEntity) {
        _dialogState.update { it.copy(itemToMarkDone = item) }
    }

    fun dismissMarkDoneDialog() {
        _dialogState.update { it.copy(itemToMarkDone = null) }
    }

    fun confirmMarkDone(itemId: Long, odometerKm: Double) {
        viewModelScope.launch {
            garageRepository.markMaintenanceDone(itemId, odometerKm)
            dismissMarkDoneDialog()
        }
    }

    // Fuel
    fun openAddFuelDialog() {
        _dialogState.update { it.copy(isAddFuelDialogOpen = true) }
    }

    fun dismissAddFuelDialog() {
        _dialogState.update { it.copy(isAddFuelDialogOpen = false) }
    }

    fun addFuelLog(
        odometerKm: Double,
        litres: Double,
        totalCost: Double,
        isFullTank: Boolean,
        notes: String,
        timestampEpochMs: Long = System.currentTimeMillis(),
        syncOdometer: Boolean = true
    ) {
        viewModelScope.launch {
            val wasSyncApplicable = odometerKm > uiState.value.currentOdometerKm
            garageRepository.addFuelLog(
                bikeId = bikeId,
                odometerKm = odometerKm,
                litres = litres,
                totalCost = totalCost,
                isFullTank = isFullTank,
                notes = notes.trim(),
                timestampEpochMs = timestampEpochMs
            )
            settingsRepository.setFuelDialogDefaults(
                isFullTank = isFullTank,
                syncOdometer = if (wasSyncApplicable) syncOdometer else null
            )
            if (syncOdometer && wasSyncApplicable) {
                garageRepository.setOdometer(bikeId, odometerKm)
            }
            dismissAddFuelDialog()
        }
    }

    fun openEditFuelDialog(log: FuelLogEntity) {
        _dialogState.update { it.copy(fuelLogToEdit = log) }
    }

    fun dismissEditFuelDialog() {
        _dialogState.update { it.copy(fuelLogToEdit = null) }
    }

    fun updateFuelLog(log: FuelLogEntity, syncOdometer: Boolean = false) {
        viewModelScope.launch {
            val currentOdo = uiState.value.currentOdometerKm
            val wasSyncApplicable = log.odometerKm > currentOdo
            garageRepository.updateFuelLog(log)
            settingsRepository.setFuelDialogDefaults(
                isFullTank = log.isFullTank,
                syncOdometer = if (wasSyncApplicable) syncOdometer else null
            )
            if (syncOdometer && wasSyncApplicable) {
                garageRepository.setOdometer(bikeId, log.odometerKm)
            }
            dismissEditFuelDialog()
        }
    }

    fun requestDeleteFuelLog(log: FuelLogEntity) {
        _dialogState.update { it.copy(fuelLogToDelete = log) }
    }

    fun dismissDeleteFuelDialog() {
        _dialogState.update { it.copy(fuelLogToDelete = null) }
    }

    fun confirmDeleteFuelLog() {
        val log = _dialogState.value.fuelLogToDelete ?: return
        viewModelScope.launch {
            garageRepository.deleteFuelLog(log)
            dismissDeleteFuelDialog()
        }
    }

    // Mileage Reset
    fun openResetMileageDialog() {
        _dialogState.update { it.copy(isResetMileageDialogOpen = true) }
    }

    fun dismissResetMileageDialog() {
        _dialogState.update { it.copy(isResetMileageDialogOpen = false) }
    }

    fun setResetMileageDefaults(continueWithCurrentOdometer: Boolean, clearHistory: Boolean) {
        viewModelScope.launch {
            settingsRepository.setResetMileageDefaults(continueWithCurrentOdometer, clearHistory)
        }
    }

    fun confirmResetMileage(
        clearHistory: Boolean = false,
        continueWithCurrentOdometer: Boolean = false
    ) {
        viewModelScope.launch {
            settingsRepository.setResetMileageDefaults(continueWithCurrentOdometer, clearHistory)
            garageRepository.resetMileage(
                bikeId = bikeId,
                currentOdometerKm = uiState.value.currentOdometerKm,
                clearLogs = clearHistory,
                continueWithCurrentOdometer = continueWithCurrentOdometer
            )
            dismissResetMileageDialog()
        }
    }

    fun clearMileageReset() {
        viewModelScope.launch {
            garageRepository.clearMileageReset(bikeId)
        }
    }
}
