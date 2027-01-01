package com.abrar.motolog.domain.engine

import com.abrar.motolog.data.local.entity.TimedLocation
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.abs

/**
 * Decides where a photo goes on a ride. Pure logic, so it can be tested without Android.
 *
 * Order: the photo's own GPS position, else the ride position closest in time to when the
 * photo was taken, else no position at all.
 */
object PhotoPlacement {

    /** A photo taken this long before the first point or after the last still matches the ride. */
    const val DEFAULT_MATCH_TOLERANCE_MS: Long = 10 * 60 * 1000L

    enum class Source { PHOTO_GPS, RIDE_TIME, NONE }

    data class Placement(
        val latitude: Double?,
        val longitude: Double?,
        val source: Source
    )

    private val EXIF_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /**
     * Turns EXIF DateTimeOriginal ("2026:05:01 14:03:22", the camera's local wall-clock time) into
     * epoch ms. Uses OffsetTimeOriginal ("+05:30") when the camera wrote one, else [deviceZone].
     * Returns null for missing or unreadable values (some cameras write blanks or zeros).
     */
    fun parseExifDateTime(dateTime: String?, offset: String?, deviceZone: ZoneId): Long? {
        val text = dateTime?.trim()?.takeIf { it.length >= 19 }?.substring(0, 19) ?: return null
        val local = try {
            LocalDateTime.parse(text, EXIF_FORMAT)
        } catch (e: DateTimeParseException) {
            return null
        }
        val zone: ZoneId = offset?.trim()?.takeIf { it.isNotEmpty() }?.let {
            try {
                ZoneOffset.of(it)
            } catch (e: Exception) {
                null
            }
        } ?: deviceZone
        return local.atZone(zone).toInstant().toEpochMilli()
    }

    /** True for coordinates a camera actually measured (not missing, out of range or 0,0). */
    fun isUsableGps(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null) return false
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return false
        return !(latitude == 0.0 && longitude == 0.0)
    }

    /**
     * The point closest in time to [timeMs] among [candidates], or null when even the closest is
     * more than [toleranceMs] away (the photo was taken outside the ride).
     */
    fun nearestInTime(candidates: List<TimedLocation>, timeMs: Long, toleranceMs: Long): TimedLocation? {
        val best = candidates.minByOrNull { abs(it.timestamp - timeMs) } ?: return null
        return if (abs(best.timestamp - timeMs) <= toleranceMs) best else null
    }

    /**
     * Places one photo. [nearestPoints] are the ride points around the photo time (for example
     * the one just before and the one just after); only their timestamps and positions matter.
     */
    fun place(
        photoLatitude: Double?,
        photoLongitude: Double?,
        photoTimeMs: Long?,
        nearestPoints: List<TimedLocation>,
        toleranceMs: Long = DEFAULT_MATCH_TOLERANCE_MS
    ): Placement {
        if (isUsableGps(photoLatitude, photoLongitude)) {
            return Placement(photoLatitude, photoLongitude, Source.PHOTO_GPS)
        }
        if (photoTimeMs != null) {
            val match = nearestInTime(nearestPoints, photoTimeMs, toleranceMs)
            if (match != null) return Placement(match.latitude, match.longitude, Source.RIDE_TIME)
        }
        return Placement(null, null, Source.NONE)
    }

    /** Largest side after downscaling a picked photo. */
    const val MAX_PHOTO_SIDE_PX = 2048

    /**
     * Power-of-two sample size for BitmapFactory so the decoded image is still at least
     * [targetMaxSide] on its longest side (final exact scaling happens afterwards).
     */
    fun sampleSizeFor(width: Int, height: Int, targetMaxSide: Int): Int {
        if (width <= 0 || height <= 0 || targetMaxSide <= 0) return 1
        var sample = 1
        val longest = maxOf(width, height)
        while (longest / (sample * 2) >= targetMaxSide) sample *= 2
        return sample
    }

    /** Output size that fits inside [maxSide] keeping the aspect ratio; never upscales. */
    fun scaledSize(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
        val longest = maxOf(width, height)
        if (longest <= maxSide || longest <= 0) return width to height
        val scale = maxSide.toDouble() / longest
        return maxOf(1, (width * scale).toInt()) to maxOf(1, (height * scale).toInt())
    }
}
