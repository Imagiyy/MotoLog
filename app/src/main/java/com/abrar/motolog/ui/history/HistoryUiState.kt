package com.abrar.motolog.ui.history

import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.data.local.entity.RideEntity

enum class HistorySortOption(val label: String) {
    RECENT("Newest"),
    LONGEST("Longest"),
    FASTEST("Fastest"),
    DURATION("Duration")
}

/**
 * UI state for the History (ride list) screen.
 */
data class HistoryUiState(
    val isLoading: Boolean = true,
    val rides: List<RideEntity> = emptyList(),
    val filteredRides: List<RideEntity> = emptyList(),
    val bikes: List<BikeEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedBikeId: Long? = null,
    val sortOption: HistorySortOption = HistorySortOption.RECENT,
    val recentlyDeletedRide: RideEntity? = null,
    val canLoadMore: Boolean = false,
    val isLoadingMore: Boolean = false
)
