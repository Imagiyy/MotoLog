package com.abrar.motolog.data.map.offline

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.compose.resource.MapResourceError
import org.maplibre.compose.resource.MapResourceKind
import org.maplibre.compose.resource.MapResourceLoad
import org.maplibre.compose.resource.MapResourceLoadRequest
import org.maplibre.compose.resource.MapResourceRequest
import java.io.IOException

class OfflineMapResourceProviderTest {

    private val tileIndex = "https://tiles.openfreemap.org/planet"
    private val cjkGlyphs = "https://tiles.openfreemap.org/fonts/Noto%20Sans%20Regular/19968-20223.pbf"
    private val tamilGlyphs = "https://tiles.openfreemap.org/fonts/Noto%20Sans%20Regular/2816-3071.pbf"

    private var fetched = mutableListOf<String>()
    private var pinned = false
    private var failWith: IOException? = null

    private val provider = OfflineMapResourceProvider(pinTileIndex = { pinned }) { url ->
        fetched += url
        failWith?.let { throw it }
        FetchedResource("fresh".encodeToByteArray(), "\"etag-new\"")
    }

    @Test
    fun `takes only the tile index and east asian font ranges`() {
        assertTrue(provider.accepts(MapResourceRequest(tileIndex, MapResourceKind.Source)))
        assertTrue(provider.accepts(MapResourceRequest(cjkGlyphs, MapResourceKind.Glyphs)))
        assertFalse(provider.accepts(MapResourceRequest(tamilGlyphs, MapResourceKind.Glyphs)))
        assertFalse(provider.accepts(MapResourceRequest("https://tiles.openfreemap.org/styles/liberty", MapResourceKind.Style)))
        assertFalse(
            provider.accepts(
                MapResourceRequest("https://tiles.openfreemap.org/planet/20261227_080001_pt/14/11720/7580.pbf", MapResourceKind.Tile)
            )
        )
    }

    @Test
    fun `recognises east asian ranges only`() {
        assertTrue(OfflineMapResourceProvider.isEastAsianGlyphRange(cjkGlyphs))
        assertTrue(OfflineMapResourceProvider.isEastAsianGlyphRange("https://tiles.openfreemap.org/fonts/Noto%20Sans%20Bold/44032-44287.pbf"))
        assertTrue(OfflineMapResourceProvider.isEastAsianGlyphRange("https://tiles.openfreemap.org/fonts/Noto Sans Italic/12288-12543.pbf"))
        assertFalse(OfflineMapResourceProvider.isEastAsianGlyphRange(tamilGlyphs))
        assertFalse(OfflineMapResourceProvider.isEastAsianGlyphRange("https://tiles.openfreemap.org/fonts/Noto%20Sans%20Regular/0-255.pbf"))
        assertFalse(OfflineMapResourceProvider.isEastAsianGlyphRange("https://example.com/fonts/x/19968-20223.pbf"))
    }

    @Test
    fun `recognises the tile index url`() {
        assertTrue(OfflineMapResourceProvider.isTileIndex(tileIndex))
        assertTrue(OfflineMapResourceProvider.isTileIndex("$tileIndex/"))
        assertFalse(OfflineMapResourceProvider.isTileIndex("$tileIndex/20261227_080001_pt/1/0/0.pbf"))
    }

    @Test
    fun `pack downloads get empty east asian fonts without a network call`() = runTest {
        val result = provider.load(
            MapResourceLoadRequest(cjkGlyphs, MapResourceKind.Glyphs, usage = MapResourceLoadRequest.Usage.Offline)
        )
        assertTrue(result is MapResourceLoad.NoContent)
        assertTrue(fetched.isEmpty())
    }

    @Test
    fun `maps that need east asian fonts still fetch them`() = runTest {
        val result = provider.load(MapResourceLoadRequest(cjkGlyphs, MapResourceKind.Glyphs))
        assertArrayEquals("fresh".encodeToByteArray(), (result as MapResourceLoad.Bytes).bytes)
        assertEquals(listOf(cjkGlyphs), fetched)
    }

    @Test
    fun `with downloaded areas the stored tile index is kept`() = runTest {
        pinned = true
        val stored = "stored".encodeToByteArray()
        val result = provider.load(
            MapResourceLoadRequest(tileIndex, MapResourceKind.Source, priorData = stored, priorEtag = "\"etag-old\"")
        )
        result as MapResourceLoad.Bytes
        assertArrayEquals(stored, result.bytes)
        assertEquals("\"etag-old\"", result.etag)
        assertTrue(fetched.isEmpty())
    }

    @Test
    fun `without downloaded areas the tile index is refreshed`() = runTest {
        val result = provider.load(
            MapResourceLoadRequest(tileIndex, MapResourceKind.Source, priorData = "stored".encodeToByteArray())
        )
        assertArrayEquals("fresh".encodeToByteArray(), (result as MapResourceLoad.Bytes).bytes)
        assertEquals(listOf(tileIndex), fetched)
    }

    @Test
    fun `first tile index is fetched even when pinning`() = runTest {
        pinned = true
        val result = provider.load(MapResourceLoadRequest(tileIndex, MapResourceKind.Source))
        assertArrayEquals("fresh".encodeToByteArray(), (result as MapResourceLoad.Bytes).bytes)
    }

    @Test
    fun `no signal keeps the stored copy, or reports a connection failure`() = runTest {
        failWith = IOException("timeout")
        val stored = "stored".encodeToByteArray()
        val kept = provider.load(MapResourceLoadRequest(tileIndex, MapResourceKind.Source, priorData = stored))
        assertArrayEquals(stored, (kept as MapResourceLoad.Bytes).bytes)

        val failed = provider.load(MapResourceLoadRequest(tileIndex, MapResourceKind.Source))
        assertEquals(MapResourceError.Connection, (failed as MapResourceLoad.Failed).reason)
    }

    @Test
    fun `server errors are passed on`() = runTest {
        failWith = HttpStatusException(503)
        val failed = provider.load(MapResourceLoadRequest(cjkGlyphs, MapResourceKind.Glyphs))
        assertEquals(MapResourceError.Server, (failed as MapResourceLoad.Failed).reason)
    }
}
