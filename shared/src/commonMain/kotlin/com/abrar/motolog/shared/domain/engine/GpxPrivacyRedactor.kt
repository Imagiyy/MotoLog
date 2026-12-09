package com.abrar.motolog.shared.domain.engine

/**
 * Pure Kotlin GPX endpoint trimmer that redacts departure and arrival corridors
 * within a privacy radius around ride start and end coordinates when sharing or exporting GPX files.
 *
 * Full unredacted tracks remain preserved in local Room history and ZIP backups.
 */
object GpxPrivacyRedactor {

    const val DEFAULT_RADIUS_METERS: Int = 500
    val PRESET_RADII_METERS: List<Int> = listOf(200, 500, 1000)

    /**
     * Computes the inclusive index range of [coords] that fall outside [radiusMeters]
     * from the departure corridor and arrival corridor.
     *
     * Returns null when [coords] is empty or every point falls inside the privacy radius.
     */
    fun computeKeptRange(
        coords: List<Pair<Double, Double>>,
        radiusMeters: Double
    ): IntRange? {
        if (coords.isEmpty()) return null
        if (!radiusMeters.isFinite() || radiusMeters <= 0.0) return 0..coords.lastIndex

        val start = coords.first()
        val end = coords.last()

        var firstOutsideStart = 0
        while (firstOutsideStart <= coords.lastIndex) {
            val pt = coords[firstOutsideStart]
            val dist = RideCalculator.haversineDistanceMeters(start.first, start.second, pt.first, pt.second)
            if (dist > radiusMeters) break
            firstOutsideStart++
        }
        if (firstOutsideStart > coords.lastIndex) return null

        var lastOutsideEnd = coords.lastIndex
        while (lastOutsideEnd >= firstOutsideStart) {
            val pt = coords[lastOutsideEnd]
            val dist = RideCalculator.haversineDistanceMeters(end.first, end.second, pt.first, pt.second)
            if (dist > radiusMeters) break
            lastOutsideEnd--
        }

        return if (firstOutsideStart <= lastOutsideEnd) {
            firstOutsideStart..lastOutsideEnd
        } else {
            null
        }
    }

    /**
     * Returns only the contiguous interior points outside [radiusMeters] from start and end.
     */
    inline fun <T> trimEndpoints(
        points: List<T>,
        radiusMeters: Double,
        latSelector: (T) -> Double,
        lonSelector: (T) -> Double
    ): List<T> {
        if (points.isEmpty()) return emptyList()
        if (!radiusMeters.isFinite() || radiusMeters <= 0.0) return points
        val range = computeKeptRange(
            coords = points.map { latSelector(it) to lonSelector(it) },
            radiusMeters = radiusMeters
        ) ?: return emptyList()
        return points.subList(range.first, range.last + 1)
    }
}

