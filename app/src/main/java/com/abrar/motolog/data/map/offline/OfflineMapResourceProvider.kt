package com.abrar.motolog.data.map.offline

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.compose.resource.MapResourceError
import org.maplibre.compose.resource.MapResourceKind
import org.maplibre.compose.resource.MapResourceLoad
import org.maplibre.compose.resource.MapResourceLoadRequest
import org.maplibre.compose.resource.MapResourceProvider
import org.maplibre.compose.resource.MapResourceRequest
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

/** One HTTP response body, with the validators the map cache keeps. */
class FetchedResource(val bytes: ByteArray, val etag: String?)

/**
 * Handles two OpenFreeMap requests differently from the map engine's own HTTP client, so
 * downloaded areas keep working:
 *
 * 1. The tile index (`https://tiles.openfreemap.org/planet`). It names a dated tile folder that
 *    changes every week or so. Packs hold tiles from the folder that was current when they were
 *    downloaded, and the index is stored once for packs and the normal cache alike, so refreshing
 *    it online would point the map at tiles the packs do not have. While any pack exists the
 *    stored index is kept ([pinTileIndex]). OpenFreeMap still answers requests for an older
 *    folder name with its current tiles, so online maps stay up to date.
 * 2. Chinese, Japanese and Korean font ranges. The offline download asks for every font range,
 *    about 100 MB for this style, while maps in India need only a few MB of them. Pack downloads
 *    get an empty answer for those ranges; maps that do need them later still fetch them online.
 *
 * Everything else is declined and goes through the engine as usual.
 */
@OptIn(ExperimentalTime::class)
class OfflineMapResourceProvider(
    private val pinTileIndex: () -> Boolean,
    private val fetch: suspend (String) -> FetchedResource = ::httpGet
) : MapResourceProvider {

    override fun accepts(request: MapResourceRequest): Boolean =
        isTileIndex(request.url) || (request.kind == MapResourceKind.Glyphs && isEastAsianGlyphRange(request.url))

    override suspend fun load(request: MapResourceLoadRequest): MapResourceLoad {
        val url = request.url
        if (!isTileIndex(url)) {
            if (request.usage == MapResourceLoadRequest.Usage.Offline) {
                // Stored as "empty" for a day; a map that really needs these letters fetches them.
                return MapResourceLoad.NoContent(expires = Clock.System.now() + 1.days)
            }
            return fetchOrFail(url, request, freshFor = 7.days)
        }
        val prior = request.priorData
        if (prior != null && pinTileIndex()) {
            return MapResourceLoad.Bytes(
                bytes = prior,
                etag = request.priorEtag,
                modified = request.priorModified,
                expires = Clock.System.now() + 7.days
            )
        }
        return fetchOrFail(url, request, freshFor = 1.hours)
    }

    private suspend fun fetchOrFail(url: String, request: MapResourceLoadRequest, freshFor: Duration): MapResourceLoad =
        try {
            val fetched = fetch(url)
            MapResourceLoad.Bytes(bytes = fetched.bytes, etag = fetched.etag, expires = Clock.System.now() + freshFor)
        } catch (e: HttpStatusException) {
            MapResourceLoad.Failed(
                reason = when {
                    e.code == 404 -> MapResourceError.NotFound
                    e.code == 429 -> MapResourceError.RateLimit
                    e.code >= 500 -> MapResourceError.Server
                    else -> MapResourceError.Other
                },
                message = "HTTP ${e.code}"
            )
        } catch (e: IOException) {
            val prior = request.priorData
            if (prior != null) {
                // Weak signal: keep showing what we have and ask again soon.
                MapResourceLoad.Bytes(bytes = prior, etag = request.priorEtag, expires = Clock.System.now() + 10.minutes)
            } else {
                MapResourceLoad.Failed(MapResourceError.Connection, e.message ?: "No connection")
            }
        }

    companion object {
        private const val TILE_INDEX_URL = "https://tiles.openfreemap.org/planet"
        private val glyphRange = Regex("""^https://tiles\.openfreemap\.org/fonts/[^?#]+/(\d+)-(\d+)\.pbf(\?.*)?$""")

        fun isTileIndex(url: String): Boolean = url.substringBefore('?').trimEnd('/') == TILE_INDEX_URL

        /** True for an OpenFreeMap font range made of CJK characters (ideographs, kana, hangul). */
        fun isEastAsianGlyphRange(url: String): Boolean {
            val match = glyphRange.matchEntire(url) ?: return false
            val start = match.groupValues[1].toIntOrNull() ?: return false
            return start in 0x2E80..0x9FFF || start in 0xAC00..0xD7AF || start in 0xF900..0xFAFF
        }
    }
}

class HttpStatusException(val code: Int) : IOException("HTTP $code")

private const val MAX_BYTES = 8 * 1024 * 1024

private suspend fun httpGet(url: String): FetchedResource = withContext(Dispatchers.IO) {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", "MotoLog-Android")
    }
    try {
        val code = connection.responseCode
        if (code !in 200..299) throw HttpStatusException(code)
        val out = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > MAX_BYTES) throw IOException("Response too large")
            }
        }
        FetchedResource(out.toByteArray(), connection.getHeaderField("ETag"))
    } finally {
        connection.disconnect()
    }
}
