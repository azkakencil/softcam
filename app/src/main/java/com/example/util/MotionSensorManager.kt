package com.example.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.atan2

data class MotionTelemetry(
  val horizonRollDeg: Float = 0f,
  val smoothOffsetX: Float = 0f,
  val smoothOffsetY: Float = 0f,
  val panoYawProgress: Float = 0f,
  val hasGyro: Boolean = true,
)

@Singleton
class MotionSensorManager @Inject constructor(
  @ApplicationContext context: Context,
) : SensorEventListener {

  private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
  private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

  private val _telemetry = MutableStateFlow(MotionTelemetry(hasGyro = gyroscope != null))
  val telemetry: StateFlow<MotionTelemetry> = _telemetry.asStateFlow()

  private var filteredRoll = 0f
  private var lowPassOffsetX = 0f
  private var lowPassOffsetY = 0f
  private var yawAccumRad = 0f
  private var lastGyroTimeNs = 0L
  private var trackingPano = false

  fun start() {
    accelerometer?.let {
      sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
    }
    gyroscope?.let {
      sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
    }
  }

  fun stop() {
    sensorManager.unregisterListener(this)
    lastGyroTimeNs = 0L
  }

  fun resetPanoTracking(active: Boolean) {
    trackingPano = active
    yawAccumRad = 0f
    _telemetry.value = _telemetry.value.copy(panoYawProgress = 0f)
  }

  override fun onSensorChanged(event: SensorEvent) {
    when (event.sensor.type) {
      Sensor.TYPE_ACCELEROMETER -> {
        val ax = event.values[0]
        val ay = event.values[1]
        // Compute roll relative to upright portrait orientation
        val rawDeg = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
        filteredRoll = filteredRoll * 0.82f + rawDeg * 0.18f
        _telemetry.value = _telemetry.value.copy(horizonRollDeg = filteredRoll)
      }

      Sensor.TYPE_GYROSCOPE -> {
        val gx = event.values[0] // pitch rate rad/s
        val gy = event.values[1] // yaw rate rad/s
        val dt = if (lastGyroTimeNs == 0L) 0f else (event.timestamp - lastGyroTimeNs) / 1_000_000_000f
        lastGyroTimeNs = event.timestamp

        // Software low-pass counter-drift offset for Smooth Frame preview stabilization
        val targetX = (-gy * 12f).coerceIn(-18f, 18f)
        val targetY = (gx * 12f).coerceIn(-18f, 18f)
        lowPassOffsetX = lowPassOffsetX * 0.78f + targetX * 0.22f
        lowPassOffsetY = lowPassOffsetY * 0.78f + targetY * 0.22f

        var panoProgress = _telemetry.value.panoYawProgress
        if (trackingPano && dt in 0f..0.2f) {
          yawAccumRad += kotlin.math.abs(gy) * dt
          // ~90 degrees sweep completes panorama
          panoProgress = (yawAccumRad / (Math.PI.toFloat() * 0.5f)).coerceIn(0f, 1f)
        }

        _telemetry.value = _telemetry.value.copy(
          smoothOffsetX = lowPassOffsetX,
          smoothOffsetY = lowPassOffsetY,
          panoYawProgress = panoProgress,
        )
      }
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
