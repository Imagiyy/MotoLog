package com.abrar.motolog.data.io

import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.entity.RideStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Locale

class CsvExporterTest {

    @Test
    fun formulaInjectionProtection_neutralizesDangerousPrefixes() {
        assertEquals("'=cmd|' /C calc'!A0", CsvExporter.escapeCsv("=cmd|' /C calc'!A0"))
        assertEquals("'+12345", CsvExporter.escapeCsv("+12345"))
        assertEquals("'-SOMETHING", CsvExporter.escapeCsv("-SOMETHING"))
        assertEquals("'@SUM(A1:A10)", CsvExporter.escapeCsv("@SUM(A1:A10)"))
        assertEquals("'\tTABBED", CsvExporter.escapeCsv("\tTABBED"))
        assertEquals("\"'\rRETURN\"", CsvExporter.escapeCsv("\rRETURN"))
        assertEquals("Safe Ride Name", CsvExporter.escapeCsv("Safe Ride Name"))
        assertEquals("\"Quotes \"\"inside\"\"\"", CsvExporter.escapeCsv("Quotes \"inside\""))
    }

    @Test
    fun ridesSummaryCsv_usesDotDecimalsAndProperQuoting() {
        val originalLocale = Locale.getDefault()
        try {
            // Force comma-decimal locale like Germany/France
            Locale.setDefault(Locale.GERMANY)

            val ride = RideEntity(
                id = 1L,
                startTime = 1700000000000L,
                endTime = 1700003600000L,
                distanceMeters = 54321.678,
                elapsedTimeMs = 3600000L,
                movingTimeMs = 3000000L,
                avgMovingSpeedMs = 18.107,
                overallAvgSpeedMs = 15.089,
                maxSpeedMs = 28.5,
                elevationGainMeters = 350.2,
                elevationLossMeters = 345.1,
                elevationSource = "barometer",
                name = "=MaliciousRide, with comma",
                status = RideStatus.COMPLETED
            )

            val outputStream = ByteArrayOutputStream()
            CsvExporter.exportRidesSummary(listOf(ride), outputStream)
            val csv = outputStream.toString(Charsets.UTF_8.name())

            val lines = csv.trim().lines()
            assertEquals(2, lines.size)
            assertTrue(lines[0].startsWith("ride_id,name,start_time_utc,end_time_utc,distance_meters"))

            val row = lines[1]
            // Name should be sanitized with ' and quoted due to comma
            assertTrue(row.contains("\"'=MaliciousRide, with comma\""))
            // Numbers must use dot decimals (e.g. 54321.7), never comma decimals
            assertTrue(row.contains("54321.7"))
            assertFalse(row.contains("54321,7"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun ridePointsCsv_formatsGpsPointsCorrectly() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)

            val points = listOf(
                RidePointEntity(
                    id = 1L,
                    rideId = 42L,
                    timestamp = 1700000000000L,
                    latitude = 12.9715987,
                    longitude = 77.5945627,
                    speedMs = 20.5,
                    accuracyMeters = 4.2f,
                    altitudeMeters = 920.5,
                    isPaused = false,
                    isGap = false
                ),
                RidePointEntity(
                    id = 2L,
                    rideId = 42L,
                    timestamp = 1700000001000L,
                    latitude = 12.9717000,
                    longitude = 77.5946000,
                    speedMs = 22.0,
                    accuracyMeters = 3.8f,
                    altitudeMeters = 921.0,
                    isPaused = false,
                    isGap = false
                )
            )

            val outputStream = ByteArrayOutputStream()
            CsvExporter.exportRidePoints(points, outputStream)
            val csv = outputStream.toString(Charsets.UTF_8.name())

            val lines = csv.trim().lines()
            assertEquals(3, lines.size)
            assertTrue(lines[0].contains("latitude,longitude,speed_mps,accuracy_meters"))
            // Verify dot decimals
            val row = lines[1]
            assertTrue(row.contains("12.971599,77.594563"))
            assertFalse(row.contains("12,971599"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun exportRidePointsPaged_emptyPoints_writesHeader() = runTest {
        val outputStream = ByteArrayOutputStream()
        CsvExporter.exportRidePointsPaged(pageSize = 10, outputStream = outputStream) { _, _ -> emptyList() }
        val csv = outputStream.toString(Charsets.UTF_8.name())
        val lines = csv.trim().lines()
        assertEquals(1, lines.size)
        assertTrue(lines[0].contains("latitude,longitude,speed_mps,accuracy_meters"))
    }

    /** 0.001 deg latitude ~ 111 m: 21 points spanning ~2.2 km in a straight line. */
    private fun straightLine(rideId: Long = 1L): List<RidePointEntity> = (0..20).map { i ->
        RidePointEntity(
            id = i.toLong() + 1,
            rideId = rideId,
            timestamp = 1_700_000_000_000L + i * 1_000L,
            latitude = 12.0 + i * 0.001,
            longitude = 77.0,
            speedMs = 10.0,
            accuracyMeters = 5f
        )
    }

    private fun csvLatitudes(csv: String): List<Double> =
        csv.trim().lines().drop(1).map { it.split(",")[2].toDouble() }

    @Test
    fun exportRidePointsPaged_privacyZone_trimsSameEndpointsAsGpx() = runTest {
        val points = straightLine()
        val radius = 500.0
        val out = ByteArrayOutputStream()
        CsvExporter.exportRidePointsPaged(pageSize = 4, outputStream = out, privacyRadiusMeters = radius) { offset, limit ->
            points.drop(offset).take(limit)
        }

        val expected = com.abrar.motolog.shared.domain.engine.GpxPrivacyRedactor.trimEndpoints(
            points, radius, { it.latitude }, { it.longitude }
        ).map { it.latitude }
        val actual = csvLatitudes(out.toString(Charsets.UTF_8.name()))
        assertEquals(expected, actual)
        assertTrue(actual.isNotEmpty())
        // Nothing within 500 m of the start (12.000) or end (12.020) is written.
        assertTrue(actual.all { it > 12.0045 && it < 12.0155 })
    }

    @Test
    fun exportRidePoints_privacyZone_matchesPagedExport() {
        val points = straightLine()
        val listOut = ByteArrayOutputStream()
        CsvExporter.exportRidePoints(points, listOut, privacyRadiusMeters = 500.0)
        val pagedOut = ByteArrayOutputStream()
        kotlinx.coroutines.runBlocking {
            CsvExporter.exportRidePointsPaged(pageSize = 7, outputStream = pagedOut, privacyRadiusMeters = 500.0) { offset, limit ->
                points.drop(offset).take(limit)
            }
        }
        assertEquals(pagedOut.toString(Charsets.UTF_8.name()), listOut.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun exportRidePointsPaged_everythingInsideZone_writesHeaderOnly() = runTest {
        val points = straightLine().take(3) // ~220 m long
        val out = ByteArrayOutputStream()
        CsvExporter.exportRidePointsPaged(outputStream = out, privacyRadiusMeters = 1_000.0) { offset, limit ->
            points.drop(offset).take(limit)
        }
        assertEquals(1, out.toString(Charsets.UTF_8.name()).trim().lines().size)
    }

    @Test
    fun exportRidePointsPaged_noPrivacyZone_writesEveryPoint() = runTest {
        val points = straightLine()
        val out = ByteArrayOutputStream()
        CsvExporter.exportRidePointsPaged(pageSize = 4, outputStream = out) { offset, limit ->
            points.drop(offset).take(limit)
        }
        assertEquals(points.size, csvLatitudes(out.toString(Charsets.UTF_8.name())).size)
    }
}
