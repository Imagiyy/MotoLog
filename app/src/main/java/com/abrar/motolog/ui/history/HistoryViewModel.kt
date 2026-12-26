package com.abrar.motolog.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.domain.repository.RideHistoryQuery
import com.abrar.motolog.domain.repository.RideRepository
import com.abrar.motolog.data.settings.SettingsRepository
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.updateAndGet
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
    private val queryFlow = MutableStateFlow(RideHistoryQuery())

    init {
        garageRepository?.let { repo ->
            viewModelScope.launch {
                repo.activeBikes.collect { bikes ->
                    _uiState.update { it.copy(bikes = bikes) }
                }
            }
        }

        // Search, bike filter and sort run in the repository (SQL for Room), so they cover the
        // whole history; paging only limits how many matching rides are loaded.
        viewModelScope.launch {
            val pages = combine(queryFlow, pageLimitFlow) { query, limit -> query to limit }
                .flatMapLatest { (query, limit) ->
                    rideRepository.getFinishedRidesFiltered(query, offset = 0, limit = limit + 1)
                        .map { rows -> Triple(query, limit, rows) }
                }
            combine(pages, rideRepository.hasFinishedRides()) { page, hasAny -> page to hasAny }
                .collect { (page, hasAny) ->
                    val (query, limit, rows) = page
                    val hasMore = rows.size > limit
                    val visibleRides = if (hasMore) rows.take(limit) else rows
                    val pendingId = _recentlyDeletedRide.value?.id
                    val activeList = if (pendingId != null) visibleRides.filterNot { r -> r.id == pendingId } else visibleRides
                    _uiState.update {
                        // Ignore a page for a query the user has already changed.
                        if (query != currentQuery(it)) return@update it
                        it.copy(
                            isLoading = false,
                            rides = activeList,
                            filteredRides = activeList,
                            hasAnyRides = hasAny,
                            canLoadMore = hasMore,
                            isLoadingMore = false,
                            recentlyDeletedRide = _recentlyDeletedRide.value
                        )
                    }
                }
        }
    }

    private fun currentQuery(state: HistoryUiState) = RideHistoryQuery(
        searchQuery = state.searchQuery,
        bikeId = state.selectedBikeId,
        sort = state.sortOption.sort
    )

    private fun applyQuery(transform: (HistoryUiState) -> HistoryUiState) {
        val updated = _uiState.updateAndGet(transform)
        val query = currentQuery(updated)
        if (query != queryFlow.value) {
            // A new query starts again from the first page.
            pageLimitFlow.value = PAGE_SIZE
            queryFlow.value = query
        }
    }

    fun onSearchQueryChanged(query: String) {
        applyQuery { it.copy(searchQuery = query) }
    }

    fun onSelectBikeFilter(bikeId: Long?) {
        applyQuery { current ->
            current.copy(selectedBikeId = if (current.selectedBikeId == bikeId) null else bikeId)
        }
    }

    fun onSelectSortOption(sortOption: HistorySortOption) {
        applyQuery { it.copy(sortOption = sortOption) }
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
                filteredRides = updated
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
            val query = currentQuery(state)
            val bikeNames = state.bikes.associate { it.id to it.name }
            // Optimistic restore; the repository flow re-emits the authoritative page.
            val restored = if (query.matches(rideToRestore, bikeNames) && state.rides.none { it.id == rideToRestore.id }) {
                (state.rides + rideToRestore).sortedWith(query.comparator)
            } else {
                state.rides
            }
            state.copy(
                recentlyDeletedRide = null,
                rides = restored,
                filteredRides = restored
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
