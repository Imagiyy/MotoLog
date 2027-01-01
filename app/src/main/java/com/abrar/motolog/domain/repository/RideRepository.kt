package com.abrar.motolog.domain.repository

import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.stats.RideSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Repository interface for accessing and managing completed and recovered rides.
 */
interface RideRepository {

    /**
     * Flow of all finished (COMPLETED and RECOVERED) rides, sorted newest first.
     * Excludes currently ACTIVE rides and rides pending deletion in the undo window.
     */
    fun getFinishedRides(): Flow<List<RideEntity>>

    /**
     * Loads one bounded history page. Implementations should apply pagination in
     * the database so older rides do not all occupy memory at once.
     */
    fun getFinishedRidesPage(offset: Int, limit: Int): Flow<List<RideEntity>> =
        getFinishedRides().map { it.drop(offset).take(limit) }

    /**
     * One page of finished rides with [query]'s search, bike filter and sort applied across
     * the whole history. The default works in memory; the Room implementation uses SQL.
     */
    fun getFinishedRidesFiltered(query: RideHistoryQuery, offset: Int, limit: Int): Flow<List<RideEntity>> =
        getFinishedRides().map { rides ->
            rides.filter { query.matches(it) }
                .sortedWith(query.comparator)
                .drop(offset)
                .take(limit)
        }

    /** Whether any finished ride exists (outside the undo window), regardless of filters. */
    fun hasFinishedRides(): Flow<Boolean> = getFinishedRides().map { it.isNotEmpty() }

    /**
     * Summary columns of every finished ride (outside the undo window), oldest first, for
     * stats and achievements. The Room implementation reads only the needed columns.
     */
    fun observeRideSummaries(): Flow<List<RideSummary>> =
        getFinishedRides().map { rides ->
            rides.map { it.toRideSummary() }.sortedWith(compareBy<RideSummary> { it.startEpochMs }.thenBy { it.id })
        }

    /**
     * Fetches a single ride by ID.
     */
    suspend fun getRideById(rideId: Long): RideEntity?

    /**
     * Loads all recorded GPS points for a ride converted to pure domain [GpsPoint] objects.
     */
    suspend fun getPointsForRide(rideId: Long): List<GpsPoint>

    /**
     * Updates the name of an existing ride.
     */
    suspend fun renameRide(rideId: Long, newName: String)

    /**
     * Marks a ride for deletion (hides it from the finished rides Flow while the Undo snackbar is visible).
     */
    suspend fun markForDeletion(rideId: Long)

    /**
     * Cancels pending deletion, restoring the ride immediately to the finished rides Flow.
     */
    suspend fun undoDeletion(rideId: Long)

    /**
     * Permanently deletes the ride and all associated GPS points from the database.
     */
    suspend fun commitDeletion(rideId: Long)
}
