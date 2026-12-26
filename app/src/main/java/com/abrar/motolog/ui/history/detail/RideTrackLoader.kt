package com.abrar.motolog.ui.history.detail

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.engine.SplitCalculator
import com.abrar.motolog.shared.domain.model.GpsPoint
import com.abrar.motolog.shared.domain.model.RideSplit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.ceil

/**
 * Everything the ride detail screen derives from a ride's GPS points.
 *
 * [displayPoints] is a bounded sample spread across the whole ride (for map and charts);
 * [splitsByInterval] is computed from every stored point.
 */
internal data class RideTrack(
    val displayPoints: List<GpsPoint>,
    val splitsByInterval: Map<SplitInterval, List<RideSplit>>,
    val gapThresholdMs: Long,
    val pointCount: Int
)

/**
 * Streams a ride's points page by page so long rides are neither truncated nor held in memory
 * all at once.
 */
internal object RideTrackLoader {

    const val PAGE_SIZE: Int = 1_000
    const val MAX_DISPLAY_POINTS: Int = 20_000

    /** Points buffered at the start of the ride to work out its sampling interval. */
    const val SPACING_SAMPLE_SIZE: Int = 2_000

    /**
     * @param expectedPointCount Hint used to pick the initial display stride; the result stays
     *   bounded even if it is wrong.
     * @param splitBaseMeters 1 km or 1 mile, multiplied by each [SplitInterval].
     * @param loadPage Returns points ordered by time; an empty or short page ends the stream.
     */
    suspend fun load(
        expectedPointCount: Int,
        splitBaseMeters: Double,
        maxDisplayPoints: Int = MAX_DISPLAY_POINTS,
        pageSize: Int = PAGE_SIZE,
        loadPage: suspend (offset: Int, limit: Int) -> List<GpsPoint>
    ): RideTrack {
        val sampler = DisplaySampler(expectedPointCount, maxDisplayPoints)
        val spacingBuffer = ArrayList<GpsPoint>(minOf(SPACING_SAMPLE_SIZE, expectedPointCount.coerceAtLeast(16)))
        var accumulators: Map<SplitInterval, SplitCalculator.Accumulator>? = null
        var gapThresholdMs = TrackingConstants.GAP_THRESHOLD_MS
        var count = 0

        fun startAccumulators() {
            gapThresholdMs = inferGapThresholdMs(medianPositiveDeltaMs(spacingBuffer))
            val created = SplitInterval.entries.associateWith { interval ->
                SplitCalculator.Accumulator(
                    splitDistanceMeters = splitBaseMeters * interval.distanceMultiplier,
                    gapThresholdMs = gapThresholdMs
                )
            }
            for (point in spacingBuffer) created.values.forEach { it.add(point) }
            spacingBuffer.clear()
            accumulators = created
        }

        var offset = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val page = loadPage(offset, pageSize)
            if (page.isEmpty()) break
            for (point in page) {
                count++
                sampler.add(point)
                val active = accumulators
                if (active != null) {
                    active.values.forEach { it.add(point) }
                } else {
                    spacingBuffer.add(point)
                    if (spacingBuffer.size >= SPACING_SAMPLE_SIZE) startAccumulators()
                }
            }
            offset += page.size
            if (page.size < pageSize) break
        }
        if (accumulators == null) startAccumulators()

        // SplitCalculator.computeSplits returns nothing for fewer than two points; match it.
        val splits = if (count < 2) {
            SplitInterval.entries.associateWith { emptyList<RideSplit>() }
        } else {
            accumulators!!.mapValues { (_, acc) -> acc.result() }
        }
        return RideTrack(
            displayPoints = sampler.result(),
            splitsByInterval = splits,
            gapThresholdMs = gapThresholdMs,
            pointCount = count
        )
    }

    /** Median of the positive time steps between consecutive points, or 0 when there are none. */
    fun medianPositiveDeltaMs(points: List<GpsPoint>): Long {
        if (points.size < 2) return 0L
        val deltas = ArrayList<Long>(points.size - 1)
        for (i in 1 until points.size) {
            val delta = points[i].timestampEpochMs - points[i - 1].timestampEpochMs
            if (delta > 0L && !points[i].isGap) deltas.add(delta)
        }
        if (deltas.isEmpty()) return 0L
        deltas.sort()
        return deltas[deltas.size / 2]
    }

    /**
     * Rides do not store the tracking mode they were recorded with, and the user may have
     * switched modes since. Infer it from the ride's own sampling interval instead:
     * ~1 s fixes mean high accuracy, ~3 s fixes mean battery saver. Sparser tracks (usually
     * imports) get a threshold scaled to their interval so normal spacing is not read as a gap.
     */
    fun inferGapThresholdMs(medianDeltaMs: Long): Long = when {
        medianDeltaMs <= 0L -> TrackingConstants.GAP_THRESHOLD_MS
        medianDeltaMs < BATTERY_SAVER_MIN_INTERVAL_MS -> TrackingConstants.GAP_THRESHOLD_MS
        medianDeltaMs <= TrackingConstants.BATTERY_SAVER_UPDATE_INTERVAL_MS * 2 ->
            TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
        else -> maxOf(TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS, medianDeltaMs * 3)
    }

    /** Halfway between the 1 s high-accuracy and 3 s battery-saver intervals. */
    private const val BATTERY_SAVER_MIN_INTERVAL_MS = 2_000L

    /**
     * Keeps an evenly spaced subset of a point stream of unknown final length.
     *
     * A skipped point's gap flag moves to the next kept point so the map still breaks the line
     * there, pause/resume transitions are kept, and the final point is always included. If the
     * stream turns out longer than expected the sample is thinned in place, so it never grows
     * past twice [maxPoints].
     */
    class DisplaySampler(expectedCount: Int, private val maxPoints: Int) {
        private var stride: Int =
            if (expectedCount > maxPoints && maxPoints > 0) ceil(expectedCount.toDouble() / maxPoints).toInt() else 1
        private val kept = ArrayList<GpsPoint>(minOf(expectedCount.coerceAtLeast(16), maxPoints * 2))
        private var index = 0L
        private var pendingGap = false
        private var previous: GpsPoint? = null
        private var lastSeen: GpsPoint? = null
        private var lastWasKept = false

        fun add(point: GpsPoint) {
            val prev = previous
            val pauseChanged = prev != null && prev.isPaused != point.isPaused
            val keep = index % stride == 0L || pauseChanged
            index++
            previous = point
            lastSeen = point
            if (!keep) {
                pendingGap = pendingGap || point.isGap
                lastWasKept = false
                return
            }
            kept.add(withGap(point, pendingGap))
            pendingGap = false
            lastWasKept = true
            if (maxPoints > 0 && kept.size >= maxPoints * 2) thin()
        }

        fun result(): List<GpsPoint> {
            val last = lastSeen ?: return emptyList()
            if (lastWasKept) return kept.toList()
            return kept + withGap(last, pendingGap)
        }

        private fun thin() {
            val thinned = ArrayList<GpsPoint>(kept.size / 2 + 1)
            var carry = false
            for (i in kept.indices) {
                val point = kept[i]
                if (i % 2 == 1 && i != kept.lastIndex) {
                    carry = carry || point.isGap
                    continue
                }
                thinned.add(withGap(point, carry))
                carry = false
            }
            kept.clear()
            kept.addAll(thinned)
            stride *= 2
        }

        private fun withGap(point: GpsPoint, extraGap: Boolean): GpsPoint =
            if (extraGap && !point.isGap) point.copy(isGap = true) else point
    }
}
