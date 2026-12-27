package app.congressnavi.core.model

import app.congressnavi.core.model.House.point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouterTest {
    @Test
    fun routeTo_openFloor_isStraight() {
        val route = assertNotNull(House.route(point(2.0, 10.0), point(17.0, 10.0)))
        assertEquals(2, route.points.size)
        assertEquals(15.0, route.metres, 0.6)
        assertEquals(15.0 / 1.5, route.seconds(1.5), 0.5)
    }

    @Test
    fun routeTo_wallBetween_goesThroughGap() {
        val route = assertNotNull(House.route(point(15.0, 5.0), point(25.0, 5.0)))
        assertTrue(route.points.any { it.y > 16 })
        assertTrue(route.points.zipWithNext().all { (a, b) -> House.grid.isClear(a, b) })
    }

    /** An assembly in the middle of the hall, five metres to each side. */
    private val hallWithTables = WalkGrid(80, 80, left = 0.0, top = 40.0, cellSize = 0.5,
        walkable = mapOf(Level.Ground to BooleanArray(80 * 80) { true }),
        crowded = mapOf(Level.Ground to listOf(floatArrayOf(10f, 10f, 30f, 10f, 30f, 30f, 10f, 30f, 10f, 10f))),
    )

    @Test
    fun routeTo_tablesInBetween_goesAround() {
        val route = assertNotNull(assertNotNull(Router(hallWithTables, emptyList()).reach(point(5.0, 16.0))).routeTo(point(35.0, 16.0)))
        val ways = route.points.zipWithNext().flatMap { (a, b) -> List(20) { a.x + (b.x - a.x) * it / 20 to a.y + (b.y - a.y) * it / 20 } }
        assertTrue(ways.none { (x, y) -> x in 10.6..29.4 && y in 10.6..29.4 }, "${route.points}")
    }

    @Test
    fun routeTo_targetBetweenTables_goesThereStraight() {
        val route = assertNotNull(assertNotNull(Router(hallWithTables, emptyList()).reach(point(5.0, 20.0))).routeTo(point(18.0, 20.0)))
        assertEquals(13.0, route.metres, 1.0)
        assertEquals(2, route.points.size)
    }

    /** A thin wall across the grid only blocks cells that touch at their corners. */
    @Test
    fun routeTo_thinDiagonalWall_isNotCrossed() {
        val grid = WalkGrid(40, 40, left = 0.0, top = 20.0, cellSize = 0.5, walkable = mapOf(
            Level.Ground to BooleanArray(40 * 40) { it % 40 != it / 40 || it % 40 == 35 },
        ))
        val below = point(3.0, 10.0)
        val above = point(10.0, 17.0)
        assertFalse(grid.isClear(below, above))
        assertFalse(grid.isClear(above, below))
        val route = assertNotNull(assertNotNull(Router(grid, emptyList()).reach(below)).routeTo(above))
        assertTrue(route.points.any { it.planDistanceTo(point(17.75, 2.25)) < 2 }, "${route.points}")
    }

    /** The gap in the wall at x = 20 only leads to the right. */
    @Test
    fun routeTo_oneWay_neverGoesBackThroughIt() {
        val stairs = FloorLink(LinkKind.Stairs, point(10.0, 15.0), point(10.0, 5.0, Level.First), 10.0)
        val router = Router(House.grid, House.links + stairs, listOf(OneWay(point(20.0, 20.0), point(20.0, 14.0))))
        val left = point(15.0, 5.0)
        val right = point(25.0, 5.0)
        val there = assertNotNull(assertNotNull(router.reach(left)).routeTo(right))
        assertTrue(there.steps.none { it is RouteStep.Change })
        val back = assertNotNull(assertNotNull(router.reach(right)).routeTo(left))
        assertEquals(2, back.steps.count { it is RouteStep.Change })
    }

    @Test
    fun routeTo_upperFloor_usesEscalatorOnlyUpwards() {
        val up = assertNotNull(House.route(point(5.0, 2.0), point(5.0, 18.0, Level.First)))
        assertEquals(LinkKind.Escalator, up.steps.filterIsInstance<RouteStep.Change>().single().kind)
        val down = assertNotNull(House.route(point(5.0, 18.0, Level.First), point(5.0, 2.0)))
        assertEquals(LinkKind.Stairs, down.steps.filterIsInstance<RouteStep.Change>().single().kind)
    }

    @Test
    fun routeTo_stepFree_usesElevator() {
        val route = assertNotNull(House.route(point(5.0, 2.0), point(5.0, 18.0, Level.First), stepFree = true))
        val change = route.steps.filterIsInstance<RouteStep.Change>().single()
        assertEquals(LinkKind.Elevator, change.kind)
        assertEquals(Level.Ground to Level.First, change.from to change.to)
        assertTrue(route.seconds(1.0) > route.metres + 39)
    }

    /** A flight of steps across the room, with a ramp at its upper end. */
    private val stage = Router(
        WalkGrid(80, 40, left = 0.0, top = 20.0, cellSize = 0.5, walkable = mapOf(Level.Ground to BooleanArray(80 * 40) { true }), steps = mapOf(
            Level.Ground to List(5) { floatArrayOf(20f + it * 0.4f, 0f, 20f + it * 0.4f, 16f) },
        )),
        emptyList(),
    )

    @Test
    fun routeTo_stepFree_goesAroundStepsOnTheSameFloor() {
        val route = assertNotNull(assertNotNull(stage.reach(point(10.0, 3.0), stepFree = true)).routeTo(point(30.0, 3.0)))
        assertTrue(route.points.any { it.y > 16 }, "${route.points}")
        assertFalse(route.steps.filterIsInstance<RouteStep.Walk>().any { it.hasSteps })
    }

    @Test
    fun routeTo_stepsOnTheSameFloor_areMentioned() {
        val route = assertNotNull(assertNotNull(stage.reach(point(10.0, 3.0))).routeTo(point(30.0, 3.0)))
        assertTrue(route.steps.filterIsInstance<RouteStep.Walk>().single().hasSteps)
        val before = assertNotNull(assertNotNull(stage.reach(point(10.0, 3.0))).routeTo(point(15.0, 3.0)))
        assertFalse(before.steps.filterIsInstance<RouteStep.Walk>().single().hasSteps)
    }

    @Test
    fun withStairs_wallOnTheWay_letsStepsThrough() {
        val from = point(15.0, 5.0)
        val to = point(25.0, 5.0)
        assertFalse(House.grid.isClear(from, to))
        val grid = House.grid.withStairs(listOf(FloorLink(LinkKind.Stairs, from, to.copy(level = Level.First), 10.0)))
        assertTrue(grid.isClear(from, to))
        assertTrue(grid.isClear(from.copy(level = Level.First), to.copy(level = Level.First)))
        assertFalse(grid.isClear(point(15.0, 12.0), point(25.0, 12.0)))
    }

    @Test
    fun routeTo_enclosedTarget_endsOutsideNextToIt() {
        val distance = assertNotNull(House.route(point(5.0, 5.0), point(33.0, 7.0))).points.last().planDistanceTo(point(33.0, 7.0))
        assertTrue(distance in 2.0..5.0, "$distance m")
    }

    @Test
    fun routeTo_sameSpot_isOneEmptyWalk() {
        val step = assertNotNull(House.route(point(5.0, 5.0), point(5.0, 5.0))).steps.single()
        assertIs<RouteStep.Walk>(step)
        assertEquals(0.0, step.metres)
    }

    @Test
    fun metresTo_isCloseToTheRoute() {
        val reach = assertNotNull(House.router.reach(point(2.0, 10.0)))
        assertEquals(15.0, assertNotNull(reach.metresTo(point(17.0, 10.0))), 1.5)
    }

    @Test
    fun reach_nextToAClosedPocket_startsOutside() {
        // The box between 31 and 35 has no door, but the way out of it is close.
        val route = assertNotNull(House.route(point(33.0, 5.5), point(25.0, 5.0)))
        assertEquals(25.0, route.points.last().x, 0.5)
        assertTrue(assertNotNull(House.router.nearestStart(point(33.0, 5.5))).y < 4)
    }
}
