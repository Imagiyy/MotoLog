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
 * Where routes are planned: the public OSRM server with the phone as backup, or the phone only.
 */
enum class RoutingMode(val displayName: String, val description: String) {
    /** Ask the free public OSRM server (fast); with no internet, plan on the phone. */
    ONLINE_WITH_PHONE_BACKUP(
        displayName = "Online, phone backup",
        description = "Routes come from the free OSRM server, in about a second. With no internet, your phone plans them from downloaded road data."
    ),
    /** Plan on the phone only; nothing is sent anywhere. */
    ON_PHONE_ONLY(
        displayName = "Phone only",
        description = "Routes are planned on your phone only; your trip is never sent anywhere. Download road data for the areas you ride. Place search still uses the internet."
    );

    companion object {
        /** Stored values from older versions (GraphHopper, phone-first) map to the default. */
        fun fromStored(raw: String?): RoutingMode =
            entries.firstOrNull { it.name == raw } ?: ONLINE_WITH_PHONE_BACKUP
    }
}

