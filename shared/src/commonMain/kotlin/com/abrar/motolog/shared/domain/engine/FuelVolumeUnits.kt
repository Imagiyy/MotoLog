package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.model.FuelUnit
import com.abrar.motolog.shared.domain.util.PlatformFormatter

/**
 * Fuel volume display/input conversion. Volumes are always stored in litres; the user's
 * fuel economy setting decides the display volume: mpg (US) -> US gallons, mpg (UK) ->
 * imperial gallons, km/l and l/100km -> litres.
 */
object FuelVolumeUnits {

    fun litresPerUserUnit(fuelUnit: FuelUnit): Double = when (fuelUnit) {
        FuelUnit.MPG_US -> UnitConverter.LITERS_PER_GALLON_US
        FuelUnit.MPG_UK -> UnitConverter.LITERS_PER_GALLON_UK
        FuelUnit.KM_PER_LITER, FuelUnit.L_PER_100KM -> 1.0
    }

    fun unitLabel(fuelUnit: FuelUnit): String = when (fuelUnit) {
        FuelUnit.MPG_US -> "gal"
        FuelUnit.MPG_UK -> "gal (UK)"
        FuelUnit.KM_PER_LITER, FuelUnit.L_PER_100KM -> "L"
    }

    /** Long form for input labels, e.g. "Volume (Litres)". */
    fun inputLabel(fuelUnit: FuelUnit): String = when (fuelUnit) {
        FuelUnit.MPG_US -> "US gallons"
        FuelUnit.MPG_UK -> "UK gallons"
        FuelUnit.KM_PER_LITER, FuelUnit.L_PER_100KM -> "Litres"
    }

    fun litresToUser(litres: Double, fuelUnit: FuelUnit): Double = litres / litresPerUserUnit(fuelUnit)

    fun userToLitres(volume: Double, fuelUnit: FuelUnit): Double = volume * litresPerUserUnit(fuelUnit)

    fun format(litres: Double, fuelUnit: FuelUnit, decimals: Int = 1): String =
        "${PlatformFormatter.formatDecimal(litresToUser(litres, fuelUnit), decimals)} ${unitLabel(fuelUnit)}"
}
