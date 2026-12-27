package app.congressnavi.core.model

import app.congressnavi.core.model.House.point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

class GuidanceSessionTest {
    private val start = Instant.parse("2026-12-27T10:00:00Z")

    private fun along(route: Route, metres: Double): MapPoint {
        var left = metres
        for ((a, b) in route.points.zipWithNext()) {
            val length = a.planDistanceTo(b)
            if (left <= length) return MapPoint(a.x + (b.x - a.x) * left / length, a.y + (b.y - a.y) * left / length, a.level)
            left -= length
        }
        return route.points.last()
    }

    @Test
    fun aligned_onlyWhenFacingTheWay() {
        val route = assertNotNull(House.route(point(2.0, 2.0), point(38.0, 2.0)))
        fun walk(heading: (Double) -> Double) = GuidanceSession(route, emptyList(), WalkingSpeed(1.0), start).let { session ->
            (0..14).map { session.update(Position(along(route, it * 0.7), 3.0), heading(it * 0.7), start + (it * 500).milliseconds) }
        }
        val bearing = assertNotNull(walk { 0.0 }.first().progress.bearing)
        val sideways = walk { bearing + 90 }
        assertNotNull(sideways.first().turn)
        // The hint ends after a few metres, because people look around. That is no «right direction».
        assertNull(sideways.last().turn)
        assertTrue(sideways.none { it.isAligned })
        assertEquals(1, walk { if (it < 2) bearing + 90 else bearing }.count { it.isAligned })
    }

    @Test
    fun speed_steadyWalk_isLearned() {
        val speed = WalkingSpeed(1.0)
        repeat(6) {
            val route = assertNotNull(House.route(point(2.0, 2.0), point(38.0, 2.0)))
            val session = GuidanceSession(route, emptyList(), speed, start)
            for (i in 0..(route.metres / 0.7).toInt()) session.update(Position(along(route, i * 0.7), 3.0), null, start + (i * 500).milliseconds)
        }
        assertEquals(1.4, speed.value, 0.25)
    }

    @Test
    fun speed_stepsConfirmedByHand_staysAsItIs() {
        val speed = WalkingSpeed(1.0)
        repeat(20) {
            val route = assertNotNull(House.route(point(5.0, 2.0), point(5.0, 18.0, Level.First)))
            val session = GuidanceSession(route, emptyList(), speed, start)
            var position = Position(route.points.first(), 4.0)
            // Nobody counts steps, but the compass keeps the session busy. Every 20 seconds somebody taps «next».
            for (i in 0..600) {
                if (i % 200 == 199) position = Position(session.confirmStep(), 4.0)
                session.update(position, i % 360.0, start + (i * 100).milliseconds)
            }
        }
        assertEquals(1.0, speed.value, 0.01)
    }
}
