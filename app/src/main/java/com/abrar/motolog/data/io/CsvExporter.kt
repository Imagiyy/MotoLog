package com.abrar.motolog.data.io

import com.abrar.motolog.data.local.entity.FuelLogEntity
import com.abrar.motolog.data.local.entity.MaintenanceItemEntity
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.shared.domain.engine.GpxPrivacyRedactor
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Generates RFC 4180 compliant CSV files with spreadsheet formula injection protection.
 */
object CsvExporter {

    private val iso8601Format: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    /**
     * Sanitizes and escapes text for CSV cells:
     * - Neutralizes formula injection by prefixing '=', '+', '-', '@', '\t', '\r' with a single quote
     * - Doubles existing double quotes
     * - Surrounds with double quotes if contains commas, quotes, or newlines
     */
    fun escapeCsv(raw: String?): String {
        if (raw == null) return ""
        var text = raw

        // Formula injection mitigation (OWASP / RFC 4180 guidelines)
        if (text.isNotEmpty()) {
            val firstChar = text[0]
            if (firstChar == '=' || firstChar == '+' || firstChar == '-' ||
                firstChar == '@' || firstChar == '\t' || firstChar == '\r'
            ) {
                text = "'$text"
            }
        }

        val needsQuotes = text.contains(",") || text.contains("\"") ||
                text.contains("\n") || text.contains("\r")

        val escaped = text.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    /**
     * Exports a summary of rides (one row per ride).
     */
    fun exportRidesSummary(rides: List<RideEntity>, outputStream: OutputStream) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format

        writer.write("ride_id,name,start_time_utc,end_time_utc,distance_meters,elapsed_time_ms,moving_time_ms,stopped_time_ms,avg_moving_speed_kmh,overall_avg_speed_kmh,max_speed_kmh,elevation_gain_meters,bike_id,is_imported\n")

        for (ride in rides) {
            val startIso = dateFormat.format(Date(ride.startTime))
            val endIso = if (ride.endTime > 0) dateFormat.format(Date(ride.endTime)) else ""
            val dist = String.format(Locale.US, "%.1f", ride.distanceMeters)
            val avgMovKmh = ride.avgMovingSpeedMs * 3.6
            val avgOverKmh = ride.overallAvgSpeedMs * 3.6
            val maxSpdKmh = ride.maxSpeedMs * 3.6
            val stoppedMs = (ride.elapsedTimeMs - ride.movingTimeMs).coerceAtLeast(0L)
            val avgMov = String.format(Locale.US, "%.2f", avgMovKmh)
            val avgOver = String.format(Locale.US, "%.2f", avgOverKmh)
            val maxSpd = String.format(Locale.US, "%.2f", maxSpdKmh)
            val elev = String.format(Locale.US, "%.1f", ride.elevationGainMeters)

            writer.write("${ride.id},${escapeCsv(ride.name)},$startIso,$endIso,$dist,${ride.elapsedTimeMs},${ride.movingTimeMs},$stoppedMs,$avgMov,$avgOver,$maxSpd,$elev,${ride.bikeId ?: ""},${ride.isImported}\n")
        }

        writer.flush()
    }

    /**
     * Exports raw GPS points for a single ride.
     */
    fun exportRidePoints(
        points: List<RidePointEntity>,
        outputStream: OutputStream,
        privacyRadiusMeters: Double = 0.0
    ) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format

        writer.write(POINTS_HEADER)
        val rows = if (isPrivacyZoneActive(privacyRadiusMeters)) {
            // Same trim as GPX export: drop unusable coordinates, then the start/end corridors.
            GpxPrivacyRedactor.trimEndpoints(
                points = points.filter { it.latitude.isFinite() && it.longitude.isFinite() },
                radiusMeters = privacyRadiusMeters,
                latSelector = { it.latitude },
                lonSelector = { it.longitude }
            )
        } else {
            points
        }
        for (point in rows) {
            writeRidePointRow(writer, dateFormat, point)
        }
        writer.flush()
    }

    private fun isPrivacyZoneActive(radiusMeters: Double): Boolean =
        radiusMeters.isFinite() && radiusMeters > 0.0

    /**
     * Exports raw GPS points without retaining the complete ride in memory.
     */
    suspend fun exportRidePointsPaged(
        pageSize: Int = 1_000,
        outputStream: OutputStream,
        privacyRadiusMeters: Double = 0.0,
        loadPage: suspend (offset: Int, limit: Int) -> List<RidePointEntity>
    ) = withContext(Dispatchers.IO) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format
        writer.write(POINTS_HEADER)

        val redact = isPrivacyZoneActive(privacyRadiusMeters)
        val keptRange = if (redact) {
            GpxExporter.findPagedKeptBounds(
                rideId = 0L,
                pointsProvider = { _, offset, limit -> loadPage(offset, limit) },
                pageSize = pageSize,
                radiusMeters = privacyRadiusMeters
            )
        } else {
            null
        }
        if (redact && keptRange == null) {
            // Every point is inside the privacy zone: export the header only.
            writer.flush()
            return@withContext
        }

        var offset = 0
        var validIndex = 0
        while (true) {
            val page = loadPage(offset, pageSize)
            if (page.isEmpty()) break
            for (point in page) {
                if (keptRange != null) {
                    if (!point.latitude.isFinite() || !point.longitude.isFinite()) continue
                    val index = validIndex++
                    if (index < keptRange.first || index > keptRange.last) continue
                }
                writeRidePointRow(writer, dateFormat, point)
            }
            writer.flush()
            offset += page.size
            if (page.size < pageSize) break
        }
        writer.flush()
    }

    private fun writeRidePointRow(
        writer: BufferedWriter,
        dateFormat: SimpleDateFormat,
        point: RidePointEntity
    ) {
        val isoTime = dateFormat.format(Date(point.timestamp))
        val lat = String.format(Locale.US, "%.6f", point.latitude.takeIf { it.isFinite() } ?: 0.0)
        val lon = String.format(Locale.US, "%.6f", point.longitude.takeIf { it.isFinite() } ?: 0.0)
        val spd = String.format(Locale.US, "%.2f", point.speedMs.takeIf { it.isFinite() } ?: 0.0)
        val acc = String.format(Locale.US, "%.1f", point.accuracyMeters.takeIf { it.isFinite() } ?: 0f)
        val alt = String.format(Locale.US, "%.1f", point.altitudeMeters.takeIf { it.isFinite() } ?: 0.0)
        writer.write("${point.timestamp},$isoTime,$lat,$lon,$spd,$acc,$alt,${point.isPaused},${point.isGap}\n")
    }

    private const val POINTS_HEADER =
        "timestamp_epoch_ms,timestamp_utc,latitude,longitude,speed_mps,accuracy_meters,altitude_meters,is_paused,is_gap\n"

    /**
     * Exports fuel logs for garage records.
     */
    fun exportFuelLogs(logs: List<FuelLogEntity>, outputStream: OutputStream) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format

        writer.write("log_id,bike_id,date_utc,odometer_km,litres,total_cost,full_tank\n")

        for (log in logs) {
            val dateIso = dateFormat.format(Date(log.timestampEpochMs))
            val odo = String.format(Locale.US, "%.1f", log.odometerKm)
            val litres = String.format(Locale.US, "%.2f", log.litres)
            val cost = String.format(Locale.US, "%.2f", log.totalCost)

            writer.write("${log.id},${log.bikeId},$dateIso,$odo,$litres,$cost,${log.isFullTank}\n")
        }

        writer.flush()
    }

    /**
     * Exports maintenance items.
     */
    fun exportMaintenance(items: List<MaintenanceItemEntity>, outputStream: OutputStream) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        val dateFormat = iso8601Format

        writer.write("item_id,bike_id,name,interval_km,interval_days,last_done_odometer_km,last_done_date_utc\n")

        for (item in items) {
            val intervalKm = item.intervalKm?.let { String.format(Locale.US, "%.1f", it) } ?: ""
            val intervalDays = item.intervalDays?.toString() ?: ""
            val lastOdo = String.format(Locale.US, "%.1f", item.lastDoneOdometerKm)
            val lastDate = dateFormat.format(Date(item.lastDoneDateEpochMs))

            writer.write("${item.id},${item.bikeId},${escapeCsv(item.name)},$intervalKm,$intervalDays,$lastOdo,$lastDate\n")
        }

        writer.flush()
    }
}
