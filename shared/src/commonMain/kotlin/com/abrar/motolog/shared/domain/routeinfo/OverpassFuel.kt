package com.abrar.motolog.shared.domain.routeinfo

import com.abrar.motolog.shared.domain.model.Coordinates
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Builds Overpass API queries for fuel stations near a route.
 *
 * The route is simplified first, then cut into pieces of at most [MAX_POINTS_PER_QUERY] points
 * and [CHUNK_LENGTH_METERS] of road, so each query stays small. Most trips need one query.
 */
object OverpassFuelQuery {

    const val DEFAULT_RADIUS_METERS = 400
    const val MAX_POINTS_PER_QUERY = 150
    const val CHUNK_LENGTH_METERS = 300_000.0
    const val MAX_CHUNKS = 6
    const val SERVER_TIMEOUT_SECONDS = 25

    /** The route split into simplified pieces; neighbouring pieces share their joining point. */
    fun chunks(route: List<Coordinates>): List<List<Coordinates>> {
        if (route.size < 2) return if (route.isEmpty()) emptyList() else listOf(route)
        val length = RouteGeometry.cumulativeDistances(route).last()
        val chunkCount = (length / CHUNK_LENGTH_METERS).toInt().plus(1).coerceIn(1, MAX_CHUNKS)
        val simplified = RouteGeometry.simplify(route, maxPoints = MAX_POINTS_PER_QUERY * chunkCount)
        if (chunkCount == 1) return listOf(simplified)

        val cumulative = RouteGeometry.cumulativeDistances(simplified)
        val pieceLength = length.coerceAtLeast(cumulative.last()) / chunkCount
        val pieces = mutableListOf<List<Coordinates>>()
        var current = mutableListOf(simplified.first())
        var pieceEnd = pieceLength
        for (i in 1 until simplified.size) {
            current += simplified[i]
            val full = current.size >= MAX_POINTS_PER_QUERY
            if ((cumulative[i] >= pieceEnd || full) && i < simplified.lastIndex) {
                pieces += current
                current = mutableListOf(simplified[i])
                while (pieceEnd <= cumulative[i]) pieceEnd += pieceLength
            }
        }
        if (current.size >= 2 || pieces.isEmpty()) pieces += current
        return pieces
    }

    /** One Overpass QL query for fuel nodes and areas within [radiusMeters] of [polyline]. */
    fun query(polyline: List<Coordinates>, radiusMeters: Int = DEFAULT_RADIUS_METERS): String {
        val around = buildString {
            append("around:").append(radiusMeters)
            polyline.forEach { append(',').append(coord(it.latitude)).append(',').append(coord(it.longitude)) }
        }
        return "[out:json][timeout:$SERVER_TIMEOUT_SECONDS];" +
            "(node[\"amenity\"=\"fuel\"]($around);way[\"amenity\"=\"fuel\"]($around););" +
            "out center tags;"
    }

    fun queriesFor(route: List<Coordinates>, radiusMeters: Int = DEFAULT_RADIUS_METERS): List<String> =
        chunks(route).map { query(it, radiusMeters) }

    /** Fixed five-decimal formatting (about a metre), independent of locale. */
    internal fun coord(value: Double): String {
        val scaled = (value * 100_000).roundToLong()
        val sign = if (scaled < 0) "-" else ""
        val a = abs(scaled)
        val whole = a / 100_000
        val frac = (a % 100_000).toString().padStart(5, '0').trimEnd('0')
        return if (frac.isEmpty()) "$sign$whole" else "$sign$whole.$frac"
    }
}

@Serializable
internal data class OverpassResponseDto(
    val elements: List<OverpassElementDto> = emptyList()
)

@Serializable
internal data class OverpassElementDto(
    val type: String = "",
    val id: Long = 0,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassCenterDto? = null,
    val tags: Map<String, String> = emptyMap()
)

@Serializable
internal data class OverpassCenterDto(
    @SerialName("lat") val lat: Double,
    @SerialName("lon") val lon: Double
)

object OverpassFuelParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Parses an Overpass JSON reply into fuel stations. Throws on malformed JSON. */
    fun parse(body: String): List<FuelStation> {
        val dto = json.decodeFromString(OverpassResponseDto.serializer(), body)
        return dto.elements.mapNotNull { e ->
            val lat = e.lat ?: e.center?.lat ?: return@mapNotNull null
            val lon = e.lon ?: e.center?.lon ?: return@mapNotNull null
            FuelStation(
                id = "${e.type}/${e.id}",
                latitude = lat,
                longitude = lon,
                name = e.tags["name:en"]?.takeIf { it.isNotBlank() } ?: e.tags["name"]?.takeIf { it.isNotBlank() },
                brand = e.tags["brand"]?.takeIf { it.isNotBlank() },
                operator = e.tags["operator"]?.takeIf { it.isNotBlank() },
                openingHours = e.tags["opening_hours"]?.takeIf { it.isNotBlank() }
            )
        }
    }
}
