package com.abrar.motolog.domain.engine

import com.abrar.motolog.data.local.entity.TimedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PhotoPlacementTest {

    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun epoch(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0): Long =
        ZonedDateTime.of(y, mo, d, h, mi, s, 0, zone).toInstant().toEpochMilli()

    @Test
    fun exifTime_isReadAsDeviceLocalTime() {
        val ms = PhotoPlacement.parseExifDateTime("2026:05:01 14:03:22", null, kolkata)
        assertEquals(epoch(kolkata, 2026, 5, 1, 14, 3, 22), ms)
        // Same wall-clock time elsewhere is a different instant.
        val inBerlin = PhotoPlacement.parseExifDateTime("2026:05:01 14:03:22", null, berlin)
        assertEquals(epoch(berlin, 2026, 5, 1, 14, 3, 22), inBerlin)
        assertEquals(3.5 * 3600_000, (inBerlin!! - ms!!).toDouble(), 0.0)
    }

    @Test
    fun exifOffset_winsOverDeviceZone() {
        // Photo taken in India (+05:30), imported while the phone is set to Berlin time.
        val ms = PhotoPlacement.parseExifDateTime("2026:05:01 14:03:22", "+05:30", berlin)
        assertEquals(epoch(kolkata, 2026, 5, 1, 14, 3, 22), ms)
    }

    @Test
    fun exifTime_handlesDaylightSavingInDeviceZone() {
        // Summer time in Berlin is UTC+2.
        val ms = PhotoPlacement.parseExifDateTime("2026:07:10 12:00:00", null, berlin)
        assertEquals(epoch(ZoneId.of("UTC"), 2026, 7, 10, 10, 0), ms)
    }

    @Test
    fun exifTime_rejectsBlankOrBrokenValues() {
        assertNull(PhotoPlacement.parseExifDateTime(null, null, berlin))
        assertNull(PhotoPlacement.parseExifDateTime("", null, berlin))
        assertNull(PhotoPlacement.parseExifDateTime("0000:00:00 00:00:00", null, berlin))
        assertNull(PhotoPlacement.parseExifDateTime("    :  :     :  :  ", null, berlin))
        // A bad offset falls back to the device zone rather than dropping the time.
        assertEquals(
            epoch(berlin, 2026, 5, 1, 9, 0),
            PhotoPlacement.parseExifDateTime("2026:05:01 09:00:00", "garbage", berlin)
        )
    }

    @Test
    fun exifTime_ignoresSubsecondSuffix() {
        assertEquals(
            epoch(berlin, 2026, 5, 1, 9, 0, 1),
            PhotoPlacement.parseExifDateTime("2026:05:01 09:00:01.123", null, berlin)
        )
    }

    private val start = epoch(kolkata, 2026, 5, 1, 14, 0)
    private val before = TimedLocation(start + 60_000, 12.90, 77.50)
    private val after = TimedLocation(start + 120_000, 12.91, 77.51)

    @Test
    fun nearestInTime_picksCloserPoint() {
        val photo = start + 110_000
        assertEquals(after, PhotoPlacement.nearestInTime(listOf(before, after), photo, 60_000))
        assertEquals(before, PhotoPlacement.nearestInTime(listOf(before, after), start + 70_000, 60_000))
    }

    @Test
    fun nearestInTime_outsideToleranceIsNull() {
        assertNull(PhotoPlacement.nearestInTime(listOf(after), after.timestamp + 61_000, 60_000))
        assertNull(PhotoPlacement.nearestInTime(emptyList(), start, 60_000))
    }

    @Test
    fun place_prefersPhotoGps() {
        val p = PhotoPlacement.place(48.1, 11.5, start + 90_000, listOf(before, after))
        assertEquals(PhotoPlacement.Source.PHOTO_GPS, p.source)
        assertEquals(48.1, p.latitude!!, 0.0)
        assertEquals(11.5, p.longitude!!, 0.0)
    }

    @Test
    fun place_fallsBackToRideTime_whenGpsMissingOrZero() {
        val fromTime = PhotoPlacement.place(null, null, start + 115_000, listOf(before, after))
        assertEquals(PhotoPlacement.Source.RIDE_TIME, fromTime.source)
        assertEquals(after.latitude, fromTime.latitude!!, 0.0)

        val zeroGps = PhotoPlacement.place(0.0, 0.0, start + 65_000, listOf(before, after))
        assertEquals(PhotoPlacement.Source.RIDE_TIME, zeroGps.source)
        assertEquals(before.latitude, zeroGps.latitude!!, 0.0)
    }

    @Test
    fun place_withoutUsableDataHasNoLocation() {
        val noTime = PhotoPlacement.place(null, null, null, listOf(before, after))
        assertEquals(PhotoPlacement.Source.NONE, noTime.source)
        assertNull(noTime.latitude)

        val dayLater = PhotoPlacement.place(null, null, start + 86_400_000, listOf(after))
        assertEquals(PhotoPlacement.Source.NONE, dayLater.source)
    }

    @Test
    fun place_endToEnd_localExifTimeMatchesUtcRidePoints() {
        // Ride points are stored in epoch ms; the camera wrote 14:02 local time in India.
        val photoMs = PhotoPlacement.parseExifDateTime("2026:05:01 14:02:00", null, kolkata)
        val p = PhotoPlacement.place(null, null, photoMs, listOf(before, after))
        assertEquals(PhotoPlacement.Source.RIDE_TIME, p.source)
        assertEquals(after.longitude, p.longitude!!, 0.0)

        // Read with the wrong zone (UTC) the time would be 5.5 h off and miss the ride.
        val wrongZone = PhotoPlacement.parseExifDateTime("2026:05:01 14:02:00", null, ZoneId.of("UTC"))
        assertEquals(PhotoPlacement.Source.NONE, PhotoPlacement.place(null, null, wrongZone, listOf(before, after)).source)
    }

    @Test
    fun usableGps_rejectsOutOfRange() {
        assertTrue(PhotoPlacement.isUsableGps(-33.9, 151.2))
        assertFalse(PhotoPlacement.isUsableGps(91.0, 10.0))
        assertFalse(PhotoPlacement.isUsableGps(10.0, Double.NaN))
        assertFalse(PhotoPlacement.isUsableGps(null, 10.0))
    }

    @Test
    fun downscaleSizes() {
        assertEquals(1, PhotoPlacement.sampleSizeFor(2000, 1500, 2048))
        assertEquals(2, PhotoPlacement.sampleSizeFor(4096, 3072, 2048))
        assertEquals(2, PhotoPlacement.sampleSizeFor(8000, 6000, 2048))
        assertEquals(4, PhotoPlacement.sampleSizeFor(8192, 6144, 2048))
        assertEquals(2048 to 1536, PhotoPlacement.scaledSize(4000, 3000, 2048))
        assertEquals(1536 to 2048, PhotoPlacement.scaledSize(3000, 4000, 2048))
        assertEquals(800 to 600, PhotoPlacement.scaledSize(800, 600, 2048))
    }
}
