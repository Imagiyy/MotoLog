package com.abrar.motolog.ui.garage

import com.abrar.motolog.shared.domain.engine.FuelVolumeUnits
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.model.FuelUnit
import java.util.Locale

/**
 * Helpers for garage text fields that show a stored metric value rounded in the user's unit.
 *
 * Re-parsing the rounded text and converting back would silently change the stored value
 * whenever a dialog is confirmed without editing (e.g. 12,345.678 km shown as "7671.0" mi
 * re-saves as 12,345.649 km). When the text is unchanged, the original value is kept.
 */
object GarageInputs {

    fun formatDistanceField(km: Double, isMetric: Boolean): String =
        String.format(Locale.US, "%.1f", UnitConverter.kmToUserDistance(km, isMetric))

    /**
     * Parses a distance field to km. Returns [originalKm] untouched when [text] still equals
     * [initialText]; null when the text is not a valid non-negative number.
     */
    fun resolveDistanceKm(text: String, initialText: String, originalKm: Double, isMetric: Boolean): Double? {
        if (text.trim() == initialText.trim()) return originalKm
        val user = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
        return UnitConverter.userDistanceToKm(user, isMetric)
    }

    fun formatVolumeField(litres: Double, fuelUnit: FuelUnit): String {
        val user = FuelVolumeUnits.litresToUser(litres, fuelUnit)
        // Litres keep the value as typed; gallons get 3 decimals so the field stays readable.
        return if (FuelVolumeUnits.litresPerUserUnit(fuelUnit) == 1.0) {
            user.toString()
        } else {
            String.format(Locale.US, "%.3f", user)
        }
    }

    /** Volume counterpart of [resolveDistanceKm], in litres. */
    fun resolveVolumeLitres(text: String, initialText: String, originalLitres: Double?, fuelUnit: FuelUnit): Double? {
        if (originalLitres != null && text.trim() == initialText.trim()) return originalLitres
        val user = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        return FuelVolumeUnits.userToLitres(user, fuelUnit)
    }
}
