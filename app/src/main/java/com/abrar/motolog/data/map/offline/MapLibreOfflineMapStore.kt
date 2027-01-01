package com.abrar.motolog.data.map.offline

import android.content.Context
import android.util.Log
import com.abrar.motolog.data.map.MapSupport
import com.abrar.motolog.shared.domain.map.MapStyleProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.offline.DownloadProgress
import org.maplibre.compose.offline.DownloadStatus
import org.maplibre.compose.offline.OfflineManager
import org.maplibre.compose.offline.OfflinePack
import org.maplibre.compose.offline.OfflinePackDefinition
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.LineString
import org.maplibre.spatialk.geojson.Position
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** What MotoLog stores with each pack, as JSON in the pack's metadata. */
@Serializable
internal data class PackInfo(
    val id: String,
    val key: String = "",
    val name: String = "Map area",
    val createdAt: Long = 0L,
    val pausedByRider: Boolean = false,
    val allowMobileData: Boolean = false
)

internal object PackInfoCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(info: PackInfo): ByteArray = json.encodeToString(PackInfo.serializer(), info).encodeToByteArray()

    /** Reads stored metadata; a pack MotoLog did not write still gets a stable id. */
    fun decode(bytes: ByteArray?, fallbackId: String): PackInfo =
        bytes?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { json.decodeFromString(PackInfo.serializer(), it.decodeToString()) }.getOrNull() }
            ?: PackInfo(id = fallbackId)
}

/** Turns the library's progress report into what the settings list shows. */
internal fun offlineAreaOf(info: PackInfo, progress: DownloadProgress, lastHealthy: DownloadProgress.Healthy?): OfflineArea {
    val healthy = progress as? DownloadProgress.Healthy ?: lastHealthy
    val bytes = healthy?.completedResourceBytes ?: 0L
    val fraction = healthy?.let {
        when {
            it.status == DownloadStatus.Complete -> 1f
            it.requiredResourceCount > 0 ->
                (it.completedResourceCount.toDouble() / it.requiredResourceCount).coerceIn(0.0, 1.0).toFloat()
            else -> null
        }
    }
    val base = OfflineArea(
        id = info.id, key = info.key, name = info.name, status = OfflineAreaStatus.Checking,
        downloadedBytes = bytes, fraction = fraction, createdAt = info.createdAt
    )
    return when (progress) {
        is DownloadProgress.Healthy -> base.copy(
            status = when (progress.status) {
                DownloadStatus.Complete -> OfflineAreaStatus.Complete
                DownloadStatus.Downloading -> OfflineAreaStatus.Downloading
                DownloadStatus.Paused -> OfflineAreaStatus.Paused
            }
        )
        is DownloadProgress.Error -> base.copy(
            status = OfflineAreaStatus.Problem,
            problem = if (progress.reason == "REASON_CONNECTION") {
                "No internet right now. It carries on when you are back online."
            } else {
                "Some parts did not download. It keeps trying."
            }
        )
        is DownloadProgress.TileLimitExceeded -> base.copy(
            status = OfflineAreaStatus.TooBig,
            problem = "This area is too large to download. Delete it and pick a smaller one."
        )
        DownloadProgress.Unknown -> base
    }
}

/**
 * Downloaded map areas, kept by MapLibre in the same database the maps read, so every map in the
 * app (live map, route preview, ride detail) shows them without internet.
 *
 * Downloads run on MapLibre's own thread for as long as the app process lives, with or without
 * the settings screen open. If Android ends the process, unfinished areas pick up again the next
 * time the app starts (on Wi-Fi, or on mobile data if the rider allowed it for that area).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class MapLibreOfflineMapStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val styleProvider: MapStyleProvider,
    private val conditions: DeviceConditions
) : OfflineMapStore {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)
    private val _areas = MutableStateFlow<List<OfflineArea>>(emptyList())
    override val areas: StateFlow<List<OfflineArea>> = _areas.asStateFlow()

    private val packsById = ConcurrentHashMap<String, OfflinePack>()
    private val infoById = ConcurrentHashMap<String, PackInfo>()
    private val lastHealthy = ConcurrentHashMap<String, DownloadProgress.Healthy>()

    private val manager: Deferred<OfflineManager?> = scope.async(start = CoroutineStart.LAZY) {
        if (!MapSupport.isNativeSupported) return@async null
        try {
            DefaultMapRuntime.instance.offlineManager
        } catch (e: Exception) {
            Log.e(TAG, "Offline maps unavailable", e)
            null
        }
    }

    override val isSupported: Boolean get() = MapSupport.isNativeSupported

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            val m = manager.await() ?: return@launch
            launch { observe(m) }
            resumeUnfinished(m)
        }
    }

    private suspend fun observe(m: OfflineManager) {
        m.packs.flatMapLatest { set ->
            if (set.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(set.map { pack ->
                    combine(pack.metadata, pack.downloadProgress) { meta, progress ->
                        Triple(pack, PackInfoCodec.decode(meta, "pack-${pack.hashCode()}"), progress)
                    }
                }) { it.toList() }
            }
        }.collect { entries ->
            val ids = entries.map { it.second.id }.toSet()
            packsById.keys.retainAll(ids)
            infoById.keys.retainAll(ids)
            lastHealthy.keys.retainAll(ids)
            val list = entries.map { (pack, info, progress) ->
                packsById[info.id] = pack
                infoById[info.id] = info
                if (progress is DownloadProgress.Healthy) lastHealthy[info.id] = progress
                offlineAreaOf(info, progress, lastHealthy[info.id])
            }
            _areas.value = list.sortedBy { it.createdAt }
            OfflineMapRuntime.setHasAreas(context, list.isNotEmpty())
        }
    }

    private suspend fun resumeUnfinished(m: OfflineManager) {
        val packs = m.packs.value
        for (pack in packs) {
            val info = PackInfoCodec.decode(pack.metadata.value, "pack-${pack.hashCode()}")
            if (info.pausedByRider) continue
            val progress = withTimeoutOrNull(10_000) {
                pack.downloadProgress.first { it !is DownloadProgress.Unknown }
            }
            val unfinished = progress is DownloadProgress.Healthy && progress.status == DownloadStatus.Paused
            if (unfinished && (info.allowMobileData || !conditions.isOnMeteredNetwork())) {
                runCatching { m.resume(pack) }.onFailure { Log.w(TAG, "Could not resume ${info.name}", it) }
            }
        }
    }

    private suspend fun requireManager(): OfflineManager {
        start()
        return manager.await() ?: throw IllegalStateException("Offline maps do not work on this phone")
    }

    override suspend fun download(request: OfflineAreaRequest) {
        val m = requireManager()
        val info = PackInfo(
            id = UUID.randomUUID().toString(),
            key = request.key,
            name = request.name,
            createdAt = System.currentTimeMillis(),
            allowMobileData = request.allowMobileData
        )
        val styleUrl = styleProvider.getStyleUrl(false)
        val pixelRatio = context.resources.displayMetrics.density
        val definition = when (val shape = request.shape) {
            is OfflineAreaShape.Box -> OfflinePackDefinition.TilePyramid(
                styleUrl = styleUrl,
                bounds = BoundingBox(shape.bounds.west, shape.bounds.south, shape.bounds.east, shape.bounds.north),
                pixelRatio = pixelRatio,
                minZoom = request.minZoom,
                maxZoom = request.maxZoom
            )
            is OfflineAreaShape.Line -> OfflinePackDefinition.Shape(
                styleUrl = styleUrl,
                shape = LineString(thin(shape.points).map { (lat, lon) -> Position(lon, lat) }),
                pixelRatio = pixelRatio,
                minZoom = request.minZoom,
                maxZoom = request.maxZoom
            )
        }
        // Keep the tile index fixed from now on, so this pack and later map views agree.
        OfflineMapRuntime.setHasAreas(context, true)
        val pack = try {
            m.create(definition, PackInfoCodec.encode(info))
        } catch (e: Exception) {
            if (m.packs.value.isEmpty()) OfflineMapRuntime.setHasAreas(context, false)
            Log.e(TAG, "Could not create offline pack", e)
            throw IllegalStateException("Could not start the download", e)
        }
        m.resume(pack)
    }

    override fun pause(id: String) {
        val pack = packsById[id] ?: return
        scope.launch {
            val m = manager.await() ?: return@launch
            runCatching {
                m.pause(pack)
                infoById[id]?.let { pack.setMetadata(PackInfoCodec.encode(it.copy(pausedByRider = true))) }
            }.onFailure { Log.w(TAG, "Could not pause", it) }
        }
    }

    override fun resume(id: String) {
        val pack = packsById[id] ?: return
        scope.launch {
            val m = manager.await() ?: return@launch
            runCatching {
                m.resume(pack)
                infoById[id]?.let {
                    // Resuming by hand on mobile data counts as agreeing to use it for this area.
                    val allowMobile = it.allowMobileData || conditions.isOnMeteredNetwork()
                    pack.setMetadata(PackInfoCodec.encode(it.copy(pausedByRider = false, allowMobileData = allowMobile)))
                }
            }.onFailure { Log.w(TAG, "Could not resume", it) }
        }
    }

    override suspend fun delete(id: String) {
        val pack = packsById[id] ?: return
        val m = requireManager()
        try {
            m.delete(pack)
        } catch (e: Exception) {
            Log.e(TAG, "Could not delete offline pack", e)
            throw IllegalStateException("Could not delete this area", e)
        }
    }

    companion object {
        private const val TAG = "OfflineMapStore"
        private const val MAX_LINE_POINTS = 2_000

        /** Keeps at most [MAX_LINE_POINTS] points of a route, always including both ends. */
        internal fun thin(points: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
            if (points.size <= MAX_LINE_POINTS) return points
            val step = (points.size + MAX_LINE_POINTS - 1) / MAX_LINE_POINTS
            val kept = points.filterIndexed { i, _ -> i % step == 0 }
            return if (kept.last() == points.last()) kept else kept + points.last()
        }
    }
}
