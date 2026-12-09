package com.abrar.motolog.data.io

import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.data.local.entity.RideStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class GpxExporterTest {

    @Test
    fun gpxExport_writesValidGpx11WithGapSplitting() {
        val ride = RideEntity(
            id = 10L,
            startTime = 1700000000000L,
            endTime = 1700000010000L,
            distanceMeters = 200.0,
            elapsedTimeMs = 10000L,
            movingTimeMs = 10000L,
            avgMovingSpeedMs = 20.0,
            overallAvgSpeedMs = 20.0,
            maxSpeedMs = 25.0,
            name = "Morning Highway Sprint",
            status = RideStatus.COMPLETED
        )

        val points = listOf(
            RidePointEntity(1L, 10L, 1700000000000L, 12.9716, 77.5946, 20.0, 4f, 920.0, false, false),
            RidePointEntity(2L, 10L, 1700000001000L, 12.9718, 77.5946, 21.0, 4f, 921.0, false, false),
            // Gap point (tunnel exit or signal loss)
            RidePointEntity(3L, 10L, 1700000005000L, 12.9725, 77.5946, 22.0, 4f, 922.0, false, true),
            RidePointEntity(4L, 10L, 1700000006000L, 12.9727, 77.5946, 23.0, 4f, 923.0, false, false)
        )

        val out = ByteArrayOutputStream()
        GpxExporter.exportRide(ride, points, out)
        val gpxXml = out.toString(Charsets.UTF_8.name())

        // Verify GPX headers
        assertTrue(gpxXml.contains("<gpx version=\"1.1\" creator=\"MotoLog\""))
        assertTrue(gpxXml.contains("<name>Morning Highway Sprint</name>"))

        // Verify segments split at gap
        // There should be 2 <trkseg> blocks because point 3 has isGap=true
        val segStartCount = gpxXml.split("<trkseg>").size - 1
        val segEndCount = gpxXml.split("</trkseg>").size - 1
        assertEquals(2, segStartCount)
        assertEquals(2, segEndCount)

        // Verify trkpt attributes and extensions
        assertTrue(gpxXml.contains("<trkpt lat=\"12.971600\" lon=\"77.594600\">"))
        assertTrue(gpxXml.contains("<ele>920.0</ele>"))
        assertTrue(gpxXml.contains("<time>"))
        assertTrue(gpxXml.contains("<speed>20.00</speed>"))
        assertTrue(gpxXml.contains("<accuracy>4.0</accuracy>"))
    }

    @Test
    fun gpxExportStreaming_writesMultipleRidesCorrectly() = kotlinx.coroutines.runBlocking {
        val ride1 = RideEntity(id = 1L, startTime = 1700000000000L, endTime = 1700000010000L, distanceMeters = 100.0, elapsedTimeMs = 10000L, movingTimeMs = 10000L, avgMovingSpeedMs = 10.0, overallAvgSpeedMs = 10.0, maxSpeedMs = 15.0, name = "Ride 1", status = RideStatus.COMPLETED)
        val ride2 = RideEntity(id = 2L, startTime = 1700000020000L, endTime = 1700000030000L, distanceMeters = 200.0, elapsedTimeMs = 10000L, movingTimeMs = 10000L, avgMovingSpeedMs = 20.0, overallAvgSpeedMs = 20.0, maxSpeedMs = 25.0, name = "Ride 2", status = RideStatus.COMPLETED)

        val points1 = listOf(RidePointEntity(1L, 1L, 1700000000000L, 12.9716, 77.5946, 10.0, 4f, 900.0, false, false))
        val points2 = listOf(RidePointEntity(2L, 2L, 1700000020000L, 12.9720, 77.5950, 20.0, 4f, 905.0, false, false))

        val out = ByteArrayOutputStream()
        GpxExporter.exportRidesStreaming(
            rides = listOf(ride1, ride2),
            pointsProvider = { if (it == 1L) points1 else points2 },
            outputStream = out
        )
        val gpxXml = out.toString(Charsets.UTF_8.name())
        assertTrue(gpxXml.contains("<name>Ride 1</name>"))
        assertTrue(gpxXml.contains("<name>Ride 2</name>"))
        assertEquals(2, gpxXml.split("<trk>").size - 1)
    }

    @Test
    fun gpxExportStreaming_handlesLargeRide() = kotlinx.coroutines.runBlocking {
        val ride = RideEntity(
            id = 1L,
            startTime = 1700000000000L,
            endTime = 1700010000000L,
            distanceMeters = 100_000.0,
            status = RideStatus.COMPLETED
        )
        val points = (0 until 10_000).map { index ->
            RidePointEntity(
                id = index.toLong(),
                rideId = 1L,
                timestamp = 1700000000000L + index * 1000L,
                latitude = 12.0 + index / 1_000_000.0,
                longitude = 77.0 + index / 1_000_000.0,
                speedMs = 20.0,
                accuracyMeters = 4f,
                altitudeMeters = 900.0,
                isPaused = false,
                isGap = false
            )
        }
        val out = ByteArrayOutputStream()

        GpxExporter.exportRidesStreaming(
            rides = listOf(ride),
            pointsProvider = { points },
            outputStream = out
        )

        val xml = out.toString(Charsets.UTF_8.name())
        assertTrue(xml.length > 1_000_000)
        assertEquals(10_000, xml.split("<trkpt ").size - 1)
    }

    @Test
    fun gpxExportPaged_privacyRadiusTrimsStartAndEnd() = kotlinx.coroutines.runBlocking {
        val ride = RideEntity(
            id = 2L,
            name = "Home Loop",
            startTime = 1700000000000L,
            endTime = 1700000500000L,
            distanceMeters = 2_000.0,
            status = RideStatus.COMPLETED
        )
        // ~111.2m per 0.001 degree latitude
        val points = listOf(0, 2, 4, 7, 10, 13, 17, 19, 20).mapIndexed { idx, step ->
            RidePointEntity(
                id = idx.toLong(),
                rideId = 2L,
                timestamp = 1700000000000L + idx * 10_000L,
                latitude = 11.0 + step * 0.001,
                longitude = 76.95,
                speedMs = 15.0,
                accuracyMeters = 4f,
                altitudeMeters = 410.0,
                isPaused = false,
                isGap = false
            )
        }
        val out = ByteArrayOutputStream()

        GpxExporter.exportRidesPaged(
            rides = listOf(ride),
            pointsProvider = { _, offset, limit ->
                if (offset >= points.size) emptyList() else points.subList(offset, (offset + limit).coerceAtMost(points.size))
            },
            outputStream = out,
            pageSize = 3,
            privacyRadiusMeters = 500.0
        )

        val xml = out.toString(Charsets.UTF_8.name())
        // Trims 0, 2, 4 (~0..445m from start) and 17, 19, 20 (~0..333m from end); keeps steps 7, 10, 13
        assertEquals(3, xml.split("<trkpt ").size - 1)
    }
}
