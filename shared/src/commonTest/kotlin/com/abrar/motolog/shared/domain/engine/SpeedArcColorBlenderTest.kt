package com.abrar.motolog.shared.domain.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpeedArcColorBlenderTest {

    @Test
    fun lowToHighSpeedProgressionTracksMidAndHighWeightsSmoothly() {
        val zero = SpeedArcColorBlender.computeWeights(
            speedKmh = 0.0,
            maxScaleKmh = 200.0,
            speedAlertEnabled = false,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = false
        )
        assertEquals(0f, zero.speedFraction, 0.001f)
        assertEquals(0f, zero.midWeight, 0.001f)
        assertEquals(0f, zero.highWeight, 0.001f)
        assertEquals(0f, zero.alertShiftFraction, 0.001f)

        val mid = SpeedArcColorBlender.computeWeights(
            speedKmh = 90.0,
            maxScaleKmh = 200.0,
            speedAlertEnabled = false,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = false
        )
        assertEquals(0.45f, mid.speedFraction, 0.001f)
        assertEquals(1f, mid.midWeight, 0.001f)
        assertEquals(0f, mid.highWeight, 0.001f)

        val high = SpeedArcColorBlender.computeWeights(
            speedKmh = 145.0,
            maxScaleKmh = 200.0,
            speedAlertEnabled = false,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = false
        )
        assertEquals(1f, high.midWeight, 0.001f)
        assertEquals(0.5f, high.highWeight, 0.001f)
    }

    @Test
    fun speedNearThresholdSmoothlyShiftsTowardAlertColor() {
        val belowApproach = SpeedArcColorBlender.computeWeights(
            speedKmh = 70.0,
            maxScaleKmh = 240.0,
            speedAlertEnabled = true,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = false
        )
        assertEquals(0f, belowApproach.alertShiftFraction, 0.001f)

        val halfwayApproach = SpeedArcColorBlender.computeWeights(
            speedKmh = 87.5,
            maxScaleKmh = 240.0,
            speedAlertEnabled = true,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = false
        )
        assertEquals(0.5f, halfwayApproach.alertShiftFraction, 0.001f)

        val atThreshold = SpeedArcColorBlender.computeWeights(
            speedKmh = 100.0,
            maxScaleKmh = 240.0,
            speedAlertEnabled = true,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = false
        )
        assertEquals(1f, atThreshold.alertShiftFraction, 0.001f)

        val activeAlert = SpeedArcColorBlender.computeWeights(
            speedKmh = 60.0,
            maxScaleKmh = 240.0,
            speedAlertEnabled = true,
            speedAlertThresholdKmh = 100.0,
            isSpeedAlert = true
        )
        assertTrue(activeAlert.alertShiftFraction >= 1f)
    }
}

