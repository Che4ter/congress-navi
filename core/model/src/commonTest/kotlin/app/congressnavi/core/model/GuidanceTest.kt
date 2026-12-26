package app.congressnavi.core.model

import app.congressnavi.core.model.House.point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GuidanceTest {
    @Test
    fun turnHint_smallAngle_isAhead() = assertEquals(TurnHint.Ahead, TurnHint.of(heading = 350.0, bearing = 24.0))

    @Test
    fun turnHint_largerAngle_namesTheSide() {
        assertEquals(TurnHint.Right, TurnHint.of(heading = 350.0, bearing = 26.0))
        assertEquals(TurnHint.Left, TurnHint.of(heading = 26.0, bearing = 350.0))
    }

    @Test
    fun turnHint_behind_isAround() = assertEquals(TurnHint.Around, TurnHint.of(heading = 0.0, bearing = 140.0))

    private val route = assertNotNull(House.route(point(1.0, 3.0), point(18.0, 3.0)))
    private val tracker = RouteTracker(route, 0)
    private val start = tracker.update(point(1.0, 3.0), 3.0, 0)

    @Test
    fun landmark_barAhead_beatsAssembly() {
        val places = listOf(place("Assembly", PlaceKind.Assembly, 17.0, 3.0), place("Bar", PlaceKind.Bar, 18.0, 5.0), place("Bar behind", PlaceKind.Bar, 1.0, 19.0))
        assertEquals("Bar", landmarkAhead(tracker, start, places, null)?.name?.de)
    }

    @Test
    fun landmark_currentStillAhead_isKept() {
        val current = place("Assembly", PlaceKind.Assembly, 17.0, 3.0)
        assertEquals(current, landmarkAhead(tracker, start, listOf(place("Bar", PlaceKind.Bar, 18.0, 5.0)), current))
    }

    @Test
    fun landmark_shortlyBeforeTheEnd_isGone() {
        val progress = tracker.update(point(9.0, 3.0), 3.0, 5_000)
        assertNull(landmarkAhead(tracker, progress, listOf(place("Bar", PlaceKind.Bar, 18.0, 5.0)), null))
    }

    @Test
    fun walkingSpeed_standing_changesNothing() {
        val speed = WalkingSpeed(1.0)
        speed.add(metres = 1.0, seconds = 30.0)
        assertEquals(1.0, speed.value)
        repeat(100) { speed.add(metres = 14.0, seconds = 10.0) }
        assertEquals(1.4, speed.value, 0.01)
    }

    @Test
    fun quickCategories_unknownAndRepeatedKeys_areReplaced() = assertEquals(
        listOf(PlaceCategory.Shop, PlaceCategory.Wc, PlaceCategory.Food, PlaceCategory.Bar),
        PlaceCategory.quickFrom(listOf("shop", "shop", "party")),
    )
}
