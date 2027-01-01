package com.abrar.motolog.shared.domain.engine

import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.shared.domain.model.NavigationStatus
import com.abrar.motolog.shared.domain.model.RouteInstruction
import kotlin.math.roundToInt

/**
 * Announcement distance tier for upcoming maneuvers.
 */
enum class AnnouncementTier {
    /** "Continue on NH44 for 40 kilometers" — spoken once when a long stretch begins. */
    STRETCH,
    FAR,
    NEAR,
    IMMINENT
}

/**
 * A formatted acoustic guidance announcement ready for speech synthesis.
 *
 * @property text The localized, natural voice prompt string to speak.
 * @property isUrgent If true, bypasses minimum interval cooldown and flushes audio queue.
 * @property tier The distance tier associated with this announcement, if maneuver-based.
 */
data class VoiceAnnouncement(
    val text: String,
    val isUrgent: Boolean = false,
    val tier: AnnouncementTier? = null
)

/**
 * Pure Kotlin decision and formatting engine for motorcycle navigation voice guidance.
 *
 * Evaluates approach distances, manages announcement cadence and tiers (FAR, NEAR, IMMINENT),
 * applies hysteresis to avoid repetitive chatter in the helmet, and translates maneuvers into
 * glance-free acoustic instructions in metric or imperial units.
 */
class NavigationVoiceEngine {

    private var activeInstructionIndex: Int? = null
    private val announcedTiers = mutableSetOf<AnnouncementTier>()
    private var lastAnnouncementTimestampMs: Long? = null
    private var lastAnnouncedStatus: NavigationStatus? = null
    private var hasEvaluatedRoute: Boolean = false
    private var suppressNextStretch: Boolean = false

    /**
     * Reset internal state machine (e.g. on route change or navigation session end).
     */
    fun reset() {
        activeInstructionIndex = null
        announcedTiers.clear()
        lastAnnouncementTimestampMs = null
        lastAnnouncedStatus = null
        hasEvaluatedRoute = false
        suppressNextStretch = false
    }

    /**
     * Notify engine that a new route has been successfully loaded following a recalculation.
     */
    fun onRerouteCompleted(nextStreetName: String? = null): VoiceAnnouncement {
        reset()
        // The reroute prompt already tells the rider which road to follow.
        suppressNextStretch = true
        val prompt = if (!nextStreetName.isNullOrBlank()) {
            "New route found. Continue on $nextStreetName."
        } else {
            "New route calculated."
        }
        return VoiceAnnouncement(text = prompt, isUrgent = true)
    }

    /**
     * The rider reached one of the route's stops: "You've reached Stop 1." Guidance carries on to
     * the next leg by itself.
     */
    fun onStopReached(stopLabel: String, stopName: String? = null): VoiceAnnouncement {
        val shortName = stopName?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
        val text = if (shortName != null) "You've reached $stopLabel, $shortName." else "You've reached $stopLabel."
        return VoiceAnnouncement(text = text, isUrgent = true)
    }

    /**
     * Evaluate incoming navigation progress and determine whether a voice announcement
     * should be delivered.
     *
     * @param instruction The upcoming navigation instruction maneuver.
     * @param instructionIndex Index of the current instruction in the route list.
     * @param distanceToManeuverMeters Distance in meters remaining to the maneuver location.
     * @param currentSpeedKmh Current filtered GPS speed in km/h.
     * @param isMetric True to speak in meters/kilometers; false for feet/miles.
     * @param status Current navigation status from progress engine.
     * @param nowMs Current monotonic or epoch timestamp in milliseconds.
     * @param currentRoadName Name/ref of the road currently being ridden, used for
     *   "Continue on NH44 for 40 kilometers" prompts at the start of long stretches.
     * @return [VoiceAnnouncement] if an announcement is due, or null otherwise.
     */
    fun evaluateAnnouncement(
        instruction: RouteInstruction?,
        instructionIndex: Int?,
        distanceToManeuverMeters: Double,
        currentSpeedKmh: Double,
        isMetric: Boolean,
        status: NavigationStatus,
        nowMs: Long,
        currentRoadName: String? = null
    ): VoiceAnnouncement? {
        // 1. Status Transition Announcements (High Priority)
        val statusAnnouncement = evaluateStatusChange(status)
        if (statusAnnouncement != null) {
            lastAnnouncementTimestampMs = nowMs
            return statusAnnouncement
        }

        if (status != NavigationStatus.ON_ROUTE || instruction == null || instructionIndex == null) {
            return null
        }

        // 2. Maneuver Index Transition
        val isFirstEvaluation = !hasEvaluatedRoute
        hasEvaluatedRoute = true
        if (activeInstructionIndex != instructionIndex) {
            activeInstructionIndex = instructionIndex
            announcedTiers.clear()
        }

        // DEPART is behind the rider as soon as they are moving; there is nothing to announce for it.
        if (instruction.maneuverType == ManeuverType.DEPART) return null

        // 3. Speed-adjusted thresholds expressed as time-to-maneuver, with fixed floors for city speeds.
        // At 100 km/h (27.8 m/s): imminent ~140 m (5 s), near ~420 m (15 s), far ~1.1 km (40 s).
        // The imminent cue must survive TTS start-up latency plus a 1 Hz GPS cadence.
        val thresholds = thresholdsFor(currentSpeedKmh)
        val imminentThreshold = thresholds.imminentMeters
        val nearThreshold = thresholds.nearMeters
        val farThreshold = thresholds.farMeters

        // 3b. Long stretch: "Continue on NH44 for 40 kilometers", once per step.
        if (!announcedTiers.contains(AnnouncementTier.STRETCH)) {
            val stretchThreshold = if (isFirstEvaluation) farThreshold else maxOf(2.0 * farThreshold, MIN_STRETCH_METERS)
            if (distanceToManeuverMeters > stretchThreshold) {
                if (suppressNextStretch) {
                    suppressNextStretch = false
                    announcedTiers.add(AnnouncementTier.STRETCH)
                    return null
                }
                val lastTime = lastAnnouncementTimestampMs
                if (lastTime != null && nowMs - lastTime < TrackingConstants.NAV_VOICE_MIN_INTERVAL_SECONDS * 1000L) {
                    // Retry on a later fix once the cadence window has passed.
                    return null
                }
                announcedTiers.add(AnnouncementTier.STRETCH)
                lastAnnouncementTimestampMs = nowMs
                return VoiceAnnouncement(
                    text = formatStretchAnnouncement(currentRoadName, distanceToManeuverMeters, isMetric),
                    isUrgent = false,
                    tier = AnnouncementTier.STRETCH
                )
            }
        }
        suppressNextStretch = false

        // 4. Determine which tier is eligible
        val candidateTier: AnnouncementTier? = when {
            distanceToManeuverMeters <= imminentThreshold -> AnnouncementTier.IMMINENT
            distanceToManeuverMeters <= nearThreshold -> AnnouncementTier.NEAR
            distanceToManeuverMeters <= farThreshold -> AnnouncementTier.FAR
            else -> null
        }

        if (candidateTier == null || announcedTiers.contains(candidateTier)) {
            return null
        }

        // Don't announce FAR or NEAR if we already announced a closer tier (e.g. rider jumped ahead)
        if (candidateTier == AnnouncementTier.FAR && (announcedTiers.contains(AnnouncementTier.NEAR) || announcedTiers.contains(AnnouncementTier.IMMINENT))) {
            return null
        }
        if (candidateTier == AnnouncementTier.NEAR && announcedTiers.contains(AnnouncementTier.IMMINENT)) {
            return null
        }

        // 5. Cadence Rate-Limiting (Urgent IMMINENT maneuvers bypass cooldown)
        val isUrgent = candidateTier == AnnouncementTier.IMMINENT
        val minIntervalMs = TrackingConstants.NAV_VOICE_MIN_INTERVAL_SECONDS * 1000L
        val lastTime = lastAnnouncementTimestampMs
        if (!isUrgent && lastTime != null && (nowMs - lastTime < minIntervalMs)) {
            return null
        }

        // 6. Format Speech Phrasing
        val announcementText = formatManeuverAnnouncement(
            instruction = instruction,
            tier = candidateTier,
            distanceMeters = distanceToManeuverMeters,
            isMetric = isMetric
        )

        announcedTiers.add(candidateTier)
        lastAnnouncementTimestampMs = nowMs

        return VoiceAnnouncement(
            text = announcementText,
            isUrgent = isUrgent,
            tier = candidateTier
        )
    }

    private fun evaluateStatusChange(status: NavigationStatus): VoiceAnnouncement? {
        if (status == lastAnnouncedStatus) return null

        val previous = lastAnnouncedStatus
        lastAnnouncedStatus = status

        return when (status) {
            NavigationStatus.ARRIVED -> {
                VoiceAnnouncement(
                    text = "You have arrived at your destination.",
                    isUrgent = true
                )
            }
            NavigationStatus.OFF_ROUTE_REROUTE_NEEDED -> {
                VoiceAnnouncement(
                    text = "Off route. Recalculating...",
                    isUrgent = true
                )
            }
            NavigationStatus.OFF_ROUTE_WARNING -> {
                if (previous != NavigationStatus.OFF_ROUTE_REROUTE_NEEDED) {
                    VoiceAnnouncement(
                        text = "Off route.",
                        isUrgent = false
                    )
                } else null
            }
            else -> null
        }
    }

    /**
     * Format a natural spoken phrasing for a maneuver based on distance tier and unit system.
     */
    fun formatManeuverAnnouncement(
        instruction: RouteInstruction,
        tier: AnnouncementTier,
        distanceMeters: Double,
        isMetric: Boolean
    ): String {
        val actionText = getActionPhrase(instruction)

        return when (tier) {
            AnnouncementTier.IMMINENT -> {
                actionText.replaceFirstChar { it.uppercase() } + "."
            }
            AnnouncementTier.NEAR, AnnouncementTier.FAR, AnnouncementTier.STRETCH -> {
                val distancePhrase = formatDistanceForSpeech(distanceMeters, isMetric)
                "In $distancePhrase, ${actionText.replaceFirstChar { it.lowercase() }}."
            }
        }
    }

    /** "Continue on NH44 for 41 kilometers." */
    fun formatStretchAnnouncement(roadName: String?, distanceMeters: Double, isMetric: Boolean): String {
        val road = roadName?.trim()?.takeIf { it.isNotEmpty() }
        val distancePhrase = formatDistanceForSpeech(distanceMeters, isMetric)
        return if (road != null) "Continue on $road for $distancePhrase." else "Continue for $distancePhrase."
    }

    /** Announcement distance thresholds for a given speed. */
    data class Thresholds(val imminentMeters: Double, val nearMeters: Double, val farMeters: Double)

    fun thresholdsFor(currentSpeedKmh: Double): Thresholds {
        val speedMps = (if (currentSpeedKmh.isFinite()) currentSpeedKmh else 0.0).coerceAtLeast(0.0) / 3.6
        return Thresholds(
            imminentMeters = maxOf(TrackingConstants.NAV_VOICE_DISTANCE_IMMINENT_METERS, speedMps * IMMINENT_LEAD_SECONDS),
            nearMeters = maxOf(TrackingConstants.NAV_VOICE_DISTANCE_NEAR_METERS, speedMps * NEAR_LEAD_SECONDS),
            farMeters = maxOf(TrackingConstants.NAV_VOICE_DISTANCE_FAR_METERS, speedMps * FAR_LEAD_SECONDS)
        )
    }

    private companion object {
        const val IMMINENT_LEAD_SECONDS = 5.0
        const val NEAR_LEAD_SECONDS = 15.0
        const val FAR_LEAD_SECONDS = 40.0
        const val MIN_STRETCH_METERS = 2_000.0
    }

    private fun getActionPhrase(instruction: RouteInstruction): String {
        val street = instruction.streetName?.trim()
        val ontoStreet = if (!street.isNullOrBlank()) " onto $street" else ""
        val onStreet = if (!street.isNullOrBlank()) " on $street" else ""

        // If instructionText is descriptive, check if it's already well-formed
        val customText = instruction.instructionText.trim()
        if (customText.isNotEmpty() && instruction.maneuverType == ManeuverType.ROUNDABOUT) {
            return customText
        }

        return when (instruction.maneuverType) {
            ManeuverType.DEPART -> if (!street.isNullOrBlank()) "head towards $street" else "start ride"
            ManeuverType.CONTINUE -> "continue$onStreet"
            ManeuverType.TURN_SLIGHT_LEFT -> "slight left$ontoStreet"
            ManeuverType.TURN_LEFT -> "turn left$ontoStreet"
            ManeuverType.TURN_SHARP_LEFT -> "sharp left$ontoStreet"
            ManeuverType.TURN_SLIGHT_RIGHT -> "slight right$ontoStreet"
            ManeuverType.TURN_RIGHT -> "turn right$ontoStreet"
            ManeuverType.TURN_SHARP_RIGHT -> "sharp right$ontoStreet"
            ManeuverType.U_TURN -> "make a U-turn$ontoStreet"
            ManeuverType.ROUNDABOUT -> "enter the roundabout$ontoStreet"
            ManeuverType.MERGE -> "merge$ontoStreet"
            ManeuverType.RAMP -> "take the ramp$ontoStreet"
            ManeuverType.FORK -> "take the fork$ontoStreet"
            ManeuverType.ARRIVE -> if (instruction.stopIndex != null && customText.isNotEmpty()) {
                customText.replaceFirstChar { it.lowercase() }
            } else "arrive at destination"
            ManeuverType.UNKNOWN -> if (customText.isNotEmpty()) customText else "continue$onStreet"
        }
    }

    private fun formatDistanceForSpeech(meters: Double, isMetric: Boolean): String {
        return if (isMetric) {
            if (meters >= 950.0) {
                val km = (meters / 1000.0)
                if (km >= 1.95) {
                    "${km.roundToInt()} kilometers"
                } else {
                    val roundedTenth = (km * 10.0).roundToInt() / 10.0
                    if (roundedTenth == 1.0) "1 kilometer" else "$roundedTenth kilometers"
                }
            } else {
                // Round to nearest 50m for natural acoustic clarity (e.g. "500 meters", "150 meters")
                val roundedMeters = ((meters / 50.0).roundToInt() * 50).coerceAtLeast(50)
                "$roundedMeters meters"
            }
        } else {
            val feet = meters * 3.28084
            if (feet >= 4500.0) {
                val miles = feet / 5280.0
                if (miles >= 1.95) {
                    "${miles.roundToInt()} miles"
                } else {
                    val roundedTenth = (miles * 10.0).roundToInt() / 10.0
                    if (roundedTenth == 1.0) "1 mile" else "$roundedTenth miles"
                }
            } else {
                // Round to nearest 100 feet
                val roundedFeet = ((feet / 100.0).roundToInt() * 100).coerceAtLeast(100)
                "$roundedFeet feet"
            }
        }
    }
}
