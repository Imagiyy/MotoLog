package com.abrar.motolog.ui.live.retro

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.engine.RouteHeading
import kotlin.math.abs

/** Where the rider marker is drawn this frame, and which way it points (degrees clockwise from north). */
data class RiderPose(val latitude: Double, val longitude: Double, val bearingDegrees: Double?)

/**
 * Turns discrete GPS fixes (1-5 Hz) into continuous marker motion, the way Google Maps glides its
 * arrow instead of hopping once a second.
 *
 * Each fix starts a linear glide from wherever the marker is now to the new fix, lasting as long as
 * the gap since the previous fix, so the marker arrives just as the next fix is due. The camera is
 * animated to the same target with the same linear duration, which keeps marker and camera locked.
 * Nothing is extrapolated ahead of the last fix, so the marker never overshoots a turn or a stop.
 *
 * The heading is the GPS course while moving. Below [MIN_COURSE_SPEED_KMH] the course is noise, so the
 * last good heading is held (the map no longer snaps to north at every traffic light); a heading from
 * the movement itself is used when the GPS course is missing.
 *
 * Pure state machine (times are passed in) so it is unit tested without a frame clock.
 */
@Stable
class RiderPoseAnimator {

    var pose: RiderPose? by mutableStateOf(null)
        private set

    /** Target of the glide in progress (the latest fix), for the camera. */
    var target: RiderPose? = null
        private set

    /** Duration (ms) of the glide in progress; the camera uses the same value. */
    var glideDurationMs: Long = DEFAULT_GLIDE_MS
        private set

    /** Incremented on every accepted fix, so effects can key on "a new fix arrived". */
    var fixSequence: Int by mutableStateOf(0)
        private set

    private var from: RiderPose? = null
    private var glideStartNanos = 0L
    private var lastFixNanos = 0L
    private var heldBearing: Double? = null
    private var lastFixLat = Double.NaN
    private var lastFixLon = Double.NaN
    private var movementAnchorLat = Double.NaN
    private var movementAnchorLon = Double.NaN

    val isGliding: Boolean
        get() = from != null && target != null && pose != target

    /**
     * Feed a GPS fix. [gpsBearing] is the fix's course (may be null), [speedKmh] its speed.
     * Repeated fixes at the same position (state re-emissions) are ignored.
     */
    fun onFix(latitude: Double, longitude: Double, gpsBearing: Double?, speedKmh: Double, nowNanos: Long) {
        if (!latitude.isFinite() || !longitude.isFinite()) return
        if (latitude == lastFixLat && longitude == lastFixLon && pose != null) {
            updateHeldBearing(latitude, longitude, gpsBearing, speedKmh)
            return
        }
        val bearing = updateHeldBearing(latitude, longitude, gpsBearing, speedKmh)
        val next = RiderPose(latitude, longitude, bearing)
        val current = pose

        val sinceLastFixMs = if (lastFixNanos == 0L) DEFAULT_GLIDE_MS else (nowNanos - lastFixNanos) / 1_000_000L
        lastFixNanos = nowNanos
        lastFixLat = latitude
        lastFixLon = longitude
        fixSequence++

        val jumpMeters = if (current == null) Double.MAX_VALUE else RideCalculator.haversineDistanceMeters(
            current.latitude, current.longitude, latitude, longitude
        )
        if (current == null || jumpMeters > SNAP_DISTANCE_METERS || sinceLastFixMs > SNAP_AFTER_SILENCE_MS) {
            // First fix, a teleport (GPS reacquired far away) or a long silence: no glide.
            from = next
            target = next
            pose = next
            glideDurationMs = 0L
            return
        }
        from = current
        target = next
        glideStartNanos = nowNanos
        glideDurationMs = sinceLastFixMs.coerceIn(MIN_GLIDE_MS, MAX_GLIDE_MS)
    }

    /** Advance the glide to [nowNanos]. Returns true while still gliding. */
    fun onFrame(nowNanos: Long): Boolean {
        val start = from ?: return false
        val end = target ?: return false
        if (glideDurationMs <= 0L) {
            pose = end
            return false
        }
        val t = ((nowNanos - glideStartNanos) / 1_000_000.0 / glideDurationMs).coerceIn(0.0, 1.0)
        pose = RiderPose(
            latitude = start.latitude + (end.latitude - start.latitude) * t,
            longitude = start.longitude + (end.longitude - start.longitude) * t,
            bearingDegrees = lerpBearing(start.bearingDegrees, end.bearingDegrees, t)
        )
        return t < 1.0
    }

    private fun updateHeldBearing(latitude: Double, longitude: Double, gpsBearing: Double?, speedKmh: Double): Double? {
        if (gpsBearing != null && gpsBearing.isFinite() && speedKmh >= MIN_COURSE_SPEED_KMH) {
            heldBearing = RouteHeading.normalize(gpsBearing)
            movementAnchorLat = latitude
            movementAnchorLon = longitude
            return heldBearing
        }
        if (movementAnchorLat.isNaN()) {
            movementAnchorLat = latitude
            movementAnchorLon = longitude
            return heldBearing
        }
        // No usable GPS course: derive one from real movement (well beyond position jitter).
        val moved = RideCalculator.haversineDistanceMeters(movementAnchorLat, movementAnchorLon, latitude, longitude)
        if (speedKmh >= MIN_COURSE_SPEED_KMH && moved >= MOVEMENT_HEADING_MIN_METERS) {
            heldBearing = RouteHeading.bearingDegrees(
                com.abrar.motolog.shared.domain.model.LocationPoint(movementAnchorLat, movementAnchorLon),
                com.abrar.motolog.shared.domain.model.LocationPoint(latitude, longitude)
            )
            movementAnchorLat = latitude
            movementAnchorLon = longitude
        }
        return heldBearing
    }

    companion object {
        const val DEFAULT_GLIDE_MS = 1_000L
        const val MIN_GLIDE_MS = 150L
        const val MAX_GLIDE_MS = 1_500L
        const val SNAP_DISTANCE_METERS = 250.0
        const val SNAP_AFTER_SILENCE_MS = 5_000L
        const val MIN_COURSE_SPEED_KMH = 5.0
        const val MOVEMENT_HEADING_MIN_METERS = 8.0

        /** Shortest-way interpolation between two bearings (350 -> 10 turns through north). */
        fun lerpBearing(a: Double?, b: Double?, t: Double): Double? {
            if (a == null) return b
            if (b == null) return a
            var delta = (b - a) % 360.0
            if (delta > 180.0) delta -= 360.0
            if (delta < -180.0) delta += 360.0
            return RouteHeading.normalize(a + delta * t)
        }

        /**
         * Navigation zoom by speed, like Google Maps: close in town, further out on the highway so the
         * next turn appears in time. Speed in km/h.
         */
        fun navigationZoomForSpeed(speedKmh: Double): Double {
            val s = speedKmh.coerceIn(0.0, 130.0)
            return when {
                s <= 20.0 -> 17.6
                s <= 50.0 -> 17.6 - (s - 20.0) / 30.0 * 0.8   // 17.6 -> 16.8
                s <= 90.0 -> 16.8 - (s - 50.0) / 40.0 * 0.8   // 16.8 -> 16.0
                else -> 16.0 - (s - 90.0) / 40.0 * 0.4        // 16.0 -> 15.6
            }
        }

        /** True when two zoom levels differ enough to be worth animating. */
        fun zoomDiffers(a: Double, b: Double): Boolean = abs(a - b) > 0.05
    }
}

/**
 * Remembers a [RiderPoseAnimator] fed with the latest fix and drives it on the frame clock only
 * while a glide is in progress (no frame callbacks when the bike is still).
 */
@Composable
fun rememberRiderPose(
    latitude: Double?,
    longitude: Double?,
    bearingDegrees: Double?,
    speedKmh: Double
): RiderPoseAnimator {
    val animator = remember { RiderPoseAnimator() }
    LaunchedEffect(latitude, longitude, bearingDegrees) {
        if (latitude == null || longitude == null) return@LaunchedEffect
        val now = withFrameNanos { it }
        animator.onFix(latitude, longitude, bearingDegrees, speedKmh, now)
        var gliding = animator.onFrame(now)
        while (gliding) {
            gliding = withFrameNanos { frame -> animator.onFrame(frame) }
        }
    }
    return animator
}

/**
 * Point on segment a-b closest to p, using a local flat projection (fine for the tens of metres of
 * one route segment). Returns lat/lon of the projection.
 */
internal fun projectOntoSegment(
    pLat: Double, pLon: Double,
    aLat: Double, aLon: Double,
    bLat: Double, bLon: Double
): Pair<Double, Double> {
    val cosLat = kotlin.math.cos(Math.toRadians(pLat))
    val ax = aLon * cosLat
    val bx = bLon * cosLat
    val px = pLon * cosLat
    val dx = bx - ax
    val dy = bLat - aLat
    val len2 = dx * dx + dy * dy
    if (len2 <= 0.0) return aLat to aLon
    val t = (((px - ax) * dx + (pLat - aLat) * dy) / len2).coerceIn(0.0, 1.0)
    return (aLat + dy * t) to (aLon + (bLon - aLon) * t)
}
