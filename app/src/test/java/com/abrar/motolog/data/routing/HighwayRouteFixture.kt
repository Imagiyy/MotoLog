package com.abrar.motolog.data.routing

import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.model.LocationPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Hand-built ~42 km route resembling a ride out of a city onto NH44:
 *
 *  - step 0  depart east on Old Airport Road, 1.2 km (60 m vertex spacing)
 *  - step 1  turn left onto NH44 (OSRM: name "", ref "NH44"), 25 km north, gentle S-curves
 *  - step 2  keep right to stay on NH44, 15 km
 *  - step 3  turn right onto Kothur Village Road, 900 m (45 m spacing)
 *  - step 4  arrive
 *
 * Provides the raw vertices, an OSRM `route/v1` response (with per-step geometries and maneuver
 * locations, as returned with `steps=true&overview=full&geometries=polyline`) and a GraphHopper
 * `/route` response (with instruction intervals). No network involved.
 */
object HighwayRouteFixture {

    val points: List<LocationPoint>
    /** Vertex index of each maneuver: depart, turn onto NH44, keep right, turn onto village road, arrive. */
    val maneuverIndices: List<Int>
    val instructionTexts = listOf(
        "Depart onto Old Airport Road",
        "Turn left onto NH44",
        "Keep right to stay on NH44",
        "Turn right onto Kothur Village Road",
        "Arrive at destination"
    )

    init {
        val start = LocationPoint(latitude = 17.2400, longitude = 78.4300)
        val pts = mutableListOf(round5(start))
        repeat(20) { pts += round5(offset(pts.last(), 0.0, 60.0)) }
        val turnOntoNh44 = pts.lastIndex
        val nh44Start = pts.last()
        var keepRight = -1
        for (i in 1..160) {
            val north = i * 250.0
            pts += round5(offset(nh44Start, north, 40.0 * sin(north / 3_000.0)))
            if (i == 100) keepRight = pts.lastIndex
        }
        val turnOntoVillage = pts.lastIndex
        repeat(20) { pts += round5(offset(pts.last(), 0.0, 45.0)) }
        points = pts
        maneuverIndices = listOf(0, turnOntoNh44, keepRight, turnOntoVillage, pts.lastIndex)
    }

    val cumulative: DoubleArray = DoubleArray(points.size).also { c ->
        for (i in 1 until points.size) {
            c[i] = c[i - 1] + RideCalculator.haversineDistanceMeters(
                points[i - 1].latitude, points[i - 1].longitude, points[i].latitude, points[i].longitude
            )
        }
    }

    val lengthMeters: Double get() = cumulative.last()

    fun maneuverDistance(instructionIndex: Int): Double = cumulative[maneuverIndices[instructionIndex]]

    /** Instruction index of the first maneuver strictly ahead of [along]. */
    fun expectedUpcoming(along: Double): Int =
        maneuverIndices.indices.firstOrNull { maneuverDistance(it) > along + 1.0 } ?: maneuverIndices.lastIndex

    private val speedsKmh = listOf(30.0, 60.0, 60.0, 25.0)

    private fun stepDistance(k: Int): Double =
        if (k >= 4) 0.0 else cumulative[maneuverIndices[k + 1]] - cumulative[maneuverIndices[k]]

    private fun stepDuration(k: Int): Double = if (k >= 4) 0.0 else stepDistance(k) / (speedsKmh[k] / 3.6)

    val expectedDurationSeconds: Double get() = (0 until 4).sumOf { stepDuration(it) }

    fun positionAt(along: Double, lateralEastMeters: Double = 0.0): LocationPoint {
        var i = 0
        while (i < cumulative.size - 2 && cumulative[i + 1] < along) i++
        val segLen = cumulative[i + 1] - cumulative[i]
        val t = if (segLen > 0) ((along - cumulative[i]) / segLen).coerceIn(0.0, 1.0) else 0.0
        val a = points[i]
        val b = points[i + 1]
        val p = LocationPoint(
            latitude = a.latitude + t * (b.latitude - a.latitude),
            longitude = a.longitude + t * (b.longitude - a.longitude)
        )
        return if (lateralEastMeters == 0.0) p else offset(p, 0.0, lateralEastMeters)
    }

    fun osrmJson(includeStepGeometry: Boolean = true, includeLocations: Boolean = true): String {
        val names = listOf("Old Airport Road", "", "", "Kothur Village Road", "Kothur Village Road")
        val refs = listOf(null, "NH44", "NH44", null, null)
        val types = listOf("depart", "turn", "fork", "turn", "arrive")
        val modifiers = listOf(null, "left", "right", "right", null)
        val steps = (0..4).joinToString(",\n") { k ->
            val from = maneuverIndices[k]
            val to = if (k < 4) maneuverIndices[k + 1] else maneuverIndices[k]
            val stepPts = if (k < 4) points.subList(from, to + 1) else listOf(points[from], points[from])
            val loc = points[from]
            buildString {
                append("{")
                append("\"distance\": ${stepDistance(k)}, \"duration\": ${stepDuration(k)},")
                if (includeStepGeometry) append("\"geometry\": ${jsonString(encode(stepPts))},")
                append("\"name\": ${jsonString(names[k])},")
                refs[k]?.let { append("\"ref\": ${jsonString(it)},") }
                append("\"maneuver\": {\"type\": \"${types[k]}\"")
                modifiers[k]?.let { append(", \"modifier\": \"$it\"") }
                if (includeLocations) append(", \"location\": [${loc.longitude}, ${loc.latitude}]")
                append("}}")
            }
        }
        return """
            {"code": "Ok", "routes": [{
              "distance": $lengthMeters, "duration": $expectedDurationSeconds,
              "geometry": ${jsonString(encode(points))},
              "legs": [{"distance": $lengthMeters, "duration": $expectedDurationSeconds, "steps": [
              $steps
              ]}]
            }]}
        """.trimIndent()
    }

    fun graphHopperJson(): String {
        val signs = listOf(0, -2, 7, 2, 4)
        val streetNames = listOf("Old Airport Road", "NH44", "NH44", "Kothur Village Road", "")
        val instructions = (0..4).joinToString(",\n") { k ->
            val from = maneuverIndices[k]
            val to = if (k < 4) maneuverIndices[k + 1] else maneuverIndices[k]
            """{"text": ${jsonString(instructionTexts[k])}, "street_name": ${jsonString(streetNames[k])},
               "distance": ${stepDistance(k)}, "time": ${(stepDuration(k) * 1000).roundToLong()},
               "interval": [$from, $to], "sign": ${signs[k]}}"""
        }
        return """
            {"paths": [{
              "distance": $lengthMeters, "time": ${(expectedDurationSeconds * 1000).roundToLong()},
              "points": ${jsonString(encode(points))},
              "instructions": [
              $instructions
              ]
            }]}
        """.trimIndent()
    }

    // ---------------------------------------------------------------- helpers

    private fun offset(origin: LocationPoint, northMeters: Double, eastMeters: Double): LocationPoint {
        val dLat = northMeters / 111_320.0
        val dLon = eastMeters / (111_320.0 * cos(origin.latitude * PI / 180.0))
        return LocationPoint(latitude = origin.latitude + dLat, longitude = origin.longitude + dLon)
    }

    /** Round to polyline precision so the decoded geometry equals [points] exactly. */
    private fun round5(p: LocationPoint) = LocationPoint(
        latitude = (p.latitude * 1e5).roundToLong() / 1e5,
        longitude = (p.longitude * 1e5).roundToLong() / 1e5
    )

    private fun jsonString(s: String): String = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** Google encoded polyline, precision 1e5. */
    fun encode(pts: List<LocationPoint>): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLon = 0L
        for (p in pts) {
            val lat = (p.latitude * 1e5).roundToLong()
            val lon = (p.longitude * 1e5).roundToLong()
            encodeValue(lat - prevLat, sb)
            encodeValue(lon - prevLon, sb)
            prevLat = lat
            prevLon = lon
        }
        return sb.toString()
    }

    private fun encodeValue(value: Long, sb: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else (value shl 1)
        while (v >= 0x20) {
            sb.append(((0x20 or (v and 0x1f).toInt()) + 63).toChar())
            v = v shr 5
        }
        sb.append((v.toInt() + 63).toChar())
    }
}
