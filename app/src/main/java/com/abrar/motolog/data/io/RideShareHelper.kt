package com.abrar.motolog.data.io

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.abrar.motolog.data.local.dao.RidePointDao
import com.abrar.motolog.data.local.entity.RideEntity
import com.abrar.motolog.data.local.entity.RidePointEntity
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.model.GpsPoint
import java.io.File
import java.io.FileOutputStream

/**
 * Shared helper for writing a temporary GPX file via [FileProvider] and launching the system share sheet.
 */
object RideShareHelper {
    suspend fun buildAndLaunchGpxShareIntent(
        context: Context,
        ride: RideEntity,
        ridePointDao: RidePointDao?,
        fallbackPointsProvider: suspend () -> List<GpsPoint>,
        useMetricUnits: Boolean = true,
        privacyRadiusMeters: Double = 0.0
    ) {
        val appContext = context.applicationContext
        val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        val exportFile = File(exportDir, "ride_${ride.id}.gpx")

        FileOutputStream(exportFile).use { stream ->
            if (ridePointDao != null) {
                GpxExporter.exportRidesPaged(
                    rides = listOf(ride),
                    pointsProvider = { rideId, offset, limit ->
                        ridePointDao.getPointsForRidePaged(rideId, limit, offset)
                    },
                    outputStream = stream,
                    privacyRadiusMeters = privacyRadiusMeters
                )
            } else {
                val points = fallbackPointsProvider()
                GpxExporter.exportRide(
                    ride = ride,
                    points = points.map { pt ->
                        RidePointEntity(
                            rideId = ride.id,
                            timestamp = pt.timestampEpochMs,
                            latitude = pt.latitude,
                            longitude = pt.longitude,
                            speedMs = pt.speedMps?.toDouble() ?: 0.0,
                            accuracyMeters = pt.accuracyMeters,
                            altitudeMeters = pt.altitudeMeters ?: 0.0,
                            isPaused = pt.isPaused,
                            isGap = pt.isGap
                        )
                    },
                    outputStream = stream,
                    privacyRadiusMeters = privacyRadiusMeters
                )
            }
        }

        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            exportFile
        )

        val rideName = ride.name.ifBlank { "Motorcycle Ride" }
        val distLabel = UnitConverter.formatDistanceWithUnit(ride.distanceMeters, useMetricUnits)
        val maxSpeedLabel = UnitConverter.formatSpeedWithUnit(ride.maxSpeedMs * 3.6, useMetricUnits, decimals = 1)
        val shareSummary = "$rideName • $distLabel • Max $maxSpeedLabel"

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newRawUri("ride_${ride.id}.gpx", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_SUBJECT, rideName)
            putExtra(Intent.EXTRA_TEXT, shareSummary)
        }

        val chooser = Intent.createChooser(shareIntent, "Share GPX Track").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            context.startActivity(chooser)
        }
    }
}

