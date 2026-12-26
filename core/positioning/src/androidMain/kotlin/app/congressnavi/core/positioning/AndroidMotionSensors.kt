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
import kotlin.math.sqrt

/** The real sensors. Reports on the main thread. */
public class AndroidMotionSensors(private val context: Context) : MotionSensors {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val field = GeomagneticField(VENUE_LATITUDE, VENUE_LONGITUDE, VENUE_ALTITUDE, System.currentTimeMillis())
    private var listener: SensorEventListener? = null

    override fun now(): Long = SystemClock.elapsedRealtime()

    override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
        stop()
        val events = Events(onMeasurement)
        listener = events
        val steady = register(events, Sensor.TYPE_GAME_ROTATION_VECTOR, SensorManager.SENSOR_DELAY_UI)
        val magnetic = register(events, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR, SensorManager.SENSOR_DELAY_UI)
        if (steady && magnetic) register(events, Sensor.TYPE_MAGNETIC_FIELD, SensorManager.SENSOR_DELAY_UI)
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
        private val rotation = FloatArray(9)
        private var strength = 0.0

        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_STEP_DETECTOR -> report(Measurement.Step)
                Sensor.TYPE_PRESSURE -> report(Measurement.Pressure(event.values[0].toDouble()))
                Sensor.TYPE_GAME_ROTATION_VECTOR -> report(Measurement.Turn(direction(event)))
                Sensor.TYPE_MAGNETIC_FIELD -> strength = event.values.let { (x, y, z) -> sqrt((x * x + y * y + z * z).toDouble()) }
                Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> report(
                    Measurement.Compass(
                        degrees = direction(event) + field.declination,
                        field = strength,
                        expectedField = field.fieldStrength / NANOTESLA_PER_MICROTESLA,
                    ),
                )
            }
        }

        private fun direction(event: SensorEvent): Double {
            SensorManager.getRotationMatrixFromVector(rotation, event.values)
            return pointingDirection(rotation, displays.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: 0)
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    private companion object {
        /** The congress center in Hamburg. */
        const val VENUE_LATITUDE = 53.562f
        const val VENUE_LONGITUDE = 9.986f
        const val VENUE_ALTITUDE = 15f
        const val NANOTESLA_PER_MICROTESLA = 1000.0
    }
}
