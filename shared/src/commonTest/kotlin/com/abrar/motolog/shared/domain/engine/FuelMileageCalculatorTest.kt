package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.FuelFill
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FuelMileageCalculatorTest {

    @Test
    fun largeFuelHistoryComputesWithoutNumericalOverflow() {
        val entries = (0 until 100_000).map { index ->
            FuelFill(
                id = index.toLong(),
                timestampEpochMs = index.toLong(),
                odometerKm = 10_000.0 + index,
                litres = 10.0,
                totalCost = 100.0,
                isFullTank = true
            )
        }
        // Full-to-full: 99,999 km over 99,999 fills of 10 L after the first one.

        val stats = FuelMileageCalculator.calculate(
            entries = entries,
            currentOdometerKm = 110_000.0
        )

        assertEquals(1_000_000.0, stats.totalLitres, 0.001)
        assertEquals(10_000_000.0, stats.totalCost, 0.001)
        assertTrue(stats.averageMileageKml!!.isFinite())
        assertEquals(0.1, stats.averageMileageKml!!, 1e-9)
        assertTrue(stats.intervals.size == 99_999)
    }

    @Test
    fun emptyListReturnsEmptyStats() {
        val stats = FuelMileageCalculator.calculate(emptyList())
        assertEquals(0.0, stats.totalLitres, 0.001)
        assertEquals(0.0, stats.totalCost, 0.001)
        assertNull(stats.averageMileageKml)
        assertNull(stats.latestMileageKml)
        assertEquals(0, stats.measuredIntervalsCount)
    }

    @Test
    fun singleEntryReturnsTotalsButNoMileage() {
        val log = FuelFill(
            id = 1,
            timestampEpochMs = 1_000L,
            odometerKm = 10_000.0,
            litres = 12.0,
            totalCost = 24.0,
            isFullTank = true
        )
        val stats = FuelMileageCalculator.calculate(listOf(log))
        assertEquals(12.0, stats.totalLitres, 0.001)
        assertEquals(24.0, stats.totalCost, 0.001)
        assertNull(stats.averageMileageKml)
        assertNull(stats.latestMileageKml)
        assertEquals(0, stats.measuredIntervalsCount)
    }

    @Test
    fun normalSequenceOfTwoFullTanksComputesExactMileage() {
        // Fill 1: odo 10,000 km, full tank. (Baseline, litres not counted toward interval distance)
        val fill1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 10_000.0, litres = 10.0, totalCost = 20.0, isFullTank = true)
        // Fill 2: odo 10_300 km, 10.0 litres added to fill back up to full.
        // Distance = 300 km, Litres used = 10.0 -> Mileage = 30.0 km/l
        val fill2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 10_300.0, litres = 10.0, totalCost = 20.0, isFullTank = true)

        val stats = FuelMileageCalculator.calculate(listOf(fill1, fill2))
        assertEquals(20.0, stats.totalLitres, 0.001)
        assertEquals(40.0, stats.totalCost, 0.001)
        assertEquals(1, stats.measuredIntervalsCount)
        assertNotNull(stats.latestMileageKml)
        assertEquals(30.0, stats.latestMileageKml!!, 0.001)
        assertEquals(30.0, stats.averageMileageKml!!, 0.001)
    }

    @Test
    fun partialFillsComputeMileageAndDistancePerCostDirectly() {
        // Fill 1: odo 10,000, 10.0 litres, cost 500 (NOT full tank)
        val f1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 10_000.0, litres = 10.0, totalCost = 500.0, isFullTank = false)
        // Fill 2: odo 10,150, partial fill 4.0 litres, cost 400 (NOT full tank)
        // Interval 1: 150 km / 4 L = 37.5 km/l, 150 km / 400 = 0.375 km/currency
        val f2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 10_150.0, litres = 4.0, totalCost = 400.0, isFullTank = false)
        // Fill 3: odo 10,300, 6.0 litres, cost 600
        // Interval 2: 150 km / 6 L = 25.0 km/l, 150 km / 600 = 0.25 km/currency
        val f3 = FuelFill(id = 3, timestampEpochMs = 3000L, odometerKm = 10_300.0, litres = 6.0, totalCost = 600.0, isFullTank = false)

        val stats = FuelMileageCalculator.calculate(listOf(f1, f2, f3))
        assertEquals(20.0, stats.totalLitres, 0.001)
        assertEquals(1500.0, stats.totalCost, 0.001)
        assertEquals(2, stats.measuredIntervalsCount)

        // Interval checks
        assertEquals(37.5, stats.intervals[0].kmPerLitre, 0.001)
        assertEquals(0.375, stats.intervals[0].kmPerCost!!, 0.001)

        assertEquals(25.0, stats.intervals[1].kmPerLitre, 0.001)
        assertEquals(0.25, stats.intervals[1].kmPerCost!!, 0.001)

        // Overall stats
        assertEquals(25.0, stats.latestMileageKml!!, 0.001)
        assertEquals(30.0, stats.averageMileageKml!!, 0.001)
        assertEquals(0.25, stats.latestKmPerCost!!, 0.001)
        assertEquals(300.0 / 1000.0, stats.averageKmPerCost!!, 0.001) // 300 km / (400 + 600) = 0.30 km/rupee
        assertEquals(1000.0 / 300.0, stats.averageCostPerKm!!, 0.001) // 1000 / 300 = 3.333 rupee/km
    }

    @Test
    fun handlesOutOfOrderListCorrectly() {
        // Logs provided newest first (e.g. from UI query)
        val f1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 10_000.0, litres = 10.0, totalCost = 1000.0, isFullTank = false)
        val f2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 10_250.0, litres = 10.0, totalCost = 1000.0, isFullTank = false)

        // Pass descending order
        val stats = FuelMileageCalculator.calculate(listOf(f2, f1))
        assertEquals(1, stats.measuredIntervalsCount)
        assertEquals(25.0, stats.latestMileageKml!!, 0.001)
        assertEquals(0.25, stats.latestKmPerCost!!, 0.001)
    }

    @Test
    fun multipleIntervalsComputeSeparateLatestAndAverageMileage() {
        // Fill 1: odo 10,000
        val f1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 10_000.0, litres = 10.0, totalCost = 500.0, isFullTank = true)
        // Fill 2: odo 10,300, 10 L, 600 cost -> 300 km / 10 L = 30 km/l, 300 / 600 = 0.5 km/cost
        val f2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 10_300.0, litres = 10.0, totalCost = 600.0, isFullTank = true)
        // Fill 3: odo 10,500, 10 L, 400 cost -> 200 km / 10 L = 20 km/l, 200 / 400 = 0.5 km/cost
        val f3 = FuelFill(id = 3, timestampEpochMs = 3000L, odometerKm = 10_500.0, litres = 10.0, totalCost = 400.0, isFullTank = true)

        // Total distance across intervals = 300 + 200 = 500 km
        // Total litres consumed in intervals = 10 + 10 = 20 L
        // Overall average = 500 / 20 = 25.0 km/l
        // Total cost in intervals = 600 + 400 = 1000
        // Overall average km/cost = 500 / 1000 = 0.5 km/cost
        val stats = FuelMileageCalculator.calculate(listOf(f1, f2, f3))
        assertEquals(2, stats.measuredIntervalsCount)
        assertEquals(20.0, stats.latestMileageKml!!, 0.001)
        assertEquals(25.0, stats.averageMileageKml!!, 0.001)
        assertEquals(0.5, stats.latestKmPerCost!!, 0.001)
        assertEquals(0.5, stats.averageKmPerCost!!, 0.001)
        assertEquals(2.0, stats.averageCostPerKm!!, 0.001)
    }

    @Test
    fun zeroDistanceOrLowerOdometerDoesNotProduceNaNOrInfinity() {
        val f1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 10_000.0, litres = 10.0, totalCost = 20.0, isFullTank = true)
        val f2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 10_000.0, litres = 5.0, totalCost = 10.0, isFullTank = true)

        val stats = FuelMileageCalculator.calculate(listOf(f1, f2))
        // Distance is 0 -> should not produce NaN or Infinity
        assertNull(stats.averageMileageKml)
        assertNull(stats.latestMileageKml)
        assertNull(stats.averageKmPerCost)
    }

    @Test
    fun singleEntryWithCurrentOdometerMeasuresFromThatFill() {
        // Previously this asserted 400 km / 10 L = 40 km/l, i.e. it counted the 300 km ridden
        // before the first log against the 10 L logged at 300 km. Only the 100 km ridden since
        // the fill can have used that fuel, so the estimate is 100 km / 10 L.
        val log = FuelFill(
            id = 1,
            timestampEpochMs = 1_000L,
            odometerKm = 300.0,
            litres = 10.0,
            totalCost = 1000.0,
            isFullTank = true
        )
        val stats = FuelMileageCalculator.calculate(listOf(log), currentOdometerKm = 400.0)
        assertEquals(10.0, stats.totalLitres, 0.001)
        assertEquals(1000.0, stats.totalCost, 0.001)
        assertEquals(100.0, stats.totalRecordedDistanceKm, 0.001)
        assertEquals(10.0, stats.averageMileageKml!!, 0.001)
        assertEquals(100.0 / 1000.0, stats.averageKmPerCost!!, 0.001)
        assertEquals(1000.0 / 100.0, stats.averageCostPerKm!!, 0.001)
        assertNull(stats.latestMileageKml) // only 1 log, so no interval between logs
    }

    @Test
    fun bikeAddedAtHighOdometerWithOneFillDoesNotReportAbsurdMileage() {
        // Review finding: bike added at 12,000 km, one 10 L fill at 12,000 km showed 1,200 km/l.
        val log = FuelFill(id = 1, timestampEpochMs = 1L, odometerKm = 12_000.0, litres = 10.0, totalCost = 900.0, isFullTank = true)
        val stats = FuelMileageCalculator.calculate(listOf(log), currentOdometerKm = 12_000.0)
        assertNull(stats.averageMileageKml)
        assertEquals(0.0, stats.totalRecordedDistanceKm, 0.001)

        // After riding 250 km on that fill the estimate is 25 km/l, not 1,225 km/l.
        val later = FuelMileageCalculator.calculate(listOf(log), currentOdometerKm = 12_250.0)
        assertEquals(25.0, later.averageMileageKml!!, 0.001)
    }

    @Test
    fun twoFullTanksUseFullToFullMethodEvenWithCurrentOdometer() {
        // Previously asserted 1500 km / 20 L = 75 km/l: distance from 0 km and the opening fill's
        // litres both counted. Full-to-full: 300 km between the full fills on the 10 L added at
        // the second one = 30 km/l. The 200 km ridden after the last fill has no logged fuel yet.
        val f1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 1000.0, litres = 10.0, totalCost = 500.0, isFullTank = true)
        val f2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 1300.0, litres = 10.0, totalCost = 500.0, isFullTank = true)
        val stats = FuelMileageCalculator.calculate(listOf(f1, f2), currentOdometerKm = 1500.0)

        assertEquals(20.0, stats.totalLitres, 0.001)
        assertEquals(1000.0, stats.totalCost, 0.001)
        assertEquals(500.0, stats.totalRecordedDistanceKm, 0.001) // 1500 - first fill at 1000
        assertEquals(30.0, stats.averageMileageKml!!, 0.001)
        assertEquals(300.0 / 500.0, stats.averageKmPerCost!!, 0.001)
        assertEquals(500.0 / 300.0, stats.averageCostPerKm!!, 0.001)
        assertEquals(30.0, stats.latestMileageKml!!, 0.001)
    }

    @Test
    fun fullToFullIncludesPartialFillsInBetweenAndIgnoresTrailingPartials() {
        val fills = listOf(
            FuelFill(id = 1, timestampEpochMs = 1L, odometerKm = 5_000.0, litres = 12.0, totalCost = 1200.0, isFullTank = true),
            FuelFill(id = 2, timestampEpochMs = 2L, odometerKm = 5_150.0, litres = 3.0, totalCost = 300.0, isFullTank = false),
            FuelFill(id = 3, timestampEpochMs = 3L, odometerKm = 5_400.0, litres = 7.0, totalCost = 700.0, isFullTank = true),
            FuelFill(id = 4, timestampEpochMs = 4L, odometerKm = 5_500.0, litres = 2.0, totalCost = 200.0, isFullTank = false)
        )
        val stats = FuelMileageCalculator.calculate(fills, currentOdometerKm = 5_600.0)
        // 400 km between full fills / (3 + 7) L = 40 km/l
        assertEquals(40.0, stats.averageMileageKml!!, 0.001)
        assertEquals(400.0 / 1000.0, stats.averageKmPerCost!!, 0.001)

        val withoutOdo = FuelMileageCalculator.calculate(fills)
        assertEquals(40.0, withoutOdo.averageMileageKml!!, 0.001)
    }

    @Test
    fun partialFillsWithCurrentOdometerMeasureFromFirstFillNotZero() {
        val f1 = FuelFill(id = 1, timestampEpochMs = 1L, odometerKm = 5_000.0, litres = 10.0, totalCost = 1000.0, isFullTank = false)
        val f2 = FuelFill(id = 2, timestampEpochMs = 2L, odometerKm = 5_350.0, litres = 10.0, totalCost = 1050.0, isFullTank = false)
        val stats = FuelMileageCalculator.calculate(listOf(f1, f2), currentOdometerKm = 5_350.0)
        assertEquals(350.0, stats.totalRecordedDistanceKm, 0.001)
        assertEquals(350.0 / 20.0, stats.averageMileageKml!!, 0.001)
    }

    @Test
    fun resetOdometerBaselineCalculatesDistanceAndMileageSinceReset() {
        // Rider reset mileage at 1500 km.
        // Then added fill 3 at 1600 km: 5 L, 500 cost.
        val f3 = FuelFill(id = 3, timestampEpochMs = 3000L, odometerKm = 1600.0, litres = 5.0, totalCost = 500.0, isFullTank = true)
        // Current odometer is now 1700 km
        val stats = FuelMileageCalculator.calculate(
            entries = listOf(f3),
            currentOdometerKm = 1700.0,
            startOdometerKm = 1500.0
        )

        // Effective distance since reset = 1700 - 1500 = 200 km
        assertEquals(200.0, stats.totalRecordedDistanceKm, 0.001)
        assertEquals(5.0, stats.totalLitres, 0.001)
        assertEquals(500.0, stats.totalCost, 0.001)
        assertNotNull(stats.averageMileageKml)
        assertEquals(40.0, stats.averageMileageKml!!, 0.001) // 200 km / 5 L = 40 km/l
        val kmPerCost3 = stats.averageKmPerCost
        assertNotNull(kmPerCost3)
        assertEquals(200.0 / 500.0, kmPerCost3, 0.001) // 0.4 km/currency
    }

    @Test
    fun roundsTotalFuelForDisplayedAverageMileageMatchingScreenNumbers() {
        // User scenario: fill 1: 0.92 L at 0 km, fill 2: 1.85 L at 45.2 km.
        // Total fuel = 0.92 + 1.85 = 2.77 L, which displays on screen rounded as 2.8 L.
        // Current odometer = 109.3 km.
        // Average mileage must compute 109.3 / 2.8 = 39.0357... km/l (formatted as 39.0 km/l)
        val fill1 = FuelFill(id = 1, timestampEpochMs = 1000L, odometerKm = 0.0, litres = 0.92, totalCost = 100.0, isFullTank = false)
        val fill2 = FuelFill(id = 2, timestampEpochMs = 2000L, odometerKm = 45.2, litres = 1.85, totalCost = 200.0, isFullTank = false)

        val stats = FuelMileageCalculator.calculate(
            entries = listOf(fill1, fill2),
            currentOdometerKm = 109.3
        )

        assertEquals(2.77, stats.totalLitres, 0.001)
        assertEquals(300.0, stats.totalCost, 0.001)
        assertNotNull(stats.averageMileageKml)
        // 109.3 / 2.8 = 39.035714...
        assertEquals(109.3 / 2.8, stats.averageMileageKml!!, 0.001)
    }

    @Test
    fun resetWithCurrentOdometerBaseline_computesDistanceAndMileageFromBaseline() {
        // Rider resets mileage at 12,450 km while continuing with current odometer.
        // Then rides to 12,625 km and adds 5.0 L, then continues to 12,675 km.
        val fillAfterReset = FuelFill(
            id = 10,
            timestampEpochMs = 5000L,
            odometerKm = 12_625.0,
            litres = 5.0,
            totalCost = 500.0,
            isFullTank = true
        )

        val stats = FuelMileageCalculator.calculate(
            entries = listOf(fillAfterReset),
            currentOdometerKm = 12_675.0,
            startOdometerKm = 12_450.0
        )

        // Effective distance tracked in cycle = 12,675 - 12,450 = 225 km
        assertEquals(225.0, stats.totalRecordedDistanceKm, 0.001)
        assertEquals(5.0, stats.totalLitres, 0.001)
        assertNotNull(stats.averageMileageKml)
        assertEquals(45.0, stats.averageMileageKml!!, 0.001)
    }
}
