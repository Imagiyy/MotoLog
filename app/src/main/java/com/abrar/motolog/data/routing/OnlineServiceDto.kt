package com.abrar.motolog.data.routing

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Data Transfer Objects for the online services: Photon place search and the OSRM route server.
 */

// ============================================================
// Photon place search (OpenStreetMap)
// ============================================================

@Serializable
data class PhotonGeocodeResponseDto(
    @SerialName("features")
    val features: List<PhotonFeatureDto> = emptyList()
)

@Serializable
data class PhotonFeatureDto(
    @SerialName("geometry")
    val geometry: PhotonGeometryDto? = null,
    @SerialName("properties")
    val properties: PhotonPropertiesDto? = null
)

@Serializable
data class PhotonGeometryDto(
    @SerialName("coordinates")
    val coordinates: List<Double> = emptyList() // [lon, lat]
)

@Serializable
data class PhotonPropertiesDto(
    @SerialName("osm_id")
    val osmId: Long? = null,
    @SerialName("name")
    val name: String? = null,
    @SerialName("country")
    val country: String? = null,
    @SerialName("city")
    val city: String? = null,
    @SerialName("state")
    val state: String? = null,
    @SerialName("street")
    val street: String? = null,
    @SerialName("housenumber")
    val housenumber: String? = null
)

// ============================================================
// OSRM public route server (online backup)
// ============================================================

@Serializable
data class OsrmRouteResponseDto(
    @SerialName("code")
    val code: String = "",
    @SerialName("message")
    val message: String? = null,
    @SerialName("routes")
    val routes: List<OsrmRouteDto> = emptyList()
)

@Serializable
data class OsrmRouteDto(
    @SerialName("distance")
    val distance: Double = 0.0,
    @SerialName("duration")
    val duration: Double = 0.0,
    @SerialName("geometry")
    val geometry: String = "",
    @SerialName("legs")
    val legs: List<OsrmLegDto> = emptyList()
)

@Serializable
data class OsrmLegDto(
    @SerialName("distance")
    val distance: Double = 0.0,
    @SerialName("duration")
    val duration: Double = 0.0,
    @SerialName("steps")
    val steps: List<OsrmStepDto> = emptyList()
)

@Serializable
data class OsrmStepDto(
    @SerialName("distance")
    val distance: Double = 0.0,
    @SerialName("duration")
    val duration: Double = 0.0,
    @SerialName("geometry")
    val geometry: String? = null,
    @SerialName("name")
    val name: String = "",
    @SerialName("ref")
    val ref: String? = null,
    @SerialName("maneuver")
    val maneuver: OsrmManeuverDto? = null
)

@Serializable
data class OsrmManeuverDto(
    @SerialName("type")
    val type: String = "",
    @SerialName("modifier")
    val modifier: String? = null,
    @SerialName("bearing_before")
    val bearingBefore: Double? = null,
    @SerialName("bearing_after")
    val bearingAfter: Double? = null,
    @SerialName("location")
    val location: List<Double> = emptyList()
)

