package com.abrar.motolog.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import kotlinx.coroutines.flow.Flow

/**
 * Read-only queries for ride history filtering and consistent backup snapshots.
 *
 * Kept separate from [RideDao] and [RidePointDao] so adding queries here does not force
 * every hand-written test fake of those DAOs to change. No schema change is involved.
 */
@Dao
interface RideQueryDao {

    /**
     * One page of finished rides with search, bike filter and sort applied in SQL, so the
     * filter covers the whole history rather than only the rides already paged in.
     *
     * @param pattern LIKE pattern (already escaped with '\') matched against the ride name and
     *   the assigned bike's name, or null for no text filter.
     * @param defaultNameHours Local hours (0-23) whose generated default name matches the
     *   query; rides with a blank name started in one of these hours also match.
     * @param sort One of RECENT, LONGEST, FASTEST, DURATION.
     */
    @Query(
        """
        SELECT r.* FROM rides r
        LEFT JOIN bikes b ON b.id = r.bikeId
        WHERE r.status IN ('COMPLETED', 'RECOVERED')
          AND (:bikeId IS NULL OR r.bikeId = :bikeId)
          AND (
            :pattern IS NULL
            OR r.name LIKE :pattern ESCAPE '\'
            OR b.name LIKE :pattern ESCAPE '\'
            OR (
              TRIM(r.name) = ''
              AND CAST(strftime('%H', r.startTime / 1000, 'unixepoch', 'localtime') AS INTEGER) IN (:defaultNameHours)
            )
          )
        ORDER BY
          CASE :sort
            WHEN 'LONGEST' THEN r.distanceMeters
            WHEN 'FASTEST' THEN r.maxSpeedMs
            WHEN 'DURATION' THEN r.movingTimeMs
            ELSE r.startTime
          END DESC,
          r.startTime DESC,
          r.id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    fun observeFinishedRides(
        pattern: String?,
        defaultNameHours: List<Int>,
        bikeId: Long?,
        sort: String,
        limit: Int,
        offset: Int
    ): Flow<List<RideEntity>>

    /**
     * Summary columns of every finished ride, oldest first, for stats and achievements.
     * Reads only the rides table; ride points are never loaded.
     */
    @Query(
        """
        SELECT id, bikeId, startTime, endTime, elapsedTimeMs, distanceMeters, movingTimeMs,
               maxSpeedMs, elevationGainMeters, maxLeanLeftDeg, maxLeanRightDeg
        FROM rides
        WHERE status IN ('COMPLETED', 'RECOVERED')
        ORDER BY startTime ASC, id ASC
        """
    )
    fun observeFinishedRideSummaries(): Flow<List<RideSummaryRow>>

    /** Ids of up to [limit] finished rides; used to tell "no rides at all" from "no matches". */
    @Query("SELECT id FROM rides WHERE status IN ('COMPLETED', 'RECOVERED') LIMIT :limit")
    fun observeFinishedRideIds(limit: Int): Flow<List<Long>>

    /** Highest ride point id, read inside the backup snapshot transaction. */
    @Query("SELECT MAX(id) FROM ride_points")
    suspend fun getMaxPointId(): Long?

    /**
     * Keyset page of points with `afterId < id <= maxId`, in id order. Unlike OFFSET paging,
     * rows deleted or inserted while a backup streams cannot shift the window.
     */
    @Query("SELECT * FROM ride_points WHERE id > :afterId AND id <= :maxId ORDER BY id ASC LIMIT :limit")
    suspend fun getPointsAfterId(afterId: Long, maxId: Long, limit: Int): List<RidePointEntity>
}

/** The columns of [RideEntity] that stats need; see [RideQueryDao.observeFinishedRideSummaries]. */
data class RideSummaryRow(
    val id: Long,
    val bikeId: Long?,
    val startTime: Long,
    val endTime: Long,
    val elapsedTimeMs: Long,
    val distanceMeters: Double,
    val movingTimeMs: Long,
    val maxSpeedMs: Double,
    val elevationGainMeters: Double,
    val maxLeanLeftDeg: Float,
    val maxLeanRightDeg: Float
)
