package com.abrar.motolog.data.routing.offline

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.floor

/** One downloaded 5x5 degree road-data area, e.g. "E75_N10" (lon 75-80 E, lat 10-15 N). */
data class RoadDataArea(val name: String, val sizeBytes: Long)

/**
 * Offline road data for the on-phone router (BRouter "rd5" segment files), one file per 5x5 degree
 * area, kept in the app's private storage. Routing reads only these files: nothing is sent anywhere.
 * Files are fetched once from the BRouter project's public data folder (or imported from a file the
 * rider already has), then work without internet.
 */
@Singleton
class RoadDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val segmentsDir: File = File(context.filesDir, "brouter/segments").apply { mkdirs() }
    val profilesDir: File = File(context.filesDir, "brouter/profiles").apply { mkdirs() }

    private val _installed = MutableStateFlow(scanInstalled())
    val installed: StateFlow<List<RoadDataArea>> = _installed.asStateFlow()

    /** Copies the routing profile files out of the APK when missing or from an older app version. */
    @Synchronized
    fun ensureProfiles() {
        val stamp = File(profilesDir, ".version")
        val current = PROFILE_VERSION
        if (stamp.exists() && stamp.readText() == current && PROFILE_FILES.all { File(profilesDir, it).exists() }) return
        PROFILE_FILES.forEach { name ->
            context.assets.open("brouter/$name").use { input ->
                File(profilesDir, name).outputStream().use { input.copyTo(it) }
            }
        }
        stamp.writeText(current)
    }

    fun isInstalled(area: String): Boolean = File(segmentsDir, "$area.rd5").length() > 0

    /** Areas a trip between these points can touch (the bounding box, widened by ~20 km). */
    fun areasFor(points: List<Pair<Double, Double>>): List<String> {
        if (points.isEmpty()) return emptyList()
        val margin = 0.2
        val minLat = points.minOf { it.first } - margin
        val maxLat = points.maxOf { it.first } + margin
        val minLon = points.minOf { it.second } - margin
        val maxLon = points.maxOf { it.second } + margin
        val names = mutableListOf<String>()
        var lat = floorTo5(minLat)
        while (lat <= floorTo5(maxLat)) {
            var lon = floorTo5(minLon)
            while (lon <= floorTo5(maxLon)) {
                names += areaName(lat, lon)
                lon += 5
            }
            lat += 5
        }
        return names
    }

    /** Areas needed for the trip that are not on the phone. Only the start and end areas are strict. */
    fun missingFor(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): List<String> =
        listOf(areaOf(fromLat, fromLon), areaOf(toLat, toLon)).distinct().filterNot(::isInstalled)

    fun areaOf(lat: Double, lon: Double): String = areaName(floorTo5(lat), floorTo5(lon))

    /**
     * Downloads [area] with progress 0..1. Mobile data often stalls on a 50-60 MB file, so a stopped
     * download keeps what it has (in a ".part" file) and carries on from there: up to
     * [DOWNLOAD_ATTEMPTS] tries here, and the next tap resumes too. A partial file never replaces
     * a good one.
     */
    suspend fun download(area: String, onProgress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        require(AREA_PATTERN.matches(area)) { "Bad area name $area" }
        val part = File(segmentsDir, "$area.rd5.part")
        var lastError: IOException? = null
        try {
            repeat(DOWNLOAD_ATTEMPTS) { attempt ->
                currentCoroutineContext().ensureActive()
                try {
                    downloadOnce(area, part, onProgress)
                    if (!part.renameTo(File(segmentsDir, "$area.rd5"))) throw IOException("Could not save $area")
                    return@withContext
                } catch (e: IOException) {
                    lastError = e
                    if (attempt < DOWNLOAD_ATTEMPTS - 1) kotlinx.coroutines.delay(3_000L * (attempt + 1))
                }
            }
            throw lastError ?: IOException("Download failed")
        } finally {
            _installed.value = scanInstalled()
        }
    }

    /** Bytes already downloaded for [area] (a stopped download), 0 when none. */
    fun partialBytes(area: String): Long = File(segmentsDir, "$area.rd5.part").length()

    private suspend fun downloadOnce(area: String, part: File, onProgress: (Float) -> Unit) {
        val have = part.length()
        val connection = (URL("$DOWNLOAD_BASE$area.rd5").openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
        try {
            val code = connection.responseCode
            val append = when {
                code == 206 && have > 0 -> true
                code == 200 -> false // server ignored the range: start over
                code == 416 && have > 0 -> return // already complete
                else -> throw IOException("Download failed (HTTP $code)")
            }
            val start = if (append) have else 0L
            val remaining = connection.contentLengthLong
            val total = if (remaining > 0) start + remaining else -1L
            var done = start
            connection.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("Download stopped at ${done * 100 / total}%")
        } finally {
            connection.disconnect()
        }
    }

    /** Imports an .rd5 file the rider picked (e.g. copied from a PC). Returns the area name. */
    suspend fun import(uri: Uri, fileName: String): String = withContext(Dispatchers.IO) {
        val area = fileName.removeSuffix(".rd5")
        require(AREA_PATTERN.matches(area)) { "Pick a BRouter road-data file named like E75_N10.rd5" }
        val part = File(segmentsDir, "$area.rd5.part")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                part.outputStream().use { input.copyTo(it) }
            } ?: throw IOException("Could not read the file")
            if (!part.renameTo(File(segmentsDir, "$area.rd5"))) throw IOException("Could not save $area")
        } finally {
            part.delete()
            _installed.value = scanInstalled()
        }
        area
    }

    fun delete(area: String) {
        File(segmentsDir, "$area.rd5").delete()
        File(segmentsDir, "$area.rd5.part").delete()
        _installed.value = scanInstalled()
    }

    private fun scanInstalled(): List<RoadDataArea> =
        segmentsDir.listFiles { f -> f.name.endsWith(".rd5") }.orEmpty()
            .map { RoadDataArea(it.name.removeSuffix(".rd5"), it.length()) }
            .sortedBy { it.name }

    companion object {
        /** BRouter's public data folder; the files are plain downloads, not a routing service. */
        const val DOWNLOAD_BASE = "https://brouter.de/brouter/segments4/"
        const val PROFILE = "car-fast"
        private const val DOWNLOAD_ATTEMPTS = 4
        private const val PROFILE_VERSION = "brouter-1.7.11-1"
        private val PROFILE_FILES = listOf("$PROFILE.brf", "lookups.dat")
        private val AREA_PATTERN = Regex("[EW]\\d{1,3}_[NS]\\d{1,2}")

        internal fun floorTo5(v: Double): Int = (floor(v / 5.0) * 5).toInt()

        internal fun areaName(lat5: Int, lon5: Int): String {
            val lon = if (lon5 < 0) "W${-lon5}" else "E$lon5"
            val lat = if (lat5 < 0) "S${-lat5}" else "N$lat5"
            return "${lon}_$lat"
        }
    }
}
