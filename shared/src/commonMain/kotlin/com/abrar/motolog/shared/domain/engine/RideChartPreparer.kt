package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.GpsPoint
import kotlin.math.ceil

/** Single downsampled telemetry point for speed and elevation profile charts. */
data class RideProfilePoint(
    val elapsedSeconds: Long,
    val speedKmh: Double,
    val altitudeMeters: Double?
)

/** Pure Kotlin downsampled chart series ready for rendering speed & elevation profiles. */
data class RideProfileSeries(
    val points: List<RideProfilePoint>,
    val hasElevation: Boolean
)

/** Builds compact, outlier-filtered speed & elevation profile series from recorded GPS points. */
object RideChartPreparer {
    fun prepare(
        points: List<GpsPoint>,
        maxSamples: Int = 96
    ): RideProfileSeries {
        val valid = points.filter {
            !it.isGap &&
                it.accuracyMeters <= TrackingConstants.MIN_GPS_ACCURACY_METERS.toFloat() &&
                it.latitude.isFinite() &&
                it.longitude.isFinite()
        }
        if (valid.size < 2 || maxSamples <= 0) {
            return RideProfileSeries(points = emptyList(), hasElevation = false)
        }

        val startTimeMs = valid.first().timestampEpochMs
        val targetCount = minOf(maxSamples, valid.size)
        val bucketSize = ceil(valid.size.toDouble() / targetCount.toDouble()).toInt().coerceAtLeast(1)

        val sampled = ArrayList<RideProfilePoint>(targetCount)
        var index = 0
        while (index < valid.size) {
            val end = minOf(index + bucketSize, valid.size)
            val slice = valid.subList(index, end)
            val sampleTimestampMs = when {
                index == 0 -> slice.first().timestampEpochMs
                end == valid.size -> slice.last().timestampEpochMs
                else -> (slice.first().timestampEpochMs + slice.last().timestampEpochMs) / 2L
            }
            val elapsedSec = ((sampleTimestampMs - startTimeMs) / 1000L).coerceAtLeast(0L)

            val speeds = slice.mapNotNull { pt ->
                pt.speedMps?.toDouble()?.let { mps ->
                    if (mps.isFinite() && mps >= 0.0) {
                        val kmh = mps * 3.6
                        if (kmh <= TrackingConstants.MAX_PLAUSIBLE_SPEED_KMH) kmh else null
                    } else {
                        null
                    }
                }
            }
            val avgSpeedKmh = if (speeds.isNotEmpty()) speeds.average() else 0.0

            val altitudes = slice.mapNotNull { pt ->
                pt.altitudeMeters?.takeIf { it.isFinite() }
            }
            val avgAltMeters = if (altitudes.isNotEmpty()) altitudes.average() else null

            sampled.add(
                RideProfilePoint(
                    elapsedSeconds = elapsedSec,
                    speedKmh = avgSpeedKmh,
                    altitudeMeters = avgAltMeters
                )
            )
            index = end
        }

        val validAlts = sampled.mapNotNull { it.altitudeMeters }
        val hasRealElevation = validAlts.size >= 2 &&
            (validAlts.max() - validAlts.min() > 0.1 || validAlts.any { kotlin.math.abs(it) > 0.1 })

        return RideProfileSeries(
            points = sampled,
            hasElevation = hasRealElevation
        )
    }
}

