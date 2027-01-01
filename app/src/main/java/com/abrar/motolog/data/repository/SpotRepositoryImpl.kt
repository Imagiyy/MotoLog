package com.abrar.motolog.data.repository

import android.net.Uri
import com.abrar.motolog.data.local.dao.RideSpotDao
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.data.photo.RidePhotoStore
import com.abrar.motolog.domain.engine.PhotoPlacement
import com.abrar.motolog.domain.repository.PhotoImportResult
import com.abrar.motolog.domain.repository.SpotRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpotRepositoryImpl @Inject constructor(
    private val spotDao: RideSpotDao,
    private val photoStore: RidePhotoStore
) : SpotRepository {

    /** Overridable in tests. */
    internal var nowMs: () -> Long = { System.currentTimeMillis() }

    override fun observeSpots(rideId: Long): Flow<List<RideSpotEntity>> = spotDao.observeForRide(rideId)

    override suspend fun markSpot(rideId: Long?, latitude: Double, longitude: Double, timestampMs: Long): Long =
        withContext(Dispatchers.IO) {
            spotDao.insert(
                RideSpotEntity(
                    rideId = rideId,
                    latitude = latitude,
                    longitude = longitude,
                    timestampMs = timestampMs,
                    createdAt = nowMs()
                )
            )
        }

    override suspend fun updateNote(spotId: Long, note: String) = withContext(Dispatchers.IO) {
        spotDao.updateNote(spotId, cleanNote(note))
    }

    override suspend fun deleteSpot(spotId: Long) = withContext(Dispatchers.IO) {
        val spot = spotDao.getById(spotId) ?: return@withContext
        spotDao.deleteById(spotId)
        photoStore.delete(spot.photoPath)
    }

    override suspend fun addPhotos(rideId: Long, uris: List<Uri>): PhotoImportResult = withContext(Dispatchers.IO) {
        var added = 0
        var placed = 0
        var failed = 0
        val zone = ZoneId.systemDefault()
        for (uri in uris) {
            try {
                val stored = photoStore.importPhoto(uri, zone)
                if (stored == null) {
                    failed++
                    continue
                }
                val takenAt = stored.metadata.takenAtMs
                val nearby = if (takenAt != null) {
                    listOfNotNull(spotDao.pointAtOrBefore(rideId, takenAt), spotDao.pointAtOrAfter(rideId, takenAt))
                } else {
                    emptyList()
                }
                val placement = PhotoPlacement.place(
                    photoLatitude = stored.metadata.latitude,
                    photoLongitude = stored.metadata.longitude,
                    photoTimeMs = takenAt,
                    nearestPoints = nearby
                )
                val now = nowMs()
                spotDao.insert(
                    RideSpotEntity(
                        rideId = rideId,
                        latitude = placement.latitude,
                        longitude = placement.longitude,
                        timestampMs = takenAt ?: now,
                        photoPath = stored.fileName,
                        createdAt = now
                    )
                )
                added++
                if (placement.source != PhotoPlacement.Source.NONE) placed++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
            }
        }
        PhotoImportResult(added = added, placed = placed, failed = failed)
    }

    override suspend fun deleteAllForRide(rideId: Long) = withContext(Dispatchers.IO) {
        val photos = spotDao.getForRide(rideId).mapNotNull { it.photoPath }
        spotDao.deleteForRide(rideId)
        photos.forEach { photoStore.delete(it) }
    }

    companion object {
        const val MAX_NOTE_LENGTH = 200

        fun cleanNote(note: String): String =
            note.replace(Regex("\\s+"), " ").trim().take(MAX_NOTE_LENGTH)
    }
}
