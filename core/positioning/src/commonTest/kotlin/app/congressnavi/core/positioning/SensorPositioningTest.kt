package app.congressnavi.core.positioning

import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.model.planBearingOf
import app.congressnavi.core.model.turnDegrees
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SensorPositioningTest {
    private class FakeSensors : MotionSensors {
        var time = 0L
        var report: ((Measurement) -> Unit)? = null
        var countsSteps = true

        override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
            report = onMeasurement
            return countsSteps
        }

        override fun stop() {
            report = null
        }

        override fun now() = time
    }

    private val sensors = FakeSensors()
    private val positioning = SensorPositioning(sensors)
    private val grid = WalkGrid(200, 200, 0.0, 100.0, 0.5, Level.entries.associateWith { BooleanArray(200 * 200) { true } })
    private val start = Position(MapPoint(20.0, 50.0, Level.Ground), 3.0)

    private fun report(measurement: Measurement) = checkNotNull(sensors.report)(measurement)

    private fun compass(degrees: Double, field: Double = 49.0) = Measurement.Compass(degrees, field, 49.0)

    @Test
    fun heading_trueNorth_isTurnedToThePlan() {
        positioning.start(grid)
        report(Measurement.Turn(70.0))
        report(compass(0.0))
        report(Measurement.Turn(72.0))
        assertEquals(planBearingOf(2.0), assertNotNull(positioning.heading.value), 0.01)
    }

    @Test
    fun heading_disturbedField_isIgnored() {
        positioning.start(grid)
        report(Measurement.Turn(0.0))
        report(compass(10.0))
        repeat(50) { report(compass(200.0, field = 90.0)) }
        report(Measurement.Turn(5.0))
        assertEquals(planBearingOf(15.0), assertNotNull(positioning.heading.value), 0.01)
    }

    @Test
    fun heading_disturbedForAMinute_becomesUnknown() {
        positioning.start(grid)
        report(Measurement.Turn(0.0))
        report(compass(10.0))
        sensors.time = 61_000
        report(compass(10.0, field = 90.0))
        report(Measurement.Turn(1.5))
        assertNull(positioning.heading.value)
    }

    @Test
    fun heading_noisyCompass_staysSteady() {
        positioning.start(grid)
        report(Measurement.Turn(0.0))
        repeat(60) { report(compass(if (it % 2 == 0) 10.0 else -10.0)) }
        report(Measurement.Turn(3.0))
        assertTrue(kotlin.math.abs(turnDegrees(planBearingOf(3.0), assertNotNull(positioning.heading.value))) < 5)
    }

    @Test
    fun steps_withHeading_moveThePosition() {
        positioning.start(grid)
        positioning.setPosition(start)
        report(Measurement.Turn(0.0))
        // The top of the plan points to 36.92 degrees, so this looks to the right on the plan.
        report(compass(36.92 + 90))
        report(Measurement.Turn(1.5))
        repeat(10) { report(Measurement.Step) }
        val position = assertNotNull(positioning.position.value)
        assertEquals(27.0, position.point.x, 1.5)
        assertEquals(50.0, position.point.y, 1.5)
    }

    @Test
    fun steps_withoutHeading_onlyGrowTheCircle() {
        positioning.start(grid)
        positioning.setPosition(start)
        repeat(20) { report(Measurement.Step) }
        val position = assertNotNull(positioning.position.value)
        assertTrue(position.accuracy > 12, "$position")
        assertTrue(position.point.planDistanceTo(start.point) < 5)
    }

    @Test
    fun position_afterLongPause_isVague() {
        positioning.start(grid)
        positioning.setPosition(start)
        positioning.stop()
        sensors.time += 20_000
        positioning.start(grid)
        assertEquals(3.0, assertNotNull(positioning.position.value).accuracy, 0.8)
        positioning.stop()
        sensors.time += 300_000
        positioning.start(grid)
        assertEquals(60.0, assertNotNull(positioning.position.value).accuracy)
    }

    @Test
    fun pressure_escalatorUp_changesTheFloor() {
        positioning.start(grid)
        positioning.setPosition(start)
        for (second in 0..60) {
            sensors.time = second * 1000L
            val metres = ((second - 15) * 0.35).coerceIn(0.0, 7.0)
            report(Measurement.Pressure(1013.25 * (1 - metres / 44330).pow(5.255)))
        }
        assertEquals(Level.First, assertNotNull(positioning.position.value).point.level)
    }

    @Test
    fun countsSteps_withoutPermission_isFalse() {
        sensors.countsSteps = false
        positioning.start(grid)
        assertFalse(positioning.countsSteps.value)
        sensors.countsSteps = true
        positioning.start(grid)
        assertTrue(positioning.countsSteps.value)
    }

    /** The matrix of a phone whose screen looks up, turned clockwise by [heading] and then tilted up by [tilt]. */
    private fun matrix(heading: Double, tilt: Double): FloatArray {
        val h = heading * PI / 180
        val t = tilt * PI / 180
        val right = doubleArrayOf(cos(h), -sin(h), 0.0)
        val up = doubleArrayOf(sin(h) * cos(t), cos(h) * cos(t), sin(t))
        val out = doubleArrayOf(-sin(h) * sin(t), -cos(h) * sin(t), cos(t))
        return FloatArray(9) { i -> listOf(right, up, out)[i % 3][i / 3].toFloat() }
    }

    @Test
    fun pointingDirection_anyTilt_isTheSame() {
        for (tilt in listOf(0.0, 30.0, 60.0, 90.0)) {
            for (heading in listOf(0.0, 77.0, 180.0, 300.0)) {
                assertEquals(0.0, turnDegrees(heading, pointingDirection(matrix(heading, tilt), 0)), 0.01, "$heading, tilt $tilt")
            }
        }
    }

    @Test
    fun pointingDirection_landscape_usesTheUpperEdgeOfTheScreen() {
        // The phone lies flat with its natural top to the west, so the right edge is up on the screen and points north.
        assertEquals(0.0, turnDegrees(0.0, pointingDirection(matrix(270.0, 0.0), 1)), 0.01)
        assertEquals(0.0, turnDegrees(0.0, pointingDirection(matrix(90.0, 0.0), 3)), 0.01)
    }
}
