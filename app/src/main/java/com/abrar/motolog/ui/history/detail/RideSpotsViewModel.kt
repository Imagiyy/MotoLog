package com.abrar.motolog.ui.history.detail

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.data.photo.RidePhotoStore
import com.abrar.motolog.domain.repository.NavigationSessionRepository
import com.abrar.motolog.domain.repository.PhotoImportResult
import com.abrar.motolog.domain.repository.SpotRepository
import com.abrar.motolog.shared.domain.model.Destination
import com.abrar.motolog.shared.domain.model.DestinationSourceType
import com.abrar.motolog.ui.navigation.RideDetailRoute
import com.abrar.motolog.ui.util.FormatUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Spots and photos of one ride, kept apart from [RideDetailViewModel] so the ride page
 * stays readable.
 */
@HiltViewModel
class RideSpotsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val spotRepository: SpotRepository,
    private val photoStore: RidePhotoStore?,
    private val navigationSessionRepository: NavigationSessionRepository?
) : ViewModel() {

    sealed interface Event {
        data class Message(val text: String) : Event
        /** The spot was saved as a place; open the destination screen. */
        data object OpenDestinations : Event
    }

    private val rideId: Long = runCatching {
        savedStateHandle.toRoute<RideDetailRoute>().rideId
    }.getOrElse {
        savedStateHandle.get<Long>("rideId") ?: -1L
    }

    val spots: StateFlow<List<RideSpotEntity>> =
        (if (rideId > 0) spotRepository.observeSpots(rideId) else flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private val _isAddingPhotos = MutableStateFlow(false)
    val isAddingPhotos: StateFlow<Boolean> = _isAddingPhotos.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty() || rideId <= 0) return
        viewModelScope.launch {
            _isAddingPhotos.value = true
            val result = try {
                spotRepository.addPhotos(rideId, uris)
            } finally {
                _isAddingPhotos.value = false
            }
            _events.send(Event.Message(photoResultMessage(result)))
        }
    }

    fun updateNote(spotId: Long, note: String) {
        viewModelScope.launch { spotRepository.updateNote(spotId, note) }
    }

    fun deleteSpot(spotId: Long) {
        viewModelScope.launch { spotRepository.deleteSpot(spotId) }
    }

    /** Saves the spot as a favourite place so it can be picked as a destination. */
    fun useAsDestination(spot: RideSpotEntity) {
        val lat = spot.latitude ?: return
        val lon = spot.longitude ?: return
        val repo = navigationSessionRepository ?: return
        viewModelScope.launch {
            val name = spot.note.ifBlank { "Spot from ${FormatUtils.formatDateTime(spot.timestampMs)}" }
            repo.saveDestination(
                Destination(
                    id = "spot-${spot.id}",
                    latitude = lat,
                    longitude = lon,
                    displayName = name,
                    sourceType = DestinationSourceType.SAVED,
                    createdAtTimestamp = System.currentTimeMillis()
                ),
                isFavorite = true
            )
            _events.send(Event.Message("Saved to your places"))
            _events.send(Event.OpenDestinations)
        }
    }

    suspend fun loadBitmap(fileName: String, maxSidePx: Int): Bitmap? {
        val store = photoStore ?: return null
        return withContext(Dispatchers.IO) { runCatching { store.loadBitmap(fileName, maxSidePx) }.getOrNull() }
    }

    internal companion object {
        fun photoResultMessage(result: PhotoImportResult): String {
            val added = result.added
            val parts = mutableListOf<String>()
            when {
                added == 0 -> parts += "No photos added"
                added == 1 -> parts += "1 photo added"
                else -> parts += "$added photos added"
            }
            val unplaced = added - result.placed
            if (added > 0 && unplaced > 0) {
                parts += if (unplaced == added) {
                    if (added == 1) "no location found" else "no locations found"
                } else {
                    "$unplaced without a location"
                }
            }
            if (result.failed > 0) parts += "${result.failed} could not be read"
            return parts.joinToString(", ")
        }
    }
}
