package com.abrar.motolog.domain.repository

import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.shared.domain.util.RideNameGenerator
import java.time.LocalDate
import java.time.ZoneId

/** Sort orders for the ride history list. All are descending. */
enum class RideHistorySort {
    RECENT,
    LONGEST,
    FASTEST,
    DURATION
}

/**
 * Search, bike filter and sort for the ride history list, applied by the repository
 * (in SQL for the Room implementation) rather than to whatever page is already loaded.
 */
data class RideHistoryQuery(
    val searchQuery: String = "",
    val bikeId: Long? = null,
    val sort: RideHistorySort = RideHistorySort.RECENT
) {
    private val normalizedSearch: String get() = searchQuery.trim()

    /** LIKE pattern for the search text (escaped with '\'), or null when there is no search. */
    fun likePattern(): String? {
        val text = normalizedSearch
        if (text.isEmpty()) return null
        val escaped = buildString(text.length + 2) {
            for (c in text) {
                if (c == '\\' || c == '%' || c == '_') append('\\')
                append(c)
            }
        }
        return "%$escaped%"
    }

    /**
     * Local hours whose generated default ride name ("Morning ride", ...) contains the search
     * text, so rides that were never named can still be found by the name the list shows.
     */
    fun defaultNameHours(): List<Int> {
        val text = normalizedSearch.lowercase()
        if (text.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        return (0 until 24).filter { hour ->
            // Any instant in that local hour yields the name the list shows for it.
            val sampleMs = today.atTime(hour, 30).atZone(zone).toInstant().toEpochMilli()
            RideNameGenerator.defaultNameForTimestamp(sampleMs)
                .lowercase()
                .contains(text)
        }
    }

    /** In-memory equivalent of the SQL filter, for repositories without a database. */
    fun matches(ride: RideEntity, bikeNamesById: Map<Long, String> = emptyMap()): Boolean {
        if (bikeId != null && ride.bikeId != bikeId) return false
        val text = normalizedSearch.lowercase()
        if (text.isEmpty()) return true
        val title = ride.name.ifBlank { RideNameGenerator.defaultNameForTimestamp(ride.startTime) }.lowercase()
        val bikeName = ride.bikeId?.let { bikeNamesById[it] }?.lowercase().orEmpty()
        return title.contains(text) || bikeName.contains(text)
    }

    /** Same ordering as the SQL query: chosen metric, then newest first, then id. */
    val comparator: Comparator<RideEntity>
        get() {
            val primary: Comparator<RideEntity> = when (sort) {
                RideHistorySort.RECENT -> compareByDescending { it.startTime }
                RideHistorySort.LONGEST -> compareByDescending { it.distanceMeters }
                RideHistorySort.FASTEST -> compareByDescending { it.maxSpeedMs }
                RideHistorySort.DURATION -> compareByDescending { it.movingTimeMs }
            }
            return primary
                .thenByDescending { it.startTime }
                .thenByDescending { it.id }
        }
}
