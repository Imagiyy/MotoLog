package com.abrar.motolog.data.map.offline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapMathTest {

    private val world = GeoBounds(-180.0, -85.06, 180.0, 85.06)

    @Test
    fun `tile numbers follow the web mercator scheme`() {
        assertEquals(0, OfflineMapMath.tileX(-180.0, 1))
        assertEquals(1, OfflineMapMath.tileX(0.0, 1))
        assertEquals(1, OfflineMapMath.tileX(180.0, 1)) // the east edge stays on the last tile
        assertEquals(0, OfflineMapMath.tileY(60.0, 1))
        assertEquals(1, OfflineMapMath.tileY(-60.0, 1))
        // Chennai at zoom 10.
        assertEquals(740, OfflineMapMath.tileX(80.27, 10))
        assertEquals(474, OfflineMapMath.tileY(13.08, 10))
    }

    @Test
    fun `whole world has four to the power of zoom tiles`() {
        assertEquals(1L, OfflineMapMath.tileCount(world, 0))
        assertEquals(4L, OfflineMapMath.tileCount(world, 1))
        assertEquals(1024L * 1024L, OfflineMapMath.tileCount(world, 10))
        assertEquals(1L + 4L + 16L, OfflineMapMath.tileCount(world, 0, 2))
    }

    @Test
    fun `a point-sized box is one tile per zoom`() {
        val point = GeoBounds(80.27, 13.08, 80.27, 13.08)
        assertEquals(15L, OfflineMapMath.tileCount(point, 0, 14))
    }

    @Test
    fun `state presets give believable tile counts and sizes`() {
        val tn = OfflineMapPresets.TAMIL_NADU.bounds
        assertEquals(50_180L, OfflineMapMath.tileCount(tn, 14))
        assertEquals(67_307L, OfflineMapMath.tileCount(tn, 0, 14))
        val tnBytes = OfflineMapMath.estimateBytes(tn, 0, 14)
        assertTrue("Tamil Nadu estimate $tnBytes", tnBytes in 600_000_000L..900_000_000L)

        val kl = OfflineMapPresets.KERALA.bounds
        val klBytes = OfflineMapMath.estimateBytes(kl, 0, 14)
        assertTrue("Kerala estimate $klBytes", klBytes in 300_000_000L..500_000_000L)
        assertTrue(klBytes < tnBytes)
    }

    @Test
    fun `state presets cover their main cities`() {
        fun GeoBounds.contains(lat: Double, lon: Double) = lat in south..north && lon in west..east
        val tn = OfflineMapPresets.TAMIL_NADU.bounds
        assertTrue(tn.contains(13.08, 80.27)) // Chennai
        assertTrue(tn.contains(11.02, 76.96)) // Coimbatore
        assertTrue(tn.contains(8.08, 77.54)) // Kanyakumari
        assertTrue(tn.contains(11.41, 76.70)) // Ooty
        assertTrue(tn.contains(10.92, 79.84)) // Karaikal
        val kl = OfflineMapPresets.KERALA.bounds
        assertTrue(kl.contains(8.52, 76.94)) // Thiruvananthapuram
        assertTrue(kl.contains(9.93, 76.27)) // Kochi
        assertTrue(kl.contains(12.50, 74.99)) // Kasaragod
        assertTrue(kl.contains(11.70, 75.53)) // Mahe
    }

    @Test
    fun `around me box reaches the radius in every direction`() {
        val b = OfflineMapMath.boundsAround(11.0, 77.0, 50.0)
        assertEquals(11.0 - 50 / 111.32, b.south, 1e-9)
        assertEquals(11.0 + 50 / 111.32, b.north, 1e-9)
        // Longitude degrees are shorter away from the equator, so the box is wider in degrees.
        assertTrue(b.east - 77.0 > b.north - 11.0)
        assertEquals(1_849L, OfflineMapMath.tileCount(b, 14))
        val bytes = OfflineMapMath.estimateBytes(b, 0, 14)
        assertTrue("around me $bytes", bytes in 20_000_000L..50_000_000L)
    }

    @Test
    fun `around me box is clamped near the poles and the date line`() {
        val b = OfflineMapMath.boundsAround(85.0, 179.9, 50.0)
        assertTrue(b.north <= 85.06 && b.east <= 180.0)
    }

    @Test
    fun `a line covers far fewer tiles than its box`() {
        // Chennai to Coimbatore, roughly along the road.
        val route = listOf(13.08 to 80.27, 12.92 to 79.13, 11.66 to 78.15, 11.34 to 77.72, 11.02 to 76.96)
        val lineTiles = OfflineMapMath.tileCountAlongLine(route, 14)
        val box = GeoBounds(76.96, 11.02, 80.27, 13.08)
        assertTrue("line tiles $lineTiles", lineTiles in 200L..600L)
        assertTrue(lineTiles * 20 < OfflineMapMath.tileCount(box, 14))
        assertEquals(1L, OfflineMapMath.tileCountAlongLine(route, 0))
        assertEquals(0L, OfflineMapMath.tileCountAlongLine(emptyList(), 14))
    }

    @Test
    fun `a line through neighbouring tiles counts each once`() {
        // Along the equator from tile 0 to tile 3 at zoom 4 (22.5 degrees per tile).
        val line = listOf(-0.1 to -179.9, -0.1 to -100.0)
        assertEquals(4L, OfflineMapMath.tileCountAlongLine(line, 4))
    }

    @Test
    fun `sizes are formatted plainly`() {
        assertEquals("0 KB", OfflineMapMath.formatSize(0))
        assertEquals("1 KB", OfflineMapMath.formatSize(200))
        assertEquals("850 KB", OfflineMapMath.formatSize(850_000))
        assertEquals("4.2 MB", OfflineMapMath.formatSize(4_200_000))
        assertEquals("35 MB", OfflineMapMath.formatSize(35_400_000))
        assertEquals("1.2 GB", OfflineMapMath.formatSize(1_240_000_000))
    }

    @Test
    fun `estimates are rounded so they do not look exact`() {
        assertEquals("under 1 MB", OfflineMapMath.formatEstimate(500_000))
        assertEquals("about 7 MB", OfflineMapMath.formatEstimate(7_900_000))
        assertEquals("about 35 MB", OfflineMapMath.formatEstimate(37_000_000))
        assertEquals("about 720 MB", OfflineMapMath.formatEstimate(725_683_000))
        assertEquals("about 1.3 GB", OfflineMapMath.formatEstimate(1_300_000_000))
    }

    @Test
    fun `zoom sizes are known for every zoom a pack uses`() {
        for (z in OfflineMapMath.MIN_ZOOM..OfflineMapMath.MAX_ZOOM) {
            assertTrue(OfflineMapMath.averageTileBytes(z) > 0)
        }
    }
}
