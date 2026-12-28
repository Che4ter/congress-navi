package app.congressnavi.core.data

import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceIndex
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Rings
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.Router
import app.congressnavi.core.model.Zone
import app.congressnavi.core.model.nearestOf
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable

/** Checks the real map and the real places that ship with the app. */
class MapPackTest {
    private val loader = MapPackLoader()
    private val pack = loader.pack
    private val places = parsePlaces(readResource("$RESOURCES/locations-de.json"), readResource("$RESOURCES/locations-en.json"), loader.levels)
    private val router = Router(pack.grid, pack.links, pack.oneWays)
    private val start = places.first { it.id == 1674 }.point
    private val vocHelpdesk = 2897

    @Test
    fun pack_allFloors_haveWallsAndGrid() {
        assertEquals(Level.entries.toSet(), pack.floors.keys)
        for ((level, floor) in pack.floors) {
            assertTrue(floor.zones.getValue(Zone.Wall).isNotEmpty(), "$level")
            assertTrue(floor.zones.getValue(Zone.Inside).all { ring -> ring.size >= 6 && ring.size % 2 == 0 }, "$level")
        }
        assertTrue(pack.floors.getValue(Level.Ground).obstacles.sumOf { it.rings.size } > 2_000)
    }

    /** c3nav shows the dark ground floor through the gaps of the upper floors. Once all of it became a wall. */
    @Test
    fun walls_everyFloor_areOnlyLines() {
        for ((level, floor) in pack.floors) {
            val share = areaOf(floor.zones.getValue(Zone.Wall)) / areaOf(floor.zones.getValue(Zone.Inside))
            assertTrue(share in 0.001..0.1, "$level: $share")
        }
    }

    /** The gaps between rows of chairs once became hundreds of closed areas, see rows.py. */
    @Test
    fun closed_hallsWithChairs_haveNoSpotsBetweenTheRows() {
        val closed = pack.floors.getValue(Level.Ground).zones.getValue(Zone.Closed)
        assertTrue(closed.size < 100, "${closed.size}")
        // The seats of «distribute».
        assertTrue(closed.none { ring -> ring[0] in 452f..500f && ring[1] in 200f..230f })
    }

    /** Holes turn the other way round, so they count against the area around them. */
    private fun areaOf(rings: Rings) = abs(
        rings.sumOf { ring ->
            ring.indices.step(2).sumOf { i ->
                val next = (i + 2) % ring.size
                (ring[i].toDouble() * ring[next + 1] - ring[next].toDouble() * ring[i + 1]) / 2
            }
        },
    )

    @Test
    fun places_ofTheRealList_haveKinds() {
        val count = places.groupingBy { it.kind }.eachCount()
        assertTrue(places.size > 950, "${places.size}")
        for (kind in PlaceKind.entries) assertTrue(count.getOrDefault(kind, 0) > 0, "$kind in $count")
        assertTrue(count.getValue(PlaceKind.Assembly) > 500)
        assertEquals(5, count.getValue(PlaceKind.Stage))
    }

    @Test
    fun search_bar_listsRealBarsFirst() {
        val found = PlaceIndex(places).search("bar") { it.point.planDistanceTo(start) }.take(6)
        assertTrue(found.all { it.kind == PlaceKind.Bar }, "${found.map { it.name.de }}")
    }

    @Test
    fun search_hall_listsTheHallFirst() {
        for (hall in listOf("A1", "b2", "Halle A1", "hall b2")) {
            val first = PlaceIndex(places).search(hall) { null }.first()
            assertEquals(PlaceKind.Building, first.kind, "$hall: ${first.name.de}")
        }
    }

    @Test
    fun route_everyOpenPlace_isReachable() {
        val reach = assertNotNull(router.reach(start))
        val lost = places.filter { it.id !in pack.closedPlaces && reach.routeTo(it.point) == null }
        assertTrue(lost.size <= 10, "${lost.map { it.name.de }}")
    }

    /** Rooms behind narrow doors. A way that ends on the wrong side of the wall is several metres off. */
    @Test
    fun route_roomsBehindNarrowDoors_endsInside() {
        val reach = assertNotNull(router.reach(start))
        for (slug in listOf("presseclub", "press", "south-of-a2", "605", "287", "access", "inspect")) {
            val place = places.first { it.slug == slug }
            val end = assertNotNull(reach.routeTo(place.point), slug).points.last()
            assertTrue(end.planDistanceTo(place.point) < 1.5, "$slug: ${end.planDistanceTo(place.point)}")
        }
    }

    @Test
    fun start_nextToAnyPlace_isNeverInAPocket() {
        val reach = assertNotNull(router.reach(start))
        val stuck = places.filter { place ->
            val from = router.nearestStart(place.point) ?: return@filter false
            val end = reach.routeTo(from)?.points?.last()
            end == null || end.planDistanceTo(from) > 0.1
        }
        // An elevator lobby without a known link and an assembly behind a wall. The app says there that it knows no way.
        assertTrue(stuck.size <= 2, "${stuck.map { it.name.de }}")
    }

    /** At the middle entrance the short way touches the glass stairs. */
    /** c3nav draws this staircase, but only knows the elevators as a way out of the third floor. */
    @Test
    fun route_thirdFloorToTheEntrance_takesTheStairsDownButNotUp() {
        val upstairs = MapPoint(214.0, 335.0, Level.Third)
        val entrance = MapPoint(215.0, 300.0, Level.Ground)
        fun kinds(from: MapPoint, to: MapPoint, stepFree: Boolean = false) =
            checkNotNull(router.reach(from, stepFree)?.routeTo(to)).steps.filterIsInstance<RouteStep.Change>().map { it.kind }
        assertEquals(listOf(LinkKind.Stairs), kinds(upstairs, entrance))
        assertTrue(LinkKind.Elevator in kinds(entrance, upstairs))
        assertTrue(kinds(upstairs, entrance, stepFree = true).all { it == LinkKind.Elevator })
    }

    @Test
    fun places_thatFillAHall_areTheStagesAndTheLounge() {
        val expected = setOf("access", "distribute", "fork", "inspect", "modify", "c3lounge")
        assertEquals(expected, places.filter { it.fillsHall }.map { it.slug }.toSet())
    }

    /** Somebody rode down there. c3nav draws the escalator, but does not lead over it. */
    @Test
    fun route_downInHallB1_takesTheEscalator() {
        val reach = assertNotNull(router.reach(MapPoint(345.0, 306.0, Level.First)))
        val change = assertNotNull(reach.routeTo(MapPoint(362.0, 294.0, Level.Ground))).steps.filterIsInstance<RouteStep.Change>().single()
        assertEquals(LinkKind.Escalator, change.kind)
    }

    /** Somebody rode up there and down here on the second day. c3nav only leads over the stairs next to them. */
    @Test
    fun route_upInHallB2AndDownInHallA4_takesTheEscalators() {
        val up = assertNotNull(router.reach(MapPoint(451.0, 299.0, Level.Ground))?.routeTo(MapPoint(423.0, 304.0, Level.First)))
        val down = assertNotNull(router.reach(MapPoint(226.0, 341.0, Level.First))?.routeTo(MapPoint(200.0, 364.0, Level.Ground)))
        for (way in listOf(up, down)) {
            assertEquals(LinkKind.Escalator, way.steps.filterIsInstance<RouteStep.Change>().single().kind)
            assertTrue(way.metres < 60, "${way.metres}")
        }
    }

    /** The rooms above Hall B3 opened on the first day. c3nav only knows the elevator there. */
    @Test
    fun route_quietRoomAboveHallB3_takesTheElevator() {
        val room = places.first { it.slug == "quietcube" }.point
        val way = checkNotNull(router.reach(MapPoint(540.0, 315.0, Level.Ground), stepFree = true)?.routeTo(room))
        assertEquals(listOf(LinkKind.Elevator), way.steps.filterIsInstance<RouteStep.Change>().map { it.kind })
        assertTrue(way.metres in 60.0..110.0, "${way.metres}")
    }

    @Test
    fun route_stepFree_neverCrossesDrawnSteps() {
        val normal = assertNotNull(router.reach(start))
        val stepFree = assertNotNull(router.reach(start, stepFree = true))
        val open = places.filter { it.id !in pack.closedPlaces }
        val withSteps = open.filter { place -> stepFree.routeTo(place.point)?.steps.orEmpty().any { it is RouteStep.Walk && it.hasSteps } }
        assertEquals(emptyList(), withSteps.map { it.name.de })
        val lost = open.filter { normal.routeTo(it.point) != null && stepFree.routeTo(it.point) == null }
        // Three of them are the rooms up the stairs in hall B7.
        assertTrue(lost.size <= 7, "${lost.map { it.name.de }}")
        val mentioned = open.count { place -> normal.routeTo(place.point)?.steps.orEmpty().any { it is RouteStep.Walk && it.hasSteps } }
        assertTrue(mentioned in 1..60, "$mentioned")
    }

    @Test
    fun nearest_closedPlace_isSkipped() {
        val reach = assertNotNull(router.reach(start))
        val nearest = assertNotNull(nearestOf(PlaceCategory.Wc, places, pack.closedPlaces, stepFree = false, reach = reach))
        assertTrue(nearest.id !in pack.closedPlaces)
        assertEquals(PlaceKind.Wc, nearest.kind)
        assertTrue(assertNotNull(reach.metresTo(nearest.point)) < 200)
    }

    /** The escalators at the entrance run both ways. Once those down were missing, and the way back went around by 80 metres. */
    @Test
    fun route_stagesToTheEntrance_isAsShortAsTheWayThere() {
        // One staircase only leads down, so from the third floor the way back is shorter.
        val router = Router(pack.grid, pack.links.filterNot { it.kind == LinkKind.Stairs && it.isOneWay }, pack.oneWays)
        val there = assertNotNull(router.reach(start))
        for (slug in listOf("access", "fork", "inspect", "modify", "sendezentrum-stage", "jugendhackt-stage")) {
            val stage = places.first { it.slug == slug }.point
            val back = assertNotNull(assertNotNull(router.reach(stage)).metresTo(start), slug)
            assertEquals(assertNotNull(there.metresTo(stage), slug), back, 20.0, slug)
        }
    }

    /** The doors between Hall B7 and the yard only let people out, so the way in goes around the building. */
    @Test
    fun route_hallB7_entersThroughTheFoyerAndLeavesThroughTheYard() {
        val outside = MapPoint(452.0, 278.0, Level.Ground)
        for (slug in listOf("distribute", "fork")) {
            val stage = places.first { it.slug == slug }.point
            val into = assertNotNull(assertNotNull(router.reach(outside)).routeTo(stage), slug)
            val out = assertNotNull(assertNotNull(router.reach(stage)).routeTo(outside), slug)
            assertTrue(into.points.any { it.x < 400 && it.y < 230 }, "$slug: ${into.points}")
            assertTrue(out.points.none { it.x < 400 }, "$slug: ${out.points}")
            assertTrue(into.points.zipWithNext().none { (a, b) -> pack.oneWays.any { it.blocks(a, b) } }, slug)
        }
    }

    /** Since the second day c3nav only leads into Hall B7 through the glass hallway, and out through the yard. */
    @Test
    fun route_glassHallwayToHallB7_onlyLeadsIn() {
        val outside = MapPoint(352.3, 275.1, Level.Ground)
        val hallway = MapPoint(365.5, 250.5, Level.Ground)
        val hall = MapPoint(401.0, 193.7, Level.Ground)
        fun metres(from: MapPoint, to: MapPoint) = assertNotNull(router.reach(from)?.metresTo(to), "$from to $to")
        assertEquals(98.0, metres(outside, hall), 10.0)
        for ((from, to) in listOf(hall to outside, hallway to outside, hall to hallway)) assertTrue(metres(from, to) > 180, "$from to $to")
    }

    @Serializable
    private class C3navRoute(val to: Int, val from: List<Double>, val target: List<Double>, val metres: Double)

    /** c3nav draws the stairs and both doors, but does not route there. */
    @Test
    fun route_vocHelpdesk_leadsUpTheStairsInHallB7() {
        val helpdesk = places.first { it.id == vocHelpdesk }.point
        val way = assertNotNull(assertNotNull(router.reach(start)).routeTo(helpdesk))
        val up = way.steps.filterIsInstance<RouteStep.Change>().last()
        assertEquals(Triple(LinkKind.Stairs, Level.Ground, Level.Mezzanine), Triple(up.kind, up.from, up.to), "${way.steps}")
        assertTrue(way.points.last().planDistanceTo(helpdesk) < 1, "${way.points.last()}")
        assertNotNull(assertNotNull(router.reach(helpdesk)).routeTo(start))
        assertNull(assertNotNull(router.reach(start, stepFree = true)).routeTo(helpdesk))
        assertTrue(pack.openPlaces.containsAll(places.filter { it.point.level == Level.Mezzanine && it.point.planDistanceTo(helpdesk) < 15 }.map { it.id }))
    }

    @Test
    fun route_comparedWithC3nav_medianWithinTwentyPercent() {
        val routes = c3navJson.decodeFromString<List<C3navRoute>>(readResource("c3nav-routes.json"))
        val ratios = routes.mapNotNull { known ->
            router.reach(known.from.toPoint())?.routeTo(known.target.toPoint())?.let { it.metres / known.metres }
        }.sorted()
        assertTrue(ratios.size >= routes.size - 1, "${ratios.size} of ${routes.size}")
        assertTrue(ratios[ratios.size / 2] in 0.8..1.2, "median ${ratios[ratios.size / 2]}")
    }

    private fun List<Double>.toPoint() = MapPoint(this[1], this[2], loader.levels.getValue(this[0].toInt()))

    @Test
    fun parse_unknownGroupAndMissingPoint_keepsRest() {
        val json = """[
            {"locationtype":"surprise","id":7,"title":"New","subtitle":"","point":[2,100.5,200],"later":{"a":1}},
            {"locationtype":"area","id":8,"title":"Nowhere"},
            {"locationtype":"area","id":9,"title":"Unknown floor","point":[999,1,2]},
            {"locationtype":"dynamiclocation","id":"p:x","title":"Moving"},
            {"locationtype":"area","id":10,"title":"Odd","subtitle":null,"point":[2,100,200]},
            {"locationtype":"locationgroup","id":4711,"title":"New group","locations":[7]}
        ]"""
        val place = parsePlaces(json, "[]", loader.levels).single()
        assertEquals(7 to PlaceKind.Other, place.id to place.kind)
        assertEquals("New", place.name.en)
    }
}
