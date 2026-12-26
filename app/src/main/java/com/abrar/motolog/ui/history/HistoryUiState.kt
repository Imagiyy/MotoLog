package com.abrar.motolog.ui.history

import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.domain.repository.RideHistorySort

enum class HistorySortOption(val label: String, val sort: RideHistorySort) {
    RECENT("Newest", RideHistorySort.RECENT),
    LONGEST("Longest", RideHistorySort.LONGEST),
    FASTEST("Fastest", RideHistorySort.FASTEST),
    DURATION("Duration", RideHistorySort.DURATION)
}

/**
 * UI state for the History (ride list) screen.
 */
data class HistoryUiState(
    val isLoading: Boolean = true,
    /** Rides loaded so far for the current search, filter and sort (applied in the database). */
    val rides: List<RideEntity> = emptyList(),
    /** Same list as [rides]; kept so the screen code reads naturally. */
    val filteredRides: List<RideEntity> = emptyList(),
    /** Whether any finished ride exists at all, so "no matches" is not shown as "no rides". */
    val hasAnyRides: Boolean = false,
    val bikes: List<BikeEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedBikeId: Long? = null,
    val sortOption: HistorySortOption = HistorySortOption.RECENT,
    val recentlyDeletedRide: RideEntity? = null,
    val canLoadMore: Boolean = false,
    val isLoadingMore: Boolean = false
)
