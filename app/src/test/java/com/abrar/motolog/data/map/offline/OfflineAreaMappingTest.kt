package com.abrar.motolog.data.map.offline

import com.abrar.motolog.ui.settings.describeArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.compose.offline.DownloadProgress
import org.maplibre.compose.offline.DownloadStatus

class OfflineAreaMappingTest {

    private val info = PackInfo(id = "a1", key = "state_tn", name = "Tamil Nadu", createdAt = 5L)

    private fun healthy(status: DownloadStatus, done: Long, required: Long, bytes: Long) =
        DownloadProgress.Healthy(
            completedResourceCount = done,
            completedResourceBytes = bytes,
            completedTileCount = done,
            completedTileBytes = bytes,
            status = status,
            isRequiredResourceCountPrecise = true,
            requiredResourceCount = required
        )

    @Test
    fun `downloading reports share done and bytes so far`() {
        val area = offlineAreaOf(info, healthy(DownloadStatus.Downloading, 42, 100, 120_000_000), null)
        assertEquals(OfflineAreaStatus.Downloading, area.status)
        assertEquals(0.42f, area.fraction!!, 0.0001f)
        assertEquals(120_000_000L, area.downloadedBytes)
        assertEquals("Tamil Nadu", area.name)
        assertEquals("state_tn", area.key)
        assertEquals("Downloading 42% · 120 MB", describeArea(area))
    }

    @Test
    fun `complete and paused read plainly`() {
        val done = offlineAreaOf(info, healthy(DownloadStatus.Complete, 100, 100, 512_000_000), null)
        assertEquals(OfflineAreaStatus.Complete, done.status)
        assertEquals("Ready · 512 MB", describeArea(done))

        val paused = offlineAreaOf(info, healthy(DownloadStatus.Paused, 10, 40, 3_000_000), null)
        assertEquals("Paused at 25% · 3.0 MB", describeArea(paused))
    }

    @Test
    fun `unknown required count gives no fraction`() {
        val area = offlineAreaOf(info, healthy(DownloadStatus.Downloading, 0, 0, 0), null)
        assertNull(area.fraction)
        assertEquals("Downloading · 0 KB", describeArea(area))
    }

    @Test
    fun `errors keep the last known progress and explain themselves`() {
        val last = healthy(DownloadStatus.Downloading, 50, 100, 60_000_000)
        val offline = offlineAreaOf(info, DownloadProgress.Error("REASON_CONNECTION", "timeout"), last)
        assertEquals(OfflineAreaStatus.Problem, offline.status)
        assertEquals(60_000_000L, offline.downloadedBytes)
        assertTrue(offline.problem!!.startsWith("No internet"))

        val server = offlineAreaOf(info, DownloadProgress.Error("REASON_SERVER", "500"), last)
        assertTrue(server.problem!!.contains("keeps trying"))

        val tooBig = offlineAreaOf(info, DownloadProgress.TileLimitExceeded(6000), last)
        assertEquals(OfflineAreaStatus.TooBig, tooBig.status)
    }

    @Test
    fun `not yet reported reads as checking`() {
        val area = offlineAreaOf(info, DownloadProgress.Unknown, null)
        assertEquals(OfflineAreaStatus.Checking, area.status)
        assertEquals("Checking…", describeArea(area))
    }

    @Test
    fun `pack info survives the metadata round trip`() {
        val full = info.copy(pausedByRider = true, allowMobileData = true)
        assertEquals(full, PackInfoCodec.decode(PackInfoCodec.encode(full), "x"))
    }

    @Test
    fun `foreign or empty metadata still gives a usable pack`() {
        assertEquals(PackInfo(id = "pack-7"), PackInfoCodec.decode("Seattle".encodeToByteArray(), "pack-7"))
        assertEquals(PackInfo(id = "pack-7"), PackInfoCodec.decode(ByteArray(0), "pack-7"))
        assertEquals(PackInfo(id = "pack-7"), PackInfoCodec.decode(null, "pack-7"))
    }

    @Test
    fun `long routes are thinned but keep both ends`() {
        val points = (0 until 5_001).map { it * 0.001 to 77.0 }
        val thinned = MapLibreOfflineMapStore.thin(points)
        assertTrue(thinned.size <= 2_001)
        assertEquals(points.first(), thinned.first())
        assertEquals(points.last(), thinned.last())
        val short = points.take(10)
        assertEquals(short, MapLibreOfflineMapStore.thin(short))
    }
}
