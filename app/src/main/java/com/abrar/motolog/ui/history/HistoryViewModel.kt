package com.abrar.motolog.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.local.entity.RideEntity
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
    private val settingsRepository: SettingsRepository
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
        viewModelScope.launch {
            pageLimitFlow.flatMapLatest { limit ->
                rideRepository.getFinishedRidesPage(offset = 0, limit = limit + 1)
            }.collect { rows ->
                val limit = pageLimitFlow.value
                val hasMore = rows.size > limit
                val visibleRides = if (hasMore) rows.take(limit) else rows
                val pendingId = _recentlyDeletedRide.value?.id
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        rides = if (pendingId != null) visibleRides.filterNot { r -> r.id == pendingId } else visibleRides,
                        canLoadMore = hasMore,
                        isLoadingMore = false,
                        recentlyDeletedRide = _recentlyDeletedRide.value
                    )
                }
            }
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
            it.copy(
                recentlyDeletedRide = ride,
                rides = it.rides.filterNot { visibleRide -> visibleRide.id == ride.id }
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
            state.copy(
                recentlyDeletedRide = null,
                rides = (state.rides + rideToRestore).sortedByDescending { it.startTime }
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
