package com.abrar.motolog.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.domain.repository.SpotRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Saves the rider's current place with one tap while a ride is recording. */
@HiltViewModel
class MarkSpotViewModel @Inject constructor(
    private val trackingRepository: TrackingRepository,
    private val spotRepository: SpotRepository
) : ViewModel() {

    enum class Result { SAVED, NO_LOCATION, NOT_RECORDING }

    /** Overridable in tests. */
    internal var nowMs: () -> Long = { System.currentTimeMillis() }

    private val _results = Channel<Result>(Channel.BUFFERED)
    val results: Flow<Result> = _results.receiveAsFlow()

    fun markSpot() {
        val state = trackingRepository.sessionState.value as? TrackingSessionState.Tracking
        if (state == null) {
            _results.trySend(Result.NOT_RECORDING)
            return
        }
        val lat = state.latitude
        val lon = state.longitude
        if (lat == null || lon == null) {
            _results.trySend(Result.NO_LOCATION)
            return
        }
        // Position and time are taken at the tap, before any I/O.
        val time = nowMs()
        viewModelScope.launch {
            spotRepository.markSpot(state.rideId, lat, lon, time)
            _results.send(Result.SAVED)
        }
    }
}
