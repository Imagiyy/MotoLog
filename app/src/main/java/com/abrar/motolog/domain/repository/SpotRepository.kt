package com.abrar.motolog.domain.repository

import android.net.Uri
import com.abrar.motolog.data.local.entity.RideSpotEntity
import kotlinx.coroutines.flow.Flow

/** Result of adding picked photos to a ride. */
data class PhotoImportResult(
    val added: Int,
    /** Of [added], how many got a place on the map. */
    val placed: Int,
    val failed: Int
)

/**
 * Spots marked during a ride and photos added to it afterwards.
 */
interface SpotRepository {

    fun observeSpots(rideId: Long): Flow<List<RideSpotEntity>>

    /** Saves a spot at the given place and time; returns its id. */
    suspend fun markSpot(rideId: Long?, latitude: Double, longitude: Double, timestampMs: Long): Long

    suspend fun updateNote(spotId: Long, note: String)

    /** Deletes the spot and, for a photo, its file. */
    suspend fun deleteSpot(spotId: Long)

    /** Copies the picked images into app storage and places each one on the ride. */
    suspend fun addPhotos(rideId: Long, uris: List<Uri>): PhotoImportResult

    /** Deletes every spot of the ride together with its photo files. */
    suspend fun deleteAllForRide(rideId: Long)
}
