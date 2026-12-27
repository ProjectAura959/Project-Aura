package com.example.data

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import com.example.model.CompassSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class CompassSensorManager(private val context: Context) : SensorEventListener {
    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val displayManager =
        context.getSystemService(DisplayManager::class.java)

    private val rotationSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gravitySensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val accelSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val _snapshot = MutableStateFlow(
        CompassSnapshot(
            hasMagnetometer = rotationSensor != null || magSensor != null,
            hasHorizonSensor = gravitySensor != null || accelSensor != null
        )
    )
    val snapshot: StateFlow<CompassSnapshot> = _snapshot.asStateFlow()

    private val accelReading = FloatArray(3)
    private val magReading = FloatArray(3)
    private val gravityLowPass = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false
    private var hasGravity = false
    private var hasCompassOrient = false

    private val rotMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    private var smoothAzimuthDeg = 0f
    private var smoothPitchDeg = 0f
    private var smoothRollDeg = 0f
    private var compassInitialized = false

    // Screen-aligned horizon tilt derived from gravity/accelerometer + DisplayManager rotation
    private var rawHorizonRollDeg = 0f
    private var rawHorizonPitchDeg = 0f
    private var horizonRollZeroDeg = 0f
    private var horizonPitchZeroDeg = 0f
    private var smoothHorizonRollDeg = 0f
    private var smoothHorizonPitchDeg = 0f
    private var horizonInitialized = false
    private var lastDisplayRotation = -1

    private var lastEmitMs = 0L
    private var isStarted = false

    fun start() {
        val sm = sensorManager ?: return
        if (isStarted) return

        val hasAnyTilt = gravitySensor != null || accelSensor != null
        val hasAnyCompass = rotationSensor != null || (accelSensor != null && magSensor != null)

        if (!hasAnyTilt && !hasAnyCompass) {
            _snapshot.value = CompassSnapshot(
                hasSensorData = false,
                hasHorizonSensor = false,
                hasMagnetometer = false
            )
            return
        }

        if (rotationSensor != null) {
            sm.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (gravitySensor != null) {
            sm.registerListener(this, gravitySensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (accelSensor != null) {
            sm.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (rotationSensor == null && accelSensor != null && magSensor != null) {
            if (gravitySensor != null) {
                sm.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            sm.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        isStarted = true
    }

    fun stop() {
        if (!isStarted) return
        sensorManager?.unregisterListener(this)
        isStarted = false
    }

    /**
     * Calibrates both the vehicle mount horizon zero-level (pitch & roll)
     * and resets the compass/orientation smoothing filter to immediately adapt to physical movement.
     */
    fun calibrateSensors() {
        if (horizonInitialized) {
            horizonRollZeroDeg = rawHorizonRollDeg
            horizonPitchZeroDeg = rawHorizonPitchDeg
            smoothHorizonRollDeg = 0f
            smoothHorizonPitchDeg = 0f
        }
        compassInitialized = false
        emitSnapshot(force = true)
    }

    /** Backward-compatible alias for calibrateSensors */
    fun calibrateHorizon() = calibrateSensors()

    override fun onSensorChanged(event: SensorEvent) {
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        if (lastDisplayRotation != -1 && lastDisplayRotation != rotation) {
            // Re-baseline horizon gently when screen orientation changes between portrait/landscape
            horizonInitialized = false
        }
        lastDisplayRotation = rotation

        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                gravityLowPass[0] = event.values[0]
                gravityLowPass[1] = event.values[1]
                gravityLowPass[2] = event.values[2]
                hasGravity = true
                updateHorizonFromGravity(gravityLowPass, rotation)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, accelReading, 0, 3)
                hasAccel = true
                if (gravitySensor == null) {
                    val gAlpha = 0.14f
                    if (!hasGravity) {
                        gravityLowPass[0] = event.values[0]
                        gravityLowPass[1] = event.values[1]
                        gravityLowPass[2] = event.values[2]
                        hasGravity = true
                    } else {
                        gravityLowPass[0] += (event.values[0] - gravityLowPass[0]) * gAlpha
                        gravityLowPass[1] += (event.values[1] - gravityLowPass[1]) * gAlpha
                        gravityLowPass[2] += (event.values[2] - gravityLowPass[2]) * gAlpha
                    }
                    updateHorizonFromGravity(gravityLowPass, rotation)
                }
                if (rotationSensor == null && hasMag &&
                    SensorManager.getRotationMatrix(rotMatrix, null, accelReading, magReading)
                ) {
                    updateCompassOrientation(rotation)
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magReading, 0, 3)
                hasMag = true
                if (rotationSensor == null && hasAccel &&
                    SensorManager.getRotationMatrix(rotMatrix, null, accelReading, magReading)
                ) {
                    updateCompassOrientation(rotation)
                }
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                updateCompassOrientation(rotation)
            }
        }

        emitSnapshot(force = false)
    }

    private fun updateHorizonFromGravity(g: FloatArray, rotation: Int) {
        // Remap device gravity vector (m/s^2) into current screen coordinates (+X right, +Y up)
        val sx: Float
        val sy: Float
        val sz = g[2]
        when (rotation) {
            Surface.ROTATION_90 -> {
                sx = -g[1]
                sy = g[0]
            }
            Surface.ROTATION_180 -> {
                sx = -g[0]
                sy = -g[1]
            }
            Surface.ROTATION_270 -> {
                sx = g[1]
                sy = -g[0]
            }
            else -> {
                sx = g[0]
                sy = g[1]
            }
        }

        val planarMag = hypot(sx.toDouble(), sy.toDouble()).toFloat()
        // Weight down roll when phone is lying almost flat on a seat/console to prevent spin noise
        val uprightWeight = ((planarMag - 1.5f) / 4.5f).coerceIn(0f, 1f)

        val computedRoll = (atan2(sx.toDouble(), sy.toDouble()) * 180.0 / PI).toFloat() * uprightWeight
        val computedPitch = (atan2(sz.toDouble(), planarMag.coerceAtLeast(0.5f).toDouble()) * 180.0 / PI).toFloat()

        rawHorizonRollDeg = computedRoll
        rawHorizonPitchDeg = computedPitch

        if (!horizonInitialized) {
            // Auto-zero the phone mount pitch & gentle roll angle on start/rotation so the horizon starts level
            horizonPitchZeroDeg = computedPitch
            horizonRollZeroDeg = if (abs(computedRoll) < 12f) computedRoll else 0f
            smoothHorizonRollDeg = 0f
            smoothHorizonPitchDeg = 0f
            horizonInitialized = true
            return
        }

        var deltaRoll = computedRoll - horizonRollZeroDeg
        if (deltaRoll > 180f) deltaRoll -= 360f
        if (deltaRoll < -180f) deltaRoll += 360f
        val deltaPitch = computedPitch - horizonPitchZeroDeg

        val alpha = 0.14f
        smoothHorizonRollDeg += (deltaRoll.coerceIn(-35f, 35f) - smoothHorizonRollDeg) * alpha
        smoothHorizonPitchDeg += (deltaPitch.coerceIn(-30f, 30f) - smoothHorizonPitchDeg) * alpha
    }

    private fun updateCompassOrientation(rotation: Int) {
        val (axisX, axisY) = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remappedMatrix)
        SensorManager.getOrientation(remappedMatrix, orientationAngles)

        val rawAzimuth = (((orientationAngles[0] * 180.0 / PI) + 360.0) % 360.0).toFloat()
        val rawPitch = (orientationAngles[1] * 180.0 / PI).toFloat()
        val rawRoll = (orientationAngles[2] * 180.0 / PI).toFloat()

        if (!compassInitialized) {
            smoothAzimuthDeg = rawAzimuth
            smoothPitchDeg = rawPitch
            smoothRollDeg = rawRoll
            compassInitialized = true
        } else {
            val alpha = 0.16f
            var diff = rawAzimuth - smoothAzimuthDeg
            if (diff > 180f) diff -= 360f
            if (diff < -180f) diff += 360f
            if (abs(diff) < 180f) {
                smoothAzimuthDeg = (smoothAzimuthDeg + diff * alpha + 360f) % 360f
            }
            smoothPitchDeg += (rawPitch - smoothPitchDeg) * alpha
            smoothRollDeg += (rawRoll - smoothRollDeg) * alpha
        }
        hasCompassOrient = true
    }

    private fun emitSnapshot(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastEmitMs < 24L) return
        val prev = _snapshot.value
        val changed = force ||
            !prev.hasHorizonSensor && horizonInitialized ||
            !prev.hasSensorData && hasCompassOrient ||
            abs(prev.horizonRollDeg - smoothHorizonRollDeg) >= 0.08f ||
            abs(prev.horizonPitchDeg - smoothHorizonPitchDeg) >= 0.08f ||
            abs(prev.azimuthDeg - smoothAzimuthDeg) >= 0.25f ||
            abs(prev.pitchDeg - smoothPitchDeg) >= 0.20f ||
            abs(prev.rollDeg - smoothRollDeg) >= 0.20f

        if (!changed) return
        lastEmitMs = now
        _snapshot.value = CompassSnapshot(
            azimuthDeg = smoothAzimuthDeg,
            pitchDeg = smoothPitchDeg,
            rollDeg = smoothRollDeg,
            horizonRollDeg = smoothHorizonRollDeg,
            horizonPitchDeg = smoothHorizonPitchDeg,
            hasSensorData = hasCompassOrient,
            hasHorizonSensor = hasGravity || gravitySensor != null || accelSensor != null,
            hasMagnetometer = rotationSensor != null || magSensor != null
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
