package app.congressnavi.feature.map

import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.data.ClosedPlaces
import app.congressnavi.core.data.FavoriteSpot
import app.congressnavi.core.data.Located
import app.congressnavi.core.data.Reachability
import app.congressnavi.core.data.Settings
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.TurnHint
import app.congressnavi.core.positioning.WifiScan
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakeLocationRepository
import app.congressnavi.core.testing.FakePlaceRepository
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import app.congressnavi.core.testing.TestBuilding
import app.congressnavi.core.testing.TestBuilding.point
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {
    private val main = StandardTestDispatcher()
    private val positioning = FakePositioning()
    private val venue = FakeVenue()
    private val wifi = FakeWifi()
    private var now = Instant.parse("2026-12-27T13:37:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    init {
        positioning.heading.value = 0.0
    }

    private val bar = placeNamed("DDoS Bar")
    private val stage = placeNamed("Stage")
    private val corner = placeNamed("Soldering corner")

    private fun placeNamed(name: String): Place = TestBuilding.places.first { it.name.de == name }

    private fun TestScope.viewModel(
        data: FakeDataContainer = FakeDataContainer(),
        saved: SavedStateHandle = SavedStateHandle(),
    ) = MapViewModel(data, positioning, venue, wifi, clock, saved, main).also {
        opened += it
        runCurrent()
    }

    private val opened = mutableListOf<MapViewModel>()

    /** An open app looks for the visitor for ever, and [runTest] would wait for that, above all after a failure. */
    private fun runTest(main: TestDispatcher, block: suspend TestScope.() -> Unit) = kotlinx.coroutines.test.runTest(main) {
        try {
            block()
        } finally {
            opened.forEach(MapViewModel::onHidden)
        }
    }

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

    /** Somebody who only tried the app at home does not want to stand in the hall for ever. */
    @Test
    fun forgetPosition_atHome_asksAgainAndStaysForgotten() = runTest(main) {
        standAt(point(105.0, 402.0))
        val saved = SavedStateHandle()
        val viewModel = viewModel(saved = saved)
        viewModel.correctPosition()
        viewModel.forgetPosition()
        runCurrent()

        assertNull(positioning.position.value)
        assertNull(viewModel.content.position)
        assertNull(viewModel.content.nearby)
        assertTrue(viewModel.content.seconds.isEmpty())
        assertEquals(Sheet.Home, viewModel.content.sheet)
        viewModel.onHidden()
        assertNull(viewModel(saved = saved).content.position)
    }

    @Test
    fun forgetPosition_withPlace_goesBackToThePlace() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.choose(bar)
        runCurrent()
        viewModel.correctPosition()
        viewModel.forgetPosition()
        runCurrent()
        assertEquals(bar, viewModel.destination.place)
        assertEquals(Way.NeedsStart, viewModel.destination.way)
    }

    @Test
    fun venue_away_forgetsThePositionAndSaysSo() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.choose(bar)
        runCurrent()
        venue.away = true
        viewModel.onVisible()
        runCurrent()
        assertNull(viewModel.content.position)
        assertTrue(viewModel.content.isAway)
        assertEquals(Event.Kind.Away, viewModel.content.event?.kind)
        assertEquals(Way.NeedsStart, viewModel.destination.way)
    }

    @Test
    fun locate_withoutPosition_asksForItAndSaysThatTheVisitorIsAway() = runTest(main) {
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()
        // Allowed just now.
        venue.away = true
        viewModel.locate()
        runCurrent()
        assertEquals(true, viewModel.content.search?.forPosition)
        assertEquals(Event.Kind.NotHere, viewModel.content.event?.kind)
    }

    @Test
    fun locate_withPositionButAway_forgetsThePosition() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        venue.away = true
        viewModel.locate()
        runCurrent()
        assertNull(viewModel.content.position)
        assertEquals(Event.Kind.Away, viewModel.content.event?.kind)
    }

    @Test
    fun locate_withPosition_asksNothing() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.locate()
        runCurrent()
        assertNull(viewModel.content.search)
        assertNotNull(viewModel.content.position)
    }

    private val accessPoints = listOf(AccessPoint("aa:bb:cc:00:00:01", "40C3", -60, 5500))
    private val inTheMiddle = Position(point(120.0, 412.0), 15.0)

    /** The visitor lets c3nav find them, and the phone hears something. */
    private fun wifiData(
        answer: Located = Located.Here(inTheMiddle),
        scan: WifiScan = WifiScan.Heard(accessPoints),
        learnsPlaces: Boolean = false,
    ): FakeDataContainer {
        wifi.scan = scan
        return FakeDataContainer(settings = FakeSettingsRepository(Settings(wifiPositioning = true, learnsPlaces = learnsPlaces)), location = FakeLocationRepository(answer))
    }

    @Test
    fun locate_byWifi_showsTheVisitor() = runTest(main) {
        val data = wifiData()
        val viewModel = viewModel(data)
        wifi.delayMillis = 3_000
        viewModel.locate()
        runCurrent()
        assertTrue(viewModel.content.isLocating)
        assertNull(viewModel.content.search)
        advanceTimeBy(3_100)
        assertFalse(viewModel.content.isLocating)
        assertEquals(listOf(accessPoints), data.location.sent)
        assertTrue(checkNotNull(viewModel.content.position).point.planDistanceTo(inTheMiddle.point) < 1)
        assertEquals(Event.Kind.Located, viewModel.content.event?.kind)
        assertNull(viewModel.content.search)
    }

    private val heardBefore = listOf(AccessPoint("aa:bb:cc:00:00:09", "40C3", -70, 2400))

    /** The visitor should not have to wait for the scan to see roughly where they are. */
    @Test
    fun locate_androidHeardSomethingBefore_showsThatAtOnce() = runTest(main) {
        val data = wifiData()
        val viewModel = viewModel(data)
        wifi.before = WifiScan.Heard(heardBefore, age = 10.seconds)
        wifi.delayMillis = 3_000
        viewModel.locate()
        runCurrent()
        assertEquals(28.0, checkNotNull(viewModel.content.position).accuracy, 1.0)
        assertTrue(viewModel.content.isLocating)
        assertNull(viewModel.content.event)
        advanceTimeBy(3_100)
        assertTrue(checkNotNull(viewModel.content.position).accuracy < 20)
        assertEquals(listOf(heardBefore, accessPoints), data.location.sent)
    }

    @Test
    fun locate_positionIsKnown_needsNoGuess() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = wifiData()
        val viewModel = viewModel(data)
        wifi.before = WifiScan.Heard(heardBefore)
        viewModel.locate()
        runCurrent()
        assertEquals(listOf(accessPoints), data.location.sent)
    }

    /** What Android still knows from a search that found nothing is no news. */
    @Test
    fun locate_againAfterAMiss_asksC3navOnce() = runTest(main) {
        val data = wifiData(Located.Unknown)
        val viewModel = viewModel(data)
        viewModel.locate()
        runCurrent()
        wifi.before = WifiScan.Heard(heardBefore)
        viewModel.locate()
        runCurrent()
        assertEquals(listOf(accessPoints, accessPoints), data.location.sent)
    }

    @Test
    fun locate_stepsAgree_confirmsThePlace() = runTest(main) {
        for ((heading, steps) in listOf(90.0 to 4.0, null to 4.0, 90.0 to 20.0)) {
            standAt(point(118.0, 412.0))
            positioning.position.value = Position(point(118.0, 412.0), steps)
            positioning.heading.value = heading
            val data = wifiData(Located.Here(Position(point(120.0, 412.0), 8.0)))
            val viewModel = viewModel(data)
            viewModel.locate()
            runCurrent()
            assertEquals("$heading $steps", if (heading != null && steps < 10) 1 else 0, data.fingerprints.confirmed.size)
        }
    }

    @Test
    fun locate_cardWithoutWay_showsTheWay() = runTest(main) {
        val viewModel = viewModel(wifiData())
        viewModel.choose(bar)
        runCurrent()
        assertEquals(Way.NeedsStart, viewModel.destination.way)
        viewModel.locate()
        runCurrent()
        assertTrue(viewModel.destination.way is Way.Found)
        assertEquals(bar, viewModel.destination.place)
        // The map shows the whole way, and not only the visitor.
        assertTrue(checkNotNull(viewModel.content.focus).points.size > 1)
    }

    @Test
    fun locate_cardWithoutAnswer_asksTheVisitorAndKeepsTheCard() = runTest(main) {
        val viewModel = viewModel(wifiData(Located.Unknown))
        viewModel.choose(bar)
        runCurrent()
        viewModel.locate()
        runCurrent()
        assertEquals(Event.Kind.WifiUnknown, viewModel.content.event?.kind)
        assertEquals(true, viewModel.content.search?.forPosition)
        viewModel.choose(stage)
        runCurrent()
        assertEquals(bar, viewModel.destination.place)
        assertTrue(viewModel.destination.way is Way.Found)
    }

    @Test
    fun learn_visitorSaysWhere_remembersWhatThePhoneHears() = runTest(main) {
        val data = wifiData(learnsPlaces = true)
        val viewModel = viewModel(data)
        viewModel.standAt(stage)
        runCurrent()
        val (position, heard) = data.fingerprints.learned.single()
        assertEquals(Level.First, position.point.level)
        assertEquals(accessPoints, heard)
    }

    @Test
    fun learn_walksOnWhileThePhoneListens_remembersNothing() = runTest(main) {
        val data = wifiData(learnsPlaces = true)
        val viewModel = viewModel(data)
        wifi.delayMillis = 3_000
        viewModel.standAt(stage)
        runCurrent()
        standAt(point(105.0, 402.0))
        advanceTimeBy(3_100)
        assertTrue(data.fingerprints.learned.isEmpty())
    }

    @Test
    fun learn_notChosen_remembersNothing() = runTest(main) {
        val data = wifiData().apply { fingerprints.answer = Position(point(105.0, 402.0), 5.0) }
        val viewModel = viewModel(data)
        viewModel.standAt(stage)
        viewModel.locate()
        runCurrent()
        assertTrue(data.fingerprints.learned.isEmpty())
        assertTrue(checkNotNull(viewModel.content.position).point.planDistanceTo(inTheMiddle.point) < 1)
    }

    @Test
    fun locate_knownPlace_countsMoreThanC3nav() = runTest(main) {
        for (answer in listOf(Located.Here(inTheMiddle), Located.Unknown, Located.Failed)) {
            val data = wifiData(answer, learnsPlaces = true).apply { fingerprints.answer = Position(stage.point, 5.0) }
            val viewModel = viewModel(data)
            viewModel.locate()
            runCurrent()
            assertEquals(Level.First, viewModel.content.position?.point?.level)
            assertEquals(Event.Kind.Located, viewModel.content.event?.kind)
            assertEquals(1, data.location.sent.size)
        }
    }

    @Test
    fun locate_wifiNotChosen_neverListens() = runTest(main) {
        val viewModel = viewModel()
        viewModel.onVisible()
        viewModel.locate()
        runCurrent()
        assertEquals(0, wifi.scans)
        assertEquals(true, viewModel.content.search?.forPosition)
    }

    @Test
    fun locate_noWifiOfTheCongress_asksNobodyButTheVisitor() = runTest(main) {
        val data = wifiData(scan = WifiScan.Heard(emptyList()))
        val viewModel = viewModel(data)
        viewModel.locate()
        runCurrent()
        assertTrue(data.location.sent.isEmpty())
        assertEquals(Event.Kind.WifiNone, viewModel.content.event?.kind)
        assertEquals(true, viewModel.content.search?.forPosition)
    }

    @Test
    fun locate_withoutAnswer_saysWhy() = runTest(main) {
        val heard = WifiScan.Heard(accessPoints)
        val reasons = listOf(
            Triple(heard, Located.Unknown, Event.Kind.WifiUnknown),
            Triple(heard, Located.Failed, Event.Kind.WifiFailed),
            Triple(WifiScan.NotAllowed, Located.Unknown, Event.Kind.WifiDenied),
            Triple(WifiScan.TurnedOff, Located.Unknown, Event.Kind.WifiOff),
            Triple(WifiScan.Busy, Located.Unknown, Event.Kind.WifiThrottled),
        )
        for ((scan, answer, expected) in reasons) {
            val viewModel = viewModel(wifiData(answer, scan))
            viewModel.locate()
            runCurrent()
            assertEquals(expected, viewModel.content.event?.kind)
        }
    }

    /** Whoever is wrong about the place does not want to pick it again only because c3nav is slow. */
    @Test
    fun locate_withPositionButNoAnswer_keepsThePosition() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel(wifiData(Located.Failed))
        viewModel.locate()
        runCurrent()
        assertNotNull(viewModel.content.position)
        assertNull(viewModel.content.search)
    }

    @Test
    fun wifi_opened_findsTheVisitorWithoutATap() = runTest(main) {
        val viewModel = viewModel(wifiData())
        viewModel.onVisible()
        runCurrent()
        assertNotNull(viewModel.content.position)
        assertNull(viewModel.content.event)
    }

    @Test
    fun wifi_openedWithoutAnswer_isQuiet() = runTest(main) {
        val viewModel = viewModel(wifiData(Located.Unknown))
        viewModel.onVisible()
        runCurrent()
        assertNull(viewModel.content.event)
        assertNull(viewModel.content.search)
    }

    @Test
    fun wifi_openedOrTappedMeanwhile_showsThatItSearches() = runTest(main) {
        val viewModel = viewModel(wifiData())
        wifi.delayMillis = 3_000
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.content.isLocating)
        // The tap replaces the search that already runs.
        viewModel.locate()
        runCurrent()
        assertTrue(viewModel.content.isLocating)
        advanceTimeBy(3_100)
        assertFalse(viewModel.content.isLocating)
    }

    @Test
    fun wifi_whileWalking_asksEveryHalfMinute() = runTest(main) {
        val data = wifiData()
        val viewModel = viewModel(data)
        viewModel.onVisible()
        runCurrent()
        repeat(3) {
            standAt(point(110.0 + it, 410.0))
            advanceTimeBy(30_001)
        }
        assertEquals(4, data.location.sent.size)
    }

    @Test
    fun wifi_standingStill_asksOnlyOnce() = runTest(main) {
        val data = wifiData()
        val viewModel = viewModel(data)
        viewModel.onVisible()
        advanceTimeBy(300_000)
        assertEquals(1, data.location.sent.size)
    }

    /** The position from before may be wrong, and only another answer can tell. */
    @Test
    fun wifi_contradictsWhileStandingStill_asksAgain() = runTest(main) {
        standAt(point(105.0, 402.0))
        positioning.contradicts = true
        val data = wifiData()
        val viewModel = viewModel(data)
        viewModel.onVisible()
        advanceTimeBy(31_000)
        assertEquals(2, data.location.sent.size)
    }

    @Test
    fun wifi_unknownPlace_asksLessAndLess() = runTest(main) {
        val data = wifiData(Located.Unknown)
        val viewModel = viewModel(data)
        viewModel.onVisible()
        advanceTimeBy(600_000)
        assertTrue("${data.location.sent.size}", data.location.sent.size in 3..5)
    }

    private fun TestScope.navigateByWifi(data: FakeDataContainer): MapViewModel {
        standAt(point(105.0, 402.0))
        return viewModel(data).apply {
            onVisible()
            choose(stage)
            runCurrent()
            start()
            runCurrent()
        }
    }

    /** On the way one miss may not leave the visitor alone for minutes. */
    @Test
    fun wifi_unknownPlaceOnTheWay_asksAsOftenAsBefore() = runTest(main) {
        val data = wifiData(Located.Unknown)
        navigateByWifi(data)
        val before = data.location.sent.size
        advanceTimeBy(121_000)
        assertEquals(4, data.location.sent.size - before)
    }

    @Test
    fun wifi_withoutLimitOnTheWay_asksEveryTenSeconds() = runTest(main) {
        val data = wifiData(Located.Unknown)
        wifi.isLimited = false
        navigateByWifi(data)
        val before = data.location.sent.size
        advanceTimeBy(31_000)
        assertEquals(3, data.location.sent.size - before)
    }

    @Test
    fun wifi_afterALongPauseOnTheWay_answersWhetherStillHere() = runTest(main) {
        val viewModel = navigateByWifi(wifiData(Located.Here(Position(point(106.0, 402.0), 4.0))))
        viewModel.onHidden()
        now += 60.seconds
        wifi.delayMillis = 2_000
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.navigation.on.isLost)
        advanceTimeBy(2_100)
        assertFalse(viewModel.navigation.on.isLost)
    }

    /** Android allows few scans, but it always measures distances. */
    @Test
    fun wifi_betweenTwoScansOnTheWay_correctsByDistance() = runTest(main) {
        val data = wifiData(Located.Unknown)
        wifi.measured = accessPoints
        val viewModel = navigateByWifi(data)
        val scans = wifi.scans
        data.location.answer = Located.Here(Position(point(107.0, 403.0), 5.0))
        val before = viewModel.content.position
        advanceTimeBy(10_100)
        assertEquals(scans, wifi.scans)
        assertTrue(viewModel.content.position != before)
        advanceTimeBy(121_000)
        assertTrue("${wifi.scans - scans}", wifi.scans - scans <= 4)
    }

    @Test
    fun wifi_betweenTwoScans_ignoresAVagueAnswer() = runTest(main) {
        val data = wifiData(Located.Unknown)
        wifi.measured = accessPoints
        val viewModel = navigateByWifi(data)
        data.location.answer = Located.Here(inTheMiddle)
        val before = viewModel.content.position
        advanceTimeBy(10_100)
        assertEquals(before, viewModel.content.position)
    }

    @Test
    fun wifi_notOnTheWay_measuresNothingBetweenScans() = runTest(main) {
        val data = wifiData(Located.Unknown)
        wifi.measured = accessPoints
        viewModel(data).onVisible()
        advanceTimeBy(29_000)
        assertEquals(1, data.location.sent.size)
    }

    /** Without Wi-Fi nobody would notice a wrong start. */
    @Test
    fun navigation_steps_followTheWayOnlyWhileWifiChecksIt() = runTest(main) {
        val viewModel = navigateByWifi(wifiData(Located.Here(Position(point(106.0, 402.0), 4.0))))
        assertNotNull(positioning.expected)
        viewModel.close()
        assertNull(positioning.expected)
        navigateByWifi(wifiData(Located.Unknown))
        assertNull(positioning.expected)
    }

    @Test
    fun wifi_hidden_neverListens() = runTest(main) {
        val viewModel = viewModel(wifiData(Located.Unknown))
        viewModel.onVisible()
        runCurrent()
        viewModel.onHidden()
        val before = wifi.scans
        advanceTimeBy(600_000)
        assertEquals(before, wifi.scans)
    }

    @Test
    fun useWifi_off_stopsListening() = runTest(main) {
        val data = wifiData(Located.Unknown)
        val viewModel = viewModel(data)
        viewModel.onVisible()
        runCurrent()
        viewModel.useWifi(false)
        val before = wifi.scans
        advanceTimeBy(600_000)
        assertEquals(before, wifi.scans)
        assertEquals(false, data.settings.current.wifiPositioning)
    }

    /** What the visitor says while c3nav still thinks is newer. */
    @Test
    fun standAt_whileLocating_winsOverTheAnswer() = runTest(main) {
        val viewModel = viewModel(wifiData())
        wifi.delayMillis = 3_000
        viewModel.locate()
        runCurrent()
        viewModel.standAt(corner)
        advanceTimeBy(5_000)
        assertTrue(checkNotNull(viewModel.content.position).point.planDistanceTo(corner.point) < 2)
        assertFalse(viewModel.content.isLocating)
    }

    /** Somebody at home may still want to know how far it is from the stage to the bar. */
    @Test
    fun venue_awayButChosenAgain_keepsThePosition() = runTest(main) {
        venue.away = true
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()
        viewModel.standAt(corner)
        viewModel.onHidden()
        viewModel.onVisible()
        runCurrent()
        assertNotNull(viewModel.content.position)
    }

    @Test
    fun venue_chosenWhileAndroidStillLooks_keepsThePosition() = runTest(main) {
        venue.away = true
        venue.delayMillis = 5_000
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()
        viewModel.standAt(corner)
        advanceTimeBy(6_000)
        runCurrent()
        assertTrue(viewModel.content.isAway)
        assertNotNull(viewModel.content.position)
    }

    @Test
    fun venue_awayWhileNavigating_goesOn() = runTest(main) {
        val viewModel = navigateTo(bar)
        venue.away = true
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.content.sheet is Sheet.Navigation)
        assertNotNull(viewModel.content.position)
    }

    @Test
    fun position_afterALongPause_isForgotten() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.onVisible()
        viewModel.onHidden()
        now += 14.minutes
        viewModel.onVisible()
        runCurrent()
        assertNotNull(viewModel.content.position)
        viewModel.onHidden()
        now += 16.minutes
        viewModel.onVisible()
        runCurrent()
        assertNull(viewModel.content.position)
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

    /** Somebody who taps on a category wants to see it, and not a question about themselves. */
    @Test
    fun category_withoutPosition_listsAll() = runTest(main) {
        val viewModel = viewModel()
        viewModel.openCategory(PlaceCategory.Wc)
        val search = checkNotNull(viewModel.content.search)
        assertFalse(search.forPosition)
        assertEquals(PlaceCategory.Wc, search.category)
        assertTrue(search.results.isNotEmpty() && search.results.all { it.kind in PlaceCategory.Wc.kinds })
        viewModel.choose(search.results.first())
        runCurrent()
        assertEquals(Way.NeedsStart, viewModel.destination.way)
    }

    @Test
    fun category_vaguePosition_listsTheClosestFirst() = runTest(main) {
        for (x in listOf(105.0, 155.0)) {
            positioning.position.value = Position(point(x, 410.0), 42.0)
            val viewModel = viewModel()
            runCurrent()
            viewModel.openCategory(PlaceCategory.Wc)
            val results = checkNotNull(viewModel.content.search).results
            val expected = results.sortedBy { (if (it.point.level == Level.Ground) 0.0 else 100.0) + it.point.planDistanceTo(point(x, 410.0)) }
            assertEquals(expected, results)
            assertTrue(results.size > 1)
        }
    }

    @Test
    fun category_accessibleToiletFromTheList_needsNoStairs() = runTest(main) {
        val viewModel = viewModel()
        viewModel.openCategory(PlaceCategory.AccessibleWc)
        viewModel.choose(checkNotNull(viewModel.content.search).results.first())
        runCurrent()
        assertTrue(viewModel.destination.stepFree)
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

    /** c3nav changes all the time, so only the places that the map lacks are worth a word. */
    @Test
    fun choose_placeNewerThanTheMap_saysSo() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel(FakeDataContainer(places = FakePlaceRepository(version = "newer", newerThanMap = setOf(bar.id))))
        viewModel.choose(bar)
        runCurrent()
        assertTrue((viewModel.destination.way as Way.Found).isOutdated)
        viewModel.choose(stage)
        runCurrent()
        assertFalse((viewModel.destination.way as Way.Found).isOutdated)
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
        assertEquals(TurnHint.Around, viewModel.navigation.on.turn)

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

        // The sensor needs some seconds, and meanwhile the visitor walks on.
        assertEquals(5.0, checkNotNull(positioning.position.value).point.planDistanceTo(route.points[change.last]), 0.1)
        assertTrue(route.steps[viewModel.navigation.on.step] is RouteStep.Walk)
        assertEquals(Level.First, viewModel.content.level)
    }

    /** The floor already changes halfway, so nobody may be taken for further than the end of the stairs. */
    @Test
    fun change_positionAlreadyAtItsEnd_staysThere() = runTest(main) {
        val viewModel = navigateTo(stage)
        val route = viewModel.navigation.route.route
        val change = route.steps.first { it is RouteStep.Change } as RouteStep.Change
        standAt(route.points[change.first])
        standAt(route.points[change.last], accuracy = 9.0)
        assertEquals(Position(route.points[change.last], 9.0), positioning.position.value)
        assertTrue(route.steps[viewModel.navigation.on.step] is RouteStep.Walk)
    }

    /** Somebody took the escalator next to the stairs, and the app moved them to the end of the stairs. */
    @Test
    fun change_overOtherStairs_staysWhereTheSensorsAre() = runTest(main) {
        val viewModel = navigateTo(stage)
        val route = viewModel.navigation.route.route
        val change = route.steps.first { it is RouteStep.Change } as RouteStep.Change
        standAt(route.points[change.first])
        val end = route.points[change.last]
        val other = MapPoint(end.x - 25, end.y, Level.First)
        standAt(other)
        assertEquals(other, positioning.position.value?.point)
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
        // The visitor already said «Go», so nobody asks again.
        assertEquals(stage, viewModel.navigation.destination.place)
        assertTrue(viewModel.navigation.route.route.points.first().planDistanceTo(corner.point) < 2)
    }

    @Test
    fun wrongPosition_back_showsTheTargetAgain() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.correctPosition()
        viewModel.close()
        runCurrent()
        assertEquals(stage, viewModel.destination.place)
        assertTrue(viewModel.destination.way is Way.Found)
    }

    /** Taktfahrplan reads the age, and an old position must not become a new one with the app. */
    @Test
    fun savedPosition_byHand_keepsItsAge() = runTest(main) {
        positioning.countsSteps.value = false
        val saved = SavedStateHandle()
        standAt(point(105.0, 402.0))
        val before = viewModel(saved = saved)
        positioning.age = 9.minutes
        before.onHidden()
        positioning.forget()
        positioning.age = Duration.ZERO
        now += 1.minutes
        viewModel(saved = saved)
        assertEquals(10.minutes, positioning.lastKnown(followsSteps = false)?.age)

        positioning.forget()
        now += 6.minutes
        viewModel(saved = saved)
        assertNull(positioning.position.value)
    }

    @Test
    fun savedPosition_afterAMinute_isVague() = runTest(main) {
        val saved = SavedStateHandle()
        standAt(point(105.0, 402.0))
        viewModel(saved = saved).onHidden()
        positioning.position.value = null
        now += 2.minutes
        val restored = viewModel(saved = saved)
        assertEquals(55.0, checkNotNull(positioning.position.value).accuracy, 5.0)
        restored.choose(bar)
        runCurrent()
        assertEquals(Way.NeedsStart, restored.destination.way)
        restored.openCategory(PlaceCategory.Wc)
        assertEquals(PlaceCategory.Wc, restored.content.search?.category)
    }

    @Test
    fun savedPosition_afterHours_isForgotten() = runTest(main) {
        val saved = SavedStateHandle()
        standAt(point(105.0, 402.0))
        viewModel(saved = saved)
        positioning.position.value = null
        now += 120.minutes
        assertNull(viewModel(saved = saved).content.position)
    }

    @Test
    fun savedState_countsEventsOn() = runTest(main) {
        val saved = SavedStateHandle()
        val before = viewModel(saved = saved).apply { openLink("https://40c3.c3nav.de/l/no-such-place/") }
        runCurrent()
        val restored = viewModel(saved = saved)
        assertTrue(checkNotNull(restored.content.focus).id > checkNotNull(before.content.event).id)
    }

    @Test
    fun savedState_restoresOptionsOfALink() = runTest(main) {
        val saved = SavedStateHandle()
        standAt(point(105.0, 402.0))
        viewModel(saved = saved).openLink("congressnavi://to/c:0:147.0:430.0?free=1&start=1798380000")
        runCurrent()
        val restored = viewModel(saved = saved)
        assertEquals(147.0, restored.destination.place.point.x, 0.01)
        assertTrue(restored.destination.stepFree)
        assertEquals(Instant.fromEpochSeconds(1798380000), restored.destination.startsAt)
    }

    @Test
    fun positionByHand_afterFifteenMinutes_isAskedAgain() = runTest(main) {
        positioning.countsSteps.value = false
        val viewModel = viewModel()
        viewModel.standAt(corner)
        runCurrent()
        now += 14.minutes
        viewModel.choose(bar)
        runCurrent()
        assertTrue(viewModel.destination.way is Way.Found)
        now += 2.minutes
        viewModel.choose(stage)
        runCurrent()
        assertEquals(Way.NeedsStart, viewModel.destination.way)
    }

    @Test
    fun visible_whileLoading_refreshesAndListens() = runTest(main) {
        val data = FakeDataContainer()
        val viewModel = MapViewModel(data, positioning, venue, wifi, clock, SavedStateHandle(), main)
        viewModel.onVisible()
        runCurrent()
        assertTrue(positioning.running)
        assertEquals(1, data.places.refreshes)
    }

    @Test
    fun card_placeOnAnotherFloor_showsItsFloor() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        assertEquals(Level.Ground, viewModel.content.level)
        viewModel.openSearch()
        viewModel.choose(stage)
        runCurrent()
        assertTrue(viewModel.destination.way is Way.Found)
        assertEquals(Level.First, viewModel.content.level)

        // The way itself starts where the visitor is.
        viewModel.start()
        runCurrent()
        assertEquals(Level.Ground, viewModel.content.level)
    }

    @Test
    fun card_visitorWalksOn_startsTheWayFromTheNewSpot() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.choose(bar)
        runCurrent()
        val focus = viewModel.content.focus
        standAt(point(125.0, 402.0))
        val way = viewModel.destination.way as Way.Found
        assertEquals(125.0, way.summary.route.points.first().x, 1.0)
        assertEquals("the map stays where it is", focus, viewModel.content.focus)
    }

    @Test
    fun link_withStart_doesNotReplaceAKnownPosition() = runTest(main) {
        standAt(point(125.0, 402.0))
        val viewModel = viewModel()
        viewModel.openLink("https://40c3.c3nav.de/r/entrance/ddos-bar/")
        runCurrent()
        assertEquals(105.0, (viewModel.destination.way as Way.Found).summary.route.points.first().x, 1.0)
        viewModel.start()
        runCurrent()
        assertEquals(125.0, checkNotNull(positioning.position.value).point.x, 0.01)
        assertEquals(125.0, viewModel.navigation.route.route.points.first().x, 1.0)
    }

    @Test
    fun navigation_withoutCompass_goesOnByHand() = runTest(main) {
        val viewModel = navigateTo(stage)
        assertFalse(viewModel.navigation.on.byHand)
        positioning.heading.value = null
        runCurrent()
        assertTrue(viewModel.navigation.on.byHand)
        // Steps without a direction only make the circle grow. That is no reason to ask.
        standAt(point(105.0, 402.0), accuracy = 40.0)
        assertFalse(viewModel.navigation.on.isLost)
    }

    @Test
    fun card_leftOpen_movesTheArrivalOn() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.choose(stage)
        runCurrent()
        now += 55.minutes
        viewModel.onVisible()
        runCurrent()
        val way = viewModel.destination.way as Way.Found
        assertEquals(now + way.seconds.seconds, way.arrival)
    }

    @Test
    fun link_unknownOnTheWay_keepsNavigating() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.openLink("Kommst du an den Stand?")
        runCurrent()
        assertNull(viewModel.content.otherTarget)
        assertNull(viewModel.content.search)
        assertEquals(stage, viewModel.navigation.destination.place)
        assertEquals(Event.Kind.UnknownPlace, viewModel.content.event?.kind)
    }

    @Test
    fun link_whileCorrectingThePosition_asksBeforeChanging() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.correctPosition()
        viewModel.openLink("congressnavi://to/${bar.slug}")
        runCurrent()
        assertEquals(bar, viewModel.content.otherTarget?.place)
        viewModel.changeTarget(accept = true)
        runCurrent()
        assertEquals(bar, viewModel.destination.place)
    }

    @Test
    fun link_refusedOnTheWay_keepsNavigating() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.openLink("congressnavi://to/${bar.slug}")
        runCurrent()
        viewModel.changeTarget(accept = false)
        runCurrent()
        assertNull(viewModel.content.otherTarget)
        assertEquals(stage, viewModel.navigation.destination.place)
    }

    @Test
    fun steps_denied_saysHowToGoOn() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.onPermissionChanged(isGranted = false)
        assertEquals(Event.Kind.StepsDenied, viewModel.content.event?.kind)
        assertEquals(stage, viewModel.navigation.destination.place)
    }

    @Test
    fun category_thenPlaceAtOnce_keepsThePlace() = runTest(main) {
        standAt(point(105.0, 414.0))
        val viewModel = viewModel()
        viewModel.openCategory(PlaceCategory.entries.first { PlaceKind.Wc in it.kinds })
        viewModel.choose(stage)
        runCurrent()
        assertEquals(stage, viewModel.destination.place)
    }

    @Test
    fun position_search_offersNoWholeHall() = runTest(main) {
        val building = TestBuilding.place(12, "Halle B9", PlaceKind.Building, 120.0, 410.0)
        val viewModel = viewModel(FakeDataContainer(places = FakePlaceRepository(TestBuilding.places + building)))
        viewModel.openSearch()
        viewModel.search("b9")
        assertEquals(listOf(building), viewModel.content.search?.results)
        viewModel.closeSearch()
        viewModel.correctPosition()
        viewModel.search("b9")
        assertEquals(emptyList<Place>(), viewModel.content.search?.results)
    }

    @Test
    fun navigation_afterALongPause_asksWhetherStillHere() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.onVisible()
        now += 10.seconds
        viewModel.onHidden()
        now += 20.seconds
        viewModel.onVisible()
        runCurrent()
        assertFalse(viewModel.navigation.on.isLost)
        viewModel.onHidden()
        now += 40.seconds
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.navigation.on.isLost)
        viewModel.confirmPosition()
        runCurrent()
        assertFalse(viewModel.navigation.on.isLost)
    }

    @Test
    fun navigation_awayWhileWalking_asksSooner() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.onVisible()
        now += 10.seconds
        standAt(point(105.0, 403.0))
        viewModel.onHidden()
        now += 20.seconds
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.navigation.on.isLost)
    }

    @Test
    fun navigation_noWayFromHere_asksInsteadOfFreezing() = runTest(main) {
        val viewModel = navigateTo(corner, from = point(105.0, 406.0))
        now += 20.seconds
        standAt(point(105.0, 406.0, Level.Third))
        assertTrue(viewModel.navigation.on.isLost)
        assertEquals(corner, viewModel.navigation.destination.place)
    }

    @Test
    fun navigation_headingChangesWhileRerouting_reroutesOnce() = runTest(main) {
        val viewModel = navigateTo(corner, from = point(105.0, 406.0))
        now += 20.seconds
        positioning.position.value = Position(point(105.0, 406.0, Level.First), 3.0)
        repeat(5) {
            positioning.heading.value = it * 20.0
            main.scheduler.advanceTimeBy(1)
        }
        runCurrent()
        val event = checkNotNull(viewModel.content.event)
        positioning.heading.value = 200.0
        runCurrent()
        assertEquals(Event.Kind.Rerouted, event.kind)
        assertEquals(event, viewModel.content.event)
    }

    @Test
    fun navigation_lateAnswerSaysClosed_tellsTheVisitor() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = FakeDataContainer()
        val viewModel = viewModel(data)
        viewModel.choose(bar)
        runCurrent()
        viewModel.start()
        runCurrent()
        data.reachability.answers[bar.id] = Reachability.Closed
        assertEquals(Reachability.Closed, data.reachability.check(bar.id, stepFree = false))
        runCurrent()
        assertEquals(Event.Kind.ClosedAfterAll, viewModel.content.event?.kind)
        assertTrue(viewModel.content.sheet is Sheet.Navigation)
    }

    @Test
    fun navigation_lateAnswerSaysNoWayWithoutStairs_tellsTheVisitor() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = FakeDataContainer()
        val viewModel = viewModel(data)
        viewModel.choose(bar)
        runCurrent()
        viewModel.toggleStepFree()
        runCurrent()
        viewModel.start()
        runCurrent()
        assertTrue(viewModel.content.sheet is Sheet.Navigation)
        data.reachability.closed.value = ClosedPlaces(withoutStairs = setOf(bar.id))
        runCurrent()
        assertEquals(Event.Kind.ClosedAfterAll, viewModel.content.event?.kind)
    }

    @Test
    fun category_refusedWithoutStairsEarlier_isSkipped() = runTest(main) {
        standAt(point(105.0, 414.0))
        val data = FakeDataContainer(settings = FakeSettingsRepository(Settings(stepFree = true)))
        val viewModel = viewModel(data)
        viewModel.openCategory(PlaceCategory.Wc)
        runCurrent()
        val first = viewModel.destination.place
        viewModel.close()
        data.reachability.closed.value = ClosedPlaces(withoutStairs = setOf(first.id))
        runCurrent()
        viewModel.openCategory(PlaceCategory.Wc)
        runCurrent()
        assertTrue((viewModel.content.sheet as? Sheet.Destination)?.place != first)
    }

    @Test
    fun start_listOpenedWhileChecking_doesNotLeadOff() = runTest(main) {
        standAt(point(105.0, 414.0))
        val data = FakeDataContainer()
        val viewModel = viewModel(data)
        viewModel.openCategory(PlaceCategory.Wc)
        runCurrent()
        data.reachability.delayMillis = 2_000
        viewModel.start()
        runCurrent()
        assertTrue((viewModel.destination.way as Way.Found).isChecking)
        viewModel.listCategory(PlaceCategory.Wc)
        advanceTimeBy(3_000)
        assertFalse((viewModel.destination.way as Way.Found).isChecking)
        viewModel.choose(bar)
        runCurrent()
        assertEquals(bar, viewModel.destination.place)
    }

    /** A phone hears no steps from a wheelchair, although it has a sensor for them. */
    @Test
    fun navigation_onWheels_goesOnByHand() = runTest(main) {
        val viewModel = navigateTo(stage)
        positioning.heading.value = 0.0
        runCurrent()
        assertFalse(viewModel.navigation.on.byHand)
        viewModel.close()
        runCurrent()
        val data = FakeDataContainer(settings = FakeSettingsRepository(Settings(onWheels = true)))
        val rolling = viewModel(data)
        rolling.choose(stage)
        runCurrent()
        rolling.start()
        runCurrent()
        assertTrue(rolling.navigation.on.byHand)
    }

    @Test
    fun navigation_ended_goesBackToTheCard() = runTest(main) {
        val viewModel = navigateTo(stage)
        viewModel.close()
        runCurrent()
        assertEquals(stage, viewModel.destination.place)
        assertTrue(viewModel.destination.way is Way.Found)
        viewModel.close()
        assertEquals(Sheet.Home, viewModel.content.sheet)
    }

    @Test
    fun category_accessibleToilet_needsNoStairs() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.openCategory(PlaceCategory.AccessibleWc)
        runCurrent()
        assertTrue(viewModel.destination.stepFree)
    }

    @Test
    fun category_likelyClosedPlace_isSkippedButCanBeChosen() = runTest(main) {
        standAt(point(139.0, 404.0))
        val data = FakeDataContainer()
        data.reachability.closed.value = data.reachability.closed.value.copy(likely = setOf(3))
        val viewModel = viewModel(data)
        assertFalse(3 in viewModel.content.seconds)
        viewModel.openCategory(PlaceCategory.Wc)
        runCurrent()
        // No other one is open, so the visitor sees them all instead of nothing.
        assertEquals(PlaceCategory.Wc, viewModel.content.search?.category)
        viewModel.choose(placeNamed("WC east"))
        runCurrent()
        assertTrue(viewModel.destination.way is Way.Found)
    }

    @Test
    fun settings_speedAndStairs_changeTheTimesAtOnce() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = FakeDataContainer(settings = FakeSettingsRepository(Settings(walkingSpeed = 1.0)))
        val viewModel = viewModel(data)
        val before = viewModel.content.seconds
        data.settings.update { it.copy(walkingSpeed = 1.5) }
        runCurrent()
        assertEquals(before.getValue(bar.id) / 1.5, viewModel.content.seconds.getValue(bar.id), 0.1)
        data.settings.update { it.copy(stepFree = true) }
        runCurrent()
        assertTrue(viewModel.content.seconds.getValue(stage.id) != before.getValue(stage.id) / 1.5)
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
        assertTrue(viewModel.destination.place.isSpot)
        assertEquals(bar.name, viewModel.destination.place.name)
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

    @Test
    fun favorites_spotOfTheMap_isKeptWithItsWalkingTime() = runTest(main) {
        standAt(point(105.0, 402.0))
        val data = FakeDataContainer()
        val viewModel = viewModel(data)
        viewModel.chooseSpot(point(147.00312, 430.0))
        runCurrent()
        val spot = viewModel.destination.place
        assertTrue(spot.isSpot)
        assertFalse(viewModel.content.isFavorite(spot))

        viewModel.saveSpot(spot, "")
        runCurrent()
        assertTrue(viewModel.content.isFavorite(spot))
        assertEquals(listOf(spot), viewModel.content.favorites)
        assertTrue(spot.id in viewModel.content.seconds)
        assertTrue(data.settings.current.recent.isEmpty())

        viewModel.toggleFavorite(spot)
        runCurrent()
        assertTrue(viewModel.content.favorites.isEmpty())
    }

    @Test
    fun favorites_spotWithAName_showsItInTheCardAndIsFound() = runTest(main) {
        val viewModel = viewModel()
        viewModel.chooseSpot(point(147.0, 430.0))
        runCurrent()
        assertTrue(viewModel.destination.place.isUnnamed)
        viewModel.saveSpot(viewModel.destination.place, "Our tent")
        runCurrent()
        val spot = viewModel.destination.place
        assertEquals("Our tent", spot.name.en)
        assertFalse(spot.isUnnamed)
        viewModel.openSearch()
        viewModel.search("tent")
        assertEquals(listOf(spot), viewModel.content.search?.results)

        viewModel.saveSpot(spot, " ")
        runCurrent()
        assertEquals(bar.name, viewModel.destination.place.name)
    }

    @Test
    fun favorites_spotNamedWhileItsWayIsCalculated_keepsTheName() = runTest(main) {
        standAt(point(105.0, 402.0))
        val viewModel = viewModel()
        viewModel.chooseSpot(point(147.0, 430.0))
        viewModel.saveSpot(viewModel.destination.place, "Our tent")
        runCurrent()
        assertTrue(viewModel.destination.way is Way.Found)
        assertEquals("Our tent", viewModel.destination.place.name.en)

        viewModel.start()
        viewModel.saveSpot(viewModel.destination.place, "Our bed")
        runCurrent()
        assertEquals("Our bed", viewModel.navigation.destination.place.name.en)
    }

    /** Somebody who types the name of a hall wants the hall, and not all that they have saved in it. */
    @Test
    fun search_forWhatIsAroundASavedSpot_doesNotFindTheSpot() = runTest(main) {
        val spot = FavoriteSpot(point(147.0, 430.0), "Our tent")
        val viewModel = viewModel(FakeDataContainer(settings = FakeSettingsRepository(Settings(favoriteSpots = listOf(spot)))))
        viewModel.openSearch()
        for (query in listOf(bar.area.en, "147")) {
            viewModel.search(query)
            assertTrue(query, viewModel.content.search?.results.orEmpty().none { it.isSpot })
        }
    }

    @Test
    fun favorites_twoSpots_haveDifferentNumbers() = runTest(main) {
        val spots = listOf(point(147.0, 430.0), point(148.0, 430.0))
        val viewModel = viewModel(FakeDataContainer(settings = FakeSettingsRepository(Settings(favoriteSpots = spots.map(::FavoriteSpot)))))
        assertEquals(spots, viewModel.content.favorites.map { it.point })
        assertEquals(2, viewModel.content.favorites.distinctBy { it.id }.size)
    }
}
