package com.abrar.motolog.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.domain.repository.RideRepository
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.util.RideNameGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Ride History list screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val rideRepository: RideRepository,
    private val settingsRepository: SettingsRepository,
    private val garageRepository: GarageRepository? = null
) : ViewModel() {

    private companion object {
        const val PAGE_SIZE = 100
    }

    var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    val useMetricUnits: StateFlow<Boolean> = settingsRepository.useMetricUnits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), true)

    private val _recentlyDeletedRide = MutableStateFlow<RideEntity?>(null)
    private var pendingDeleteJob: Job? = null

    private val _uiState = MutableStateFlow(HistoryUiState(isLoading = true))
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    private val pageLimitFlow = MutableStateFlow(PAGE_SIZE)

    init {
        garageRepository?.let { repo ->
            viewModelScope.launch {
                repo.activeBikes.collect { bikes ->
                    _uiState.update { current ->
                        current.copy(
                            bikes = bikes,
                            filteredRides = computeFilteredRides(
                                rides = current.rides,
                                bikes = bikes,
                                searchQuery = current.searchQuery,
                                selectedBikeId = current.selectedBikeId,
                                sortOption = current.sortOption
                            )
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            pageLimitFlow.flatMapLatest { limit ->
                rideRepository.getFinishedRidesPage(offset = 0, limit = limit + 1)
            }.collect { rows ->
                val limit = pageLimitFlow.value
                val hasMore = rows.size > limit
                val visibleRides = if (hasMore) rows.take(limit) else rows
                val pendingId = _recentlyDeletedRide.value?.id
                val activeList = if (pendingId != null) visibleRides.filterNot { r -> r.id == pendingId } else visibleRides
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        rides = activeList,
                        filteredRides = computeFilteredRides(
                            rides = activeList,
                            bikes = it.bikes,
                            searchQuery = it.searchQuery,
                            selectedBikeId = it.selectedBikeId,
                            sortOption = it.sortOption
                        ),
                        canLoadMore = hasMore,
                        isLoadingMore = false,
                        recentlyDeletedRide = _recentlyDeletedRide.value
                    )
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { current ->
            current.copy(
                searchQuery = query,
                filteredRides = computeFilteredRides(
                    rides = current.rides,
                    bikes = current.bikes,
                    searchQuery = query,
                    selectedBikeId = current.selectedBikeId,
                    sortOption = current.sortOption
                )
            )
        }
    }

    fun onSelectBikeFilter(bikeId: Long?) {
        _uiState.update { current ->
            val nextBikeId = if (current.selectedBikeId == bikeId) null else bikeId
            current.copy(
                selectedBikeId = nextBikeId,
                filteredRides = computeFilteredRides(
                    rides = current.rides,
                    bikes = current.bikes,
                    searchQuery = current.searchQuery,
                    selectedBikeId = nextBikeId,
                    sortOption = current.sortOption
                )
            )
        }
    }

    fun onSelectSortOption(sortOption: HistorySortOption) {
        _uiState.update { current ->
            current.copy(
                sortOption = sortOption,
                filteredRides = computeFilteredRides(
                    rides = current.rides,
                    bikes = current.bikes,
                    searchQuery = current.searchQuery,
                    selectedBikeId = current.selectedBikeId,
                    sortOption = sortOption
                )
            )
        }
    }

    private fun computeFilteredRides(
        rides: List<RideEntity>,
        bikes: List<BikeEntity>,
        searchQuery: String,
        selectedBikeId: Long?,
        sortOption: HistorySortOption
    ): List<RideEntity> {
        val bikeNamesById = bikes.associate { it.id to it.name }
        val normalizedQuery = searchQuery.trim().lowercase()

        val filtered = rides.filter { ride ->
            val matchesBike = selectedBikeId == null || ride.bikeId == selectedBikeId
            if (!matchesBike) return@filter false
            if (normalizedQuery.isEmpty()) return@filter true

            val rideTitle = ride.name.ifBlank {
                RideNameGenerator.defaultNameForTimestamp(ride.startTime)
            }.lowercase()
            val bikeName = ride.bikeId?.let { bikeNamesById[it]?.lowercase() }.orEmpty()
            rideTitle.contains(normalizedQuery) || bikeName.contains(normalizedQuery)
        }

        return when (sortOption) {
            HistorySortOption.RECENT -> filtered.sortedByDescending { it.startTime }
            HistorySortOption.LONGEST -> filtered.sortedByDescending { it.distanceMeters }
            HistorySortOption.FASTEST -> filtered.sortedByDescending { it.maxSpeedMs }
            HistorySortOption.DURATION -> filtered.sortedByDescending { it.movingTimeMs }
        }
    }

    fun loadMore() {
        if (_uiState.value.isLoadingMore || !_uiState.value.canLoadMore) return
        _uiState.update { it.copy(isLoadingMore = true) }
        pageLimitFlow.value += PAGE_SIZE
    }

    /**
     * Hides the ride from the list immediately and opens a 5-second undo window.
     */
    fun deleteRide(ride: RideEntity) {
        val currentPending = _recentlyDeletedRide.value
        if (currentPending != null && currentPending.id != ride.id) {
            pendingDeleteJob?.cancel()
            viewModelScope.launch {
                rideRepository.commitDeletion(currentPending.id)
            }
        }

        _recentlyDeletedRide.value = ride
        _uiState.update {
            val updated = it.rides.filterNot { visibleRide -> visibleRide.id == ride.id }
            it.copy(
                recentlyDeletedRide = ride,
                rides = updated,
                filteredRides = computeFilteredRides(
                    rides = updated,
                    bikes = it.bikes,
                    searchQuery = it.searchQuery,
                    selectedBikeId = it.selectedBikeId,
                    sortOption = it.sortOption
                )
            )
        }
        viewModelScope.launch {
            rideRepository.markForDeletion(ride.id)
        }

        pendingDeleteJob?.cancel()
        pendingDeleteJob = viewModelScope.launch {
            delay(5_000L)
            commitPendingDeletion()
        }
    }

    /**
     * Cancels pending deletion and instantly restores the ride.
     */
    fun undoDelete() {
        val rideToRestore = _recentlyDeletedRide.value ?: return
        pendingDeleteJob?.cancel()
        _recentlyDeletedRide.value = null
        _uiState.update { state ->
            val restored = (state.rides + rideToRestore).sortedByDescending { it.startTime }
            state.copy(
                recentlyDeletedRide = null,
                rides = restored,
                filteredRides = computeFilteredRides(
                    rides = restored,
                    bikes = state.bikes,
                    searchQuery = state.searchQuery,
                    selectedBikeId = state.selectedBikeId,
                    sortOption = state.sortOption
                )
            )
        }
        viewModelScope.launch {
            rideRepository.undoDeletion(rideToRestore.id)
        }
    }

    /**
     * Commits pending deletion immediately when snackbar is manually dismissed.
     */
    fun dismissSnackbar() {
        commitPendingDeletion()
    }

    private fun commitPendingDeletion() {
        val rideToDelete = _recentlyDeletedRide.value ?: return
        pendingDeleteJob?.cancel()
        _recentlyDeletedRide.value = null
        _uiState.update { it.copy(recentlyDeletedRide = null) }
        viewModelScope.launch {
            rideRepository.commitDeletion(rideToDelete.id)
        }
    }

    override fun onCleared() {
        val rideToDelete = _recentlyDeletedRide.value
        if (rideToDelete != null) {
            CoroutineScope(NonCancellable + ioDispatcher).launch {
                rideRepository.commitDeletion(rideToDelete.id)
            }
        }
    }
}
