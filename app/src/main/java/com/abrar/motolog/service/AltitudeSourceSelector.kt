package com.abrar.motolog.service

/**
 * Chooses one altitude source per ride so stored elevation never mixes barometric and GPS altitude.
 *
 * Barometric altitude (standard atmosphere) and GPS altitude can differ by tens of metres, and the
 * barometer delivers its first batch up to ~5 s late. Switching between them mid-ride shows up as fake
 * climbs. Rules:
 * - No barometer: GPS altitude.
 * - Barometer present: wait up to [firstSampleWaitMs] for its first sample, recording no altitude
 *   (null) meanwhile. If it arrives, the ride is barometer-only; otherwise the ride commits to GPS.
 * - Barometer-only ride: a reading older than [staleAfterMs] is not used (null), never GPS.
 *
 * All times are monotonic milliseconds (SystemClock.elapsedRealtime in the service).
 */
class AltitudeSourceSelector(
    private val barometerAvailable: Boolean,
    private val sessionStartMs: Long,
    private val firstSampleWaitMs: Long = 20_000L,
    private val staleAfterMs: Long = 15_000L
) {
    enum class Source { UNDECIDED, BAROMETER, GPS }

    @Volatile
    var source: Source = if (barometerAvailable) Source.UNDECIDED else Source.GPS
        private set

    @Volatile
    private var lastBaroAltitude: Double? = null

    @Volatile
    private var lastBaroAtMs: Long = 0L

    @Synchronized
    fun onBarometerSample(altitudeMeters: Double, nowMs: Long) {
        if (!altitudeMeters.isFinite()) return
        if (source == Source.GPS) return
        lastBaroAltitude = altitudeMeters
        lastBaroAtMs = nowMs
        source = Source.BAROMETER
    }

    /** Altitude to record and display for a fix at [nowMs], or null when unknown. */
    @Synchronized
    fun select(gpsAltitudeMeters: Double?, nowMs: Long): Double? {
        if (source == Source.UNDECIDED && nowMs - sessionStartMs >= firstSampleWaitMs) {
            source = Source.GPS
        }
        return when (source) {
            Source.GPS -> gpsAltitudeMeters?.takeIf { it.isFinite() }
            Source.UNDECIDED -> null
            Source.BAROMETER -> {
                val alt = lastBaroAltitude
                if (alt != null && nowMs - lastBaroAtMs <= staleAfterMs) alt else null
            }
        }
    }

    val usesBarometer: Boolean get() = source == Source.BAROMETER
}
