package com.liquidglass.launcher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs

/**
 * Smooth low-pass filtered gyroscope / accelerometer 3D tilt controller
 * for depth parallax across wallpaper, clock, dock, and live glass icons.
 */
class TiltParallaxController(context: Context) : SensorEventListener {

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    var tiltX: Float = 0f
        private set
    var tiltY: Float = 0f
        private set

    private var baseX = 0f
    private var baseY = 0f
    private var calibrated = false
    private val rotMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private var running = false

    fun start() {
        if (running || sensor == null) return
        calibrated = false
        sm?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        running = true
    }

    fun stop() {
        if (!running) return
        sm?.unregisterListener(this)
        running = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val prefs = LiquidGlassApp.instance.prefs
        if (!prefs.tiltParallax || !prefs.liveAnimations) {
            tiltX = 0f; tiltY = 0f
            return
        }
        val rawX: Float
        val rawY: Float
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            rawX = (-event.values[0] / 6.5f).coerceIn(-1f, 1f)
            rawY = ((event.values[1] - 4.5f) / 6.5f).coerceIn(-1f, 1f)
        } else {
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
            SensorManager.getOrientation(rotMatrix, orientation)
            val pitch = orientation[1] // rad
            val roll = orientation[2]  // rad
            if (!calibrated) {
                baseX = roll; baseY = pitch; calibrated = true
            }
            // Gently drift baseline so holding phone at a new angle re-centers naturally
            baseX += (roll - baseX) * 0.008f
            baseY += (pitch - baseY) * 0.008f
            rawX = ((roll - baseX) / 0.35f).coerceIn(-1f, 1f)
            rawY = ((pitch - baseY) / 0.35f).coerceIn(-1f, 1f)
        }
        val alpha = 0.14f
        if (abs(rawX - tiltX) > 0.002f || abs(rawY - tiltY) > 0.002f) {
            tiltX += (rawX - tiltX) * alpha
            tiltY += (rawY - tiltY) * alpha
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
