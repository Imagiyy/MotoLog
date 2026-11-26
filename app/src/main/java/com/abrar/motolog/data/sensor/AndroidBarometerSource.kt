package com.abrar.motolog.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.abrar.motolog.shared.domain.TrackingConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [BarometerSource] using TYPE_PRESSURE sensor.
 */
@Singleton
class AndroidBarometerSource @Inject constructor(
    @ApplicationContext private val context: Context
) : BarometerSource {

    private val sensorManager: SensorManager? by lazy {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    private val pressureSensor by lazy {
        sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)
    }
    private val activeListener = AtomicReference<SensorEventListener?>(null)

    override fun isAvailable(): Boolean = pressureSensor != null

    override fun getAltitudeUpdates(): Flow<Double> = callbackFlow {
        val manager = sensorManager
        val sensor = pressureSensor
        if (manager == null || sensor == null) {
            close()
            return@callbackFlow
        }

        var lastEmitTimeNanos = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.isEmpty()) return
                val now = event.timestamp
                if (lastEmitTimeNanos != 0L && now - lastEmitTimeNanos < TrackingConstants.BAROMETER_SAMPLE_INTERVAL_MS * 1_000_000L) return
                lastEmitTimeNanos = now

                val pressureHpa = event.values[0]
                if (!pressureHpa.isFinite() || pressureHpa <= 0f || pressureHpa > 1200f) return
                val altitude = SensorManager.getAltitude(
                    SensorManager.PRESSURE_STANDARD_ATMOSPHERE,
                    pressureHpa
                ).toDouble()
                if (altitude.isFinite()) {
                    trySend(altitude)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        activeListener.getAndSet(listener)?.let { previous ->
            manager.unregisterListener(previous)
        }
        manager.registerListener(
            listener,
            sensor,
            TrackingConstants.BAROMETER_SAMPLE_INTERVAL_MS.toInt() * 1_000,
            TrackingConstants.BAROMETER_MAX_REPORT_LATENCY_MS.toInt() * 1_000
        )

        awaitClose {
            if (activeListener.compareAndSet(listener, null)) {
                manager.unregisterListener(listener)
            }
        }
    }

    override fun stopListening() {
        val listener = activeListener.getAndSet(null) ?: return
        sensorManager?.unregisterListener(listener)
    }
}
