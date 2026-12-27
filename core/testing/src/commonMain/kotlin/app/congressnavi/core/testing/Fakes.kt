package app.congressnavi.core.testing

import app.congressnavi.core.data.ClosedPlaces
import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.FingerprintRepository
import app.congressnavi.core.data.Located
import app.congressnavi.core.data.LocationRepository
import app.congressnavi.core.data.PlaceData
import app.congressnavi.core.data.PlaceRepository
import app.congressnavi.core.data.Reachability
import app.congressnavi.core.data.ReachabilityRepository
import app.congressnavi.core.data.RefreshResult
import app.congressnavi.core.data.Settings
import app.congressnavi.core.data.SettingsRepository
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapPack
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Obstacles
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.model.Zone
import app.congressnavi.core.positioning.FORGET_POSITION_AFTER
import app.congressnavi.core.positioning.KnownPosition
import app.congressnavi.core.positioning.Positioning
import app.congressnavi.core.positioning.SignalLog
import app.congressnavi.core.positioning.Venue
import app.congressnavi.core.positioning.Wifi
import app.congressnavi.core.positioning.WifiScan
import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A building of two floors, 60 by 40 metres, with a wall in the middle and a gap in it. */
public object TestBuilding {
    /** The pack of the building. */
    public val pack: MapPack = MapPack(
        version = "test",
        floors = mapOf(
            Level.Ground to FloorMap(
                zones = mapOf(
                    Zone.Inside to listOf(box(100f, 400f, 160f, 440f)),
                    Zone.Assemblies to listOf(box(103f, 403f, 126f, 425f)),
                    Zone.Bar to listOf(box(140f, 425f, 155f, 437f)),
                    Zone.Wall to listOf(box(129.5f, 400f, 130.5f, 430f)),
                ),
                obstacles = listOf(Obstacles(0.8f, List(6) { box(106f + it * 3, 408f, 107f + it * 3, 412f) })),
            ),
            Level.First to FloorMap(mapOf(Zone.Inside to listOf(box(100f, 400f, 160f, 440f))), emptyList()),
        ),
        grid = WalkGrid(
            width = 120, height = 80, left = 100.0, top = 440.0, cellSize = 0.5,
            walkable = mapOf(
                Level.Ground to BooleanArray(120 * 80) { !(it % 120 in 59..60 && it / 120 > 20) },
                Level.First to BooleanArray(120 * 80) { true },
            ),
        ),
        links = listOf(
            FloorLink(LinkKind.Escalator, point(150.0, 405.0), point(150.0, 420.0, Level.First), 15.0),
            FloorLink(LinkKind.Stairs, point(110.0, 435.0), point(120.0, 435.0, Level.First), 12.0),
            FloorLink(LinkKind.Elevator, point(158.0, 402.0), point(158.0, 402.0, Level.First), 4.0),
        ),
        oneWays = emptyList(),
        closedPlaces = setOf(2),
    )

    /** Some places, the closest toilet to the entrance is closed. */
    public val places: List<Place> = listOf(
        place(1, "Entrance", PlaceKind.Assembly, 105.0, 405.0),
        place(2, "WC west", PlaceKind.Wc, 108.0, 415.0),
        place(3, "WC east", PlaceKind.Wc, 140.0, 405.0),
        place(4, "WC accessible", PlaceKind.AccessibleWc, 112.0, 420.0),
        place(5, "DDoS Bar", PlaceKind.Bar, 148.0, 431.0),
        place(6, "Stage", PlaceKind.Stage, 140.0, 430.0, Level.First),
        place(7, "Second stage", PlaceKind.Stage, 105.0, 425.0),
        place(8, "Hall T", PlaceKind.Building, 115.0, 430.0),
        place(9, "Soldering corner", PlaceKind.Assembly, 124.0, 406.0),
        place(10, "Pancakes", PlaceKind.Food, 135.0, 420.0),
    )

    /** A place of the building. */
    public fun place(id: Int, name: String, kind: PlaceKind, x: Double, y: Double, level: Level = Level.Ground): Place = Place(
        id = id,
        slug = name.lowercase().replace(' ', '-'),
        name = LocalizedText(name, name),
        area = LocalizedText(kind.name + ", Halle T", kind.name + ", Hall T"),
        kind = kind,
        point = point(x, y, level),
        gridSquare = "1A",
    )

    /** A point, on the ground floor unless told otherwise. */
    public fun point(x: Double, y: Double, level: Level = Level.Ground): MapPoint = MapPoint(x, y, level)

    private fun box(left: Float, bottom: Float, right: Float, top: Float) = floatArrayOf(left, bottom, right, bottom, right, top, left, top)
}

/** Places that never change by themselves. */
public class FakePlaceRepository(
    places: List<Place> = TestBuilding.places,
    version: String = "test",
    newerThanMap: Set<Int> = emptySet(),
) : PlaceRepository {
    private val loaded = PlaceData(places, version, newerThanMap = newerThanMap)
    private val state = MutableStateFlow(PlaceData())
    override val data: StateFlow<PlaceData> = state

    /** The answer to the next refresh. */
    public var refreshResult: RefreshResult = RefreshResult.Unchanged

    override suspend fun load() {
        state.value = loaded
    }

    /** How often somebody asked for newer places. */
    public var refreshes: Int = 0
        private set

    override suspend fun refresh(force: Boolean): RefreshResult {
        refreshes++
        load()
        return refreshResult
    }
}

/** Settings in memory. */
public class FakeSettingsRepository(initial: Settings = Settings()) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<Settings> = state

    /** The settings right now. */
    public val current: Settings get() = state.value

    override suspend fun update(change: (Settings) -> Settings) {
        state.value = change(state.value)
    }
}

/** Answers from memory and remembers the questions. */
public class FakeReachabilityRepository(closed: Set<Int> = TestBuilding.pack.closedPlaces) : ReachabilityRepository {
    override val closed: MutableStateFlow<ClosedPlaces> = MutableStateFlow(ClosedPlaces(always = closed))

    /** How long c3nav takes for an answer. */
    public var delayMillis: Long = 0

    /** What c3nav would say. Places that are not listed cannot be checked. */
    public val answers: MutableMap<Int, Reachability> = mutableMapOf()

    /** The places somebody asked about. */
    public val asked: MutableList<Int> = mutableListOf()

    override suspend fun check(placeId: Int, stepFree: Boolean): Reachability {
        asked += placeId
        delay(delayMillis)
        val answer = answers[placeId] ?: Reachability.Unknown
        if (answer == Reachability.Closed) closed.value = closed.value.plus(placeId, stepFree)
        return answer
    }
}

/** Knows where the visitor is if the test says so. */
public class FakeLocationRepository(public var answer: Located = Located.Unknown) : LocationRepository {
    override var suggested: Set<String> = emptySet()

    /** What was sent to c3nav, one entry per question. */
    public val sent: MutableList<List<AccessPoint>> = mutableListOf()

    override suspend fun locate(accessPoints: List<AccessPoint>): Located {
        sent += accessPoints
        return answer
    }
}

/** Hears what the test wants. Without that the app may not listen. */
public class FakeWifi(public var scan: WifiScan = WifiScan.NotAllowed) : Wifi {
    /** How long the phone listens. */
    public var delayMillis: Long = 0

    override var isLimited: Boolean = true

    /** How often it listened. */
    public var scans: Int = 0
        private set

    override suspend fun scan(suggested: Set<String>): WifiScan {
        scans++
        delay(delayMillis)
        return scan
    }

    /** What Android heard before anybody asked. */
    public var before: WifiScan.Heard? = null

    override fun recent(): WifiScan.Heard? = before

    /** What answers between two scans. */
    public var measured: List<AccessPoint> = emptyList()

    override suspend fun measure(): List<AccessPoint> = measured
}

/** Recognises what the test says and remembers what it should learn. */
public class FakeFingerprintRepository(public var answer: Position? = null) : FingerprintRepository {
    override val count: MutableStateFlow<Int> = MutableStateFlow(0)
    public val learned: MutableList<Pair<Position, List<AccessPoint>>> = mutableListOf()

    override suspend fun learn(position: Position, accessPoints: List<AccessPoint>) {
        learned += position to accessPoints
        count.value = learned.size
    }

    /** The positions that the steps and Wi-Fi agree on. */
    public val confirmed: MutableList<Position> = mutableListOf()

    override suspend fun confirm(position: Position, accessPoints: List<AccessPoint>) {
        confirmed += position
    }

    override suspend fun recognise(accessPoints: List<AccessPoint>): Position? = answer

    override suspend fun forget() {
        learned.clear()
        count.value = 0
    }
}

/** All fakes together. */
public class FakeDataContainer(
    override val places: FakePlaceRepository = FakePlaceRepository(),
    override val settings: FakeSettingsRepository = FakeSettingsRepository(),
    override val reachability: FakeReachabilityRepository = FakeReachabilityRepository(),
    override val location: FakeLocationRepository = FakeLocationRepository(),
    override val fingerprints: FakeFingerprintRepository = FakeFingerprintRepository(),
    private val pack: MapPack = TestBuilding.pack,
) : DataContainer {
    override suspend fun map(): MapPack = pack
}

/** A venue that knows only what the test tells it. */
public class FakeVenue(public var away: Boolean = false) : Venue {
    /** How long Android takes to find the phone. */
    public var delayMillis: Long = 0

    override suspend fun isAway(): Boolean {
        delay(delayMillis)
        return away
    }
}

/** A visitor who goes where the test wants. */
public class FakePositioning : Positioning {
    override val position: MutableStateFlow<Position?> = MutableStateFlow(null)
    override val heading: MutableStateFlow<Double?> = MutableStateFlow(null)
    override val countsSteps: MutableStateFlow<Boolean> = MutableStateFlow(true)
    override val isCompassSilent: MutableStateFlow<Boolean> = MutableStateFlow(false)

    /** Whether somebody listens right now. */
    public var running: Boolean = false
        private set

    /** How old the position is for somebody who asks for the last one. */
    public var age: Duration = Duration.ZERO

    /** Whether the position came from Wi-Fi. */
    public var byWifi: Boolean = false

    override fun lastKnown(followsSteps: Boolean): KnownPosition? =
        position.value?.takeIf { age <= FORGET_POSITION_AFTER }?.let { KnownPosition(it, age, bySteps = followsSteps && countsSteps.value, byWifi = byWifi) }

    override fun setPosition(position: Position) {
        this.position.value = position
    }

    override fun restore(known: KnownPosition) {
        age = known.age
        byWifi = known.byWifi
        position.value = known.position
    }

    /** Whether a position from Wi-Fi contradicts the steps. */
    public var contradicts: Boolean = false

    override fun correct(fix: Position, isAsked: Boolean): Boolean {
        if (contradicts && !isAsked) return false
        position.value = fix
        return true
    }

    /** Where the way leads. */
    public var expected: Double? = null
        private set

    override fun expect(direction: Double?) {
        expected = direction
    }

    override fun forget() {
        position.value = null
    }

    override fun start(grid: WalkGrid, links: List<FloorLink>) {
        running = true
    }

    override fun stop() {
        running = false
    }
}

/** Keeps the lines in memory. */
public class FakeSignalLog : SignalLog {
    override val state: MutableStateFlow<SignalLog.State> = MutableStateFlow(SignalLog.State())
    public val lines: MutableList<Pair<String, Map<String, Any?>>> = mutableListOf()

    override fun start() {
        state.value = SignalLog.State(isOn = true)
    }

    override fun stop() {
        state.value = state.value.copy(isOn = false)
    }

    override suspend fun save(): String? = null

    override fun delete() {
        lines.clear()
        state.value = SignalLog.State()
    }

    override fun write(kind: String, vararg values: Pair<String, Any?>) {
        if (state.value.isOn) lines += kind to values.toMap()
    }
}
