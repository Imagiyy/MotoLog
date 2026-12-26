package com.abrar.motolog.ui.garage

import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.model.FuelUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GarageInputsTest {

    @Test
    fun unchangedImperialOdometerKeepsStoredKmExactly() {
        // Review finding: editing a fuel log in mi re-saved the odometer from a "%.1f" mi string.
        val storedKm = 12_345.678
        val text = GarageInputs.formatDistanceField(storedKm, isMetric = false)
        assertEquals("7671.2", text)

        // The naive round trip drifts by tens of metres...
        val naive = UnitConverter.userDistanceToKm(text.toDouble(), isMetric = false)
        assertNotEquals(storedKm, naive, 0.001)

        // ...the resolver keeps the stored value when nothing was edited.
        assertEquals(storedKm, GarageInputs.resolveDistanceKm(text, text, storedKm, isMetric = false)!!, 0.0)
        assertEquals(storedKm, GarageInputs.resolveDistanceKm(" $text ", text, storedKm, isMetric = false)!!, 0.0)
    }

    @Test
    fun editedDistanceIsConvertedFromUserUnits() {
        val initial = GarageInputs.formatDistanceField(100.0, isMetric = false)
        assertEquals(160.9344, GarageInputs.resolveDistanceKm("100", initial, 100.0, isMetric = false)!!, 1e-9)
        assertEquals(250.0, GarageInputs.resolveDistanceKm("250", "100.0", 100.0, isMetric = true)!!, 0.0)
    }

    @Test
    fun invalidDistanceReturnsNull() {
        assertNull(GarageInputs.resolveDistanceKm("abc", "1.0", 1.0, isMetric = true))
        assertNull(GarageInputs.resolveDistanceKm("-5", "1.0", 1.0, isMetric = true))
        assertNull(GarageInputs.resolveDistanceKm("", "1.0", 1.0, isMetric = true))
    }

    @Test
    fun unchangedGallonVolumeKeepsStoredLitres() {
        val litres = 10.0
        val text = GarageInputs.formatVolumeField(litres, FuelUnit.MPG_US)
        assertEquals("2.642", text)
        assertEquals(litres, GarageInputs.resolveVolumeLitres(text, text, litres, FuelUnit.MPG_US)!!, 0.0)
        // Edited: 3 US gal -> litres
        assertEquals(3 * UnitConverter.LITERS_PER_GALLON_US, GarageInputs.resolveVolumeLitres("3", text, litres, FuelUnit.MPG_US)!!, 1e-9)
        // New log (no original) with litres setting
        assertEquals(7.5, GarageInputs.resolveVolumeLitres("7.5", "", null, FuelUnit.KM_PER_LITER)!!, 0.0)
        assertNull(GarageInputs.resolveVolumeLitres("", "", null, FuelUnit.KM_PER_LITER))
    }
}
