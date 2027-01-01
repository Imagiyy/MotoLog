package com.abrar.motolog.domain.engine

import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.engine.RouteDownsampler
import com.abrar.motolog.shared.domain.engine.SpeedColorScale
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.RouteMapData
import com.abrar.motolog.shared.domain.model.RouteMapPoint
import com.abrar.motolog.shared.domain.model.RouteMapSegment

/**
 * A stretch where GPS dropped out (tunnel, flyover, phone in a pocket) while the ride kept
 * recording: from the last fix before it to the first fix after it.
 */
data class TrackGap(
    val fromLatitude: Double,
    val fromLongitude: Double,
    val fromTimeMs: Long,
    val toLatitude: Double,
    val toLongitude: Double,
    val toTimeMs: Long
) {
    val chordMeters: Double
        get() = RideCalculator.haversineDistanceMeters(fromLatitude, fromLongitude, toLatitude, toLongitude)

    /** Identifies the gap across re-preparations (the first fix after it). */
    val key: Long get() = toTimeMs
}

/**
 * Builds speed-bucketed route data for the map.
 *
 * Signal dropouts are bridged: the line is drawn on across the gap, coloured by the average
 * speed over it (distance / time). The distance is the road between the two fixes when
 * [roadPaths] has it (see RideDetailViewModel), else the straight line. A bridge is skipped
 * when the average comes out impossible for a motorcycle; pauses are never bridged.
 */
object RouteMapPreparer {

    /** Faster than this across a gap means the two fixes do not belong together. */
    const val MAX_BRIDGE_SPEED_KMH: Double = 200.0

    private const val MAX_ACCURACY_METERS = 25f
    private const val SMOOTHING_RADIUS = 3

    private class Run(val points: List<RouteDownsampler.RoutePoint>, val gapBefore: TrackGap?)

    /** The gaps the map will bridge, for looking up their road paths. */
    fun findGaps(points: List<RidePointEntity>): List<TrackGap> = splitRuns(points).mapNotNull { it.gapBefore }

    fun prepare(
        points: List<RidePointEntity>,
        maxPoints: Int = 2_000,
        roadPaths: Map<Long, List<LocationPoint>> = emptyMap()
    ): RouteMapData {
        val runs = splitRuns(points)
        val totalValidCount = runs.sumOf { it.points.size }.coerceAtLeast(1)
        val downsampledRuns = if (totalValidCount <= maxPoints) {
            runs
        } else {
            runs.map { run ->
                val budget = ((run.points.size.toDouble() / totalValidCount) * maxPoints)
                    .toInt()
                    .coerceAtLeast(minOf(run.points.size, 2))
                Run(RouteDownsampler.downsample(run.points, maxPoints = budget), run.gapBefore)
            }
        }
        val downsampled = downsampledRuns.flatMap { it.points }
        if (downsampled.size < 2) {
            val point = downsampled.firstOrNull()?.toMapPoint()
            return RouteMapData(emptyList(), point, point, 0.0, 0.0)
        }

        val scale = SpeedColorScale.computeScale(downsampled.map { it.speedKmh })
        val minSpeed = scale?.minSpeedKmh ?: 0.0
        val maxSpeed = scale?.maxSpeedKmh ?: 1.0
        val segments = mutableListOf<RouteMapSegment>()
        val outline = mutableListOf<MutableList<RouteMapPoint>>()
        downsampledRuns.forEach { run ->
            val bridged = run.gapBefore?.let { gap -> bridge(gap, roadPaths[gap.key]) }
            if (bridged != null) {
                val (speed, line) = bridged
                segments += RouteMapSegment(bucket(speed, minSpeed, maxSpeed), line)
                outline.lastOrNull()?.addAll(line.drop(1).dropLast(1)) ?: outline.add(line.dropLast(1).toMutableList())
            } else {
                outline += mutableListOf<RouteMapPoint>()
            }
            outline.last().addAll(run.points.map { it.toMapPoint() })
            val chunk = run.points
            if (chunk.size < 2) return@forEach
            // Colour by a short moving average: raw GPS speed flickers between buckets point to
            // point, which cut the line into slivers that vanish when zoomed out.
            val smoothed = smoothSpeeds(chunk)
            var currentBucket = bucket(smoothed[0], minSpeed, maxSpeed)
            var currentPoints = mutableListOf(chunk[0].toMapPoint())
            for (index in 1 until chunk.size) {
                val point = chunk[index]
                val pointBucket = bucket(smoothed[index], minSpeed, maxSpeed)
                currentPoints.add(point.toMapPoint())
                if (pointBucket != currentBucket) {
                    segments += RouteMapSegment(currentBucket, currentPoints.toList())
                    currentPoints = mutableListOf(currentPoints.last())
                    currentBucket = pointBucket
                }
            }
            if (currentPoints.size >= 2) segments += RouteMapSegment(currentBucket, currentPoints)
        }

        return RouteMapData(
            segments = segments,
            start = downsampled.first().toMapPoint(),
            end = downsampled.last().toMapPoint(),
            minSpeedKmh = minSpeed,
            maxSpeedKmh = maxSpeed,
            outline = outline.filter { it.size >= 2 }
        )
    }

    /** Centred moving average over [SMOOTHING_RADIUS] points on each side. */
    private fun smoothSpeeds(points: List<RouteDownsampler.RoutePoint>): DoubleArray {
        val n = points.size
        val prefix = DoubleArray(n + 1)
        for (i in 0 until n) prefix[i + 1] = prefix[i] + points[i].speedKmh
        return DoubleArray(n) { i ->
            val from = maxOf(0, i - SMOOTHING_RADIUS)
            val to = minOf(n - 1, i + SMOOTHING_RADIUS)
            (prefix[to + 1] - prefix[from]) / (to - from + 1)
        }
    }

    /** Average speed across the gap and the line to draw, or null when it is not plausible. */
    fun bridge(gap: TrackGap, roadPath: List<LocationPoint>?): Pair<Double, List<RouteMapPoint>>? {
        val seconds = (gap.toTimeMs - gap.fromTimeMs) / 1000.0
        if (seconds <= 0.0) return null
        val middle = roadPath.orEmpty().map { it.latitude to it.longitude }
        val line = listOf(gap.fromLatitude to gap.fromLongitude) + middle + listOf(gap.toLatitude to gap.toLongitude)
        val meters = line.zipWithNext { a, b ->
            RideCalculator.haversineDistanceMeters(a.first, a.second, b.first, b.second)
        }.sum()
        val speedKmh = meters / seconds * 3.6
        if (speedKmh > MAX_BRIDGE_SPEED_KMH) return null
        return speedKmh to line.map { RouteMapPoint(it.first, it.second, speedKmh) }
    }

    /**
     * Recorded stretches in order. A gap point starts a new run linked to the previous one;
     * a paused point ends the run with no link.
     */
    private fun splitRuns(points: List<RidePointEntity>): List<Run> {
        val runs = mutableListOf<Run>()
        var current = mutableListOf<RouteDownsampler.RoutePoint>()
        var currentGap: TrackGap? = null
        var last: RouteDownsampler.RoutePoint? = null
        fun close() {
            if (current.isNotEmpty()) runs += Run(current, currentGap)
            current = mutableListOf()
            currentGap = null
        }
        points.filter { it.accuracyMeters <= MAX_ACCURACY_METERS }.forEach { point ->
            if (point.isPaused) {
                close()
                last = null
                return@forEach
            }
            val routePoint = RouteDownsampler.RoutePoint(
                latitude = point.latitude,
                longitude = point.longitude,
                speedKmh = (point.speedMs * 3.6).coerceAtLeast(0.0),
                altitudeMeters = point.altitudeMeters,
                timestampMs = point.timestamp,
                isPaused = false,
                isGap = false
            )
            if (point.isGap) {
                close()
                currentGap = last?.let {
                    TrackGap(it.latitude, it.longitude, it.timestampMs, point.latitude, point.longitude, point.timestamp)
                }
            }
            current += routePoint
            last = routePoint
        }
        close()
        return runs
    }

    private fun bucket(speed: Double, min: Double, max: Double): Int {
        if (max <= min) return 0
        return (((speed - min) / (max - min)) * 4.0).toInt().coerceIn(0, 4)
    }

    private fun RouteDownsampler.RoutePoint.toMapPoint() = RouteMapPoint(
        latitude = latitude,
        longitude = longitude,
        speedKmh = speedKmh
    )
}
