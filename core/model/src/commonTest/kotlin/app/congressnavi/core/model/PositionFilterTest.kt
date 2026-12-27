package app.congressnavi.core.model

import app.congressnavi.core.model.House.point
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PositionFilterTest {
    private fun filter(x: Double, y: Double) = PositionFilter(House.grid, Position(point(x, y), 3.0), Random(1))

    @Test
    fun filter_steps_moveTheEstimate() {
        val filter = filter(4.0, 10.0)
        repeat(12) { filter.step(bearing = 90.0, metres = 0.7) }
        assertEquals(12.4, filter.estimate.point.x, 1.5)
        assertEquals(10.0, filter.estimate.point.y, 1.5)
    }

    @Test
    fun filter_withoutFix_growsAccuracy() {
        val filter = filter(4.0, 10.0)
        val before = filter.estimate.accuracy
        repeat(12) { filter.step(90.0, 0.7) }
        assertTrue(filter.estimate.accuracy > before)
    }

    @Test
    fun filter_wallAhead_staysInFront() {
        val filter = filter(14.0, 8.0)
        repeat(8) { filter.step(90.0, 0.7) }
        assertTrue(filter.estimate.point.x < 19.8, "${filter.estimate}")
    }

    @Test
    fun filter_nearFix_pullsTheEstimate() {
        val filter = PositionFilter(House.grid, Position(point(10.0, 10.0), 8.0), Random(1))
        filter.fix(Position(point(13.0, 10.0), 2.0))
        assertEquals(13.0, filter.estimate.point.x, 1.5)
        assertTrue(filter.estimate.accuracy < 7)
    }

    @Test
    fun filter_singleFarFix_isIgnoredUntilTheSecond() {
        val filter = filter(4.0, 10.0)
        filter.fix(Position(point(36.0, 15.0), 3.0))
        assertEquals(4.0, filter.estimate.point.x, 1.0)
        filter.fix(Position(point(36.0, 15.0), 3.0))
        assertEquals(36.0, filter.estimate.point.x, 1.0)
    }

    private fun pressure(metres: Double) = 1013.25 * (1 - metres / 44330).pow(5.255)

    @Test
    fun floorDetector_escalator_reportsOneFloorUp() {
        val detector = FloorDetector()
        val heights = List(20) { 0.0 } + List(20) { it * 0.35 } + List(30) { 7.0 }
        val climbed = heights.mapIndexedNotNull { i, metres -> detector.update(pressure(metres), i * 1_000L) }
        assertEquals(1, climbed.size)
        assertEquals(7.0, climbed.single(), 0.8)
    }

    @Test
    fun floorDetector_weatherDrift_staysOnFloor() {
        val detector = FloorDetector()
        // Five hectopascal in three hours, a quick change of the weather.
        for (second in 0..10_800) assertNull(detector.update(1013.0 - 5.0 * second / 10_800, second * 1_000L))
        assertNotNull(detector)
    }

    @Test
    fun floorDetector_rampThenEscalator_reportsOnlyTheEscalator() {
        val detector = FloorDetector()
        val heights = List(10) { 0.0 } + List(40) { minOf(1.6, it * 0.2) } + List(20) { 1.6 + it * 0.35 } + List(30) { 8.6 }
        val climbed = heights.mapIndexedNotNull { i, metres -> detector.update(pressure(metres), i * 1_000L) }
        assertEquals(7.0, climbed.single(), 0.8)
        assertTrue(!detector.isClimbing)
    }
}
