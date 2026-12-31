package com.abrar.motolog.shared.domain

/**
 * All tunable tracking thresholds for MotoLog.
 *
 * These values control GPS point filtering, speed classification,
 * auto-pause behavior, and update intervals. They are centralized
 * here so they can be adjusted without touching any logic code.
 *
 * No Android imports — this is pure Kotlin and fully unit-testable.
 */
object TrackingConstants {

    // ============================================================
    // GPS Point Filtering
    // ============================================================

    /** Maximum acceptable GPS accuracy in meters.
     *  Points with accuracy worse than this are rejected. */
    const val MIN_GPS_ACCURACY_METERS: Double = 25.0

    /** GPS speed below this threshold (km/h) is treated as zero
     *  to filter stationary GPS noise/jitter. */
    const val STATIONARY_SPEED_THRESHOLD_KMH: Double = 1.5

    /** When speed is under this threshold (km/h), do not add distance
     *  for segments shorter than the point's accuracy radius. */
    const val LOW_SPEED_DISTANCE_THRESHOLD_KMH: Double = 3.0

    /** Maximum plausible motorcycle speed (km/h).
     *  Implied speeds above this between consecutive points are
     *  rejected as GPS spikes. */
    const val MAX_PLAUSIBLE_SPEED_KMH: Double = 250.0

    /** Maximum plausible acceleration (m/s²).
     *  Speed changes implying acceleration above this between
     *  consecutive points are rejected as GPS spikes. */
    const val MAX_ACCELERATION_MS2: Double = 15.0

    /** Optional minimum distance (meters) before confirming a ride start.
     *  Set to 0.0 so distance and live speed begin immediately once an accurate
     *  GPS fix (<= MIN_GPS_ACCURACY_METERS) is available and movement exceeds
     *  stationary noise filtering. */
    const val START_CONFIRMATION_DISTANCE_METERS: Double = 0.0

    /** Minimum distance (meters) required for a ride to be saved to history upon stop.
     *  Rides stopped with distance below this and zero moving time/speed are discarded as empty/zero rides. */
    const val MIN_SAVEABLE_RIDE_DISTANCE_METERS: Double = 10.0

    // ============================================================
    // Auto-Pause
    // ============================================================

    /** Speed threshold (km/h) below which auto-pause timer starts. */
    const val AUTO_PAUSE_SPEED_THRESHOLD_KMH: Double = 3.0

    /** Duration (seconds) speed must stay below the auto-pause
     *  threshold before pausing moving time. */
    const val AUTO_PAUSE_DELAY_SECONDS: Int = 8

    /** Speed threshold (km/h) above which auto-pause resumes
     *  tracking. This is higher than the pause threshold to create
     *  hysteresis and avoid rapid pause/resume cycling. */
    const val AUTO_RESUME_SPEED_THRESHOLD_KMH: Double = 5.0

    // ============================================================
    // Location Update Intervals
    // ============================================================

    /** Desired interval between location updates (milliseconds).
     *  500 ms asks for 2 Hz. Most phone GNSS chips compute 1 fix per second, so on those this changes
     *  nothing; chips and fused providers that can produce faster fixes now deliver them, which
     *  shortens the map's lag behind the bike and the chord-cutting on curves. */
    const val LOCATION_UPDATE_INTERVAL_MS: Long = 500L

    /** Fastest acceptable interval between location updates (milliseconds).
     *  The system will not deliver updates faster than this. 200 ms (5 Hz) lets a phone whose
     *  GNSS runs faster deliver every fix; RideCalculator's Doppler-clamped distance handles any rate. */
    const val LOCATION_FASTEST_INTERVAL_MS: Long = 200L

    /** Desired interval when vehicle is stationary or moving very slowly (< 3 km/h). */
    const val ADAPTIVE_STATIONARY_INTERVAL_MS: Long = 3_000L

    /** Desired interval when tracking is paused (auto or manual). */
    const val ADAPTIVE_PAUSED_INTERVAL_MS: Long = 4_000L

    /** Desired interval when GPS signal is lost to conserve power during tunnels/gaps. */
    const val ADAPTIVE_GPS_LOST_INTERVAL_MS: Long = 5_000L

    // ============================================================
    // GPS Signal Loss
    // ============================================================

    /** Duration (seconds) without a location update before
     *  declaring GPS signal lost. */
    const val GPS_SIGNAL_LOST_TIMEOUT_SECONDS: Int = 10

    /** Maximum interval (milliseconds) between consecutive points before
     *  treating the segment as a signal gap. Fix-to-fix distance is not accumulated across a
     *  gap; only the conservative straight-line bridge (see [GAP_BRIDGE_MAX_MS]) may be. */
    const val GAP_THRESHOLD_MS: Long = 10_000L

    /** Longest signal gap (milliseconds) across which the straight-line distance between the
     *  two good fixes on either side may be credited. The chord is a lower bound of the real
     *  path, so this never invents distance; beyond this the riding state is too uncertain. */
    const val GAP_BRIDGE_MAX_MS: Long = 120_000L

    /** At least one side of a bridged gap must be moving faster than this (km/h). */
    const val GAP_BRIDGE_MIN_END_SPEED_KMH: Double = 5.0

    /** The straight-line speed across a bridged gap may not exceed
     *  max(end speeds) * this factor + [GAP_BRIDGE_SPEED_SLACK_KMH]. */
    const val GAP_BRIDGE_SPEED_FACTOR: Double = 1.3

    /** Additive slack (km/h) for the gap-bridge speed consistency check. */
    const val GAP_BRIDGE_SPEED_SLACK_KMH: Double = 10.0

    /** Floor (meters) for the position-vs-Doppler agreement tolerance. When the fix-to-fix
     *  distance and the Doppler-integrated distance agree within the fixes' accuracy (or this
     *  floor), the Doppler distance is credited because it does not accumulate position jitter. */
    const val DOPPLER_DISTANCE_MIN_TOLERANCE_METERS: Double = 2.0

    /** A fix whose distance from the previous fix exceeds the Doppler-integrated distance by more
     *  than max(this, 2 x combined accuracy) is rejected as a position outlier. */
    const val POSITION_JUMP_MIN_EXCESS_METERS: Double = 30.0

    // ============================================================
    // Database Batching & Checkpointing
    // ============================================================

    /** Interval (milliseconds) for batching location point writes
     *  to the Room database during an active ride. */
    const val DB_BATCH_WRITE_INTERVAL_MS: Long = 3_000L

    /** Interval (milliseconds) for checkpointing ride summary stats
     *  to the rides table to ensure crash-resilience. */
    const val CHECKPOINT_INTERVAL_MS: Long = 10_000L

    // ============================================================
    // Notification
    // ============================================================

    /** Minimum interval (milliseconds) between notification updates
     *  to prevent notification churn and system UI overhead. */
    const val NOTIFICATION_UPDATE_INTERVAL_MS: Long = 2_000L

    const val NOTIFICATION_CHANNEL_ID: String = "motolog_tracking_channel"
    const val NOTIFICATION_ID: Int = 1001

    // ============================================================
    // Maintenance & Garage
    // ============================================================

    /** Remaining distance (km) below which a maintenance item is marked DUE_SOON */
    const val DUE_SOON_KM_THRESHOLD: Double = 100.0

    /** Remaining days below which a maintenance item is marked DUE_SOON */
    const val DUE_SOON_DAYS_THRESHOLD: Int = 7

    /** Maintenance reminder notification channel */
    const val MAINTENANCE_NOTIFICATION_CHANNEL_ID: String = "motolog_maintenance_channel"
    const val MAINTENANCE_NOTIFICATION_ID_BASE: Int = 2000

    // ============================================================
    // Elevation Tracking
    // ============================================================

    /** Minimum elevation change from barometer (meters) to count as real gain/loss. */
    const val ELEVATION_MIN_CHANGE_BAROMETER_METERS: Double = 3.0

    /** Minimum elevation change from GPS altitude (meters) to count as real gain/loss. */
    const val ELEVATION_MIN_CHANGE_GPS_METERS: Double = 10.0

    /** Number of consecutive readings to smooth before calculating gain/loss. */
    const val ELEVATION_SMOOTHING_WINDOW: Int = 5

    /** Barometer sample interval in milliseconds (roughly 1 Hz to match GPS). */
    const val BAROMETER_SAMPLE_INTERVAL_MS: Long = 1_000L

    /** Hardware FIFO latency allowance for low-power pressure sampling. */
    const val BAROMETER_MAX_REPORT_LATENCY_MS: Long = 5_000L

    // ============================================================
    // Route Downsampling
    // ============================================================

    /** Tolerance in meters for Ramer-Douglas-Peucker simplification. */
    const val DOWNSAMPLE_TOLERANCE_METERS: Double = 5.0

    /** Maximum number of points after downsampling for map display. */
    const val DOWNSAMPLE_MAX_POINTS: Int = 2000

    // ============================================================
    // Battery Saver Tracking Mode
    // ============================================================

    /** Desired update interval in battery saver mode (milliseconds). */
    const val BATTERY_SAVER_UPDATE_INTERVAL_MS: Long = 3_000L

    /** Fastest acceptable interval in battery saver mode (milliseconds). */
    const val BATTERY_SAVER_FASTEST_INTERVAL_MS: Long = 3_000L

    /** Duration (seconds) without location before signal lost in battery saver mode. */
    const val BATTERY_SAVER_SIGNAL_LOST_TIMEOUT_SECONDS: Int = 15

    /** Maximum interval (milliseconds) between points before gap in battery saver mode. */
    const val BATTERY_SAVER_GAP_THRESHOLD_MS: Long = 15_000L

    // ============================================================
    // Speed Alert
    // ============================================================

    /** Default speed alert threshold in km/h. */
    const val SPEED_ALERT_DEFAULT_THRESHOLD_KMH: Double = 100.0

    /** Drop in speed (km/h) below threshold required to re-arm the speed alert. */
    const val SPEED_ALERT_HYSTERESIS_KMH: Double = 5.0

    /** Minimum duration (seconds) between speed alert triggers to prevent annoyance. */
    const val SPEED_ALERT_COOLDOWN_SECONDS: Long = 15L

    // ============================================================
    // Speed Color Scale
    // ============================================================

    /** If ride speed range is narrower than this (km/h), use fallback window. */
    const val SPEED_COLOR_MIN_RANGE_KMH: Double = 5.0

    /** Fallback half-window (km/h) around median when speed range is too narrow. */
    const val SPEED_COLOR_FALLBACK_WINDOW_KMH: Double = 10.0

    // ============================================================
    // Navigation & Route Progress
    // ============================================================

    /** Distance (meters) from destination to trigger arrival detection. */
    const val NAV_ARRIVAL_RADIUS_METERS: Double = 40.0

    /** Speed threshold (km/h) below which arrival is confirmed within arrival radius. */
    const val NAV_ARRIVAL_SPEED_CONFIRMATION_KMH: Double = 5.0

    /** Distance (meters) from destination to immediately confirm arrival regardless of speed. */
    const val NAV_IMMEDIATE_ARRIVAL_RADIUS_METERS: Double = 15.0

    /** Cross-track deviation distance (meters) to trigger off-route warning. */
    const val NAV_OFF_ROUTE_WARNING_METERS: Double = 40.0

    /** Duration (seconds) of sustained deviation before showing off-route warning. */
    const val NAV_OFF_ROUTE_WARNING_DELAY_SECONDS: Int = 5

    /** Cross-track deviation distance (meters) to trigger automatic reroute. */
    const val NAV_OFF_ROUTE_REROUTE_METERS: Double = 80.0

    /** Duration (seconds) of sustained deviation before triggering automatic reroute. */
    const val NAV_OFF_ROUTE_REROUTE_DELAY_SECONDS: Int = 10

    /** Minimum cooldown duration (seconds) between reroute calculations to prevent loops. */
    const val NAV_REROUTE_COOLDOWN_SECONDS: Long = 20L

    /** Look-ahead window (in route segments) for forward-compatible nearest-point matching. */
    const val NAV_SEGMENT_LOOKAHEAD_COUNT: Int = 20

    /** Maximum allowed backward jump in meters due to GPS jitter on the same segment. */
    const val NAV_PROGRESS_JITTER_TOLERANCE_METERS: Double = 10.0

    // ============================================================
    // Navigation Voice & Instruction Guidance
    // ============================================================

    /** Distance threshold (meters) for advance warning of upcoming maneuver. */
    const val NAV_VOICE_DISTANCE_FAR_METERS: Double = 500.0

    /** Distance threshold (meters) for intermediate preparation announcement. */
    const val NAV_VOICE_DISTANCE_NEAR_METERS: Double = 150.0

    /** Distance threshold (meters) for imminent maneuver execution announcement. */
    const val NAV_VOICE_DISTANCE_IMMINENT_METERS: Double = 35.0

    /** Minimum interval (seconds) between general voice announcements to avoid helmet chatter. */
    const val NAV_VOICE_MIN_INTERVAL_SECONDS: Long = 4L

    // ============================================================
    // Rider Safety UI
    // ============================================================

    /** Required continuous press duration (milliseconds) to confirm stopping a ride. */
    const val HOLD_TO_STOP_DURATION_MS: Long = 2_000L

    /** Minimum visible duration (milliseconds) for the startup loading screen. */
    const val STARTUP_MIN_LOADING_DURATION_MS: Long = 1_000L
}
