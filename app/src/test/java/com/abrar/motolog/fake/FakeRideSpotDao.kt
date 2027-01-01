package com.abrar.motolog.fake

import com.abrar.motolog.data.local.dao.RideSpotDao
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.data.local.entity.TimedLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [RideSpotDao]; ride points for photo placement come from [points]. */
class FakeRideSpotDao : RideSpotDao {
    val spots = MutableStateFlow<List<RideSpotEntity>>(emptyList())
    val points = mutableMapOf<Long, List<TimedLocation>>()
    private var nextId = 1L

    override suspend fun insert(spot: RideSpotEntity): Long {
        val id = if (spot.id > 0) spot.id else nextId++
        spots.value = spots.value.filterNot { it.id == id } + spot.copy(id = id)
        return id
    }

    override suspend fun insertAll(spots: List<RideSpotEntity>) {
        spots.forEach { insert(it) }
    }

    override fun observeForRide(rideId: Long): Flow<List<RideSpotEntity>> =
        spots.map { list -> list.filter { it.rideId == rideId }.sortedBy { it.timestampMs } }

    override suspend fun getForRide(rideId: Long): List<RideSpotEntity> =
        spots.value.filter { it.rideId == rideId }.sortedBy { it.timestampMs }

    override suspend fun getById(id: Long): RideSpotEntity? = spots.value.firstOrNull { it.id == id }

    override suspend fun updateNote(id: Long, note: String) {
        spots.value = spots.value.map { if (it.id == id) it.copy(note = note) else it }
    }

    override suspend fun deleteById(id: Long) {
        spots.value = spots.value.filterNot { it.id == id }
    }

    override suspend fun deleteForRide(rideId: Long) {
        spots.value = spots.value.filterNot { it.rideId == rideId }
    }

    override suspend fun getAllOnce(): List<RideSpotEntity> = spots.value.sortedBy { it.id }

    override suspend fun clearAll() {
        spots.value = emptyList()
    }

    override suspend fun pointAtOrBefore(rideId: Long, timeMs: Long): TimedLocation? =
        points[rideId].orEmpty().filter { it.timestamp <= timeMs }.maxByOrNull { it.timestamp }

    override suspend fun pointAtOrAfter(rideId: Long, timeMs: Long): TimedLocation? =
        points[rideId].orEmpty().filter { it.timestamp >= timeMs }.minByOrNull { it.timestamp }
}
