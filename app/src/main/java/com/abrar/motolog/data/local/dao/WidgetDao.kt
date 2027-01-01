package com.abrar.motolog.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.abrar.motolog.widget.WeekRide
import kotlinx.coroutines.flow.Flow

/**
 * Small read-only queries for the home-screen widget. Kept apart from [RideDao] so the
 * hand-written test fakes of that DAO do not have to change. No schema change is involved.
 */
@Dao
interface WidgetDao {

    /** Start time and distance of finished rides that started at or after [sinceMillis]. */
    @Query(
        "SELECT startTime, distanceMeters FROM rides " +
            "WHERE status IN ('COMPLETED', 'RECOVERED') AND startTime >= :sinceMillis"
    )
    suspend fun getFinishedRidesSince(sinceMillis: Long): List<WeekRide>

    /** The most recent finished ride. */
    @Query(
        "SELECT name, startTime, distanceMeters FROM rides " +
            "WHERE status IN ('COMPLETED', 'RECOVERED') ORDER BY startTime DESC LIMIT 1"
    )
    suspend fun getLastFinishedRide(): WidgetLastRideRow?

    /**
     * Changes whenever a finished ride is added, removed, renamed or edited, so the widget can
     * refresh its idle numbers. Writes to the ride being recorded do not change it.
     */
    @Query(
        "SELECT COUNT(*) AS rideCount, COALESCE(SUM(distanceMeters), 0) AS totalDistanceMeters, " +
            "COALESCE(MAX(startTime), 0) AS latestStartTime, " +
            "COALESCE((SELECT name FROM rides WHERE status IN ('COMPLETED', 'RECOVERED') " +
            "ORDER BY startTime DESC LIMIT 1), '') AS latestName " +
            "FROM rides WHERE status IN ('COMPLETED', 'RECOVERED')"
    )
    fun observeFinishedRidesFingerprint(): Flow<FinishedRidesFingerprint>
}

data class WidgetLastRideRow(val name: String, val startTime: Long, val distanceMeters: Double)

data class FinishedRidesFingerprint(
    val rideCount: Int,
    val totalDistanceMeters: Double,
    val latestStartTime: Long,
    val latestName: String
)
