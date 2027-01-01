package com.abrar.motolog.shared.domain.model

/**
 * Fuel economy display unit options.
 */
enum class FuelUnit(val displayName: String, val unitLabel: String) {
    KM_PER_LITER("km/l", "km/l"),
    L_PER_100KM("l/100km", "l/100km"),
    MPG_US("mpg (US)", "mpg"),
    MPG_UK("mpg (UK)", "mpg")
}

/**
 * GPS tracking mode balancing accuracy vs battery consumption.
 */
enum class TrackingMode(val displayName: String, val description: String) {
    HIGH_ACCURACY(
        displayName = "High Accuracy",
        description = "1s updates, maximum GPS precision. Ideal for twisty roads and short rides."
    ),
    BATTERY_SAVER(
        displayName = "Battery Saver",
        description = "3s updates, ~30-40% reduced battery drain. Recommended for all-day touring."
    )
}

/**
 * Speed alert notification style.
 */
enum class SpeedAlertStyle(val displayName: String) {
    VISUAL_ONLY("Visual Highlight Only"),
    VISUAL_AND_HAPTIC("Visual & Vibration"),
    ALL("Visual, Vibration & Audio Chime")
}

/**
 * Default map background theme option.
 */
enum class MapThemePreference(val displayName: String, val description: String) {
    DARK("Dark", "Dark background map style, optimized for night rides and AMOLED displays"),
    LIGHT("White / Light", "Clean white background map style with high daytime contrast")
}

/**
 * Where routes are planned: always on the phone, optionally with the public OSRM server as backup.
 */
enum class RoutingMode(val displayName: String, val description: String) {
    /** Plan on the phone; if the area's road data is missing, ask the free public OSRM server. */
    ON_PHONE_WITH_ONLINE_BACKUP(
        displayName = "Phone, online backup",
        description = "Routes are planned on your phone. Where road data isn't downloaded, the free OSRM server is used."
    ),
    /** Plan on the phone only; nothing is sent anywhere. */
    ON_PHONE_ONLY(
        displayName = "Phone only",
        description = "Routes are planned on your phone only; your trip is never sent anywhere. Download road data for the areas you ride. Place search still uses the internet."
    );

    companion object {
        /** Stored values from older versions (GraphHopper modes) map to the default. */
        fun fromStored(raw: String?): RoutingMode =
            entries.firstOrNull { it.name == raw } ?: ON_PHONE_WITH_ONLINE_BACKUP
    }
}

