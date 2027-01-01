package com.abrar.motolog.domain.repository

import com.abrar.motolog.data.local.dao.RideSummaryRow
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.shared.domain.stats.RideSummary

fun RideEntity.toRideSummary(): RideSummary = RideSummary(
    id = id,
    bikeId = bikeId,
    startEpochMs = startTime,
    endEpochMs = endTime,
    elapsedTimeMs = elapsedTimeMs,
    distanceMeters = distanceMeters,
    movingTimeMs = movingTimeMs,
    maxSpeedMps = maxSpeedMs,
    elevationGainMeters = elevationGainMeters,
    maxLeanLeftDeg = maxLeanLeftDeg,
    maxLeanRightDeg = maxLeanRightDeg
)

fun RideSummaryRow.toRideSummary(): RideSummary = RideSummary(
    id = id,
    bikeId = bikeId,
    startEpochMs = startTime,
    endEpochMs = endTime,
    elapsedTimeMs = elapsedTimeMs,
    distanceMeters = distanceMeters,
    movingTimeMs = movingTimeMs,
    maxSpeedMps = maxSpeedMs,
    elevationGainMeters = elevationGainMeters,
    maxLeanLeftDeg = maxLeanLeftDeg,
    maxLeanRightDeg = maxLeanRightDeg
)
