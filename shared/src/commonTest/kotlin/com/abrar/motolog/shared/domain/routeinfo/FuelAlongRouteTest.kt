package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import com.abrar.motolog.shared.domain.model.FuelFill
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FuelAlongRouteTest {

    /** ~111 km due north, a vertex every ~1.1 km. */
    private val route = (0..100).map { Coordinates(11.0 + it * 0.01, 77.0) }

    private fun stationAtKm(id: String, km: Double, eastMeters: Double = 50.0, name: String? = "Bunk $id") =
        FuelStation(
            id = id,
            latitude = 11.0 + km / 111.2,
            longitude = 77.0 + eastMeters / 109_300.0,
            name = name,
            brand = "IOCL"
        )

    @Test
    fun stationsAreOrderedAlongTheRouteAndFarOnesDropped() {
        val result = FuelAlongRouteCalculator.compute(
            route,
            listOf(stationAtKm("c", 80.0), stationAtKm("a", 10.0), stationAtKm("far", 50.0, eastMeters = 3000.0), stationAtKm("b", 30.0))
        )
        assertEquals(listOf("a", "b", "c"), result.stations.map { it.station.id })
        assertTrue(abs(result.stations[0].alongMeters - 10_000) < 200)
        assertTrue(abs(result.stations[0].detourMeters - 100) < 10)
    }

    @Test
    fun longestGapCountsTheEnds() {
        val result = FuelAlongRouteCalculator.compute(route, listOf(stationAtKm("a", 10.0), stationAtKm("b", 30.0)))
        // 30 km -> end (~111 km) is the longest stretch.
        assertTrue(abs(result.longestGap.startMeters - 30_000) < 200)
        assertTrue(abs(result.longestGap.lengthMeters - 81_000) < 500)

        val fromStart = FuelAlongRouteCalculator.longestGap(listOf(90_000.0), 100_000.0)
        assertEquals(FuelGap(0.0, 90_000.0), fromStart)

        val none = FuelAlongRouteCalculator.longestGap(emptyList(), 100_000.0)
        assertEquals(100_000.0, none.lengthMeters)
    }

    @Test
    fun nodeAndAreaOfTheSameBunkCountOnce() {
        val result = FuelAlongRouteCalculator.compute(
            route,
            listOf(stationAtKm("node/1", 20.0, name = null), stationAtKm("way/2", 20.02, name = "HP Petrol Bunk"))
        )
        assertEquals(1, result.stations.size)
        assertEquals("HP Petrol Bunk", result.stations.single().station.name)
    }

    @Test
    fun nextStationAfterAPosition() {
        val result = FuelAlongRouteCalculator.compute(route, listOf(stationAtKm("a", 10.0), stationAtKm("b", 30.0)))
        assertEquals("b", result.nextStationAfter(12_000.0)?.station?.id)
        assertNull(result.nextStationAfter(40_000.0))
    }

    @Test
    fun summaryText() {
        val result = FuelAlongRouteCalculator.compute(route, listOf(stationAtKm("a", 10.0), stationAtKm("b", 30.0)))
        assertEquals("2 fuel stations on the way · longest gap 81 km (after km 30)", FuelSummaryText.summary(result))

        val one = FuelAlongRouteCalculator.compute(route, listOf(stationAtKm("a", 100.0)))
        assertEquals("1 fuel station on the way · longest gap 100 km (from the start)", FuelSummaryText.summary(one))

        val none = FuelAlongRouteCalculator.compute(route, emptyList())
        assertEquals("No fuel stations found near this route", FuelSummaryText.summary(none))

        assertEquals("km 4.5", FuelSummaryText.distanceLabel(4_500.0, useMetric = true))
        assertEquals("62 km", FuelSummaryText.distanceLabel(62_300.0, useMetric = true, prefix = false))
        assertEquals("mi 10", FuelSummaryText.distanceLabel(16_093.0, useMetric = false))
    }

    @Test
    fun displayNameFallsBackToBrandThenPlainWords() {
        assertEquals("Shell", FuelStation("x", 0.0, 0.0, brand = "Shell").displayName)
        assertEquals("Fuel station", FuelStation("x", 0.0, 0.0).displayName)
        assertNull(FuelStation("x", 0.0, 0.0, name = "HP Petrol Pump", brand = "HP").brandLabel)
        assertEquals("Nayara", FuelStation("x", 0.0, 0.0, name = "Sri Murugan Agencies", brand = "Nayara").brandLabel)
    }

    @Test
    fun rangeFromFuelLogAndWarning() {
        val fills = listOf(
            FuelFill(timestampEpochMs = 1, odometerKm = 100.0, litres = 11.5, totalCost = 0.0, isFullTank = true),
            FuelFill(timestampEpochMs = 2, odometerKm = 400.0, litres = 9.0, totalCost = 0.0, isFullTank = true),
            FuelFill(timestampEpochMs = 3, odometerKm = 500.0, litres = 14.0, totalCost = 0.0, isFullTank = false)
        )
        val range = assertNotNull(FuelRangeEstimator.estimateRangeKm(fills, averageKmPerLitre = 35.0))
        assertEquals(402.5, range, 0.01)
        assertNull(FuelRangeEstimator.estimateRangeKm(fills, averageKmPerLitre = null))
        assertNull(FuelRangeEstimator.estimateRangeKm(emptyList(), averageKmPerLitre = 35.0))

        assertTrue(FuelRangeEstimator.gapTooLong(330_000.0, range))
        assertFalse(FuelRangeEstimator.gapTooLong(300_000.0, range))
        assertFalse(FuelRangeEstimator.gapTooLong(900_000.0, null))
        assertEquals(
            "The longest gap is close to your bike's range (about 403 km). Fill up before it.",
            FuelSummaryText.rangeWarning(range)
        )
    }
}
