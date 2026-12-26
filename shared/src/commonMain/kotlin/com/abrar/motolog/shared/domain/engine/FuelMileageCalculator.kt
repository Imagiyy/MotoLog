package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.FuelFill
import com.abrar.motolog.shared.domain.model.FuelIntervalResult
import com.abrar.motolog.shared.domain.model.FuelMileageStats

/**
 * Pure Kotlin calculator for motorcycle fuel mileage and cost efficiency.
 * Free of Android framework dependencies.
 *
 * Calculates distance/litre and distance/cost (e.g. distance/rupees) across consecutive
 * fuel fills. Per-interval figures do not require full tanks. The average uses the
 * full-tank to full-tank method when at least two full fills exist; otherwise it estimates
 * from the distance since tracking began (reset baseline or first logged fill).
 */
object FuelMileageCalculator {

    fun calculate(
        entries: List<FuelFill>,
        currentOdometerKm: Double? = null,
        startOdometerKm: Double? = null
    ): FuelMileageStats = computeMileage(entries, currentOdometerKm, startOdometerKm)

    fun computeMileage(
        entries: List<FuelFill>,
        currentOdometerKm: Double? = null,
        startOdometerKm: Double? = null
    ): FuelMileageStats {
        if (entries.isEmpty()) {
            return FuelMileageStats()
        }

        // Sort chronologically/by odometer
        val sorted = entries.sortedWith(compareBy({ it.odometerKm }, { it.timestampEpochMs }))

        val totalLitres = sorted.sumOf { it.litres }
        val totalCost = sorted.sumOf { it.totalCost }

        var lastOdometer: Double? = null
        var accumulatedLitres = 0.0
        var accumulatedCost = 0.0
        val intervals = mutableListOf<FuelIntervalResult>()

        for (fill in sorted) {
            if (lastOdometer == null) {
                lastOdometer = fill.odometerKm
            } else {
                val deltaKm = fill.odometerKm - lastOdometer
                accumulatedLitres += fill.litres
                accumulatedCost += fill.totalCost

                if (deltaKm > 0.0) {
                    val kmPerLitre = if (accumulatedLitres > 0.0) deltaKm / accumulatedLitres else 0.0
                    val kmPerCost = if (accumulatedCost > 0.0) deltaKm / accumulatedCost else null
                    val costPerKm = if (deltaKm > 0.0 && accumulatedCost > 0.0) accumulatedCost / deltaKm else null

                    intervals.add(
                        FuelIntervalResult(
                            intervalIndex = intervals.size + 1,
                            endLogId = fill.id,
                            startOdometerKm = lastOdometer,
                            endOdometerKm = fill.odometerKm,
                            distanceKm = deltaKm,
                            litresConsumed = accumulatedLitres,
                            kmPerLitre = kmPerLitre,
                            cost = accumulatedCost,
                            kmPerCost = kmPerCost,
                            costPerKm = costPerKm
                        )
                    )
                    lastOdometer = fill.odometerKm
                    accumulatedLitres = 0.0
                    accumulatedCost = 0.0
                }
            }
        }

        val totalIntervalDistance = intervals.sumOf { it.distanceKm }
        val totalIntervalLitres = intervals.sumOf { it.litresConsumed }
        val totalIntervalCost = intervals.sumOf { it.cost }

        val totalDistanceKm: Double
        var averageKmPerLitre: Double?
        var averageKmPerCost: Double?
        var averageCostPerKm: Double?

        if (currentOdometerKm != null) {
            // Distance is measured from where fuel tracking actually starts: the mileage-reset
            // baseline when one exists, otherwise the first logged fill. Measuring from 0 km
            // (the old behaviour) charged every kilometre ridden before the first log against
            // the logged litres, e.g. a bike added at 12,000 km with one 10 L fill showed 1,200 km/l.
            val firstFillOdo = sorted.first().odometerKm
            val baseOdo = startOdometerKm?.let { minOf(it, firstFillOdo) } ?: firstFillOdo
            val effectiveDistance = (maxOf(currentOdometerKm, sorted.last().odometerKm) - baseOdo).coerceAtLeast(0.0)
            totalDistanceKm = effectiveDistance
            // Round totalLitres to 1 decimal place to match displayed fuel volume (e.g. 2.77 -> 2.8)
            val displayLitres = kotlin.math.round(totalLitres * 10.0) / 10.0
            averageKmPerLitre = if (displayLitres > 0.0 && effectiveDistance > 0.0) {
                effectiveDistance / displayLitres
            } else if (totalLitres > 0.0 && effectiveDistance > 0.0) {
                effectiveDistance / totalLitres
            } else null
            averageKmPerCost = if (totalCost > 0.0 && effectiveDistance > 0.0) {
                effectiveDistance / totalCost
            } else null
            averageCostPerKm = if (effectiveDistance > 0.0 && totalCost > 0.0) {
                totalCost / effectiveDistance
            } else null
        } else {
            totalDistanceKm = if (sorted.size >= 2) {
                (sorted.last().odometerKm - sorted.first().odometerKm).coerceAtLeast(0.0)
            } else 0.0
            val displayIntervalLitres = kotlin.math.round(totalIntervalLitres * 10.0) / 10.0
            averageKmPerLitre = if (displayIntervalLitres > 0.0) {
                totalIntervalDistance / displayIntervalLitres
            } else if (totalIntervalLitres > 0.0) {
                totalIntervalDistance / totalIntervalLitres
            } else null
            averageKmPerCost = if (totalIntervalCost > 0.0) {
                totalIntervalDistance / totalIntervalCost
            } else null
            averageCostPerKm = if (totalIntervalDistance > 0.0 && totalIntervalCost > 0.0) {
                totalIntervalCost / totalIntervalDistance
            } else null
        }

        // Full-tank to full-tank: when at least two fills topped the tank up, the fuel burnt
        // between the first and last full fill is exactly the litres added after the first one,
        // so this is the most accurate average and takes precedence over the estimates above.
        fullTankAverage(sorted)?.let { full ->
            averageKmPerLitre = full.distanceKm / full.litres
            averageKmPerCost = if (full.cost > 0.0) full.distanceKm / full.cost else null
            averageCostPerKm = if (full.cost > 0.0) full.cost / full.distanceKm else null
        }

        val latestKmPerLitre = intervals.lastOrNull()?.kmPerLitre
        val latestKmPerCost = intervals.lastOrNull()?.kmPerCost

        return FuelMileageStats(
            intervals = intervals,
            averageKmPerLitre = averageKmPerLitre,
            latestKmPerLitre = latestKmPerLitre,
            averageKmPerCost = averageKmPerCost,
            latestKmPerCost = latestKmPerCost,
            averageCostPerKm = averageCostPerKm,
            totalLitres = totalLitres,
            totalCost = totalCost,
            totalRecordedDistanceKm = totalDistanceKm
        )
    }

    private class FullTankSpan(val distanceKm: Double, val litres: Double, val cost: Double)

    /**
     * Distance, litres and cost between the first and the last full-tank fill of [sorted]
     * (odometer-ordered). Litres of the opening full fill are excluded because they fuel the
     * distance after it; partial fills in between are included. Null with fewer than two full
     * fills or no distance between them.
     */
    private fun fullTankAverage(sorted: List<FuelFill>): FullTankSpan? {
        val firstFull = sorted.indexOfFirst { it.isFullTank }
        val lastFull = sorted.indexOfLast { it.isFullTank }
        if (firstFull < 0 || lastFull <= firstFull) return null
        val distance = sorted[lastFull].odometerKm - sorted[firstFull].odometerKm
        if (distance <= 0.0) return null
        val span = sorted.subList(firstFull + 1, lastFull + 1)
        val litres = span.sumOf { it.litres }
        if (litres <= 0.0) return null
        return FullTankSpan(distance, litres, span.sumOf { it.totalCost })
    }
}
