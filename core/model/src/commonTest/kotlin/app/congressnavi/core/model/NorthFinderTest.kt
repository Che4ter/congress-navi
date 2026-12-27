package app.congressnavi.core.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NorthFinderTest {
    private val finder = NorthFinder()

    private fun walk(turned: Double, steps: Int) = repeat(steps) { finder.step(turned, 0.7) }

    private fun arrive(x: Double, y: Double) = finder.arrive(Position(MapPoint(x, y, Level.Ground), 15.0))

    @Test
    fun arrive_farFromTheStart_knowsNorth() {
        arrive(100.0, 100.0)
        walk(20.0, 80)
        assertNull(finder.north)
        arrive(156.0, 100.0)
        assertTrue(abs(turnDegrees(70.0, assertNotNull(finder.north))) < 1)
    }

    /** A position from Wi-Fi is some metres off, so a short way may point anywhere. */
    @Test
    fun arrive_closeToTheStart_doesNotTell() {
        arrive(100.0, 100.0)
        walk(20.0, 30)
        arrive(121.0, 100.0)
        assertNull(finder.north)
    }

    @Test
    fun arrive_whereTheStepsDidNotLead_doesNotTell() {
        arrive(100.0, 100.0)
        walk(20.0, 20)
        arrive(170.0, 100.0)
        assertNull(finder.north)
    }

    @Test
    fun arrive_positionsThatContradictEachOther_doNotTell() {
        arrive(100.0, 100.0)
        walk(0.0, 80)
        arrive(156.0, 100.0)
        walk(0.0, 80)
        arrive(156.0, 44.0)
        assertNull(finder.north)
    }
}
