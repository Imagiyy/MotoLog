package com.abrar.motolog.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * A place the rider marked during a ride, or a photo added to a ride afterwards.
 *
 * A spot with [photoPath] is a photo; its location may be unknown (null latitude/longitude)
 * when the picture had no GPS data and its time did not fall inside the ride.
 */
@Serializable
@Entity(
    tableName = "ride_spots",
    foreignKeys = [
        ForeignKey(
            entity = RideEntity::class,
            parentColumns = ["id"],
            childColumns = ["rideId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("rideId")]
)
data class RideSpotEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Ride the spot belongs to; null for a spot kept without a ride. */
    val rideId: Long?,
    val latitude: Double?,
    val longitude: Double?,
    /** When the spot was marked, or when the photo was taken (epoch ms). */
    val timestampMs: Long,
    @ColumnInfo(defaultValue = "")
    val note: String = "",
    /** File name inside filesDir/photos/, or null for a plain spot. */
    val photoPath: String? = null,
    val createdAt: Long
) {
    val isPhoto: Boolean get() = photoPath != null
    val hasLocation: Boolean get() = latitude != null && longitude != null
}

/** A ride point reduced to what photo placement needs. */
data class TimedLocation(
    val timestamp: Long,
    val latitude: Double,
    val longitude: Double
)
