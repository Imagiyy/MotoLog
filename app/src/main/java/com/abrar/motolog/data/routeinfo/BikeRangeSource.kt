package com.abrar.motolog.data.routeinfo

import com.abrar.motolog.domain.repository.GarageRepository
import com.abrar.motolog.shared.domain.model.FuelFill
import com.abrar.motolog.shared.domain.routeinfo.FuelRangeEstimator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/** Rough range in km of the rider's selected bike, or null when we can't tell. */
fun interface BikeRangeSource {
    fun rangeKm(): Flow<Double?>
}

/** Range from the selected bike's fuel log: biggest full-tank fill × average km/l. */
class GarageBikeRangeSource(private val garage: GarageRepository) : BikeRangeSource {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun rangeKm(): Flow<Double?> = garage.currentBikeId
        .flatMapLatest { bikeId ->
            if (bikeId == null) {
                flowOf(null)
            } else {
                combine(garage.observeFuelLogs(bikeId), garage.observeFuelStats(bikeId)) { logs, stats ->
                    FuelRangeEstimator.estimateRangeKm(
                        fills = logs.map {
                            FuelFill(
                                id = it.id,
                                timestampEpochMs = it.timestampEpochMs,
                                odometerKm = it.odometerKm,
                                litres = it.litres,
                                totalCost = it.totalCost,
                                isFullTank = it.isFullTank
                            )
                        },
                        averageKmPerLitre = stats.averageKmPerLitre
                    )
                }
            }
        }
        .catch { emit(null) }
        .distinctUntilChanged()
}
