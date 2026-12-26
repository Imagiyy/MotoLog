package com.abrar.motolog.data.io

import com.abrar.motolog.shared.domain.model.GpsPoint
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.io.StringReader
import java.time.Instant
import java.time.OffsetDateTime
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory

/**
 * Streaming GPX 1.1 / 1.0 SAX parser with XXE, DTD, and memory-exhaustion guards.
 */
object GpxImporter {

    const val MAX_POINTS_PER_TRACK: Int = 50_000
    const val MAX_POINTS_LIMIT: Int = 100_000
    private const val MAX_WARNINGS: Int = 50
    private const val MAX_TEXT_BUFFER_CHARS: Int = 4_096

    data class ParsedTrack(
        val name: String,
        val points: List<GpsPoint>,
        val hasTimestamps: Boolean,
        val hasElevation: Boolean
    )

    data class ParseResult(
        val tracks: List<ParsedTrack>,
        val warnings: List<String> = emptyList(),
        val errors: List<String> = emptyList()
    )

    /**
     * Parses a GPX stream into a list of tracks.
     */
    fun parse(inputStream: InputStream): ParseResult =
        parse(inputStream, MAX_POINTS_LIMIT, MAX_POINTS_PER_TRACK)

    internal fun parse(
        inputStream: InputStream,
        maxTotalPoints: Int,
        maxPointsPerTrack: Int
    ): ParseResult {
        val handler = GpxSaxHandler(maxTotalPoints, maxPointsPerTrack)
        try {
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                isXIncludeAware = false
                setFeatureSafely(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                val doctypeDisabled = setFeatureSafely("http://apache.org/xml/features/disallow-doctype-decl", true)
                val externalGeneralDisabled = setFeatureSafely("http://xml.org/sax/features/external-general-entities", false)
                val externalParamDisabled = setFeatureSafely("http://xml.org/sax/features/external-parameter-entities", false)
                setFeatureSafely("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                check(doctypeDisabled || (externalGeneralDisabled && externalParamDisabled)) {
                    "XML parser does not support XXE protection features."
                }
            }
            val parser = factory.newSAXParser()
            parser.parse(inputStream, handler)
        } catch (e: Exception) {
            handler.errors.add("Failed to parse GPX: ${e.localizedMessage ?: e.message}")
        }

        if (handler.tracks.isEmpty() && handler.errors.isEmpty()) {
            handler.errors.add("No GPS track points found in file.")
        }

        return ParseResult(handler.tracks, handler.warnings, handler.errors)
    }

    /**
     * Sorts points chronologically (stable, so equal timestamps keep file order), drops
     * points that repeat an earlier timestamp, and keeps gap markers attached to the
     * segment they start. The first point never starts a gap.
     */
    internal fun normalizeByTime(points: List<GpsPoint>): List<GpsPoint> {
        if (points.isEmpty()) return emptyList()
        val sorted = points.sortedBy { it.timestampEpochMs }
        val result = ArrayList<GpsPoint>(sorted.size)
        var carryGap = false
        for (point in sorted) {
            val previous = result.lastOrNull()
            if (previous != null && point.timestampEpochMs == previous.timestampEpochMs) {
                // Keep the first fix for a timestamp; remember if the dropped one began a segment.
                carryGap = carryGap || point.isGap
                continue
            }
            val isGap = previous != null && (point.isGap || carryGap)
            carryGap = false
            result.add(if (point.isGap == isGap) point else point.copy(isGap = isGap))
        }
        return result
    }

    private fun SAXParserFactory.setFeatureSafely(feature: String, value: Boolean): Boolean =
        try {
            setFeature(feature, value)
            true
        } catch (_: Exception) {
            false
        }

    private class GpxSaxHandler(
        private val maxTotalPoints: Int,
        private val maxPointsPerTrack: Int
    ) : DefaultHandler() {
        val tracks = mutableListOf<ParsedTrack>()
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()

        private var currentTrackName = "Imported Ride"
        private var currentPoints = mutableListOf<GpsPoint>()
        private var totalPointCount = 0
        private var inTrk = false
        private var inTrkSeg = false
        private val textBuffer = StringBuilder()

        private var ptLat: Double? = null
        private var ptLon: Double? = null
        private var ptEle: Double? = null
        private var ptTimeMs: Long? = null
        private var ptSpeed: Double? = null
        private var ptAccuracy: Float? = null

        private var trackHasTimestamps = false
        private var trackHasElevation = false
        private var trackFallbackStartTimeMs: Long = System.currentTimeMillis()
        private var trackLimitReachedWarned = false
        /** True until the first point of the current <trkseg> has been added. */
        private var segmentStartPending = false
        private var totalLimitReachedWarned = false
        private var warningsTruncated = false

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            InputSource(StringReader(""))

        private fun addWarning(message: String) {
            if (warnings.size < MAX_WARNINGS) {
                warnings.add(message)
            } else if (!warningsTruncated) {
                warningsTruncated = true
                warnings.add("Additional warnings omitted.")
            }
        }

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            val tag = (if (!localName.isNullOrBlank()) localName else qName?.substringAfter(':')).orEmpty().lowercase()
            textBuffer.setLength(0)

            when (tag) {
                "trk" -> {
                    inTrk = true
                    currentTrackName = "Imported Ride"
                    currentPoints = mutableListOf()
                    trackHasTimestamps = false
                    trackHasElevation = false
                    trackFallbackStartTimeMs = System.currentTimeMillis()
                    trackLimitReachedWarned = false
                }
                "trkseg" -> {
                    inTrkSeg = true
                    segmentStartPending = true
                }
                "trkpt" -> {
                    var latStr: String? = null
                    var lonStr: String? = null
                    if (attributes != null) {
                        for (i in 0 until attributes.length) {
                            val attr = attributes.getLocalName(i).ifBlank { attributes.getQName(i).substringAfter(':') }.lowercase()
                            if (attr == "lat") latStr = attributes.getValue(i)
                            if (attr == "lon") lonStr = attributes.getValue(i)
                        }
                    }
                    ptLat = latStr?.toDoubleOrNull()
                    ptLon = lonStr?.toDoubleOrNull()
                    ptEle = null
                    ptTimeMs = null
                    ptSpeed = null
                    ptAccuracy = null
                }
            }
        }

        override fun characters(ch: CharArray?, start: Int, length: Int) {
            if (ch != null && length > 0 && textBuffer.length < MAX_TEXT_BUFFER_CHARS) {
                val allowed = minOf(length, MAX_TEXT_BUFFER_CHARS - textBuffer.length)
                textBuffer.append(ch, start, allowed)
            }
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val tag = (if (!localName.isNullOrBlank()) localName else qName?.substringAfter(':')).orEmpty().lowercase()
            val text = textBuffer.toString().trim()

            when (tag) {
                "name" -> {
                    if (inTrk && !inTrkSeg && text.isNotEmpty()) {
                        currentTrackName = text
                    }
                }
                "ele" -> {
                    val ele = text.toDoubleOrNull()
                    if (ele != null && !ele.isNaN() && !ele.isInfinite() && ele in -1000.0..15000.0) {
                        ptEle = ele
                        trackHasElevation = true
                    }
                }
                "time" -> {
                    val ms = runCatching { Instant.parse(text).toEpochMilli() }
                        .recoverCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
                        .getOrNull()
                    if (ms != null && ms > 0L) {
                        ptTimeMs = ms
                        trackHasTimestamps = true
                    }
                }
                "speed" -> {
                    val s = text.toDoubleOrNull()
                    if (s != null && !s.isNaN() && !s.isInfinite() && s >= 0.0) {
                        ptSpeed = s
                    }
                }
                "accuracy" -> {
                    val a = text.toFloatOrNull()
                    if (a != null && !a.isNaN() && !a.isInfinite() && a > 0.0f) {
                        ptAccuracy = a
                    }
                }
                "trkpt" -> {
                    val lat = ptLat
                    val lon = ptLon

                    val isValidCoord = lat != null && lon != null &&
                        lat.isFinite() && lat in -90.0..90.0 &&
                        lon.isFinite() && lon in -180.0..180.0

                    if (!isValidCoord) {
                        if (lat != null || lon != null) {
                            addWarning("Skipped point with invalid coordinates (lat: $lat, lon: $lon).")
                        }
                        return
                    }

                    if (currentPoints.size >= maxPointsPerTrack) {
                        if (!trackLimitReachedWarned) {
                            addWarning("Track '$currentTrackName' reached per-track limit ($maxPointsPerTrack points). Additional points omitted.")
                            trackLimitReachedWarned = true
                        }
                        return
                    }

                    if (totalPointCount >= maxTotalPoints) {
                        if (!totalLimitReachedWarned) {
                            addWarning("Total file limit ($maxTotalPoints points) reached. Additional points omitted.")
                            totalLimitReachedWarned = true
                        }
                        return
                    }

                    val pointTimestampMs = ptTimeMs ?: if (currentPoints.isNotEmpty()) {
                        currentPoints.last().timestampEpochMs + 1000L
                    } else {
                        trackFallbackStartTimeMs
                    }

                    // A new <trkseg> means the recorder lost or paused tracking. Mark its first
                    // point as a gap so no straight-line distance is credited across the break.
                    val startsNewSegment = segmentStartPending && currentPoints.isNotEmpty()
                    segmentStartPending = false

                    currentPoints.add(
                        GpsPoint(
                            latitude = lat,
                            longitude = lon,
                            altitudeMeters = ptEle,
                            speedMps = ptSpeed?.toFloat(),
                            accuracyMeters = ptAccuracy ?: 5.0f,
                            timestampEpochMs = pointTimestampMs,
                            isPaused = false,
                            isGap = startsNewSegment
                        )
                    )
                    totalPointCount++
                }
                "trkseg" -> inTrkSeg = false
                "trk" -> {
                    inTrk = false
                    if (currentPoints.isNotEmpty()) {
                        val normalized = normalizeByTime(currentPoints)
                        if (normalized.size < currentPoints.size) {
                            addWarning("Track '$currentTrackName': dropped ${currentPoints.size - normalized.size} point(s) with duplicate timestamps.")
                        }
                        tracks.add(
                            ParsedTrack(
                                name = currentTrackName,
                                points = normalized,
                                hasTimestamps = trackHasTimestamps,
                                hasElevation = trackHasElevation
                            )
                        )
                    }
                }
            }
        }
    }
}
