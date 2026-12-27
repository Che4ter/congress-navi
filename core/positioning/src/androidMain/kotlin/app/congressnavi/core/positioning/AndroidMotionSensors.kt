package app.congressnavi.core.positioning

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sqrt

/** The real sensors. Reports on the main thread. */
public class AndroidMotionSensors(private val context: Context) : MotionSensors {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val field = GeomagneticField(VENUE_LATITUDE.toFloat(), VENUE_LONGITUDE.toFloat(), VENUE_ALTITUDE, System.currentTimeMillis())
    private var listener: SensorEventListener? = null

    override fun now(): Long = SystemClock.elapsedRealtime()

    override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
        stop()
        val events = Events(onMeasurement)
        listener = events
        register(events, Sensor.TYPE_GAME_ROTATION_VECTOR, SensorManager.SENSOR_DELAY_UI)
        register(events, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR, SensorManager.SENSOR_DELAY_UI)
        register(events, Sensor.TYPE_MAGNETIC_FIELD, SensorManager.SENSOR_DELAY_UI)
        register(events, Sensor.TYPE_PRESSURE, SensorManager.SENSOR_DELAY_NORMAL)
        val allowed = context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        return allowed && register(events, Sensor.TYPE_STEP_DETECTOR, SensorManager.SENSOR_DELAY_FASTEST)
    }

    override fun stop() {
        listener?.let(manager::unregisterListener)
        listener = null
    }

    private fun register(events: SensorEventListener, type: Int, delay: Int): Boolean {
        val sensor = manager.getDefaultSensor(type) ?: return false
        return manager.registerListener(events, sensor, delay)
    }

    private inner class Events(private val report: (Measurement) -> Unit) : SensorEventListener {
        private val magnetic = FloatArray(3)

        /** How the phone is held, with a north that the gyroscope made up. */
        private var held: FloatArray? = null
        private var compassAt = Long.MIN_VALUE / 2

        override fun onSensorChanged(event: SensorEvent) {
            val at = timeOf(event)
            when (event.sensor.type) {
                Sensor.TYPE_STEP_DETECTOR -> report(Measurement.Step(at))
                Sensor.TYPE_PRESSURE -> report(Measurement.Pressure(at, event.values[0].toDouble()))
                Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                    val rotation = rotation(event)
                    held = rotation
                    report(Measurement.Turn(at, attitude(rotation)))
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    event.values.copyInto(magnetic, endIndex = 3)
                    if (at - compassAt > COMPASS_MISSING_MILLIS) ownRotation()?.let { report(compass(it, event, at, error = null)) }
                }
                Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                    compassAt = at
                    // The fifth value is optional, and -1 stands for unknown.
                    val error = event.values.getOrNull(4)?.takeIf { it > 0 }?.let { it * 180 / PI }
                    report(compass(rotation(event), event, at, error))
                }
            }
        }

        /** Android does not demand a ready-made compass, so without one the magnetic field turns [held] to the north. */
        private fun ownRotation(): FloatArray? {
            val held = held ?: return null
            // The last row of the matrix points up, as gravity does for Android in a phone that lies still.
            val gravity = FloatArray(3) { held[6 + it] * SensorManager.GRAVITY_EARTH }
            return FloatArray(9).takeIf { SensorManager.getRotationMatrix(it, null, gravity, magnetic) }
        }

        private fun compass(rotation: FloatArray, event: SensorEvent, at: Long, error: Double?): Measurement.Compass {
            val (x, y, z) = magnetic
            val strength = sqrt((x * x + y * y + z * z).toDouble())
            val down = -(rotation[6] * x + rotation[7] * y + rotation[8] * z)
            val dip = if (strength > 0) asin((down / strength).coerceIn(-1.0, 1.0)) * 180 / PI else 0.0
            return Measurement.Compass(
                at = at,
                degrees = attitude(rotation).pointing + field.declination,
                field = strength,
                expectedField = field.fieldStrength / NANOTESLA_PER_MICROTESLA,
                dipError = dip - field.inclination,
                error = error,
                isCalibrated = event.accuracy != SensorManager.SENSOR_STATUS_UNRELIABLE,
            )
        }

        private fun rotation(event: SensorEvent) = FloatArray(9).also { SensorManager.getRotationMatrixFromVector(it, event.values) }

        private fun attitude(rotation: FloatArray) = Attitude(rotation, displays.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0)

        /** The time of a measurement is on the same clock as [now]. A few phones get that wrong. */
        private fun timeOf(event: SensorEvent): Long {
            val now = now()
            return (event.timestamp / NANOS_PER_MILLI).takeIf { it in now - LATEST_MILLIS..now } ?: now
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    private companion object {
        /** The congress center in Hamburg. */
        const val VENUE_ALTITUDE = 15f
        const val NANOTESLA_PER_MICROTESLA = 1000.0
        const val NANOS_PER_MILLI = 1_000_000L

        /** After this time without the ready-made compass the app works it out itself. */
        const val COMPASS_MISSING_MILLIS = 1_000L

        /** Steps may come two seconds late. */
        const val LATEST_MILLIS = 5_000L
    }
}
