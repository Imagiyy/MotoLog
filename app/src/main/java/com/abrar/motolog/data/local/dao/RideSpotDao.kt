package com.abrar.motolog.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.data.local.entity.TimedLocation
import kotlinx.coroutines.flow.Flow

@Dao
interface RideSpotDao {

    @Insert
    suspend fun insert(spot: RideSpotEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(spots: List<RideSpotEntity>)

    @Query("SELECT * FROM ride_spots WHERE rideId = :rideId ORDER BY timestampMs ASC, id ASC")
    fun observeForRide(rideId: Long): Flow<List<RideSpotEntity>>

    @Query("SELECT * FROM ride_spots WHERE rideId = :rideId ORDER BY timestampMs ASC, id ASC")
    suspend fun getForRide(rideId: Long): List<RideSpotEntity>

    @Query("SELECT * FROM ride_spots WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RideSpotEntity?

    @Query("UPDATE ride_spots SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String)

    @Query("DELETE FROM ride_spots WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ride_spots WHERE rideId = :rideId")
    suspend fun deleteForRide(rideId: Long)

    @Query("SELECT * FROM ride_spots ORDER BY id ASC")
    suspend fun getAllOnce(): List<RideSpotEntity>

    @Query("DELETE FROM ride_spots")
    suspend fun clearAll()

    /** Last recorded point at or before [timeMs] (uses the rideId+timestamp index). */
    @Query(
        "SELECT timestamp, latitude, longitude FROM ride_points " +
            "WHERE rideId = :rideId AND timestamp <= :timeMs AND isGap = 0 ORDER BY timestamp DESC LIMIT 1"
    )
    suspend fun pointAtOrBefore(rideId: Long, timeMs: Long): TimedLocation?

    /** First recorded point at or after [timeMs]. */
    @Query(
        "SELECT timestamp, latitude, longitude FROM ride_points " +
            "WHERE rideId = :rideId AND timestamp >= :timeMs AND isGap = 0 ORDER BY timestamp ASC LIMIT 1"
    )
    suspend fun pointAtOrAfter(rideId: Long, timeMs: Long): TimedLocation?
}
