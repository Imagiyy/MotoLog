package com.abrar.motolog.shared.test

import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.model.GpsPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Deterministic synthetic ride generator used to replay realistic GPS tracks against the
 * distance engine and compare the result with the true path length.
 *
 * The route is a curvy road (straights plus arcs with 40-400 m radii). A simulated rider follows
 * it with lateral/longitudinal acceleration limits, stops at a traffic light for 30 s and crawls
 * through a slow-traffic zone at 2.5-6 km/h. Fixes are sampled from the true trajectory and
 * degraded with time-correlated position noise (AR(1), sigma ~4 m, tau 15 s) plus white noise
 * (sigma 1.5 m), Doppler speed noise, signal dropouts and poor-accuracy runs.
 *
 * Ground truth is measured with the same Haversine metric the engine uses, on a 1 m polyline.
 */
object SyntheticRide {

    private const val ORIGIN_LAT = 12.9716
    private const val ORIGIN_LON = 77.5946
    private const val EARTH_RADIUS = 6_371_000.0
    const val START_EPOCH_MS = 1_774_000_000_000L

    /** Arc-length positions of scripted events along the route. */
    const val TRAFFIC_LIGHT_AT_M = 5_000.0
    const val TRAFFIC_LIGHT_HOLD_S = 30.0
    const val SLOW_TRAFFIC_START_M = 9_000.0
    const val SLOW_TRAFFIC_END_M = 9_250.0

    class Route(val lat: DoubleArray, val lon: DoubleArray, val cum: DoubleArray, val curvature: DoubleArray) {
        val length: Double get() = cum.last()

        fun positionAt(s: Double): Pair<Double, Double> {
            val clamped = s.coerceIn(0.0, length)
            var lo = 0
            var hi = cum.size - 1
            while (hi - lo > 1) {
                val mid = (lo + hi) ushr 1
                if (cum[mid] <= clamped) lo = mid else hi = mid
            }
            val span = cum[hi] - cum[lo]
            val f = if (span > 0.0) (clamped - cum[lo]) / span else 0.0
            return (lat[lo] + (lat[hi] - lat[lo]) * f) to (lon[lo] + (lon[hi] - lon[lo]) * f)
        }
    }

    /** True rider state, sampled once per [sampleIntervalMs]. */
    data class TruthSample(val tMs: Long, val s: Double, val speedMps: Double)

    data class Degradation(
        val noise: Boolean = true,
        /** (start second, duration seconds) windows with no fixes at all. */
        val dropouts: List<Pair<Int, Int>> = emptyList(),
        /** (start second, duration seconds) windows where fixes report 35-60 m accuracy. */
        val poorAccuracyRuns: List<Pair<Int, Int>> = emptyList(),
        /** Seconds at which a single 150 m position outlier is emitted with an optimistic accuracy. */
        val outliers: List<Int> = emptyList(),
        /** Probability that a fix arrives without a Doppler speed. */
        val missingSpeedProbability: Double = 0.0,
        /** Per-axis sigma (m) of the white (uncorrelated) part of the position noise. */
        val whiteSigmaMeters: Double = 1.5
    )

    fun curvyRoute(seed: Int = 7, targetLengthMeters: Double = 16_400.0): Route {
        val rnd = Random(seed)
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val ks = ArrayList<Double>()
        var x = 0.0
        var y = 0.0
        var heading = 0.3
        var s = 0.0
        xs += x; ys += y; ks += 0.0
        var straight = true
        while (s < targetLengthMeters) {
            val (segLen, k) = if (straight) {
                (100.0 + rnd.nextDouble() * 500.0) to 0.0
            } else {
                val radius = 40.0 + rnd.nextDouble() * 360.0
                val turn = (20.0 + rnd.nextDouble() * 130.0) / 180.0 * PI
                val sign = if (rnd.nextBoolean()) 1.0 else -1.0
                (radius * turn) to (sign / radius)
            }
            // Keep the scripted event zones on straight-ish road
            var travelled = 0.0
            while (travelled < segLen) {
                heading += k
                x += cos(heading)
                y += sin(heading)
                travelled += 1.0
                s += 1.0
                xs += x; ys += y; ks += abs(k)
            }
            straight = !straight
        }
        val n = xs.size
        val lat = DoubleArray(n)
        val lon = DoubleArray(n)
        val cum = DoubleArray(n)
        val lat0 = ORIGIN_LAT / 180.0 * PI
        for (i in 0 until n) {
            lat[i] = ORIGIN_LAT + (ys[i] / EARTH_RADIUS) * 180.0 / PI
            lon[i] = ORIGIN_LON + (xs[i] / (EARTH_RADIUS * cos(lat0))) * 180.0 / PI
            if (i > 0) {
                cum[i] = cum[i - 1] + RideCalculator.haversineDistanceMeters(lat[i - 1], lon[i - 1], lat[i], lon[i])
            }
        }
        return Route(lat, lon, cum, ks.toDoubleArray())
    }

    /**
     * Simulates the rider along [route] and returns truth samples every [sampleIntervalMs].
     */
    fun simulate(route: Route, rideLengthMeters: Double = 16_000.0, sampleIntervalMs: Long = 1_000L): List<TruthSample> {
        val n = route.cum.size
        val cruise = 22.0 // 79 km/h
        val lateral = 3.0
        val accel = 2.0
        val decel = 3.0
        val v = DoubleArray(n) { i ->
            val k = route.curvature[i]
            if (k > 0.0) min(cruise, sqrt(lateral / k)) else cruise
        }
        val lightIdx = TRAFFIC_LIGHT_AT_M.toInt()
        v[lightIdx] = 0.0
        for (i in SLOW_TRAFFIC_START_M.toInt()..SLOW_TRAFFIC_END_M.toInt()) v[i] = min(v[i], 1.7)
        for (i in n - 2 downTo 0) v[i] = min(v[i], sqrt(v[i + 1] * v[i + 1] + 2 * decel))
        for (i in 1 until n) v[i] = min(v[i], sqrt(v[i - 1] * v[i - 1] + 2 * accel))

        val samples = ArrayList<TruthSample>()
        val dt = 0.02
        var t = 0.0
        var s = 0.0
        var held = 0.0
        var stopped = false
        var nextSample = 0.0
        val sampleSec = sampleIntervalMs / 1000.0
        while (s < rideLengthMeters) {
            val idx = s.toInt().coerceIn(0, n - 1)
            val speed = when {
                !stopped && s >= TRAFFIC_LIGHT_AT_M - 0.05 -> {
                    stopped = true; 0.0
                }
                stopped && held < TRAFFIC_LIGHT_HOLD_S && s < TRAFFIC_LIGHT_AT_M + 1.0 -> {
                    held += dt; if (held >= TRAFFIC_LIGHT_HOLD_S) 0.3 else 0.0
                }
                s in SLOW_TRAFFIC_START_M..SLOW_TRAFFIC_END_M ->
                    (4.25 + 1.75 * sin(2 * PI * t / 45.0)) / 3.6
                else -> max(v[idx], 0.3)
            }
            if (t >= nextSample - 1e-9) {
                samples += TruthSample((t * 1000.0).toLong().let { (it + 5) / 10 * 10 }, s, speed)
                nextSample += sampleSec
            }
            s += speed * dt
            t += dt
        }
        return samples
    }

    /** Converts truth samples into degraded GPS fixes. */
    fun observe(route: Route, truth: List<TruthSample>, degradation: Degradation, seed: Int = 11): List<GpsPoint> {
        val rnd = Random(seed)
        fun gauss(): Double {
            val u1 = rnd.nextDouble().coerceAtLeast(1e-12)
            val u2 = rnd.nextDouble()
            return sqrt(-2.0 * ln(u1)) * cos(2 * PI * u2)
        }
        val tau = 15.0
        val sigmaCorr = 4.0
        val sigmaWhite = degradation.whiteSigmaMeters
        var nx = 0.0
        var ny = 0.0
        var lastT = 0.0
        val out = ArrayList<GpsPoint>(truth.size)
        val lat0 = ORIGIN_LAT / 180.0 * PI
        fun inWindow(sec: Int, windows: List<Pair<Int, Int>>) = windows.any { (a, d) -> sec >= a && sec < a + d }

        for (sample in truth) {
            val tSec = sample.tMs / 1000.0
            val step = tSec - lastT
            lastT = tSec
            val phi = exp(-step / tau)
            nx = phi * nx + sqrt(1 - phi * phi) * sigmaCorr * gauss()
            ny = phi * ny + sqrt(1 - phi * phi) * sigmaCorr * gauss()
            val wx = gauss() * sigmaWhite
            val wy = gauss() * sigmaWhite
            val sec = (sample.tMs / 1000L).toInt()
            if (inWindow(sec, degradation.dropouts)) continue

            val (tLat, tLon) = route.positionAt(sample.s)
            var ex = if (degradation.noise) nx + wx else 0.0
            var ey = if (degradation.noise) ny + wy else 0.0
            var accuracy = if (degradation.noise) (4.0 + rnd.nextDouble() * 4.0).toFloat() else 5f
            if (inWindow(sec, degradation.poorAccuracyRuns)) {
                accuracy = (35.0 + rnd.nextDouble() * 25.0).toFloat()
                ex += gauss() * 25.0
                ey += gauss() * 25.0
            }
            if (sec in degradation.outliers) {
                ex += 150.0
                accuracy = 8f
            }
            val lat = tLat + (ey / EARTH_RADIUS) * 180.0 / PI
            val lon = tLon + (ex / (EARTH_RADIUS * cos(lat0))) * 180.0 / PI
            val doppler = if (rnd.nextDouble() < degradation.missingSpeedProbability) {
                null
            } else if (!degradation.noise) {
                sample.speedMps.toFloat()
            } else if (sample.speedMps < 0.05) {
                abs(gauss() * 0.08).toFloat()
            } else {
                max(0.0, sample.speedMps + gauss() * 0.25).toFloat()
            }
            out += GpsPoint(
                timestampEpochMs = START_EPOCH_MS + sample.tMs,
                latitude = lat,
                longitude = lon,
                speedMps = doppler,
                accuracyMeters = accuracy,
                speedAccuracyMps = 0.5f
            )
        }
        return out
    }

    /** True distance between the first and last emitted fix. */
    fun truthDistance(truth: List<TruthSample>, points: List<GpsPoint>): Double {
        val firstT = points.first().timestampEpochMs - START_EPOCH_MS
        val lastT = points.last().timestampEpochMs - START_EPOCH_MS
        val first = truth.first { it.tMs == firstT }
        val last = truth.last { it.tMs == lastT }
        return last.s - first.s
    }
}
