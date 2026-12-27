package app.congressnavi.feature.map

import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.data.Reachability
import app.congressnavi.core.data.Settings
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakePlaceRepository
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import app.congressnavi.core.testing.TestBuilding
import app.congressnavi.core.testing.TestBuilding.point
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {
    private val main = StandardTestDispatcher()
    private val positioning = FakePositioning()
    private var now = Instant.parse("2026-12-27T13:37:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val bar = placeNamed("DDoS Bar")
    private val stage = placeNamed("Stage")
    private val corner = placeNamed("Soldering corner")

    private fun placeNamed(name: String): Place = TestBuilding.places.first { it.name.de == name }

    private fun TestScope.viewModel(
        data: FakeDataContainer = FakeDataContainer(),
        saved: SavedStateHandle = SavedStateHandle(),
    ) = MapViewModel(data, positioning, clock, saved, main).also { runCurrent() }

    private val MapViewModel.content get() = uiState.value as MapUiState.Content
    private val MapViewModel.destination get() = content.sheet as Sheet.Destination
    private val MapViewModel.navigation get() = content.sheet as Sheet.Navigation

    private fun TestScope.standAt(at: MapPoint, accuracy: Double = 3.0) {
        positioning.position.value = Position(at, accuracy)
        runCurrent()
    }

    private fun TestScope.navigateTo(place: Place, from: MapPoint = point(105.0, 402.0)): MapViewModel {
        standAt(from)
        return viewModel().apply {
            choose(place)
            runCurrent()
            start()
            runCurrent()
        }
    }

    @Test
    fun place_withoutPosition_asksForStart() = runTest(main) {
        val viewModel = viewModel()
        viewModel.choose(bar)
        runCurrent()
        assertEquals(Way.NeedsStart, viewModel.destination.way)

        viewModel.correctPosition()
        assertTrue(checkNotNull(viewModel.content.search).forPosition)
        viewModel.choose(corner)
        runCurrent()

        assertEquals(bar, viewModel.destination.place)
        assertTrue(viewModel.destination.way is Way.Found)
        assertEquals(Level.Ground, positioning.position.value?.point?.level)
    }

    @Test
    fun place_withPosition_showsTimeAndArrival() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.choose(stage)
        runCurrent()

        val way = viewModel.destination.way as Way.Found
        assertTrue(way.summary.route.steps.any { it is RouteStep.Change })
        assertTrue(way.seconds > 30)
        assertEquals(now + way.seconds.seconds, way.arrival)
        assertFalse(way.isOutdated)
        assertEquals(listOf(stage.id), (viewModel.content.settings.recent))
    }

    @Test
    fun category_nearest_skipsClosedPlace() = runTest(main) {
        standAt(point(105.0, 414.0))
        val viewModel = viewModel()
        viewModel.openCategory(PlaceCategory.entries.first { PlaceKind.Wc in it.kinds })
        runCurrent()
        // Place 2 is closer but closed, and place 4 is kept for those who need it.
        assertEquals("WC east", viewModel.destination.place.name.de)
    }

    @Test
    fun category_withoutPosition_goesOnAfterTheAnswer() = runTest(main) {
        val viewModel = viewModel()
        viewModel.openCategory(PlaceCategory.entries.first { PlaceKind.Wc in it.kinds })
        assertTrue(checkNotNull(viewModel.content.search).forPosition)
        viewModel.choose(corner)
        runCurrent()
        assertNotNull(viewModel.destination.category)
        assertTrue(viewModel.destination.way is Way.Found)
    }

    @Test
    fun start_closedAnswer_offersTheNextOne() = runTest(main) {
        standAt(point(105.0, 414.0))
        val another = TestBuilding.place(11, "WC north", PlaceKind.Wc, 157.0, 403.0)
        val data = FakeDataContainer(places = FakePlaceRepository(TestBuilding.places + another))
        data.reachability.answers[3] = Reachability.Closed
        val viewModel = viewModel(data)
        viewModel.openCategory(PlaceCategory.entries.first { PlaceKind.Wc in it.kinds })
        runCurrent()
        viewModel.start()
        runCurrent()

        assertEquals(another, viewModel.destination.place)
        assertEquals(Event.Kind.ClosedNextOne, viewModel.content.event?.kind)
        assertEquals(listOf(3), data.reachability.asked)
    }

    @Test
    fun start_closedPlace_saysNoWay() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = FakeDataContainer()
        data.reachability.answers[bar.id] = Reachability.Closed
        val viewModel = viewModel(data)
        viewModel.choose(bar)
        runCurrent()
        viewModel.start()
        runCurrent()
        assertEquals(Way.None(withoutStairs = false), viewModel.destination.way)
    }

    @Test
    fun start_offline_navigatesAndSaysItIsNotChecked() = runTest(main) {
        val viewModel = navigateTo(bar)
        assertEquals(bar, viewModel.navigation.destination.place)
        assertEquals(Event.Kind.NotChecked, viewModel.content.event?.kind)
    }

    @Test
    fun start_facingAway_saysTurnAround() = runTest(main) {
        positioning.heading.value = 270.0
        val viewModel = navigateTo(corner)
        assertEquals(Turn.Around, viewModel.navigation.on.turn)

        positioning.heading.value = 80.0
        runCurrent()
        assertNull(viewModel.navigation.on.turn)
        assertEquals(Event.Kind.Aligned, viewModel.content.event?.kind)
    }

    @Test
    fun arrival_isClockTime() = runTest(main) {
        val viewModel = navigateTo(stage)
        val on = viewModel.navigation.on
        assertEquals(now + on.secondsLeft.seconds, on.arrival)

        // A few seconds of delay do not change the time on the screen.
        now += 20.seconds
        standAt(point(105.5, 402.0))
        assertEquals(on.arrival, viewModel.navigation.on.arrival)
        now += 2.minutes
        standAt(point(106.0, 402.0))
        assertTrue(viewModel.navigation.on.arrival > on.arrival + 1.minutes)
    }

    @Test
    fun change_confirmed_movesToNextFloor() = runTest(main) {
        val viewModel = navigateTo(stage)
        val route = viewModel.navigation.route.route
        val change = route.steps.first { it is RouteStep.Change } as RouteStep.Change
        standAt(route.points[change.first])
        assertTrue(route.steps[viewModel.navigation.on.step] is RouteStep.Change)

        viewModel.confirmStep()
        runCurrent()

        assertEquals(Level.First, positioning.position.value?.point?.level)
        assertEquals(Level.First, viewModel.content.level)
        assertTrue(route.steps[viewModel.navigation.on.step] is RouteStep.Walk)
    }

    @Test
    fun change_seenByTheSensor_movesToItsEnd() = runTest(main) {
        val viewModel = navigateTo(stage)
        val route = viewModel.navigation.route.route
        val change = route.steps.first { it is RouteStep.Change } as RouteStep.Change
        standAt(route.points[change.first])
        val start = route.points[change.first]
        standAt(MapPoint(start.x, start.y, Level.First))

        assertEquals(route.points[change.last], positioning.position.value?.point)
        assertTrue(route.steps[viewModel.navigation.on.step] is RouteStep.Walk)
        assertEquals(Level.First, viewModel.content.level)
    }

    @Test
    fun noStepSensor_showsNext() = runTest(main) {
        positioning.countsSteps.value = false
        val viewModel = navigateTo(stage)
        assertTrue(viewModel.navigation.on.byHand)
        repeat(viewModel.navigation.route.route.steps.size) {
            viewModel.confirmStep()
            runCurrent()
        }
        assertEquals(Sheet.Arrived(stage), viewModel.content.sheet)
    }

    @Test
    fun navigation_leavesTheWay_reroutes() = runTest(main) {
        val viewModel = navigateTo(corner, from = point(105.0, 406.0))
        val before = viewModel.navigation.route
        repeat(12) {
            now += 1.seconds
            standAt(point(104.0, 425.0 + it))
        }
        assertEquals(Event.Kind.Rerouted, viewModel.content.event?.kind)
        assertTrue(viewModel.navigation.route != before)
        assertEquals(corner, viewModel.navigation.destination.place)
    }

    @Test
    fun navigation_reachesTheTarget_endsWithArrived() = runTest(main) {
        val viewModel = navigateTo(corner)
        now += 60.seconds
        standAt(corner.point)
        assertEquals(Sheet.Arrived(corner), viewModel.content.sheet)
        viewModel.close()
        assertEquals(Sheet.Home, viewModel.content.sheet)
    }

    @Test
    fun wrongPosition_onTheWay_keepsTheTarget() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.correctPosition()
        val pick = viewModel.content.sheet as Sheet.PickPosition
        assertTrue(pick.nearby.isNotEmpty())
        assertTrue(pick.nearby.none { it.kind == PlaceKind.Building })

        viewModel.standAt(corner)
        runCurrent()
        assertEquals(stage, viewModel.destination.place)
    }

    @Test
    fun stepFree_toggle_avoidsStairsAndIsKept() = runTest(main) {
        standAt(point(148.0, 404.0))
        val data = FakeDataContainer()
        val viewModel = viewModel(data)
        viewModel.choose(stage)
        runCurrent()
        viewModel.toggleStepFree()
        runCurrent()
        val route = (viewModel.destination.way as Way.Found).summary.route
        assertTrue(route.steps.filterIsInstance<RouteStep.Change>().all { it.kind == LinkKind.Elevator })
        assertTrue(data.settings.current.stepFree)
    }

    @Test
    fun link_knownPlace_opensCardWithoutStarting() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.openLink("https://40c3.c3nav.de/l/ddos-bar/")
        runCurrent()
        assertEquals(bar, viewModel.destination.place)
        assertTrue(viewModel.destination.way is Way.Found)
    }

    @Test
    fun link_unknownPlace_opensSearch() = runTest(main) {
        val viewModel = viewModel()
        viewModel.openLink("https://40c3.c3nav.de/l/no-such-place/")
        runCurrent()
        assertEquals("no such place", viewModel.content.search?.query)
        assertEquals(Event.Kind.UnknownPlace, viewModel.content.event?.kind)
    }

    @Test
    fun link_coordinates_showsSpotWithoutAskingC3nav() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = FakeDataContainer()
        val viewModel = viewModel(data)
        viewModel.openLink("https://40c3.c3nav.de/l/c:0:147.0:430.0/")
        runCurrent()
        assertEquals("Bei DDoS Bar", viewModel.destination.place.name.de)
        viewModel.start()
        runCurrent()
        assertTrue(viewModel.content.sheet is Sheet.Navigation)
        assertTrue(data.reachability.asked.isEmpty())
        assertTrue(data.settings.current.recent.isEmpty())
    }

    @Test
    fun link_onTheWay_asksBeforeChanging() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.openLink("https://40c3.c3nav.de/l/ddos-bar/")
        runCurrent()
        assertEquals(bar, viewModel.content.otherTarget?.place)
        assertEquals(stage, viewModel.navigation.destination.place)

        viewModel.changeTarget(accept = true)
        runCurrent()
        assertNull(viewModel.content.otherTarget)
        assertEquals(bar, viewModel.destination.place)
    }

    @Test
    fun savedState_restoresPlaceAndPosition() = runTest(main) {
        val saved = SavedStateHandle()
        standAt(point(105.0, 402.0))
        viewModel(saved = saved).choose(bar)
        runCurrent()

        positioning.position.value = null
        val restored = viewModel(saved = saved)
        assertEquals(bar, restored.destination.place)
        val position = checkNotNull(positioning.position.value)
        assertEquals(105.0, position.point.x, 0.01)
        assertTrue(position.accuracy > 3)
    }

    @Test
    fun times_areThereForOpenPlacesOnly() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        runCurrent()
        assertTrue(bar.id in viewModel.content.seconds)
        assertFalse(2 in viewModel.content.seconds)
        viewModel.openSearch()
        viewModel.search("wc")
        assertEquals(3, viewModel.content.search?.results?.size)
    }

    @Test
    fun sensors_runOnlyWhileVisible() = runTest(main) {
        val viewModel = viewModel()
        assertFalse(positioning.running)
        viewModel.onVisible()
        assertTrue(positioning.running)
        viewModel.onHidden()
        assertFalse(positioning.running)
    }

    @Test
    fun favorites_areShownInTheirOrder() = runTest(main) {
        val viewModel = viewModel(FakeDataContainer(settings = FakeSettingsRepository(Settings(favorites = listOf(6, 5)))))
        assertEquals(listOf(stage, bar), viewModel.content.favorites)
        viewModel.toggleFavorite(stage)
        runCurrent()
        assertEquals(listOf(bar), viewModel.content.favorites)
    }
}
