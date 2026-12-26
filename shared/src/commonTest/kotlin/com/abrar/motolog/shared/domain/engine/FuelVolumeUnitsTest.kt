package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.FuelUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class FuelVolumeUnitsTest {

    @Test
    fun metricEconomyUnitsShowLitres() {
        assertEquals("12.5 L", FuelVolumeUnits.format(12.5, FuelUnit.KM_PER_LITER))
        assertEquals("12.50 L", FuelVolumeUnits.format(12.5, FuelUnit.L_PER_100KM, decimals = 2))
    }

    @Test
    fun mpgUnitsShowGallons() {
        assertEquals("1.0 gal", FuelVolumeUnits.format(UnitConverter.LITERS_PER_GALLON_US, FuelUnit.MPG_US))
        assertEquals("1.0 gal (UK)", FuelVolumeUnits.format(UnitConverter.LITERS_PER_GALLON_UK, FuelUnit.MPG_UK))
        assertEquals("2.64 gal", FuelVolumeUnits.format(10.0, FuelUnit.MPG_US, decimals = 2))
    }

    @Test
    fun roundTripsThroughUserUnits() {
        FuelUnit.entries.forEach { unit ->
            assertEquals(7.3, FuelVolumeUnits.userToLitres(FuelVolumeUnits.litresToUser(7.3, unit), unit), 1e-9)
        }
    }
}
