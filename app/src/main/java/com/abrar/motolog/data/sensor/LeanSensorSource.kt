package com.abrar.motolog.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import javax.inject.Inject
import javax.inject.Singleton

/** One gyroscope reading with the latest gravity ("up") vector. */
class LeanSample(val gyro: FloatArray, val up: FloatArray, val timestampNanos: Long)

/** Gyroscope + gravity sensor readings for the lean angle, about 50 per second. */
@Singleton
class LeanSensorSource @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val sensorManager: SensorManager? by lazy {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    private val gyroscope by lazy { sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) }
    private val gravity by lazy { sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY) }

    fun isAvailable(): Boolean = gyroscope != null && gravity != null

    fun samples(): Flow<LeanSample> {
        val manager = sensorManager ?: return emptyFlow()
        val gyro = gyroscope ?: return emptyFlow()
        val grav = gravity ?: return emptyFlow()
        return callbackFlow {
            var up: FloatArray? = null
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    when (event.sensor.type) {
                        Sensor.TYPE_GRAVITY -> up = event.values.copyOf(3)
                        Sensor.TYPE_GYROSCOPE -> up?.let { trySend(LeanSample(event.values.copyOf(3), it, event.timestamp)) }
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            manager.registerListener(listener, grav, SensorManager.SENSOR_DELAY_GAME)
            manager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
            awaitClose { manager.unregisterListener(listener) }
        }
    }
}

/** The current lean during a ride, for the live screen (null when not measuring). */
@Singleton
class LeanMonitor @Inject constructor() {
    private val _leanDegrees = MutableStateFlow<Float?>(null)
    val leanDegrees: StateFlow<Float?> = _leanDegrees.asStateFlow()

    fun publish(degrees: Float?) {
        _leanDegrees.value = degrees
    }
}
