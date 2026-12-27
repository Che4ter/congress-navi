package app.congressnavi.feature.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.Reachability
import app.congressnavi.core.data.addRecent
import app.congressnavi.core.data.toggleFavorite
import app.congressnavi.core.model.Decision
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkTarget
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapLink
import app.congressnavi.core.model.MapPack
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Reach
import app.congressnavi.core.model.Router
import app.congressnavi.core.model.TurnHint
import app.congressnavi.core.model.WalkingSpeed
import app.congressnavi.core.model.findMapLink
import app.congressnavi.core.model.parseMapLink
import app.congressnavi.core.model.placesOf
import app.congressnavi.core.model.searchPlaces
import app.congressnavi.core.positioning.Positioning
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Finds places and leads there. Everything works without a network. */
class MapViewModel(
    private val data: DataContainer,
    private val positioning: Positioning,
    private val clock: Clock,
    private val saved: SavedStateHandle = SavedStateHandle(),
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val state = MutableStateFlow<MapUiState>(MapUiState.Loading)
    val uiState: StateFlow<MapUiState> = state.asStateFlow()

    /** Where the phone points on the plan, many times per second. */
    val heading: StateFlow<Double?> = positioning.heading

    private lateinit var pack: MapPack
    private lateinit var router: Router
    private lateinit var speed: WalkingSpeed
    private var closed: Set<Int> = emptySet()

    /** Places c3nav refused without stairs. With stairs they may be fine. */
    private val closedWithoutStairs = mutableSetOf<Int>()
    private var isVisible = false
    private var ids = 0
    private var session: GuidanceSession? = null
    private var routing: Job? = null
    private var timing: Job? = null

    /** The position that the walking times belong to. */
    private var timedAt: MapPoint? = null

    private val content: MapUiState.Content? get() = state.value as? MapUiState.Content

    init {
        viewModelScope.launch {
            data.places.load()
            pack = data.map()
            router = withContext(compute) { Router(pack.grid, pack.links) }
            val settings = data.settings.settings.first()
            speed = WalkingSpeed(settings.walkingSpeed)
            closed = data.reachability.closed.first()
            val places = data.places.data.value.places
            state.value = MapUiState.Content(pack.floors, places, settings, focus = focusOn(overviewOf(places)))
            restore()
            if (isVisible) positioning.start(pack.grid)
            observe()
        }
    }

    private fun observe() {
        viewModelScope.launch {
            data.settings.settings.drop(1).collect { settings -> change { copy(settings = settings) } }
        }
        viewModelScope.launch {
            data.places.data.drop(1).collect { places ->
                change { copy(places = places.places) }
                timedAt = null
                refreshTimes()
            }
        }
        viewModelScope.launch { data.reachability.closed.collect { closed = it } }
        viewModelScope.launch { positioning.position.filterNotNull().collect(::onPosition) }
        viewModelScope.launch {
            combine(positioning.heading, positioning.countsSteps, ::Pair).collect { session?.let { onPosition(positioning.position.value ?: return@let) } }
        }
    }

    /** The app is on the screen, so the sensors may run. */
    fun onVisible() {
        isVisible = true
        if (content == null) return
        positioning.start(pack.grid)
        viewModelScope.launch { data.places.refresh() }
    }

    fun onHidden() {
        isVisible = false
        positioning.stop()
        if (session != null) saveSpeed()
    }

    /** Starts the sensors again, now that they are allowed. */
    fun onPermissionChanged() {
        if (isVisible && content != null) positioning.start(pack.grid)
    }

    // Finding

    fun openSearch() = change { copy(search = Search()) }

    fun closeSearch() = change { copy(search = null) }

    fun search(query: String) {
        val now = content ?: return
        val search = now.search ?: return
        val found = searchPlaces(now.places, query) { now.seconds[it.id] }.take(MOST_RESULTS)
        change { copy(search = search.copy(query = query, results = found, category = null)) }
    }

    /** A place from the search, the map or a list. */
    fun choose(place: Place) {
        val search = content?.search
        if (search?.forPosition == true) {
            standAt(place, search.back, search.thenCategory)
        } else {
            open(place)
        }
    }

    private fun open(place: Place) {
        val now = content ?: return
        if (now.sheet is Sheet.Navigation) return
        if (place.id > 0) viewModelScope.launch { data.settings.addRecent(place.id) }
        show(Sheet.Destination(place, stepFree = now.settings.stepFree))
    }

    /** Leads to the closest place of a kind, or lists all if the visitor surely wants a certain one. */
    fun openCategory(category: PlaceCategory) {
        val now = content ?: return
        if (!category.interchangeable) return listCategory(category)
        val stepFree = now.settings.stepFree
        val point = positioning.position.value?.point
            ?: return change { copy(search = Search(forPosition = true, thenCategory = category)) }
        viewModelScope.launch {
            val refused = if (stepFree) closed + closedWithoutStairs else closed
            val nearest = placesOf(category, now.places, refused, stepFree, reachFrom(point, stepFree)).firstOrNull() ?: return@launch
            if (nearest.metres == null) listCategory(category) else show(Sheet.Destination(nearest.place, category, stepFree))
        }
    }

    /** All places of a kind, the closest first. */
    fun listCategory(category: PlaceCategory) {
        val now = content ?: return
        val places = now.places.filter { it.kind in category.kinds }
            .sortedWith(compareBy({ now.seconds[it.id] ?: Double.MAX_VALUE }, { it.name.de }))
        change { copy(search = Search(category = category, results = places)) }
    }

    // The card of a place

    private fun show(destination: Sheet.Destination) {
        change { copy(sheet = destination.copy(way = Way.Searching), search = null) }
        saved[SAVED_PLACE] = destination.place.id
        findWay(destination)
    }

    private fun findWay(destination: Sheet.Destination) {
        routing?.cancel()
        routing = viewModelScope.launch {
            val start = destination.from?.point ?: positioning.position.value?.point
            if (start == null) {
                updateWay(destination, Way.NeedsStart)
                change { copy(level = destination.place.point.level, focus = focusOn(listOf(destination.place.point))) }
                return@launch
            }
            val route = if (destination.place.id in closed) null else {
                val reach = reachFrom(start, destination.stepFree)
                withContext(compute) { reach?.routeTo(destination.place.point) }
            }
            if (route == null) {
                updateWay(destination, Way.None(destination.stepFree && destination.place.id !in closed))
                change { copy(level = destination.place.point.level, focus = focusOn(listOf(destination.place.point))) }
                return@launch
            }
            val places = content?.places.orEmpty()
            val seconds = route.seconds(speed.value)
            updateWay(
                destination,
                Way.Found(
                    summary = withContext(compute) { route.summary(places) },
                    seconds = seconds,
                    arrival = clock.now() + seconds.seconds,
                    isOutdated = data.places.data.value.version != pack.version,
                ),
            )
            change { copy(level = start.level, focus = focusOn(route.points)) }
        }
    }

    private fun updateWay(destination: Sheet.Destination, way: Way) = change {
        if ((sheet as? Sheet.Destination)?.place?.id == destination.place.id) copy(sheet = destination.copy(way = way)) else this
    }

    fun toggleFavorite(place: Place) {
        viewModelScope.launch { data.settings.toggleFavorite(place.id) }
    }

    /** With or without stairs, for this way and the next ones. */
    fun toggleStepFree() {
        val destination = content?.sheet as? Sheet.Destination ?: return
        val stepFree = !destination.stepFree
        viewModelScope.launch {
            data.settings.update { it.copy(stepFree = stepFree) }
            val category = destination.category
            if (category != null) {
                content?.settings?.let { change { copy(settings = it.copy(stepFree = stepFree)) } }
                openCategory(category)
            } else {
                show(destination.copy(stepFree = stepFree))
            }
        }
    }

    /** Back to the start screen, whatever is open. */
    fun close() {
        endSession()
        routing?.cancel()
        saved[SAVED_PLACE] = null
        change {
            copy(sheet = Sheet.Home, search = null, level = position?.point?.level ?: level, focus = position?.let { focusOn(listOf(it.point)) } ?: focus)
        }
        refreshTimes()
    }

    // The position

    /** Lets the visitor say where they are. On the way the target stays the same. */
    fun correctPosition() {
        val now = content ?: return
        val back = when (val sheet = now.sheet) {
            is Sheet.Navigation -> sheet.destination
            is Sheet.Destination -> sheet
            else -> null
        }
        endSession()
        val position = now.position
        if (position == null) {
            change { copy(search = Search(forPosition = true, back = back)) }
            return
        }
        val near = now.places
            .filter { it.point.level == position.point.level && it.kind !in withoutSign }
            .sortedBy { it.point.planDistanceTo(position.point) }
            .take(NEARBY)
        change { copy(sheet = Sheet.PickPosition(near, back), level = position.point.level, focus = focusOn(listOf(position.point))) }
    }

    fun searchPosition() = change {
        copy(search = Search(forPosition = true, back = (sheet as? Sheet.PickPosition)?.back))
    }

    /** The visitor stands next to [place]. */
    fun standAt(place: Place) = standAt(place, (content?.sheet as? Sheet.PickPosition)?.back)

    private fun standAt(place: Place, back: Sheet.Destination?, category: PlaceCategory? = null) {
        positioning.setPosition(Position(pack.grid.nearestWalkable(place.point) ?: place.point, NEXT_TO_METRES))
        timedAt = null
        change { copy(search = null, level = place.point.level, event = event(Event.Kind.PositionSet)) }
        when {
            back != null -> show(back.copy(from = null))
            category != null -> openCategory(category)
            else -> change { copy(sheet = Sheet.Home, focus = focusOn(listOf(place.point))) }
        }
    }

    private suspend fun onPosition(position: Position) {
        saved[SAVED_POSITION] = position.point.run { doubleArrayOf(x, y, level.id.toDouble(), position.accuracy) }
        val now = content ?: return
        val nearby = now.places
            .filter { it.point.level == position.point.level && it.kind !in withoutSign }
            .minByOrNull { it.point.planDistanceTo(position.point) }
        val movedFloor = now.position != null && now.position.point.level != position.point.level
        change { copy(position = position, nearby = nearby, level = if (movedFloor && sheet == Sheet.Home) position.point.level else level) }
        if (session != null) guide(position) else refreshTimes()
    }

    /** Walking times for all lists. A few steps do not matter for them. */
    private fun refreshTimes() {
        val now = content ?: return
        val point = now.position?.point ?: return
        val last = timedAt
        if (session != null || last != null && last.level == point.level && last.planDistanceTo(point) < TIMES_METRES) return
        timedAt = point
        timing?.cancel()
        timing = viewModelScope.launch {
            val reach = reachFrom(point, now.settings.stepFree) ?: return@launch
            val seconds = withContext(compute) {
                buildMap {
                    for (place in now.places) {
                        if (place.id in closed) continue
                        reach.metresTo(place.point)?.let { put(place.id, it / speed.value) }
                    }
                }
            }
            change { copy(seconds = seconds) }
        }
    }

    private var lastReach: Triple<MapPoint, Boolean, Reach?>? = null
    private val reachLock = Mutex()

    private suspend fun reachFrom(point: MapPoint, stepFree: Boolean): Reach? = reachLock.withLock {
        lastReach?.takeIf { it.first == point && it.second == stepFree }?.let { return it.third }
        withContext(compute) { router.reach(point, stepFree) }.also { lastReach = Triple(point, stepFree, it) }
    }

    // On the way

    /** Checks once whether the place is open, then starts. */
    fun start() {
        val destination = content?.sheet as? Sheet.Destination ?: return
        val way = destination.way as? Way.Found ?: return
        if (way.isChecking) return
        routing?.cancel()
        routing = viewModelScope.launch {
            updateWay(destination, way.copy(isChecking = true))
            val answer = if (destination.place.id > 0) data.reachability.check(destination.place.id, destination.stepFree) else Reachability.Open
            when {
                answer != Reachability.Closed -> {
                    begin(destination.copy(way = way), way.summary)
                    if (answer == Reachability.Unknown) change { copy(event = event(Event.Kind.NotChecked)) }
                }
                destination.category != null -> {
                    if (destination.stepFree) closedWithoutStairs += destination.place.id else closed = closed + destination.place.id
                    openCategory(destination.category)
                    change { copy(event = event(Event.Kind.ClosedNextOne)) }
                }
                else -> updateWay(destination, Way.None(destination.stepFree))
            }
        }
    }

    private suspend fun begin(destination: Sheet.Destination, summary: RouteSummary) {
        destination.from?.let { positioning.setPosition(Position(it.point, NEXT_TO_METRES)) }
        val position = positioning.position.value ?: return
        session = GuidanceSession(summary.route, content?.places.orEmpty(), speed, clock.now())
        val first = summary.route.points.first()
        change {
            copy(
                level = first.level,
                sheet = Sheet.Navigation(
                    destination = destination.copy(from = null),
                    route = summary,
                    on = OnTheWay(0, first, position.accuracy, 0.0, summary.route.metres, 0.0, clock.now(), null, null, null, false, false, 0),
                ),
            )
        }
        guide(position)
    }

    private suspend fun guide(position: Position) {
        val session = session ?: return
        val sheet = content?.sheet as? Sheet.Navigation ?: return
        val guidance = session.update(position, positioning.heading.value, clock.now())
        val progress = guidance.progress
        if (progress.arrived) return arrive(sheet.destination.place)
        if (progress.decision == Decision.Reroute) return reroute(sheet, position)
        show(sheet, guidance, position)
        guidance.leftChangeAt?.let { positioning.setPosition(Position(it, AFTER_CHANGE_METRES)) }
    }

    private fun show(sheet: Sheet.Navigation, guidance: Guidance, position: Position) {
        val progress = guidance.progress
        val route = sheet.route.route
        val byHand = !positioning.countsSteps.value
        change {
            val before = this.sheet as? Sheet.Navigation ?: return@change this
            copy(
                // Follows the visitor from floor to floor, but not if they look at another one on purpose.
                level = if (before.on.shown.level != progress.shown.level) progress.shown.level else level,
                sheet = sheet.copy(
                    on = OnTheWay(
                        step = progress.step,
                        shown = progress.shown,
                        accuracy = position.accuracy,
                        metresToChange = progress.metresToChange,
                        metresLeft = progress.metresLeft,
                        secondsLeft = guidance.secondsLeft,
                        arrival = guidance.arrival,
                        bearing = progress.bearing,
                        turn = guidance.turn?.let { turn ->
                            when (turn) {
                                TurnHint.Ahead -> null
                                TurnHint.Left -> Turn.Left
                                TurnHint.Right -> Turn.Right
                                TurnHint.Around -> Turn.Around
                            }
                        },
                        landmark = guidance.landmark,
                        byHand = byHand,
                        isLost = progress.decision == Decision.AskPosition,
                        walkedTo = route.pointsWithin(progress.along),
                    ),
                ),
                event = if (guidance.isAligned) event(Event.Kind.Aligned) else event,
            )
        }
    }

    private suspend fun reroute(sheet: Sheet.Navigation, position: Position) {
        val reach = reachFrom(position.point, sheet.destination.stepFree)
        val route = withContext(compute) { reach?.routeTo(sheet.destination.place.point) } ?: return
        if (session == null) return
        val places = content?.places.orEmpty()
        val summary = withContext(compute) { route.summary(places) }
        val next = GuidanceSession(route, places, speed, clock.now())
        session = next
        show(sheet.copy(route = summary), next.update(position, positioning.heading.value, clock.now()), position)
        change { copy(level = position.point.level, event = event(Event.Kind.Rerouted)) }
    }

    private fun arrive(place: Place) {
        endSession()
        saved[SAVED_PLACE] = null
        change { copy(sheet = Sheet.Arrived(place), level = place.point.level, event = event(Event.Kind.Arrived)) }
    }

    /** «I am upstairs», or «Next» if nobody counts steps. */
    fun confirmStep() {
        val session = session ?: return
        val sheet = content?.sheet as? Sheet.Navigation ?: return
        val isLast = sheet.on.step == sheet.route.route.steps.lastIndex
        val point = session.confirmStep()
        positioning.setPosition(Position(point, AFTER_CHANGE_METRES))
        if (isLast) arrive(sheet.destination.place)
    }

    /** The visitor is still where the app thinks. */
    fun confirmPosition() {
        val sheet = content?.sheet as? Sheet.Navigation ?: return
        positioning.setPosition(Position(sheet.on.shown, NEXT_TO_METRES))
    }

    private fun endSession() {
        if (session == null) return
        session = null
        saveSpeed()
        timedAt = null
    }

    private fun saveSpeed() {
        val learned = speed.value
        viewModelScope.launch { data.settings.update { it.copy(walkingSpeed = learned) } }
    }

    // The map

    fun showLevel(level: Level) = change { copy(level = level) }

    fun toggleNames() {
        viewModelScope.launch { data.settings.update { it.copy(allNames = !it.allNames) } }
    }

    // Links from other apps

    /** Opens a c3nav link, a link of this app or a text with one in it. Nothing starts by itself. */
    fun openLink(text: String) {
        viewModelScope.launch {
            val now = state.first { it is MapUiState.Content } as MapUiState.Content
            val link = parseMapLink(text) ?: findMapLink(text)
            val place = link?.target?.let { now.resolve(it) }
            when {
                now.sheet is Sheet.Navigation -> change { copy(otherTarget = OtherTarget(text, place)) }
                link == null || place == null -> openUnknown(link, text)
                else -> openLink(link, place)
            }
        }
    }

    private fun openUnknown(link: MapLink?, text: String) {
        val words = (link?.target as? LinkTarget.Slug)?.value?.replace('-', ' ') ?: text.take(MOST_QUERY).takeIf { "://" !in it }.orEmpty()
        change { copy(search = Search(), event = event(Event.Kind.UnknownPlace)) }
        search(words)
    }

    private fun openLink(link: MapLink, place: Place) {
        val now = content ?: return
        val from = link.from?.let { now.resolve(it) }
        show(
            Sheet.Destination(
                place = place,
                stepFree = link.stepFree || now.settings.stepFree,
                from = from?.let { Origin(it.name, it.point) },
                startsAt = link.startsAt?.let(Instant::fromEpochSeconds),
            ),
        )
    }

    /** Answers whether to give up the current way for a link. */
    fun changeTarget(accept: Boolean) {
        val other = content?.otherTarget ?: return
        change { copy(otherTarget = null) }
        if (!accept) return
        endSession()
        change { copy(sheet = Sheet.Home) }
        openLink(other.link)
    }

    private fun MapUiState.Content.resolve(target: LinkTarget): Place? = when (target) {
        is LinkTarget.Slug -> places.firstOrNull { it.slug.equals(target.value, ignoreCase = true) }
            ?: target.value.toIntOrNull()?.let { id -> places.firstOrNull { it.id == id } }
        is LinkTarget.Spot -> spot(target.point)
    }

    /** A bare point of the plan, named after what is next to it. */
    private fun MapUiState.Content.spot(point: MapPoint): Place {
        val next = places.filter { it.point.level == point.level && it.kind !in withoutSign }.minByOrNull { it.point.planDistanceTo(point) }
        return Place(
            id = SPOT,
            slug = "c:${point.level.shortName.lowercase()}:${point.x}:${point.y}",
            name = LocalizedText("Bei ${next?.name?.de ?: "?"}", "Near ${next?.name?.en ?: "?"}"),
            area = LocalizedText("Punkt auf der Karte", "Spot on the map").let { area ->
                next?.hall?.let { LocalizedText("${area.de}, ${it.de}", "${area.en}, ${it.en}") } ?: area
            },
            kind = PlaceKind.Other,
            point = point,
            gridSquare = next?.gridSquare,
        )
    }

    // Helpers

    /** After the system ended the process, the open place and the position come back, but no navigation. */
    private suspend fun restore() {
        saved.get<DoubleArray>(SAVED_POSITION)?.let { (x, y, level, accuracy) ->
            val point = MapPoint(x, y, Level.ofId(level.toInt()) ?: return@let)
            if (positioning.position.value == null) positioning.setPosition(Position(point, accuracy + RESTORED_METRES))
        }
        positioning.position.value?.let {
            change { copy(level = it.point.level, focus = focusOn(listOf(it.point))) }
            onPosition(it)
        }
        val place = saved.get<Int>(SAVED_PLACE)?.let { id -> content?.places?.firstOrNull { it.id == id } } ?: return
        show(Sheet.Destination(place, stepFree = content?.settings?.stepFree == true))
    }

    private fun change(block: MapUiState.Content.() -> MapUiState.Content) =
        state.update { if (it is MapUiState.Content) it.block() else it }

    /** As long as the position is unknown, the map shows the whole ground floor. */
    private fun overviewOf(places: List<Place>) =
        places.filter { it.kind == PlaceKind.Building && it.point.level == Level.Ground }.map { it.point }

    private fun focusOn(points: List<MapPoint>) = Focus(++ids, points)

    private fun event(kind: Event.Kind) = Event(++ids, kind)

    private companion object {
        const val SAVED_PLACE = "place"
        const val SAVED_POSITION = "position"
        const val SPOT = -1
        const val MOST_RESULTS = 40
        const val MOST_QUERY = 60
        const val NEARBY = 8
        const val NEXT_TO_METRES = 4.0
        const val AFTER_CHANGE_METRES = 5.0
        const val RESTORED_METRES = 10.0
        const val TIMES_METRES = 8.0

        /** Kinds that nobody recognises as «this is next to me». */
        val withoutSign = setOf(PlaceKind.Building, PlaceKind.Gate, PlaceKind.Room, PlaceKind.Other)
    }
}
