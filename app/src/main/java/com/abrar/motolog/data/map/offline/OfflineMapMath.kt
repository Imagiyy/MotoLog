package com.abrar.motolog.data.map.offline

import java.util.Locale
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/** A latitude/longitude box, in degrees. */
data class GeoBounds(val west: Double, val south: Double, val east: Double, val north: Double) {
    init {
        require(west <= east && south <= north) { "Bounds must run west to east and south to north" }
    }
}

/**
 * Tile counting and rough size estimates for offline map areas.
 *
 * OpenFreeMap serves vector tiles up to zoom 14 only; the map draws anything closer by
 * stretching zoom-14 tiles, so a pack never needs more than that.
 */
object OfflineMapMath {
    const val MAX_ZOOM = 14
    const val MIN_ZOOM = 0

    /**
     * The map text fonts, icons and style downloaded with the first area and shared by all later
     * ones (non-Latin fonts such as Tamil are included; Chinese, Japanese and Korean are skipped).
     */
    const val FIRST_AREA_EXTRA_BYTES = 10_000_000L

    private const val MAX_LATITUDE = 85.05112878

    /**
     * Average vector tile size by zoom, measured on OpenFreeMap tiles sampled across Tamil Nadu and
     * Kerala (sea and countryside included, which keeps the deep zooms small). Cities are denser,
     * so these are rough.
     */
    private val averageTileBytes = mapOf(
        0 to 60_000L, 1 to 60_000L, 2 to 60_000L, 3 to 60_000L, 4 to 60_000L, 5 to 60_000L,
        6 to 80_000L, 7 to 90_000L, 8 to 100_000L, 9 to 80_000L, 10 to 65_000L,
        11 to 32_000L, 12 to 26_000L, 13 to 7_000L, 14 to 10_000L
    )

    fun averageTileBytes(zoom: Int): Long = averageTileBytes[zoom.coerceIn(0, MAX_ZOOM)]!!

    fun tileX(longitude: Double, zoom: Int): Int {
        val n = 1 shl zoom
        val x = floor((longitude + 180.0) / 360.0 * n).toInt()
        return x.coerceIn(0, n - 1)
    }

    fun tileY(latitude: Double, zoom: Int): Int {
        val n = 1 shl zoom
        val lat = latitude.coerceIn(-MAX_LATITUDE, MAX_LATITUDE) * PI / 180.0
        val y = floor((1.0 - asinh(tan(lat)) / PI) / 2.0 * n).toInt()
        return y.coerceIn(0, n - 1)
    }

    /** Tiles covering [bounds] at one zoom. */
    fun tileCount(bounds: GeoBounds, zoom: Int): Long {
        val xs = tileX(bounds.east, zoom) - tileX(bounds.west, zoom) + 1
        val ys = tileY(bounds.south, zoom) - tileY(bounds.north, zoom) + 1
        return xs.toLong() * ys.toLong()
    }

    /** Tiles covering [bounds] over every zoom from [minZoom] to [maxZoom]. */
    fun tileCount(bounds: GeoBounds, minZoom: Int, maxZoom: Int): Long =
        (minZoom..maxZoom).sumOf { tileCount(bounds, it) }

    /**
     * Tiles a line passes through at one zoom; [points] are (latitude, longitude). Segments are
     * walked in steps of a quarter tile so no tile on the way is skipped.
     */
    fun tileCountAlongLine(points: List<Pair<Double, Double>>, zoom: Int): Long {
        if (points.isEmpty()) return 0
        val n = 1 shl zoom
        val step = 360.0 / n / 4.0
        val tiles = HashSet<Long>()
        fun add(lat: Double, lon: Double) {
            tiles.add(tileX(lon, zoom).toLong() * n + tileY(lat, zoom))
        }
        add(points[0].first, points[0].second)
        for (i in 1 until points.size) {
            val (lat0, lon0) = points[i - 1]
            val (lat1, lon1) = points[i]
            val span = max(kotlin.math.abs(lat1 - lat0), kotlin.math.abs(lon1 - lon0))
            val steps = max(1, (span / step).toInt() + 1)
            for (s in 1..steps) {
                val t = s.toDouble() / steps
                add(lat0 + (lat1 - lat0) * t, lon0 + (lon1 - lon0) * t)
            }
        }
        return tiles.size.toLong()
    }

    fun estimateBytes(bounds: GeoBounds, minZoom: Int, maxZoom: Int): Long =
        (minZoom..maxZoom).sumOf { tileCount(bounds, it) * averageTileBytes(it) }

    fun estimateBytesAlongLine(points: List<Pair<Double, Double>>, minZoom: Int, maxZoom: Int): Long =
        (minZoom..maxZoom).sumOf { tileCountAlongLine(points, it) * averageTileBytes(it) }

    /** A square box reaching [radiusKm] north, south, east and west of a point. */
    fun boundsAround(latitude: Double, longitude: Double, radiusKm: Double): GeoBounds {
        val dLat = radiusKm / 111.32
        val cosLat = max(cos(latitude * PI / 180.0), 0.01)
        val dLon = radiusKm / (111.32 * cosLat)
        return GeoBounds(
            west = max(-180.0, longitude - dLon),
            south = max(-MAX_LATITUDE, latitude - dLat),
            east = min(180.0, longitude + dLon),
            north = min(MAX_LATITUDE, latitude + dLat)
        )
    }

    /** "850 KB", "35 MB", "1.2 GB". */
    fun formatSize(bytes: Long): String = when {
        bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
        bytes >= 10_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
        bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
        bytes > 0L -> String.format(Locale.US, "%.0f KB", max(1.0, bytes / 1_000.0))
        else -> "0 KB"
    }

    /**
     * A size estimate for display, rounded so it does not look more exact than it is:
     * "about 40 MB", "about 700 MB", "about 1.3 GB".
     */
    fun formatEstimate(bytes: Long): String {
        val mb = bytes / 1_000_000.0
        val rounded = when {
            mb < 1 -> return "under 1 MB"
            mb < 20 -> return "about ${mb.toInt().coerceAtLeast(1)} MB"
            mb < 100 -> (mb / 5).toInt() * 5
            mb < 1000 -> (mb / 10).toInt() * 10
            else -> return "about " + String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
        }
        return "about $rounded MB"
    }
}

/** Ready-made areas the rider can download. */
object OfflineMapPresets {
    /** Roughly 50 km each way from the rider. */
    const val AROUND_ME_RADIUS_KM = 50.0

    data class Preset(val key: String, val name: String, val bounds: GeoBounds)

    /** Tamil Nadu, with Puducherry and Karaikal, plus a small margin. */
    val TAMIL_NADU = Preset("state_tn", "Tamil Nadu", GeoBounds(west = 76.2, south = 8.0, east = 80.4, north = 13.6))

    /** Kerala, with Mahe, plus a small margin. */
    val KERALA = Preset("state_kl", "Kerala", GeoBounds(west = 74.8, south = 8.1, east = 77.5, north = 12.8))

    val states = listOf(TAMIL_NADU, KERALA)
}
