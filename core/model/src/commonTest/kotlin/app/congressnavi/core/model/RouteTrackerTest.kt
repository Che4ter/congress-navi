package app.congressnavi.core.model

import app.congressnavi.core.model.House.point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RouteTrackerTest {
    private val straight = assertNotNull(House.route(point(2.0, 3.0), point(18.0, 3.0)))

    @Test
    fun update_nearRoute_showsPointOnRoute() {
        val progress = RouteTracker(straight, 0).update(point(8.0, 6.0), accuracy = 4.0, now = 1_000)
        assertEquals(3.0, progress.shown.y, 0.5)
        assertEquals(10.0, progress.metresLeft, 0.7)
        assertEquals(90.0, assertNotNull(progress.bearing), 5.0)
        assertEquals(Decision.Keep, progress.decision)
    }

    @Test
    fun tracker_leavesRoute_reroutesAfterFourSeconds() {
        val tracker = RouteTracker(straight, 0)
        val away = point(8.0, 14.0)
        assertEquals(Decision.Keep, tracker.update(away, 4.0, 20_000).decision)
        assertEquals(Decision.Keep, tracker.update(away, 4.0, 23_900).decision)
        val progress = tracker.update(away, 4.0, 24_000)
        assertEquals(Decision.Reroute, progress.decision)
        assertEquals(away, progress.shown)
    }

    @Test
    fun tracker_noisyPosition_keepsRoute() {
        val tracker = RouteTracker(straight, 0)
        for (second in 20..60) {
            val y = if (second % 3 == 0) 13.0 else 5.0
            assertEquals(Decision.Keep, tracker.update(point(8.0, y), 4.0, second * 1_000L).decision)
        }
    }

    @Test
    fun tracker_walksBack_keepsRoute() {
        val tracker = RouteTracker(straight, 0)
        val left = listOf(6.0, 10.0, 14.0, 10.0, 6.0).mapIndexed { i, x ->
            val progress = tracker.update(point(x, 3.0), 3.0, 20_000L + i * 5_000)
            assertEquals(Decision.Keep, progress.decision)
            progress.metresLeft
        }
        assertEquals(left[0], left[4], 0.5)
    }

    @Test
    fun tracker_poorAccuracy_asksInsteadOfRerouting() {
        val tracker = RouteTracker(straight, 0)
        assertEquals(Decision.Keep, tracker.update(point(8.0, 14.0), 26.0, 60_000).decision)
        assertEquals(Decision.AskPosition, tracker.update(point(8.0, 14.0), 26.0, 64_000).decision)
    }

    @Test
    fun tracker_poorAccuracyOnTheRoute_keepsGuiding() {
        val tracker = RouteTracker(straight, 0)
        for (second in 60..70) assertEquals(Decision.Keep, tracker.update(point(8.0, 4.0), 30.0, second * 1_000L).decision)
        assertEquals(Decision.AskPosition, tracker.update(point(8.0, 4.0), 41.0, 71_000).decision)
    }

    @Test
    fun tracker_secondReroute_waitsTenSeconds() {
        val tracker = RouteTracker(straight, startedAt = 100_000)
        assertEquals(Decision.Keep, tracker.update(point(8.0, 14.0), 3.0, 101_000).decision)
        assertEquals(Decision.Keep, tracker.update(point(8.0, 14.0), 3.0, 109_000).decision)
        assertEquals(Decision.Reroute, tracker.update(point(8.0, 14.0), 3.0, 110_000).decision)
    }

    @Test
    fun tracker_wrongFloor_reroutesAtOnce() =
        assertEquals(Decision.Reroute, RouteTracker(straight, 0).update(point(8.0, 3.0, Level.First), 3.0, 20_000).decision)

    @Test
    fun tracker_atEscalator_waitsForConfirmation() {
        val route = assertNotNull(House.route(point(5.0, 1.0), point(5.0, 18.0, Level.First)))
        val tracker = RouteTracker(route, 0)
        assertTrue(route.steps[tracker.update(point(5.0, 4.0), 3.0, 20_000).step] is RouteStep.Change)
        // Steps on the escalator lead away from the route on the old floor. That is no reason to reroute.
        val riding = tracker.update(point(5.0, 14.0), 5.0, 40_000)
        assertEquals(Decision.Keep, riding.decision)
        val top = tracker.confirmStep()
        assertEquals(Level.First, top.level)
        val after = tracker.update(top, 3.0, 50_000)
        assertEquals(Decision.Keep, after.decision)
        assertTrue(route.steps[after.step] is RouteStep.Walk)
        assertFalse(after.arrived && after.metresLeft > 4)
    }

    @Test
    fun confirmStep_afterChange_showsTheOtherFloor() {
        val route = assertNotNull(House.route(point(2.0, 3.0), point(2.0, 3.0, Level.First)))
        val tracker = RouteTracker(route, 0)
        val change = route.steps.first { it is RouteStep.Change } as RouteStep.Change
        do { val end = tracker.confirmStep() } while (end != route.points[change.last])
        assertEquals(Level.First, tracker.update(route.points[change.last], 4.0, 1_000).shown.level)
    }

    @Test
    fun tracker_floorSeenBySensor_movesOnByItself() {
        val route = assertNotNull(House.route(point(5.0, 1.0), point(15.0, 15.0, Level.First)))
        val tracker = RouteTracker(route, 0)
        tracker.update(point(5.0, 4.0), 3.0, 20_000)
        val progress = tracker.update(point(5.0, 15.0, Level.First), 3.0, 40_000)
        assertEquals(route.steps.lastIndex, progress.step)
        assertEquals(Decision.Keep, progress.decision)
    }

    @Test
    fun tracker_atTarget_hasArrived() {
        val tracker = RouteTracker(straight, 0)
        tracker.update(point(10.0, 3.0), 3.0, 5_000)
        assertTrue(tracker.update(point(17.0, 3.0), 3.0, 20_000).arrived)
    }

    /** Long stairs as in the real building, seen by somebody who counts each stair as a step. */
    /** Some rooms are right behind the elevator, so nobody walks after it. */
    @Test
    fun tracker_targetRightBehindTheElevator_hasArrived() {
        val down = point(5.0, 3.0)
        val up = point(5.0, 3.0, Level.First)
        val route = Route(
            listOf(point(2.0, 3.0), down, up),
            listOf(RouteStep.Walk(0, 1, 3.0), RouteStep.Change(1, 2, 3.0, LinkKind.Elevator, Level.Ground, Level.First)),
        )
        val tracker = RouteTracker(route, 0)
        assertFalse(tracker.update(down, 4.0, 20_000).arrived)
        for (second in 40..50) {
            val progress = tracker.update(up, 4.0, second * 1_000L)
            assertEquals(Decision.Keep, progress.decision)
            assertTrue(progress.arrived)
            assertEquals(0, progress.elevatorsLeft)
        }
        assertEquals(Decision.Reroute, tracker.update(down, 4.0, 60_000).decision)
    }

    private fun onLongStairs(kind: LinkKind = LinkKind.Escalator, to: Level = Level.First): RouteTracker {
        val points = listOf(point(0.0, 0.0), point(5.0, 0.0), point(39.0, 0.0, to), point(45.0, 0.0, to))
        val steps = listOf(
            RouteStep.Walk(0, 1, 5.0),
            RouteStep.Change(1, 2, 34.0, kind, Level.Ground, to),
            RouteStep.Walk(2, 3, 6.0),
        )
        return RouteTracker(Route(points, steps), 0).also { it.update(point(5.0, 0.0), 3.0, 20_000) }
    }

    @Test
    fun tracker_onLongStairs_keepsTheRoute() {
        val tracker = onLongStairs()
        for (second in 1..45) {
            val progress = tracker.update(point(5.0 + second, 1.0), 6.0, 20_000L + second * 1_000)
            assertEquals(Decision.Keep, progress.decision, "after $second s")
            assertEquals(1, progress.step)
        }
    }

    @Test
    fun tracker_leavesTheStairs_reroutes() {
        val tracker = onLongStairs()
        val away = point(5.0, 25.0)
        assertEquals(Decision.Keep, tracker.update(away, 6.0, 30_000).decision)
        assertEquals(Decision.Reroute, tracker.update(away, 6.0, 34_000).decision)
    }

    /** The way said to go on behind the stairs, although the visitor was 30 metres away from them. */
    @Test
    fun tracker_otherStairsBeforeTheOnesOnTheWay_needsANewWay() {
        val points = listOf(point(0.0, 0.0), point(40.0, 0.0), point(55.0, 0.0, Level.First), point(100.0, 0.0, Level.First))
        val steps = listOf(
            RouteStep.Walk(0, 1, 40.0),
            RouteStep.Change(1, 2, 15.0, LinkKind.Stairs, Level.Ground, Level.First),
            RouteStep.Walk(2, 3, 45.0),
        )
        val tracker = RouteTracker(Route(points, steps), 0)
        tracker.update(point(10.0, 0.0), 8.0, 20_000)
        val away = point(10.0, 0.0, Level.First)
        val progress = tracker.update(away, 8.0, 21_000)
        assertEquals(0, progress.step)
        assertEquals(away, progress.shown)
        assertEquals(Decision.Reroute, progress.decision)
    }

    @Test
    fun tracker_alreadyWalkedOnBehindTheStairs_keepsTheRoute() {
        val tracker = onLongStairs()
        val progress = tracker.update(point(44.0, 2.0, Level.First), 5.0, 40_000)
        assertEquals(2, progress.step)
        assertEquals(Decision.Keep, progress.decision)
    }

    @Test
    fun tracker_elevatorStopsInBetween_keepsTheRoute() {
        val tracker = onLongStairs(LinkKind.Elevator, Level.Third)
        assertEquals(Decision.Keep, tracker.update(point(5.0, 0.0, Level.First), 6.0, 40_000).decision)
        assertEquals(1, tracker.update(point(5.0, 0.0, Level.First), 6.0, 50_000).step)
    }

    @Test
    fun tracker_floorChangesInFrontOfTheStairs_movesOn() {
        // Steps are never exact, so the position may still be some metres away when the visitor already is upstairs.
        val route = assertNotNull(House.route(point(18.0, 1.0), point(15.0, 15.0, Level.First)))
        val tracker = RouteTracker(route, 0)
        assertTrue(route.steps[tracker.update(point(16.0, 2.0), 8.0, 20_000).step] is RouteStep.Walk)
        val progress = tracker.update(point(14.0, 3.0, Level.First), 8.0, 40_000)
        assertEquals(route.steps.lastIndex, progress.step)
    }
}
