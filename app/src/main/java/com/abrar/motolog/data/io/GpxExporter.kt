package com.abrar.motolog.data.io

import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.shared.domain.TrackingConstants
import com.abrar.motolog.shared.domain.engine.GpxPrivacyRedactor
import com.abrar.motolog.shared.domain.engine.RideCalculator
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Streams rides and GPS points into GPX 1.1 compliant XML.
 *
 * Designed to write directly to an [OutputStream] with buffering to prevent
 * loading entire datasets into heap memory.
 */
object GpxExporter {

    private val iso8601Format: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    /**
     * Escapes standard XML characters.
     */
    fun escapeXml(text: String): String {
        return text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    /**
     * Exports a single ride with points to an [OutputStream].
     */
    fun exportRide(
        ride: RideEntity,
        points: List<RidePointEntity>,
        outputStream: OutputStream,
        privacyRadiusMeters: Double = 0.0,
        onProgress: ((Float) -> Unit)? = null
    ) {
        exportRides(listOf(Pair(ride, points)), outputStream, privacyRadiusMeters, onProgress)
    }

    /**
     * Exports multiple rides into a single GPX document with multiple <trk> tracks.
     */
    fun exportRides(
        ridesWithPoints: List<Pair<RideEntity, List<RidePointEntity>>>,
        outputStream: OutputStream,
        privacyRadiusMeters: Double = 0.0,
        onProgress: ((Float) -> Unit)? = null
    ) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format
        val totalPoints = ridesWithPoints.sumOf { it.second.size }.coerceAtLeast(1)
        var pointsWritten = 0

        writeGpxHeader(writer, dateFormat, ridesWithPoints.firstOrNull()?.first)

        for ((ride, points) in ridesWithPoints) {
            writeRideTrack(writer, dateFormat, ride, points, privacyRadiusMeters)
            pointsWritten += points.size
            onProgress?.invoke((pointsWritten.toFloat() / totalPoints).coerceAtMost(1f))
        }

        writer.write("</gpx>\n")
        writer.flush()
        onProgress?.invoke(1.0f)
    }

    /**
     * Exports points page-by-page so a large ride never has to be materialized
     * as a complete list before writing begins.
     */
    suspend fun exportRidesPaged(
        rides: List<RideEntity>,
        pointsProvider: suspend (rideId: Long, offset: Int, limit: Int) -> List<RidePointEntity>,
        outputStream: OutputStream,
        pageSize: Int = 1_000,
        privacyRadiusMeters: Double = 0.0,
        onProgress: ((Float) -> Unit)? = null
    ) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format
        writeGpxHeader(writer, dateFormat, rides.firstOrNull())

        for ((rideIndex, ride) in rides.withIndex()) {
            writer.write("  <trk>\n")
            writer.write("    <name>${escapeXml(ride.name)}</name>\n")
            val keptRange = if (privacyRadiusMeters.isFinite() && privacyRadiusMeters > 0.0) {
                findPagedKeptBounds(ride.id, pointsProvider, pageSize, privacyRadiusMeters)
            } else {
                null
            }
            val skipTrackPoints = privacyRadiusMeters.isFinite() && privacyRadiusMeters > 0.0 && keptRange == null
            if (!skipTrackPoints) {
                var offset = 0
                var validIndex = 0
                var inSegment = false
                var lastPointTime: Long? = null
                while (true) {
                    val page = pointsProvider(ride.id, offset, pageSize)
                    if (page.isEmpty()) break
                    for (point in page) {
                        if (!point.latitude.isFinite() || !point.longitude.isFinite()) continue
                        val currentValidIndex = validIndex++
                        if (keptRange != null && (currentValidIndex < keptRange.first || currentValidIndex > keptRange.last)) {
                            continue
                        }
                        val deltaMs = lastPointTime?.let { point.timestamp - it } ?: 0L
                        val isGap = point.isGap || deltaMs > TrackingConstants.GAP_THRESHOLD_MS
                        if (!inSegment || (isGap && lastPointTime != null)) {
                            if (inSegment) writer.write("    </trkseg>\n")
                            writer.write("    <trkseg>\n")
                            inSegment = true
                        }
                        writeTrackPoint(writer, dateFormat, point)
                        lastPointTime = point.timestamp
                    }
                    offset += page.size
                    if (page.size < pageSize) break
                }
                if (inSegment) writer.write("    </trkseg>\n")
            }
            writer.write("  </trk>\n")
            onProgress?.invoke(((rideIndex + 1).toFloat() / rides.size.coerceAtLeast(1)).coerceAtMost(1f))
        }
        writer.write("</gpx>\n")
        writer.flush()
    }

    /**
     * Index range (over points with finite coordinates, in provider order) that survives the
     * privacy-zone trim, or null when every point falls inside the zone. Shared with CSV export
     * so both formats redact the same points.
     */
    internal suspend fun findPagedKeptBounds(
        rideId: Long,
        pointsProvider: suspend (rideId: Long, offset: Int, limit: Int) -> List<RidePointEntity>,
        pageSize: Int,
        radiusMeters: Double
    ): IntRange? {
        var firstLat = 0.0
        var firstLon = 0.0
        var lastLat = 0.0
        var lastLon = 0.0
        var hasPoints = false

        var offset = 0
        while (true) {
            val page = pointsProvider(rideId, offset, pageSize)
            if (page.isEmpty()) break
            for (point in page) {
                if (!point.latitude.isFinite() || !point.longitude.isFinite()) continue
                if (!hasPoints) {
                    firstLat = point.latitude
                    firstLon = point.longitude
                    hasPoints = true
                }
                lastLat = point.latitude
                lastLon = point.longitude
            }
            offset += page.size
            if (page.size < pageSize) break
        }
        if (!hasPoints) return null

        var firstOutsideStart: Int? = null
        var lastOutsideEnd: Int? = null
        var validIndex = 0
        offset = 0
        while (true) {
            val page = pointsProvider(rideId, offset, pageSize)
            if (page.isEmpty()) break
            for (point in page) {
                if (!point.latitude.isFinite() || !point.longitude.isFinite()) continue
                if (firstOutsideStart == null) {
                    if (RideCalculator.haversineDistanceMeters(firstLat, firstLon, point.latitude, point.longitude) > radiusMeters) {
                        firstOutsideStart = validIndex
                    }
                }
                if (RideCalculator.haversineDistanceMeters(lastLat, lastLon, point.latitude, point.longitude) > radiusMeters) {
                    lastOutsideEnd = validIndex
                }
                validIndex++
            }
            offset += page.size
            if (page.size < pageSize) break
        }

        val startIdx = firstOutsideStart ?: return null
        val endIdx = lastOutsideEnd ?: return null
        return if (startIdx <= endIdx) startIdx..endIdx else null
    }

    private fun writeGpxHeader(
        writer: BufferedWriter,
        dateFormat: SimpleDateFormat,
        firstRide: RideEntity?
    ) {
        writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        writer.write("<gpx version=\"1.1\" creator=\"MotoLog\" ")
        writer.write("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        writer.write("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        writer.write("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
        val metaTime = dateFormat.format(Date(firstRide?.startTime ?: System.currentTimeMillis()))
        writer.write("  <metadata>\n")
        writer.write("    <name>${escapeXml(firstRide?.name ?: "MotoLog Export")}</name>\n")
        writer.write("    <time>$metaTime</time>\n")
        writer.write("  </metadata>\n")
    }

    private fun writeTrackPoint(
        writer: BufferedWriter,
        dateFormat: SimpleDateFormat,
        point: RidePointEntity
    ) {
        val lat = String.format(Locale.US, "%.6f", point.latitude)
        val lon = String.format(Locale.US, "%.6f", point.longitude)
        writer.write("      <trkpt lat=\"$lat\" lon=\"$lon\">\n")
        if (point.altitudeMeters.isFinite() && point.altitudeMeters != 0.0) {
            writer.write("        <ele>${String.format(Locale.US, "%.1f", point.altitudeMeters)}</ele>\n")
        }
        writer.write("        <time>${dateFormat.format(Date(point.timestamp))}</time>\n")
        val safeSpeed = point.speedMs.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val safeAcc = point.accuracyMeters.takeIf { it.isFinite() && it >= 0f } ?: 0f
        writer.write("        <extensions><speed>${String.format(Locale.US, "%.2f", safeSpeed)}</speed><accuracy>${String.format(Locale.US, "%.1f", safeAcc)}</accuracy></extensions>\n")
        writer.write("      </trkpt>\n")
    }

    /**
     * Streams multiple rides into a GPX document by querying points ride-by-ride,
     * preventing all points across all rides from being loaded into heap memory simultaneously.
     */
    suspend fun exportRidesStreaming(
        rides: List<RideEntity>,
        pointsProvider: suspend (rideId: Long) -> List<RidePointEntity>,
        outputStream: OutputStream,
        privacyRadiusMeters: Double = 0.0,
        onProgress: ((Float) -> Unit)? = null
    ) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format
        writeGpxHeader(writer, dateFormat, rides.firstOrNull())

        val totalRides = rides.size.coerceAtLeast(1)
        for ((index, ride) in rides.withIndex()) {
            val points = pointsProvider(ride.id)
            writeRideTrack(writer, dateFormat, ride, points, privacyRadiusMeters)
            onProgress?.invoke(((index + 1).toFloat() / totalRides.toFloat()).coerceAtMost(1f))
        }

        writer.write("</gpx>\n")
        writer.flush()
    }

    private fun writeRideTrack(
        writer: BufferedWriter,
        dateFormat: SimpleDateFormat,
        ride: RideEntity,
        points: List<RidePointEntity>,
        privacyRadiusMeters: Double = 0.0
    ) {
        writer.write("  <trk>\n")
        writer.write("    <name>${escapeXml(ride.name)}</name>\n")

        val validPoints = points.filter { it.latitude.isFinite() && it.longitude.isFinite() }
        val keptPoints = GpxPrivacyRedactor.trimEndpoints(
            points = validPoints,
            radiusMeters = privacyRadiusMeters,
            latSelector = { it.latitude },
            lonSelector = { it.longitude }
        )

        if (keptPoints.isNotEmpty()) {
            var inSegment = false
            var lastPointTime: Long? = null

            for (point in keptPoints) {
                val deltaMs = lastPointTime?.let { point.timestamp - it } ?: 0L
                val isGap = point.isGap || deltaMs > TrackingConstants.GAP_THRESHOLD_MS

                if (!inSegment || (isGap && lastPointTime != null)) {
                    if (inSegment) writer.write("    </trkseg>\n")
                    writer.write("    <trkseg>\n")
                    inSegment = true
                }

                writeTrackPoint(writer, dateFormat, point)
                lastPointTime = point.timestamp
            }

            if (inSegment) {
                writer.write("    </trkseg>\n")
            }
        }

        writer.write("  </trk>\n")
    }
}
