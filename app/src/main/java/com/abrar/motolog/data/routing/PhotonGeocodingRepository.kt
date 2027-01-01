package com.abrar.motolog.data.routing

import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.shared.domain.engine.PlaceRankingEngine
import com.abrar.motolog.shared.domain.model.Destination
import com.abrar.motolog.shared.domain.model.DestinationSourceType
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlaceResult
import com.abrar.motolog.shared.domain.model.RoutingError
import com.abrar.motolog.shared.domain.repository.GeocodingRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Place search and map-pin addresses through Photon (photon.komoot.io), the free OpenStreetMap
 * search service; no key. Results are ranked nearby-first on the phone.
 */
@Singleton
class PhotonGeocodingRepository @Inject constructor(
    private val httpTransport: HttpTransport,
    private val settingsRepository: SettingsRepository
) : GeocodingRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun searchPlaces(
        query: String,
        nearLocation: LocationPoint?,
        radiusMeters: Int?
    ): Result<List<PlaceResult>> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return Result.success(emptyList())
        }

        return try {
            val nearbyEnabled = settingsRepository.nearbySearchEnabled.first()
            val initialRadiusKm = settingsRepository.initialSearchRadiusKm.first()
            val globalFallback = settingsRepository.globalSearchFallback.first()
            val effectiveRadiusMeters = (radiusMeters ?: (initialRadiusKm * 1000)).toDouble()

            val rawPlaces = searchPhoton(trimmedQuery, nearLocation, nearbyEnabled)

            // Apply deterministic Nearby-First ranking engine
            val ranked = if (nearbyEnabled) {
                PlaceRankingEngine.rankPlaces(
                    places = rawPlaces,
                    query = trimmedQuery,
                    userLocation = nearLocation,
                    searchRadiusMeters = effectiveRadiusMeters,
                    allowGlobalFallback = globalFallback
                )
            } else {
                PlaceRankingEngine.rankPlaces(
                    places = rawPlaces,
                    query = trimmedQuery,
                    userLocation = null, // Disable distance bias
                    searchRadiusMeters = effectiveRadiusMeters,
                    allowGlobalFallback = true
                )
            }

            Result.success(ranked)
        } catch (e: SocketTimeoutException) {
            Result.failure(RoutingError.Timeout("Geocoding request timed out"))
        } catch (e: CancellationException) {
            Result.failure(RoutingError.RequestCancelled())
        } catch (e: RoutingError) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(RoutingError.NetworkError("Network error during geocoding: ${e.message}", e))
        } catch (e: Exception) {
            Result.failure(RoutingError.ProviderError(500, e.message ?: "Unknown geocoding error"))
        }
    }

    override suspend fun searchDestinations(
        query: String,
        nearLocation: LocationPoint?
    ): Result<List<Destination>> {
        return searchPlaces(query, nearLocation).map { places ->
            places.map { place -> place.toDestination() }
        }
    }

    override suspend fun reverseGeocode(
        latitude: Double,
        longitude: Double
    ): Result<Destination> {
        if (latitude.isNaN() || longitude.isNaN() || latitude < -90.0 || latitude > 90.0 || longitude < -180.0 || longitude > 180.0) {
            return Result.failure(RoutingError.InvalidCoordinates())
        }

        return try {
            val destination = reversePhoton(latitude, longitude)
            Result.success(destination)
        } catch (e: SocketTimeoutException) {
            Result.failure(RoutingError.Timeout("Reverse geocode request timed out"))
        } catch (e: CancellationException) {
            Result.failure(RoutingError.RequestCancelled())
        } catch (e: RoutingError) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(RoutingError.NetworkError("Network error during reverse geocoding: ${e.message}", e))
        } catch (e: Exception) {
            Result.failure(RoutingError.ProviderError(500, e.message ?: "Unknown reverse geocoding error"))
        }
    }

    private suspend fun searchPhoton(
        query: String,
        nearLocation: LocationPoint?,
        nearbyEnabled: Boolean
    ): List<PlaceResult> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val photonParams = mutableListOf("q=$encodedQuery", "limit=10")
        if (nearbyEnabled && nearLocation != null && !nearLocation.latitude.isNaN() && !nearLocation.longitude.isNaN()) {
            photonParams.add("lat=${nearLocation.latitude}")
            photonParams.add("lon=${nearLocation.longitude}")
        }
        val photonUrl = "https://photon.komoot.io/api/?${photonParams.joinToString("&")}"
        val photonResponse = httpTransport.get(photonUrl)

        if (photonResponse.statusCode in 200..299) {
            val photonDto = json.decodeFromString<PhotonGeocodeResponseDto>(photonResponse.body)
            return photonDto.features.mapNotNull { feat ->
                val coords = feat.geometry?.coordinates ?: return@mapNotNull null
                if (coords.size < 2) return@mapNotNull null
                val lon = coords[0]
                val lat = coords[1]
                val props = feat.properties
                val name = props?.name ?: props?.street ?: "Unnamed Location"
                PlaceResult(
                    id = props?.osmId?.toString(),
                    name = name,
                    formattedAddress = formatPhotonAddress(props),
                    latitude = lat,
                    longitude = lon,
                    provider = "OpenStreetMap"
                )
            }
        } else {
            throw RoutingError.ProviderError(photonResponse.statusCode, "Place search unavailable (HTTP ${photonResponse.statusCode})")
        }
    }

    private suspend fun reversePhoton(latitude: Double, longitude: Double): Destination {
        try {
            val photonUrl = "https://photon.komoot.io/reverse?lat=$latitude&lon=$longitude"
            val response = httpTransport.get(photonUrl)
            if (response.statusCode in 200..299) {
                val photonDto = json.decodeFromString<PhotonGeocodeResponseDto>(response.body)
                val feat = photonDto.features.firstOrNull()
                if (feat?.properties != null) {
                    val displayName = listOfNotNull(
                        feat.properties.name,
                        feat.properties.street,
                        feat.properties.city,
                        feat.properties.country
                    ).filter { it.isNotBlank() }.distinct().joinToString(", ")

                    return Destination(
                        id = UUID.randomUUID().toString(),
                        latitude = latitude,
                        longitude = longitude,
                        displayName = displayName.ifEmpty { String.format(Locale.US, "Location: %.5f, %.5f", latitude, longitude) },
                        providerPlaceId = feat.properties.osmId?.toString(),
                        sourceType = DestinationSourceType.MAP_PIN,
                        createdAtTimestamp = System.currentTimeMillis()
                    )
                }
            }
        } catch (_: Exception) {
            // Coordinate fallback
        }

        return Destination(
            id = UUID.randomUUID().toString(),
            latitude = latitude,
            longitude = longitude,
            displayName = String.format(Locale.US, "Dropped Pin (%.4f, %.4f)", latitude, longitude),
            sourceType = DestinationSourceType.MAP_PIN,
            createdAtTimestamp = System.currentTimeMillis()
        )
    }

    // ============================================================
    // Address Formatting
    // ============================================================

    private fun formatPhotonAddress(props: PhotonPropertiesDto?): String {
        if (props == null) return ""
        val parts = mutableListOf<String>()
        val streetWithNum = listOfNotNull(
            props.housenumber?.takeIf { it.isNotBlank() },
            props.street?.takeIf { it.isNotBlank() }
        ).joinToString(" ").trim()

        if (streetWithNum.isNotEmpty()) parts.add(streetWithNum)
        props.city?.takeIf { it.isNotBlank() && !parts.contains(it) }?.let { parts.add(it) }
        props.state?.takeIf { it.isNotBlank() && !parts.contains(it) }?.let { parts.add(it) }
        props.country?.takeIf { it.isNotBlank() && !parts.contains(it) }?.let { parts.add(it) }

        return parts.joinToString(", ")
    }
}
