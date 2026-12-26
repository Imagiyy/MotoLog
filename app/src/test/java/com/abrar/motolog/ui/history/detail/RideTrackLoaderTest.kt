package com.abrar.motolog.ui.history.detail

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.engine.SplitCalculator
import com.abrar.motolog.shared.domain.model.GpsPoint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideTrackLoaderTest {

    private fun line(count: Int, stepMs: (Int) -> Long = { 1_000L }, metersPerStep: Double = 20.0): List<GpsPoint> {
        var t = 1_700_000_000_000L
        return (0 until count).map { i ->
            if (i > 0) t += stepMs(i)
            GpsPoint(
                timestampEpochMs = t,
                latitude = 12.0 + i * (metersPerStep / 111_320.0),
                longitude = 77.0,
                speedMps = 20f,
                accuracyMeters = 5f
            )
        }
    }

    private suspend fun loadAll(points: List<GpsPoint>, maxDisplay: Int = RideTrackLoader.MAX_DISPLAY_POINTS, hint: Int = points.size) =
        RideTrackLoader.load(hint, 1000.0, maxDisplayPoints = maxDisplay) { offset, limit ->
            if (offset >= points.size) emptyList() else points.subList(offset, minOf(points.size, offset + limit))
        }

    @Test
    fun streamedSplits_matchWholeRideComputation() = runTest {
        val points = line(5_500)
        val track = loadAll(points)
        for (interval in SplitInterval.entries) {
            val expected = SplitCalculator.computeSplits(points, 1000.0 * interval.distanceMultiplier)
            assertEquals("interval $interval", expected, track.splitsByInterval.getValue(interval))
        }
        assertEquals(5_500, track.pointCount)
    }

    @Test
    fun longRide_displaySampleSpansWholeRideAndStaysBounded() = runTest {
        val points = line(45_000)
        val track = loadAll(points, maxDisplay = 20_000)

        assertTrue(track.displayPoints.size <= 20_000 + 1)
        assertEquals(points.first().timestampEpochMs, track.displayPoints.first().timestampEpochMs)
        assertEquals(points.last().timestampEpochMs, track.displayPoints.last().timestampEpochMs)

        val totalSplitMeters = track.splitsByInterval.getValue(SplitInterval.SPLIT_1KM).sumOf { it.distanceMeters }
        // 44,999 steps x 20 m: splits cover the entire ride, not just the first 20,000 points.
        assertEquals(899_980.0, totalSplitMeters, 2_000.0)
    }

    @Test
    fun wrongCountHint_stillBoundsDisplaySample() = runTest {
        val points = line(30_000)
        val track = loadAll(points, maxDisplay = 1_000, hint = 0)
        assertTrue("size ${track.displayPoints.size}", track.displayPoints.size < 2_000)
        assertEquals(points.last().timestampEpochMs, track.displayPoints.last().timestampEpochMs)
    }

    @Test
    fun downsampling_carriesGapFlagOfSkippedPoint() = runTest {
        val points = line(1_000).mapIndexed { i, p -> if (i == 501) p.copy(isGap = true) else p }
        val track = loadAll(points, maxDisplay = 100)
        val gapIndex = track.displayPoints.indexOfFirst { it.isGap }
        assertTrue("gap must survive downsampling", gapIndex > 0)
        assertTrue(track.displayPoints[gapIndex].timestampEpochMs >= points[501].timestampEpochMs)
    }

    @Test
    fun batterySaverRide_usesItsOwnGapThresholdNotCurrentSetting() = runTest {
        // 3 s fixes with a 12 s hiccup every 10th fix: normal for battery saver (15 s threshold)
        // but a "gap" under the 10 s high-accuracy threshold.
        val points = line(600, stepMs = { i -> if (i % 10 == 0) 12_000L else 3_000L }, metersPerStep = 60.0)
        val track = loadAll(points)

        assertEquals(TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS, track.gapThresholdMs)
        val expected = SplitCalculator.computeSplits(
            points, 1000.0, gapThresholdMs = TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS
        )
        val highAccuracy = SplitCalculator.computeSplits(points, 1000.0, gapThresholdMs = TrackingConstants.GAP_THRESHOLD_MS)
        assertEquals(expected, track.splitsByInterval.getValue(SplitInterval.SPLIT_1KM))
        assertNotEquals(highAccuracy, expected)
    }

    @Test
    fun inferGapThreshold_fromSamplingInterval() {
        assertEquals(TrackingConstants.GAP_THRESHOLD_MS, RideTrackLoader.inferGapThresholdMs(0L))
        assertEquals(TrackingConstants.GAP_THRESHOLD_MS, RideTrackLoader.inferGapThresholdMs(1_000L))
        assertEquals(TrackingConstants.BATTERY_SAVER_GAP_THRESHOLD_MS, RideTrackLoader.inferGapThresholdMs(3_000L))
        assertEquals(30_000L, RideTrackLoader.inferGapThresholdMs(10_000L))
    }
}
