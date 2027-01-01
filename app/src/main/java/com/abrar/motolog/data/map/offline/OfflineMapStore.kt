package com.abrar.motolog.data.map.offline

import kotlinx.coroutines.flow.StateFlow

enum class OfflineAreaStatus { Checking, Downloading, Paused, Complete, Problem, TooBig }

/** One downloaded (or downloading) map area as the rider sees it. */
data class OfflineArea(
    val id: String,
    /** Which offer created it ("around_me", "state_tn", "route"), so the offer can show as taken. */
    val key: String,
    val name: String,
    val status: OfflineAreaStatus,
    /** Bytes downloaded so far, which is also what the area takes on the phone. */
    val downloadedBytes: Long,
    /** 0..1 while downloading or paused, null when not known yet. */
    val fraction: Float?,
    /** Why the download is struggling, for [OfflineAreaStatus.Problem]. */
    val problem: String? = null,
    val createdAt: Long = 0L
)

sealed interface OfflineAreaShape {
    data class Box(val bounds: GeoBounds) : OfflineAreaShape
    /** A route line as (latitude, longitude); the pack covers the tiles the line crosses. */
    data class Line(val points: List<Pair<Double, Double>>) : OfflineAreaShape
}

data class OfflineAreaRequest(
    val key: String,
    val name: String,
    val shape: OfflineAreaShape,
    val minZoom: Int = OfflineMapMath.MIN_ZOOM,
    val maxZoom: Int = OfflineMapMath.MAX_ZOOM,
    /** Whether the rider agreed to use mobile data; lets the download pick up again after a restart. */
    val allowMobileData: Boolean = false
)

/** Downloaded map areas for the map screens to use without internet. */
interface OfflineMapStore {
    /** False when this phone cannot run the map engine at all. */
    val isSupported: Boolean
    val areas: StateFlow<List<OfflineArea>>

    /** Opens the offline database and picks up unfinished downloads. Safe to call more than once. */
    fun start()

    /** Registers the area and starts downloading it. Throws with a readable message on failure. */
    suspend fun download(request: OfflineAreaRequest)
    fun pause(id: String)
    fun resume(id: String)
    suspend fun delete(id: String)
}
