package com.abrar.motolog.shared.domain.engine

/**
 * Computes pure color-interpolation weights for the speedometer arc across
 * low -> mid -> high speed zones and smooth threshold proximity shifts.
 */
object SpeedArcColorBlender {

    private const val MID_ZONE_PIVOT = 0.45f
    private const val THRESHOLD_APPROACH_RATIO = 0.75

    data class ArcColorWeights(
        val speedFraction: Float,
        val midWeight: Float,
        val highWeight: Float,
        val alertShiftFraction: Float
    )

    fun computeWeights(
        speedKmh: Double,
        maxScaleKmh: Double,
        speedAlertEnabled: Boolean,
        speedAlertThresholdKmh: Double,
        isSpeedAlert: Boolean
    ): ArcColorWeights {
        val safeSpeed = speedKmh.coerceAtLeast(0.0)
        val safeMax = maxScaleKmh.coerceAtLeast(1.0)
        val p = (safeSpeed / safeMax).toFloat().coerceIn(0f, 1f)

        val midWeight = if (p <= MID_ZONE_PIVOT) {
            (p / MID_ZONE_PIVOT).coerceIn(0f, 1f)
        } else {
            1f
        }
        val highWeight = if (p > MID_ZONE_PIVOT) {
            ((p - MID_ZONE_PIVOT) / (1f - MID_ZONE_PIVOT)).coerceIn(0f, 1f)
        } else {
            0f
        }

        val alertShift = when {
            isSpeedAlert -> 1f
            speedAlertEnabled && speedAlertThresholdKmh > 0.0 -> {
                val approachStart = speedAlertThresholdKmh * THRESHOLD_APPROACH_RATIO
                if (safeSpeed <= approachStart) {
                    0f
                } else {
                    ((safeSpeed - approachStart) / (speedAlertThresholdKmh - approachStart))
                        .toFloat()
                        .coerceIn(0f, 1f)
                }
            }
            else -> 0f
        }

        return ArcColorWeights(
            speedFraction = p,
            midWeight = midWeight,
            highWeight = highWeight,
            alertShiftFraction = alertShift
        )
    }
}

