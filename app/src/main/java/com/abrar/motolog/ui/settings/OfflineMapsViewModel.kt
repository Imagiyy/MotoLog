package com.abrar.motolog.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.abrar.motolog.data.map.offline.DeviceConditions
import com.abrar.motolog.data.map.offline.OfflineArea
import com.abrar.motolog.data.map.offline.OfflineAreaRequest
import com.abrar.motolog.data.map.offline.OfflineAreaShape
import com.abrar.motolog.data.map.offline.OfflineMapMath
import com.abrar.motolog.data.map.offline.OfflineMapPresets
import com.abrar.motolog.data.map.offline.OfflineMapStore
import com.abrar.motolog.domain.repository.NavigationSessionRepository
import com.abrar.motolog.shared.domain.model.PlannedRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/** An area the rider can download, with its rough size. */
data class OfflineAreaOffer(
    val key: String,
    val title: String,
    val subtitle: String,
    val request: OfflineAreaRequest,
    val estimateBytes: Long,
    val alreadyDownloaded: Boolean
)

/** A download waiting for the rider to confirm its size (and mobile data use). */
data class PendingOfflineDownload(val offer: OfflineAreaOffer, val onMobileData: Boolean)

@HiltViewModel
class OfflineMapsViewModel @Inject constructor(
    private val store: OfflineMapStore,
    private val conditions: DeviceConditions,
    navigationSessionRepository: NavigationSessionRepository
) : ViewModel() {

    val isSupported: Boolean = store.isSupported
    val areas: StateFlow<List<OfflineArea>> = store.areas

    private val location = MutableStateFlow(conditions.lastKnownLocation())

    private val activeRoute: Flow<PlannedRoute?> = navigationSessionRepository.observeActiveSessionWithRoute()
        .map { it?.second?.takeIf { route -> route.geometry.size >= 2 } }
        .catch { emit(null) }

    val offers: StateFlow<List<OfflineAreaOffer>> =
        combine(location, activeRoute, store.areas) { loc, route, areas ->
            buildOffers(loc, route, areas)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), buildOffers(location.value, null, store.areas.value))

    private val _pending = MutableStateFlow<PendingOfflineDownload?>(null)
    val pending: StateFlow<PendingOfflineDownload?> = _pending.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        store.start()
    }

    /** Picks up a new position, for "Around you". */
    fun refreshLocation() {
        location.value = conditions.lastKnownLocation() ?: location.value
    }

    fun choose(offer: OfflineAreaOffer) {
        if (offer.alreadyDownloaded) return
        _pending.value = PendingOfflineDownload(offer, conditions.isOnMeteredNetwork())
    }

    fun cancelDownload() {
        _pending.value = null
    }

    fun confirmDownload() {
        val pending = _pending.value ?: return
        _pending.value = null
        viewModelScope.launch {
            try {
                store.download(pending.offer.request.copy(allowMobileData = pending.onMobileData))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(e.message ?: "Could not start the download")
            }
        }
    }

    fun pause(id: String) = store.pause(id)

    fun resume(id: String) = store.resume(id)

    fun delete(id: String) {
        viewModelScope.launch {
            try {
                store.delete(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(e.message ?: "Could not delete this area")
            }
        }
    }

    companion object {
        const val KEY_AROUND_ME = "around_me"
        const val ROUTE_KEY_PREFIX = "route:"

        /** The offers to show: around the rider, whole states, and the active route if any. */
        fun buildOffers(
            location: Pair<Double, Double>?,
            route: PlannedRoute?,
            areas: List<OfflineArea>
        ): List<OfflineAreaOffer> {
            val taken = areas.map { it.key }.toSet()
            val extra = if (areas.isEmpty()) OfflineMapMath.FIRST_AREA_EXTRA_BYTES else 0L
            val minZoom = OfflineMapMath.MIN_ZOOM
            val maxZoom = OfflineMapMath.MAX_ZOOM
            return buildList {
                if (location != null) {
                    val (lat, lon) = location
                    val bounds = OfflineMapMath.boundsAround(lat, lon, OfflineMapPresets.AROUND_ME_RADIUS_KM)
                    add(
                        OfflineAreaOffer(
                            key = KEY_AROUND_ME,
                            title = "Around you",
                            subtitle = "About 50 km in every direction from where you are",
                            request = OfflineAreaRequest(
                                key = KEY_AROUND_ME,
                                name = String.format(Locale.US, "Around %.2f° N, %.2f° E", lat, lon),
                                shape = OfflineAreaShape.Box(bounds)
                            ),
                            estimateBytes = OfflineMapMath.estimateBytes(bounds, minZoom, maxZoom) + extra,
                            alreadyDownloaded = false
                        )
                    )
                }
                if (route != null) {
                    val key = ROUTE_KEY_PREFIX + route.id
                    val points = route.geometry.map { it.latitude to it.longitude }
                    val km = (route.totalDistanceMeters / 1000.0).toInt()
                    add(
                        OfflineAreaOffer(
                            key = key,
                            title = "Along your current route",
                            subtitle = "The map along the roads you are following ($km km)",
                            request = OfflineAreaRequest(key = key, name = "Route ($km km)", shape = OfflineAreaShape.Line(points)),
                            estimateBytes = OfflineMapMath.estimateBytesAlongLine(points, minZoom, maxZoom) + extra,
                            alreadyDownloaded = key in taken
                        )
                    )
                }
                OfflineMapPresets.states.forEach { preset ->
                    add(
                        OfflineAreaOffer(
                            key = preset.key,
                            title = preset.name,
                            subtitle = "The whole state",
                            request = OfflineAreaRequest(key = preset.key, name = preset.name, shape = OfflineAreaShape.Box(preset.bounds)),
                            estimateBytes = OfflineMapMath.estimateBytes(preset.bounds, minZoom, maxZoom) + extra,
                            alreadyDownloaded = preset.key in taken
                        )
                    )
                }
            }
        }
    }
}
