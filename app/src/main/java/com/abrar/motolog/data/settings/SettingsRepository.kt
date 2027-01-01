package com.abrar.motolog.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.engine.GpxPrivacyRedactor
import com.abrar.motolog.shared.domain.model.FuelUnit
import com.abrar.motolog.shared.domain.model.RoutingMode
import com.abrar.motolog.shared.domain.model.SpeedAlertStyle
import com.abrar.motolog.shared.domain.model.TrackingMode
import com.abrar.motolog.ui.theme.MotoLogThemes
import com.abrar.motolog.ui.theme.ThemeMode
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.preferences.core.emptyPreferences
import com.abrar.motolog.data.local.dao.BikeDao
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atomic snapshot of theme and custom dashboard colors to avoid multi-emission
 * startup flashes and extra root recompositions.
 */
data class DashboardThemeConfig(
    val themeMode: ThemeMode = ThemeMode.SUMI_SHU,
    val textColor: Long = SettingsRepository.DEFAULT_DASHBOARD_TEXT_COLOR,
    val backgroundColor: Long = SettingsRepository.DEFAULT_DASHBOARD_BG_COLOR,
    val accentColor: Long = SettingsRepository.DEFAULT_DASHBOARD_ACCENT_COLOR,
    val componentColor: Long = SettingsRepository.DEFAULT_DASHBOARD_COMPONENT_COLOR
)

/**
 * Repository wrapping DataStore Preferences for app-wide settings.
 * Provides type-safe accessors for each setting.
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    /**
     * Used to validate [currentBikeId] against the bikes that actually exist. Optional so
     * unit tests that only exercise preferences can construct the repository without Room.
     */
    private val bikeDao: BikeDao? = null
) {

    /**
     * All settings flows read through this. A read failure (unreadable file, I/O error)
     * falls back to defaults instead of crashing every collector; corrupt files are
     * replaced by the corruption handler installed in DataStoreModule.
     */
    private val settingsData: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    // ============================================================
    // Preference Keys
    // ============================================================

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_PAUSE_ENABLED = booleanPreferencesKey("auto_pause_enabled")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val AUTO_START_ENABLED = booleanPreferencesKey("auto_start_enabled")
        val AUTO_STOP_ENABLED = booleanPreferencesKey("auto_stop_enabled")
        val AUTO_STOP_MINUTES = intPreferencesKey("auto_stop_minutes")
        val USE_METRIC_UNITS = booleanPreferencesKey("use_metric_units")
        val FUEL_UNIT = stringPreferencesKey("fuel_unit")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val TRACKING_MODE = stringPreferencesKey("tracking_mode")
        val SPEED_ALERT_ENABLED = booleanPreferencesKey("speed_alert_enabled")
        val DOCUMENT_REMINDERS_ENABLED = booleanPreferencesKey("document_reminders_enabled")
        val SPEED_ALERT_THRESHOLD_KMH = doublePreferencesKey("speed_alert_threshold_kmh")
        val SPEED_ALERT_STYLE = stringPreferencesKey("speed_alert_style")
        val VOICE_ANNOUNCEMENTS_ENABLED = booleanPreferencesKey("voice_announcements_enabled")
        val THERMAL_ECO_MODE = booleanPreferencesKey("thermal_eco_mode")
        val DISCLAIMER_ACCEPTED = booleanPreferencesKey("disclaimer_accepted")
        val BATTERY_GUIDANCE_SEEN = booleanPreferencesKey("battery_guidance_seen")
        val CURRENT_BIKE_ID = longPreferencesKey("current_bike_id")
        val DEFAULT_MAP_THEME = stringPreferencesKey("default_map_theme")
        val DASHBOARD_TEXT_COLOR = longPreferencesKey("dashboard_text_color")
        val DASHBOARD_BG_COLOR = longPreferencesKey("dashboard_bg_color")
        val DASHBOARD_ACCENT_COLOR = longPreferencesKey("dashboard_accent_color")
        val DASHBOARD_COMPONENT_COLOR = longPreferencesKey("dashboard_component_color")
        // Retired with GraphHopper; kept only so [removeRetiredRoutingSettings] can delete them.
        val RETIRED_ROUTING_API_KEY = stringPreferencesKey("routing_api_key")
        val RETIRED_ROUTING_PROVIDER_URL = stringPreferencesKey("routing_provider_url")
        val ROUTING_AUTO_REROUTE_ENABLED = booleanPreferencesKey("routing_auto_reroute_enabled")
        val NAVIGATION_FEATURE_ENABLED = booleanPreferencesKey("navigation_feature_enabled")
        val ROUTING_MODE = stringPreferencesKey("routing_mode")
        val RETIRED_ROUTING_SELF_HOSTED_URL = stringPreferencesKey("routing_self_hosted_url")
        val NEARBY_SEARCH_ENABLED = booleanPreferencesKey("nearby_search_enabled")
        val INITIAL_SEARCH_RADIUS_KM = intPreferencesKey("initial_search_radius_km")
        val GLOBAL_SEARCH_FALLBACK = booleanPreferencesKey("global_search_fallback")
        val ROUTING_AVOID_TOLLS = booleanPreferencesKey("routing_avoid_tolls")
        val ROUTING_AVOID_FERRIES = booleanPreferencesKey("routing_avoid_ferries")
        val ROUTING_AVOID_HIGHWAYS = booleanPreferencesKey("routing_avoid_highways")
        val ROUTING_AVOID_UNPAVED = booleanPreferencesKey("routing_avoid_unpaved")
        val RESET_MILEAGE_CONTINUE_ODO = booleanPreferencesKey("reset_mileage_continue_odo")
        val RESET_MILEAGE_CLEAR_LOGS = booleanPreferencesKey("reset_mileage_clear_logs")
        val FUEL_FULL_TANK_DEFAULT = booleanPreferencesKey("fuel_full_tank_default")
        val FUEL_SYNC_ODOMETER_DEFAULT = booleanPreferencesKey("fuel_sync_odometer_default")
        val GPX_IMPORT_ADD_TO_ODO_DEFAULT = booleanPreferencesKey("gpx_import_add_to_odo_default")
        val GPX_PRIVACY_ZONE_ENABLED = booleanPreferencesKey("gpx_privacy_zone_enabled")
        val GPX_PRIVACY_RADIUS_METERS = intPreferencesKey("gpx_privacy_radius_meters")
        val ROUTE_FUEL_WEATHER_ENABLED = booleanPreferencesKey("route_fuel_weather_enabled")
    }

    // ============================================================
    // Theme & Custom Colors
    // ============================================================

    companion object {
        const val DEFAULT_AUTO_STOP_MINUTES = 15

        const val DEFAULT_DASHBOARD_TEXT_COLOR = 0xFFEFECE4L
        const val DEFAULT_DASHBOARD_BG_COLOR = 0xFF16161AL
        const val DEFAULT_DASHBOARD_ACCENT_COLOR = 0xFFEB674BL
        const val DEFAULT_DASHBOARD_COMPONENT_COLOR = 0xFF202026L
        const val DEFAULT_SEARCH_RADIUS_KM = 50
    }

    val themeMode: Flow<ThemeMode> = settingsData.map { prefs ->
        ThemeMode.fromSerialized(prefs[Keys.THEME_MODE])
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        val tokens = MotoLogThemes.forMode(mode)
        dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
            prefs[Keys.DASHBOARD_TEXT_COLOR] = tokens.onSurface.toArgb().toLong() and 0xFFFFFFFFL
            prefs[Keys.DASHBOARD_BG_COLOR] = tokens.background.toArgb().toLong() and 0xFFFFFFFFL
            prefs[Keys.DASHBOARD_ACCENT_COLOR] = tokens.accent.toArgb().toLong() and 0xFFFFFFFFL
            prefs[Keys.DASHBOARD_COMPONENT_COLOR] = tokens.surface.toArgb().toLong() and 0xFFFFFFFFL
        }
    }

    val defaultMapTheme: Flow<com.abrar.motolog.shared.domain.model.MapThemePreference> = settingsData.map { prefs ->
        val raw = prefs[Keys.DEFAULT_MAP_THEME]
        try {
            if (raw != null) com.abrar.motolog.shared.domain.model.MapThemePreference.valueOf(raw) else com.abrar.motolog.shared.domain.model.MapThemePreference.LIGHT
        } catch (_: Exception) {
            com.abrar.motolog.shared.domain.model.MapThemePreference.LIGHT
        }
    }

    suspend fun setDefaultMapTheme(pref: com.abrar.motolog.shared.domain.model.MapThemePreference) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_MAP_THEME] = pref.name
        }
    }

    val dashboardTextColor: Flow<Long> = settingsData.map { prefs ->
        prefs[Keys.DASHBOARD_TEXT_COLOR] ?: DEFAULT_DASHBOARD_TEXT_COLOR
    }

    suspend fun setDashboardTextColor(color: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.DASHBOARD_TEXT_COLOR] = color
        }
    }

    val dashboardBgColor: Flow<Long> = settingsData.map { prefs ->
        prefs[Keys.DASHBOARD_BG_COLOR] ?: DEFAULT_DASHBOARD_BG_COLOR
    }

    suspend fun setDashboardBgColor(color: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.DASHBOARD_BG_COLOR] = color
        }
    }

    val dashboardAccentColor: Flow<Long> = settingsData.map { prefs ->
        prefs[Keys.DASHBOARD_ACCENT_COLOR] ?: DEFAULT_DASHBOARD_ACCENT_COLOR
    }

    suspend fun setDashboardAccentColor(color: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.DASHBOARD_ACCENT_COLOR] = color
        }
    }

    val dashboardComponentColor: Flow<Long> = settingsData.map { prefs ->
        prefs[Keys.DASHBOARD_COMPONENT_COLOR] ?: DEFAULT_DASHBOARD_COMPONENT_COLOR
    }

    suspend fun setDashboardComponentColor(color: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.DASHBOARD_COMPONENT_COLOR] = color
        }
    }

    val dashboardThemeConfig: Flow<DashboardThemeConfig> = settingsData.map { prefs ->
        val mode = ThemeMode.fromSerialized(prefs[Keys.THEME_MODE])
        val tokens = MotoLogThemes.forMode(mode)
        DashboardThemeConfig(
            themeMode = mode,
            textColor = prefs[Keys.DASHBOARD_TEXT_COLOR] ?: (tokens.onSurface.toArgb().toLong() and 0xFFFFFFFFL),
            backgroundColor = prefs[Keys.DASHBOARD_BG_COLOR] ?: (tokens.background.toArgb().toLong() and 0xFFFFFFFFL),
            accentColor = prefs[Keys.DASHBOARD_ACCENT_COLOR] ?: (tokens.accent.toArgb().toLong() and 0xFFFFFFFFL),
            componentColor = prefs[Keys.DASHBOARD_COMPONENT_COLOR] ?: (tokens.surface.toArgb().toLong() and 0xFFFFFFFFL)
        )
    }.distinctUntilChanged()

    suspend fun setDashboardColors(
        textColor: Long,
        backgroundColor: Long,
        accentColor: Long,
        componentColor: Long
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.DASHBOARD_TEXT_COLOR] = textColor
            prefs[Keys.DASHBOARD_BG_COLOR] = backgroundColor
            prefs[Keys.DASHBOARD_ACCENT_COLOR] = accentColor
            prefs[Keys.DASHBOARD_COMPONENT_COLOR] = componentColor
        }
    }

    suspend fun resetDashboardColors() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.DASHBOARD_TEXT_COLOR)
            prefs.remove(Keys.DASHBOARD_BG_COLOR)
            prefs.remove(Keys.DASHBOARD_ACCENT_COLOR)
            prefs.remove(Keys.DASHBOARD_COMPONENT_COLOR)
        }
    }

    // ============================================================
    // Auto-Pause
    // ============================================================

    val autoPauseEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.AUTO_PAUSE_ENABLED] ?: true // Enabled by default
    }

    suspend fun setAutoPauseEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.AUTO_PAUSE_ENABLED] = enabled
        }
    }

    // ============================================================
    // Auto start / auto stop
    // ============================================================

    /** Start recording when Android's motion detection says the rider set off. Off by default. */
    val autoStartEnabled: Flow<Boolean> = settingsData.map { prefs -> prefs[Keys.AUTO_START_ENABLED] ?: false }

    suspend fun setAutoStartEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.AUTO_START_ENABLED] = enabled }
    }

    /** Save the ride on its own after the bike has not moved for [autoStopMinutes]. */
    val autoStopEnabled: Flow<Boolean> = settingsData.map { prefs -> prefs[Keys.AUTO_STOP_ENABLED] ?: true }

    suspend fun setAutoStopEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.AUTO_STOP_ENABLED] = enabled }
    }

    val autoStopMinutes: Flow<Int> = settingsData.map { prefs ->
        (prefs[Keys.AUTO_STOP_MINUTES] ?: DEFAULT_AUTO_STOP_MINUTES).coerceIn(1, 120)
    }

    suspend fun setAutoStopMinutes(minutes: Int) {
        dataStore.edit { prefs -> prefs[Keys.AUTO_STOP_MINUTES] = minutes.coerceIn(1, 120) }
    }

    // ============================================================
    // Keep Screen On
    // ============================================================

    val keepScreenOn: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.KEEP_SCREEN_ON] ?: true // On by default for riding
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.KEEP_SCREEN_ON] = enabled
        }
    }

    // ============================================================
    // Units (Speed & Distance)
    // ============================================================

    val useMetricUnits: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.USE_METRIC_UNITS] ?: true // Metric by default
    }

    suspend fun setUseMetricUnits(metric: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.USE_METRIC_UNITS] = metric
        }
    }

    // ============================================================
    // Fuel Economy Units
    // ============================================================

    val fuelUnit: Flow<FuelUnit> = settingsData.map { prefs ->
        try {
            prefs[Keys.FUEL_UNIT]?.let { FuelUnit.valueOf(it) } ?: FuelUnit.KM_PER_LITER
        } catch (_: IllegalArgumentException) {
            FuelUnit.KM_PER_LITER
        }
    }

    suspend fun setFuelUnit(unit: FuelUnit) {
        dataStore.edit { prefs ->
            prefs[Keys.FUEL_UNIT] = unit.name
        }
    }

    // ============================================================
    // Currency Symbol (Display only)
    // ============================================================

    val currencySymbol: Flow<String> = settingsData.map { prefs ->
        prefs[Keys.CURRENCY_SYMBOL] ?: "$"
    }

    suspend fun setCurrencySymbol(symbol: String) {
        dataStore.edit { prefs ->
            prefs[Keys.CURRENCY_SYMBOL] = symbol.trim().ifEmpty { "$" }
        }
    }

    // ============================================================
    // Tracking Mode (Accuracy vs Battery)
    // ============================================================

    val trackingMode: Flow<TrackingMode> = settingsData.map { prefs ->
        try {
            prefs[Keys.TRACKING_MODE]?.let { TrackingMode.valueOf(it) } ?: TrackingMode.HIGH_ACCURACY
        } catch (_: IllegalArgumentException) {
            TrackingMode.HIGH_ACCURACY
        }
    }

    suspend fun setTrackingMode(mode: TrackingMode) {
        dataStore.edit { prefs ->
            prefs[Keys.TRACKING_MODE] = mode.name
        }
    }

    // ============================================================
    // Document reminders
    // ============================================================

    /** Expiry reminders for licence, insurance, PUC and other papers. On by default. */
    val documentRemindersEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.DOCUMENT_REMINDERS_ENABLED] ?: true
    }

    suspend fun setDocumentRemindersEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.DOCUMENT_REMINDERS_ENABLED] = enabled
        }
    }

    // ============================================================
    // Speed Alert
    // ============================================================

    val speedAlertEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.SPEED_ALERT_ENABLED] ?: false
    }

    suspend fun setSpeedAlertEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SPEED_ALERT_ENABLED] = enabled
        }
    }

    val speedAlertThresholdKmh: Flow<Double> = settingsData.map { prefs ->
        prefs[Keys.SPEED_ALERT_THRESHOLD_KMH] ?: TrackingConstants.SPEED_ALERT_DEFAULT_THRESHOLD_KMH
    }

    suspend fun setSpeedAlertThresholdKmh(thresholdKmh: Double) {
        dataStore.edit { prefs ->
            prefs[Keys.SPEED_ALERT_THRESHOLD_KMH] = thresholdKmh
        }
    }

    val speedAlertStyle: Flow<SpeedAlertStyle> = settingsData.map { prefs ->
        try {
            prefs[Keys.SPEED_ALERT_STYLE]?.let { SpeedAlertStyle.valueOf(it) } ?: SpeedAlertStyle.ALL
        } catch (_: IllegalArgumentException) {
            SpeedAlertStyle.ALL
        }
    }

    suspend fun setSpeedAlertStyle(style: SpeedAlertStyle) {
        dataStore.edit { prefs ->
            prefs[Keys.SPEED_ALERT_STYLE] = style.name
        }
    }

    // ============================================================
    // Voice Announcements & Thermal Eco Mode
    // ============================================================

    val voiceAnnouncementsEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.VOICE_ANNOUNCEMENTS_ENABLED] ?: false
    }

    suspend fun setVoiceAnnouncementsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.VOICE_ANNOUNCEMENTS_ENABLED] = enabled
        }
    }

    val thermalEcoMode: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.THERMAL_ECO_MODE] ?: false
    }

    suspend fun setThermalEcoMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.THERMAL_ECO_MODE] = enabled
        }
    }

    // ============================================================
    // Disclaimer
    // ============================================================

    val disclaimerAccepted: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.DISCLAIMER_ACCEPTED] ?: false
    }

    suspend fun setDisclaimerAccepted(accepted: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.DISCLAIMER_ACCEPTED] = accepted
        }
    }

    // ============================================================
    // Battery Optimization Guidance
    // ============================================================

    val batteryGuidanceSeen: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.BATTERY_GUIDANCE_SEEN] ?: false
    }

    suspend fun setBatteryGuidanceSeen(seen: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.BATTERY_GUIDANCE_SEEN] = seen
        }
    }

    // ============================================================
    // Active Bike Selection
    // ============================================================

    /** Raw stored selection, which may point at a bike that no longer exists. */
    private val storedCurrentBikeId: Flow<Long?> = settingsData.map { prefs ->
        prefs[Keys.CURRENT_BIKE_ID]
    }.distinctUntilChanged()

    /**
     * The selected bike, or null when nothing is selected or the stored id no longer matches
     * a bike in the database (for example after a cloud restore brought back preferences but
     * not the database). Recording a ride with a stale id would violate the rides.bikeId
     * foreign key, so callers never see one.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val currentBikeId: Flow<Long?> = storedCurrentBikeId.flatMapLatest { storedId ->
        val dao = bikeDao
        if (storedId == null || dao == null) {
            flowOf(storedId)
        } else {
            dao.getAllBikes().map { bikes -> storedId.takeIf { id -> bikes.any { it.id == id } } }
        }
    }.distinctUntilChanged()

    /**
     * Removes a stored bike selection that no longer matches an existing bike.
     * Returns true when a stale value was cleared. Called once at app start.
     */
    suspend fun clearStaleCurrentBikeId(): Boolean {
        val dao = bikeDao ?: return false
        val storedId = storedCurrentBikeId.first() ?: return false
        if (dao.getBikeById(storedId) != null) return false
        var cleared = false
        dataStore.edit { prefs ->
            // Re-check inside the edit so a selection made concurrently is not wiped.
            if (prefs[Keys.CURRENT_BIKE_ID] == storedId) {
                prefs.remove(Keys.CURRENT_BIKE_ID)
                cleared = true
            }
        }
        return cleared
    }

    suspend fun setCurrentBikeId(bikeId: Long?) {
        dataStore.edit { prefs ->
            if (bikeId != null) {
                prefs[Keys.CURRENT_BIKE_ID] = bikeId
            } else {
                prefs.remove(Keys.CURRENT_BIKE_ID)
            }
        }
    }

    // ============================================================
    // Routing & Navigation Preferences
    // ============================================================

    val routingAutoRerouteEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.ROUTING_AUTO_REROUTE_ENABLED] ?: true
    }

    suspend fun setRoutingAutoRerouteEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTING_AUTO_REROUTE_ENABLED] = enabled
        }
    }

    val navigationFeatureEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.NAVIGATION_FEATURE_ENABLED] ?: true
    }

    suspend fun setNavigationFeatureEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.NAVIGATION_FEATURE_ENABLED] = enabled
        }
    }

    // ============================================================
    // Routing mode (phone only, or phone with the OSRM server as backup)
    // ============================================================

    val routingMode: Flow<RoutingMode> = settingsData.map { prefs ->
        RoutingMode.fromStored(prefs[Keys.ROUTING_MODE])
    }

    /** Deletes the old GraphHopper API key and server addresses left by earlier versions. */
    suspend fun removeRetiredRoutingSettings() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.RETIRED_ROUTING_API_KEY)
            prefs.remove(Keys.RETIRED_ROUTING_PROVIDER_URL)
            prefs.remove(Keys.RETIRED_ROUTING_SELF_HOSTED_URL)
        }
    }

    suspend fun setRoutingMode(mode: RoutingMode) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTING_MODE] = mode.name
        }
    }

    val nearbySearchEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.NEARBY_SEARCH_ENABLED] ?: true
    }

    suspend fun setNearbySearchEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.NEARBY_SEARCH_ENABLED] = enabled
        }
    }

    val initialSearchRadiusKm: Flow<Int> = settingsData.map { prefs ->
        prefs[Keys.INITIAL_SEARCH_RADIUS_KM] ?: DEFAULT_SEARCH_RADIUS_KM
    }

    suspend fun setInitialSearchRadiusKm(radiusKm: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.INITIAL_SEARCH_RADIUS_KM] = radiusKm.coerceIn(5, 500)
        }
    }

    val globalSearchFallback: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.GLOBAL_SEARCH_FALLBACK] ?: true
    }

    suspend fun setGlobalSearchFallback(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.GLOBAL_SEARCH_FALLBACK] = enabled
        }
    }

    val routingAvoidTolls: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.ROUTING_AVOID_TOLLS] ?: false
    }

    suspend fun setRoutingAvoidTolls(avoid: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTING_AVOID_TOLLS] = avoid
        }
    }

    val routingAvoidFerries: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.ROUTING_AVOID_FERRIES] ?: false
    }

    suspend fun setRoutingAvoidFerries(avoid: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTING_AVOID_FERRIES] = avoid
        }
    }

    val routingAvoidHighways: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.ROUTING_AVOID_HIGHWAYS] ?: false
    }

    suspend fun setRoutingAvoidHighways(avoid: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTING_AVOID_HIGHWAYS] = avoid
        }
    }

    val routingAvoidUnpaved: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.ROUTING_AVOID_UNPAVED] ?: false
    }

    suspend fun setRoutingAvoidUnpaved(avoid: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTING_AVOID_UNPAVED] = avoid
        }
    }

    // ============================================================
    // Persistent Checkbox Defaults
    // ============================================================

    val resetMileageContinueOdoDefault: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.RESET_MILEAGE_CONTINUE_ODO] ?: false
    }.distinctUntilChanged()

    val resetMileageClearLogsDefault: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.RESET_MILEAGE_CLEAR_LOGS] ?: false
    }.distinctUntilChanged()

    suspend fun setResetMileageDefaults(continueWithOdometer: Boolean, clearLogs: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.RESET_MILEAGE_CONTINUE_ODO] = continueWithOdometer
            prefs[Keys.RESET_MILEAGE_CLEAR_LOGS] = clearLogs
        }
    }

    suspend fun setResetMileageContinueOdoDefault(continueWithOdometer: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.RESET_MILEAGE_CONTINUE_ODO] = continueWithOdometer
        }
    }

    suspend fun setResetMileageClearLogsDefault(clearLogs: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.RESET_MILEAGE_CLEAR_LOGS] = clearLogs
        }
    }

    val fuelFullTankDefault: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.FUEL_FULL_TANK_DEFAULT] ?: false
    }.distinctUntilChanged()

    val fuelSyncOdometerDefault: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.FUEL_SYNC_ODOMETER_DEFAULT] ?: true
    }.distinctUntilChanged()

    suspend fun setFuelDialogDefaults(isFullTank: Boolean, syncOdometer: Boolean?) {
        dataStore.edit { prefs ->
            prefs[Keys.FUEL_FULL_TANK_DEFAULT] = isFullTank
            if (syncOdometer != null) {
                prefs[Keys.FUEL_SYNC_ODOMETER_DEFAULT] = syncOdometer
            }
        }
    }

    val gpxImportAddToOdoDefault: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.GPX_IMPORT_ADD_TO_ODO_DEFAULT] ?: false
    }.distinctUntilChanged()

    suspend fun setGpxImportAddToOdoDefault(countsTowardOdometer: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.GPX_IMPORT_ADD_TO_ODO_DEFAULT] = countsTowardOdometer
        }
    }

    val gpxPrivacyZoneEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.GPX_PRIVACY_ZONE_ENABLED] ?: false
    }.distinctUntilChanged()

    val gpxPrivacyRadiusMeters: Flow<Int> = settingsData.map { prefs ->
        (prefs[Keys.GPX_PRIVACY_RADIUS_METERS] ?: GpxPrivacyRedactor.DEFAULT_RADIUS_METERS)
            .coerceIn(100, 5_000)
    }.distinctUntilChanged()

    suspend fun setGpxPrivacyZoneEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.GPX_PRIVACY_ZONE_ENABLED] = enabled
        }
    }

    suspend fun setGpxPrivacyRadiusMeters(radiusMeters: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.GPX_PRIVACY_RADIUS_METERS] = radiusMeters.coerceIn(100, 5_000)
        }
    }

    suspend fun activeGpxPrivacyRadiusMeters(): Double {
        return if (gpxPrivacyZoneEnabled.first()) {
            gpxPrivacyRadiusMeters.first().toDouble()
        } else {
            0.0
        }
    }

    // ============================================================
    // Fuel and weather on route
    // ============================================================

    /** Look up fuel stations and weather along a planned route (online mode only). */
    val routeFuelWeatherEnabled: Flow<Boolean> = settingsData.map { prefs ->
        prefs[Keys.ROUTE_FUEL_WEATHER_ENABLED] ?: true
    }.distinctUntilChanged()

    suspend fun setRouteFuelWeatherEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ROUTE_FUEL_WEATHER_ENABLED] = enabled
        }
    }
}
