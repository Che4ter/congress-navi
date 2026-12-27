package app.congressnavi

import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorManager
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.model.turnDegrees
import app.congressnavi.core.positioning.AndroidMotionSensors
import app.congressnavi.core.positioning.Measurement
import java.time.Duration
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.SensorBuilder
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class AndroidMotionSensorsTest {
    private val context = ApplicationProvider.getApplicationContext<TestApplication>()
    private val manager = shadowOf(context.getSystemService(SensorManager::class.java))
    private val compass = mutableListOf<Measurement.Compass>()

    private fun start(vararg types: Int): Map<Int, Sensor> {
        val sensors = types.associateWith { SensorBuilder.newBuilder().setType(it).build() }
        sensors.values.forEach(manager::addSensor)
        AndroidMotionSensors(context).start { if (it is Measurement.Compass) compass += it }
        return sensors
    }

    private fun send(sensor: Sensor?, vararg values: Float) {
        val event: SensorEvent = SensorEventBuilder.newBuilder(checkNotNull(sensor), values).build()
        event.accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
        manager.sendSensorEventToListeners(event)
    }

    /** The turn of a phone that lies flat, clockwise seen from above. */
    private fun flat(degrees: Double) = (-degrees * PI / 360).let { floatArrayOf(0f, 0f, sin(it).toFloat(), cos(it).toFloat()) }

    /** The field of Hamburg in a phone that lies flat with its upper edge [degrees] clockwise from magnetic north. */
    private fun fieldAt(degrees: Double) = (degrees * PI / 180).let { floatArrayOf((-18 * sin(it)).toFloat(), (18 * cos(it)).toFloat(), -46f) }

    /** A Pixel 10 Pro never reported the ready-made compass, and then nobody knew where the visitor looks. */
    @Test
    fun compass_onlyMagnetometer_pointsTheSameWay() {
        val sensors = start(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_MAGNETIC_FIELD)
        for (north in listOf(0.0, 90.0, 200.0)) {
            compass.clear()
            // The gyroscope begins anywhere, here 70 degrees off.
            send(sensors[Sensor.TYPE_GAME_ROTATION_VECTOR], *flat(north + 70))
            send(sensors[Sensor.TYPE_MAGNETIC_FIELD], *fieldAt(north))
            val measured = compass.single()
            // True north is up to five degrees beside magnetic north in Hamburg.
            assertTrue("$north ${measured.degrees}", abs(turnDegrees(north, measured.degrees)) < 5)
            assertEquals(49.4, measured.field, 0.1)
            assertTrue("${measured.dipError}", abs(measured.dipError) < 3)
        }
    }

    @Test
    fun compass_onlyRawField_takesThePhoneItselfOff() {
        val sensors = start(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED)
        send(sensors[Sensor.TYPE_GAME_ROTATION_VECTOR], *flat(70.0))
        val (x, y, z) = fieldAt(90.0)
        send(sensors[Sensor.TYPE_MAGNETIC_FIELD_UNCALIBRATED], x + 30, y - 20, z + 100, 30f, -20f, 100f)
        assertTrue(abs(turnDegrees(90.0, compass.single().degrees)) < 5)
    }

    @Test
    fun compass_onlyJoinedRotation_isNoneBecauseNobodyKnowsNorth() {
        val sensors = start(Sensor.TYPE_ROTATION_VECTOR)
        send(sensors[Sensor.TYPE_ROTATION_VECTOR], *flat(90.0))
        assertEquals(0, compass.size)
    }

    /** As on a Pixel 10 Pro that needed a restart. Phones without a compass get no such advice. */
    @Test
    fun isCompassSilent_onlyForPhonesWithACompassThatSaysNothing() {
        val phone = shadowOf(context.packageManager)
        fun isSilent(hasCompass: Boolean, speaks: Boolean): Boolean {
            phone.setSystemFeature(PackageManager.FEATURE_SENSOR_COMPASS, hasCompass)
            val field = SensorBuilder.newBuilder().setType(Sensor.TYPE_MAGNETIC_FIELD).build()
            manager.addSensor(field)
            val sensors = AndroidMotionSensors(context)
            sensors.start {}
            assertFalse(sensors.isCompassSilent)
            if (speaks) send(field, *fieldAt(90.0))
            ShadowSystemClock.advanceBy(Duration.ofSeconds(6))
            return sensors.isCompassSilent.also { sensors.stop() }
        }
        assertTrue(isSilent(hasCompass = true, speaks = false))
        assertFalse(isSilent(hasCompass = true, speaks = true))
        assertFalse(isSilent(hasCompass = false, speaks = false))
    }

    /** Only this tells from a log whether a phone lacks a sensor or keeps quiet. */
    @Test
    fun parts_oneSensorOfTwoReports_tellsWhich() {
        val field = SensorBuilder.newBuilder().setType(Sensor.TYPE_MAGNETIC_FIELD).build()
        val turn = SensorBuilder.newBuilder().setType(Sensor.TYPE_GAME_ROTATION_VECTOR).build()
        manager.addSensor(field)
        manager.addSensor(turn)
        val all = AndroidMotionSensors(context)
        all.start {}
        send(turn, *flat(0.0))
        val parts = all.parts.associate { it.kind to (it.isRunning to it.reports) }
        assertEquals(true to 1, parts["turn"])
        assertEquals(true to 0, parts["field"])
        assertEquals(false to 0, parts["compass"])
    }

    @Test
    fun compass_readyMade_countsAlone() {
        val sensors = start(Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR, Sensor.TYPE_MAGNETIC_FIELD)
        send(sensors[Sensor.TYPE_GAME_ROTATION_VECTOR], *flat(0.0))
        send(sensors[Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR], *flat(90.0))
        send(sensors[Sensor.TYPE_MAGNETIC_FIELD], *fieldAt(90.0))
        assertEquals(1, compass.size)
    }
}
