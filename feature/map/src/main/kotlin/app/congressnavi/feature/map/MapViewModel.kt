package app.congressnavi.feature.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.congressnavi.core.data.ClosedPlaces
import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.Located
import app.congressnavi.core.data.Reachability
import app.congressnavi.core.data.addRecent
import app.congressnavi.core.data.removeFavorite
import app.congressnavi.core.data.saveFavorite
import app.congressnavi.core.data.toggleFavorite
import app.congressnavi.core.model.AFTER_STAIRS_METRES
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Decision
import app.congressnavi.core.model.Guidance
import app.congressnavi.core.model.GuidanceSession
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.LinkTarget
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapLink
import app.congressnavi.core.model.MapPack
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.PRECISE_METRES
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceIndex
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Reach
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.Router
import app.congressnavi.core.model.VAGUE_METRES
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.model.WalkingSpeed
import app.congressnavi.core.model.agree
import app.congressnavi.core.model.findMapLink
import app.congressnavi.core.model.nearestOf
import app.congressnavi.core.model.ownLink
import app.congressnavi.core.model.parseMapLink
import app.congressnavi.core.model.slug
import app.congressnavi.core.model.spotOf
import app.congressnavi.core.positioning.FORGET_POSITION_AFTER
import app.congressnavi.core.positioning.KnownPosition
import app.congressnavi.core.positioning.Positioning
import app.congressnavi.core.positioning.Venue
import app.congressnavi.core.positioning.Wifi
import app.congressnavi.core.positioning.WifiScan
import app.congressnavi.core.positioning.afterPause
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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

/** Finds places and leads there. Everything works without a network. */
class MapViewModel(
    private val data: DataContainer,
    private val positioning: Positioning,
    private val venue: Venue,
    private val wifi: Wifi,
    private val clock: Clock,
    private val saved: SavedStateHandle,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val state = MutableStateFlow<MapUiState>(MapUiState.Loading)
    val uiState: StateFlow<MapUiState> = state.asStateFlow()

    /** Where the phone points on the plan, many times per second. */
    val heading: StateFlow<Double?> = positioning.heading
    val isCompassSilent: StateFlow<Boolean> = positioning.isCompassSilent

    private lateinit var pack: MapPack
    private lateinit var router: Router

    /** Where steps can lead, also on stairs. */
    private lateinit var stepGrid: WalkGrid
    private lateinit var speed: WalkingSpeed
    private var closed = ClosedPlaces()
    private var isVisible = false
    private var hiddenAt: Instant? = null
    private var trustedPause = LONG_PAUSE

    /** How many searches by Wi-Fi run right now. */
    private var searches = 0

    /** When c3nav last found the visitor. */
    private var wifiAt = Instant.DISTANT_PAST

    /** When the position last changed. */
    private var movedAt = Instant.DISTANT_PAST

    /** The app cannot go on without an answer to «Are you still here?». */
    private var mustConfirm = false
    private var isRerouting = false
    private lateinit var index: PlaceIndex
    private var session: GuidanceSession? = null
    private var routing: Job? = null
    private var timing: Job? = null

    /** What the walking times on the screen belong to. */
    private var timedFor: TimesFor? = null

    private var venueCheck: Job? = null

    /** The visitor tapped the location button. */
    private var locating: Job? = null

    /** Looks for the visitor by itself from time to time. */
    private var following: Job? = null

    /** The position right after Wi-Fi corrected it. As long as it is the same, nobody walked. */
    private var locatedAt: Position? = null

    /** What the phone last heard. */
    private var lastHeard: Heard? = null
    private var learning: Job? = null

    /** The visitor chose a position although the app knows that they are somewhere else. */
    private var insists = false

    /** Where the way on the card starts. */
    private var wayFrom: MapPoint? = null

    private class Heard(val accessPoints: List<AccessPoint>, val at: Instant)

    private data class TimesFor(val point: MapPoint, val stepFree: Boolean, val speed: Double, val closed: Set<Int>, val places: List<Place>, val spots: List<Place>)

    /** Done once the last place and position are back. */
    private val restored = Job()

    private val content: MapUiState.Content? get() = state.value as? MapUiState.Content

    init {
        viewModelScope.launch {
            data.places.load()
            pack = data.map()
            val places = data.places.data.value.places
            coroutineScope {
                launch(compute) { router = Router(pack.grid, pack.links, pack.oneWays) }
                launch(compute) { stepGrid = pack.grid.withStairs(pack.links.filter { it.kind != LinkKind.Elevator }) }
                launch(compute) { index = PlaceIndex(places) }
            }
            val settings = data.settings.settings.first()
            speed = WalkingSpeed(settings.walkingSpeed)
            closed = data.reachability.closed.first()
            state.value = MapUiState.Content(pack.floors, places, settings, focus = focusOn(overviewOf(places)))
            restore()
            restored.complete()
            observe()
            if (isVisible) onVisible()
        }
    }

    private fun observe() {
        viewModelScope.launch {
            data.settings.settings.drop(1).collect { settings ->
                if (session == null) speed = WalkingSpeed(settings.walkingSpeed)
                change { copy(settings = settings).withCurrentName() }
                refreshTimes()
            }
        }
        viewModelScope.launch {
            data.places.data.drop(1).collect { places ->
                index = withContext(compute) { PlaceIndex(places.places) }
                change { copy(places = places.places) }
                refreshTimes()
            }
        }
        viewModelScope.launch {
            data.reachability.closed.collect { known ->
                val target = (content?.sheet as? Sheet.Navigation)?.destination
                val wasClosed = target?.isClosed
                closed = known
                if (wasClosed == false && target.isClosed) change { copy(event = event(Event.Kind.ClosedAfterAll)) }
                refreshTimes()
            }
        }
        // One collector for all sensors, so that two of them never guide at the same time.
        viewModelScope.launch {
            combine(positioning.position.filterNotNull(), positioning.heading, positioning.countsSteps) { position, _, _ -> position }
                .collect { if (it != content?.position) onPosition(it) else guide(it) }
        }
    }

    /** The app is on the screen, so the sensors may run. */
    fun onVisible() {
        isVisible = true
        if (content == null) return
        if (session != null && hiddenAt?.let { clock.now() - it > trustedPause } == true) mustConfirm = true
        // Who knows where somebody went in that time. On the way the app asks instead.
        if (session == null && hiddenAt?.let { clock.now() - it > FORGET_POSITION_AFTER } == true) losePosition()
        hiddenAt = null
        refreshArrival()
        positioning.start(stepGrid, pack.links)
        checkVenue()
        followByWifi()
        viewModelScope.launch { data.places.refresh() }
        viewModelScope.launch { positioning.position.value?.let { guide(it) } }
    }

    fun onHidden() {
        isVisible = false
        locating?.cancel()
        following?.cancel()
        hiddenAt = clock.now()
        // Somebody who was walking most likely went on.
        trustedPause = if (clock.now() - movedAt < WALKING) SHORT_PAUSE else LONG_PAUSE
        save()
        positioning.stop()
        lastReach = null
        if (session != null) saveSpeed()
    }

    /** Starts the sensors again if the app may count steps now. Otherwise it says how to go on. */
    fun onPermissionChanged(isGranted: Boolean) {
        if (!isGranted) return change { copy(event = event(Event.Kind.StepsDenied)) }
        if (isVisible && content != null) positioning.start(stepGrid, pack.links)
    }

    // Finding

    fun openSearch() {
        // A category that was tapped just before does not count any more.
        if (content?.sheet == Sheet.Home) routing?.cancel()
        change { copy(search = Search()) }
    }

    fun closeSearch() = change { copy(search = null) }

    fun search(query: String) {
        val now = content ?: return
        val search = now.search ?: return
        val places = index.search(query) { now.seconds[it.id] }
        val halls = places.takeWhile { it.kind == PlaceKind.Building }
        // The names of the visitor come right after the halls, because nobody else knows them.
        val found = (halls + now.namedSpots(query) + places.drop(halls.size))
            // Nobody is «next to» a hall, it is far too large for a position.
            .filter { !search.forPosition || it.kind != PlaceKind.Building }
            .take(MOST_RESULTS)
        change { copy(search = search.copy(query = query, results = found, category = null)) }
    }

    /** The saved spots with a name that fits. What is around them does not count, else a hall would bring up all spots in it. */
    private fun MapUiState.Content.namedSpots(query: String): List<Place> {
        val nothing = LocalizedText("", "")
        val named = favoriteSpots.filterNot { it.isUnnamed }
        val ids = PlaceIndex(named.map { it.copy(slug = "", area = nothing, gridSquare = null) }).search(query) { seconds[it.id] }.map { it.id }
        return ids.mapNotNull { id -> named.firstOrNull { it.id == id } }
    }

    /** A place from the search, the map or a list. */
    fun choose(place: Place) {
        val search = content?.search
        if (search?.forPosition == true) {
            standAt(place, search.back)
        } else {
            open(place, needsStepFree = search?.category == PlaceCategory.AccessibleWc)
        }
    }

    /** Any spot of the map, whether there is a place or not. */
    fun chooseSpot(point: MapPoint) {
        val now = content ?: return
        // As c3nav writes it, so that a saved spot is the same one.
        spotOf(point.slug)?.let { choose(now.spot(it)) }
    }

    private fun open(place: Place, needsStepFree: Boolean = false) {
        val now = content ?: return
        if (now.sheet is Sheet.Navigation) return
        if (!place.isSpot) viewModelScope.launch { data.settings.addRecent(place.id) }
        show(Sheet.Destination(place, stepFree = now.settings.stepFree || needsStepFree))
    }

    private val Sheet.Destination.isClosed: Boolean get() = closed.isClosed(place.id, stepFree)

    /** Leads to the closest place of a kind, or lists all if the visitor surely wants a certain one or nobody knows which is close. */
    fun openCategory(category: PlaceCategory) {
        val now = content ?: return
        if (!category.interchangeable) return listCategory(category)
        val stepFree = now.settings.stepFree || category == PlaceCategory.AccessibleWc
        val point = knownPosition()?.point ?: return listCategory(category)
        routing?.cancel()
        routing = viewModelScope.launch {
            val nearest = reachFrom(point, stepFree)?.let { nearestOf(category, now.places, closed.refused(stepFree), stepFree, it) }
            if (nearest == null) listCategory(category) else show(Sheet.Destination(nearest, category, stepFree))
        }
    }

    /** All places of a kind, the closest first. */
    fun listCategory(category: PlaceCategory) {
        val now = content ?: return
        val places = now.places.filter { it.kind in category.kinds }
            .sortedWith(compareBy({ now.seconds[it.id] ?: Double.MAX_VALUE }, { now.roughMetresTo(it) }, { it.name.de }))
        change { copy(search = Search(category = category, results = places)) }
    }

    /** Without ways, for a position that is too vague for them. A change of floor counts like a long walk. */
    private fun MapUiState.Content.roughMetresTo(place: Place): Double {
        val here = position?.point ?: return 0.0
        return here.planDistanceTo(place.point) + if (here.level == place.point.level) 0.0 else OTHER_FLOOR_METRES
    }

    // The card of a place

    private fun show(destination: Sheet.Destination) {
        change { copy(sheet = destination.copy(way = Way.Searching), search = null) }
        saved[SAVED_LINK] = destination.place.ownLink(destination.stepFree, destination.startsAt?.epochSeconds)
        findWay(destination)
    }

    /** Calculates the way of the card. With [isUpdate] the map stays where it is. */
    private fun findWay(destination: Sheet.Destination, isUpdate: Boolean = false) {
        routing?.cancel()
        routing = viewModelScope.launch {
            val start = destination.from?.point ?: knownPosition()?.point
            wayFrom = start
            if (start == null) {
                updateWay(destination, Way.NeedsStart)
                change { lookAt(destination.place.point) }
                return@launch
            }
            val isOutdated = destination.place.id in data.places.data.value.newerThanMap
            val route = if (destination.isClosed) null else {
                val reach = reachFrom(start, destination.stepFree)
                withContext(compute) { reach?.routeTo(destination.place.point) }
            }
            if (route == null) {
                val withoutStairs = destination.stepFree && !closed.isClosed(destination.place.id, stepFree = false)
                updateWay(destination.copy(resumes = false), Way.None(withoutStairs, isOutdated))
                change { lookAt(destination.place.point) }
                return@launch
            }
            val places = content?.places.orEmpty()
            val seconds = route.seconds(speed.value)
            val way = Way.Found(
                summary = withContext(compute) { route.summary(places) },
                seconds = seconds,
                arrival = clock.now() + seconds.seconds,
                isOutdated = isOutdated,
            )
            if (destination.resumes) return@launch begin(destination.copy(resumes = false, way = way), way.summary)
            updateWay(destination, way)
            // Somebody who looks for a place wants to see it, even if the way starts on another floor.
            if (!isUpdate) change { copy(level = destination.place.point.level, focus = focusOn(route.points)) }
        }
    }

    /** The arrival belongs to somebody who leaves now, so it moves on with the clock as long as the card is open. */
    fun refreshArrival() = change {
        val card = sheet as? Sheet.Destination
        val way = card?.way as? Way.Found ?: return@change this
        copy(sheet = card.copy(way = way.copy(arrival = clock.now() + way.seconds.seconds)))
    }

    private fun updateWay(destination: Sheet.Destination, way: Way) = change {
        if ((sheet as? Sheet.Destination)?.place?.id == destination.place.id) copy(sheet = destination.copy(way = way)).withCurrentName() else this
    }

    /** Stars a spot or renames it. An empty [name] calls it after what is next to it. */
    fun saveSpot(spot: Place, name: String) {
        viewModelScope.launch { data.settings.saveFavorite(spot.point, name) }
    }

    /** Stars a place or takes the star away. A spot gets its star with [saveSpot]. */
    fun toggleFavorite(place: Place) {
        viewModelScope.launch { if (place.isSpot) data.settings.removeFavorite(place.point) else data.settings.toggleFavorite(place.id) }
    }

    /** With or without stairs, for this way and the next ones. */
    fun toggleStepFree() {
        val destination = content?.sheet as? Sheet.Destination ?: return
        val stepFree = !destination.stepFree
        routing?.cancel()
        routing = viewModelScope.launch {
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

    /** Back to the start screen, or to the place that the visitor wants to go to. */
    fun close() {
        val sheet = content?.sheet
        (sheet as? Sheet.PickPosition)?.back?.let { return show(it.copy(resumes = false)) }
        endSession()
        // Back to the card, so that a tap by mistake costs only one more.
        if (sheet is Sheet.Navigation) return show(sheet.destination)
        routing?.cancel()
        saved[SAVED_LINK] = null
        change { copy(sheet = Sheet.Home, search = null).run { position?.let { lookAt(it.point) } ?: this } }
        refreshTimes()
    }

    // The position

    /** Whether the position moves by itself. A phone hears no steps from somebody in a wheelchair. */
    private val followsSteps: Boolean get() = positioning.countsSteps.value && content?.settings?.onWheels != true

    /** Null if nobody knows well enough where the visitor is. Then the app asks instead of leading off from there. */
    private fun knownPosition(): Position? = positioning.position.value?.takeIf { position ->
        // Without steps the position does not get worse by itself, so it only counts for a while.
        position.accuracy < VAGUE_METRES && (followsSteps || clock.now() - movedAt < FORGET_POSITION_AFTER)
    }

    private fun place(position: Position) {
        movedAt = clock.now()
        positioning.setPosition(position)
    }

    /** Lets the visitor say where they are. On the way the target stays the same. */
    fun correctPosition() {
        val now = content ?: return
        val back = when (val sheet = now.sheet) {
            is Sheet.Navigation -> sheet.destination.copy(resumes = true)
            is Sheet.Destination -> sheet
            else -> null
        }
        endSession()
        val position = now.position
        if (position == null) {
            change { copy(search = Search(forPosition = true, back = back)) }
            return
        }
        val near = now.recognisable(position.point.level).sortedBy { it.point.planDistanceTo(position.point) }.take(NEARBY)
        change { copy(sheet = Sheet.PickPosition(near, back)).lookAt(position.point) }
    }

    /** The visitor wants to see where they are. c3nav finds them by Wi-Fi if they agreed. Without an answer the app asks. */
    fun locate() {
        checkVenue(isAsked = true)
        if (content?.settings?.wifiPositioning != true) {
            if (content?.position == null) correctPosition()
            return
        }
        if (locating?.isActive == true) return
        following?.cancel()
        locating = viewModelScope.launch {
            try {
                val problem = locateByWifi(isAsked = true)
                if (problem == null) {
                    val point = positioning.position.value?.point
                    change { copy(event = event(Event.Kind.Located)).run { if (session == null && point != null) lookAt(point) else this } }
                } else {
                    if (content?.position == null && content?.search == null) correctPosition()
                    // Somebody who is not at the congress already knows why.
                    if (content?.isAway != true) change { copy(event = event(problem)) }
                }
            } finally {
                followByWifi(startsNow = false)
            }
        }
    }

    /** Finds the visitor from time to time as long as the app is open, less often where c3nav cannot help. */
    private fun followByWifi(startsNow: Boolean = true) {
        following?.cancel()
        if (!isVisible || content?.settings?.wifiPositioning != true) return
        following = viewModelScope.launch {
            var misses = 0
            if (!startsNow) delay(WIFI_PAUSE)
            while (true) {
                if (mayHaveMoved()) misses = if (locateByWifi(isAsked = false) == null) 0 else misses + 1
                waitForNextScan(wifiPause(misses))
            }
        }
    }

    /** On the way the distances to the access points tell in between where the visitor is. */
    private suspend fun waitForNextScan(pause: Duration) {
        var left = pause
        while (session != null && left > QUICK_WIFI_PAUSE) {
            delay(QUICK_WIFI_PAUSE)
            left -= QUICK_WIFI_PAUSE
            if (mayHaveMoved()) locateByDistance()
        }
        delay(left)
    }

    private suspend fun locateByDistance() {
        val measured = wifi.measure().ifEmpty { return }
        val fix = (data.location.locate(measured) as? Located.Here)?.position ?: return
        // Without the distances c3nav only has a few of the access points to go by, and a scan hears more.
        if (fix.accuracy <= PRECISE_METRES) accept(fix, isAsked = false)
    }

    /** On the way an old position leads astray, so there a miss is no reason to wait longer. */
    private fun wifiPause(misses: Int) = when {
        session == null -> minOf(WIFI_PAUSE * (1 shl minOf(misses, 10)), LONGEST_WIFI_PAUSE)
        wifi.isLimited -> WIFI_PAUSE
        else -> QUICK_WIFI_PAUSE
    }

    /** Somebody who stands still is still at the same place, but nobody counts steps of somebody who rolls. */
    private fun mayHaveMoved(): Boolean {
        val position = positioning.position.value
        return content?.isAway != true && (position == null || mustConfirm || !followsSteps || position != locatedAt)
    }

    /** Returns null if it worked, otherwise what to tell the visitor. The button shows how long it takes. */
    private suspend fun locateByWifi(isAsked: Boolean): Event.Kind? {
        // A tap may begin before the search that it replaces has ended.
        searches++
        change { copy(isLocating = true) }
        try {
            return searchByWifi(isAsked)
        } finally {
            searches--
            change { copy(isLocating = searches > 0) }
        }
    }

    /** c3nav only gets something if there is Wi-Fi of the congress. */
    private suspend fun searchByWifi(isAsked: Boolean): Event.Kind? {
        val scan = coroutineScope {
            val guess = launch { guessByWifi(isAsked) }
            // Whatever the guess would still say is older than this.
            wifi.scan(data.location.suggested).also { guess.cancel() }
        }
        val heard = when (scan) {
            is WifiScan.Heard -> scan.accessPoints
            WifiScan.NotAllowed -> return Event.Kind.WifiDenied
            WifiScan.TurnedOff -> return Event.Kind.WifiOff
            WifiScan.Busy -> return if (wifi.isLimited) Event.Kind.WifiThrottled else Event.Kind.WifiBusy
        }
        if (heard.isEmpty()) return Event.Kind.WifiNone
        lastHeard = Heard(heard, clock.now())
        // Also asks c3nav where the phone knows better, so that a log can compare the two.
        val answer = data.location.locate(heard)
        val fix = recognise(heard) ?: when (answer) {
            is Located.Here -> answer.position
            Located.Unknown -> return Event.Kind.WifiUnknown
            Located.Failed -> return Event.Kind.WifiFailed
        }
        val before = positioning.position.value
        val isConfirmed = answer is Located.Here && before != null && before != locatedAt && followsSteps && positioning.heading.value != null && agree(before, answer.position)
        accept(fix, isAsked)
        val now = positioning.position.value
        if (isConfirmed && now != null) data.fingerprints.confirm(now, heard)
        return null
    }

    /** A scan takes seconds. If nobody knows where the visitor is, what Android heard shortly before shows them at once. */
    private suspend fun guessByWifi(isAsked: Boolean) {
        fun isNeeded() = session == null && knownPosition() == null
        if (!isNeeded() || lastHeard?.let { clock.now() - it.at < OWN_SCAN } == true) return
        val recent = wifi.recent() ?: return
        val fix = (data.location.locate(recent.accessPoints) as? Located.Here)?.position ?: return
        // The visitor may have said it themselves meanwhile.
        if (!isNeeded()) return
        accept(fix.copy(accuracy = fix.accuracy + recent.age.inWholeSeconds * WALKING_SPEED), isAsked = true)
        val point = positioning.position.value?.point
        if (isAsked && point != null) change { if (sheet == Sheet.Home) lookAt(point) else this }
    }

    /** Takes in where Wi-Fi found the visitor, unless the steps speak against it. */
    private suspend fun accept(fix: Position, isAsked: Boolean) {
        // Whoever hears these access points is here, whatever Android thinks.
        venueCheck?.cancel()
        insists = false
        change { copy(isAway = false) }
        val isTaken = positioning.correct(fix.copy(point = router.nearestStart(fix.point) ?: fix.point), isAsked)
        // Otherwise only the next answer can tell who is right, also for somebody who stands still.
        locatedAt = positioning.position.value.takeIf { isTaken }
        wifiAt = clock.now()
        // This answers «Are you still here?» as well.
        if (isTaken && mustConfirm) {
            mustConfirm = false
            positioning.position.value?.let { guide(it) }
        }
        (content?.sheet as? Sheet.Destination)?.takeIf { it.way == Way.NeedsStart }?.let(::show)
    }

    private val learnsPlaces: Boolean get() = content?.settings?.run { learnsPlaces && wifiPositioning == true } == true

    private suspend fun recognise(heard: List<AccessPoint>): Position? = if (learnsPlaces) data.fingerprints.recognise(heard) else null

    /** Remembers what the phone hears where the visitor says that they are. */
    private fun learn(position: Position) {
        learning?.cancel()
        if (!learnsPlaces) return
        learning = viewModelScope.launch {
            val heard = lastHeard?.takeIf { clock.now() - it.at < STILL_HERE }?.accessPoints
                ?: (wifi.scan(data.location.suggested) as? WifiScan.Heard)?.accessPoints
            // Somebody who walked on meanwhile heard something of another place.
            if (heard != null && positioning.position.value?.point == position.point) data.fingerprints.learn(position, heard)
        }
    }

    /** Whether Android makes the app wait between two scans. Somebody can end that in the settings of Android. */
    val isWifiThrottled: Boolean get() = wifi.isLimited

    /** The visitor lets c3nav find them, or not. */
    fun useWifi(on: Boolean) {
        change { copy(settings = settings.copy(wifiPositioning = on)) }
        viewModelScope.launch { data.settings.update { it.copy(wifiPositioning = on) } }
        if (!on) locating?.cancel()
        followByWifi()
    }

    /** The visitor is not at the congress, or no longer. */
    fun forgetPosition() {
        insists = false
        locating?.cancel()
        following?.cancel()
        losePosition()
        change { if (sheet == Sheet.Home) copy(focus = focusOn(overviewOf(places)), level = Level.Ground) else this }
    }

    /** Whoever tried the app at home does not stand in the hall. But a place chosen after all stays, to plan ways. */
    private fun checkVenue(isAsked: Boolean = false) {
        if (session != null || (venueCheck?.isActive == true && !isAsked)) return
        venueCheck?.cancel()
        venueCheck = viewModelScope.launch {
            val isAway = venue.isAway()
            change { copy(isAway = isAway) }
            if (!isAway || insists || session != null) return@launch
            if (content?.position != null) {
                losePosition()
                change { copy(event = event(Event.Kind.Away)) }
            } else if (isAsked) {
                change { copy(event = event(Event.Kind.NotHere)) }
            }
        }
    }

    private fun losePosition() {
        positioning.forget()
        saved[SAVED_POSITION] = null
        lastReach = null
        change { copy(position = null, nearby = null) }
        when (val sheet = content?.sheet) {
            is Sheet.PickPosition -> if (sheet.back != null) show(sheet.back.copy(resumes = false)) else change { copy(sheet = Sheet.Home) }
            is Sheet.Destination -> if (sheet.from == null) show(sheet)
            else -> Unit
        }
        refreshTimes()
    }

    fun searchPosition() = change {
        copy(search = Search(forPosition = true, back = (sheet as? Sheet.PickPosition)?.back))
    }

    /** The visitor stands next to [place]. */
    fun standAt(place: Place) = standAt(place, (content?.sheet as? Sheet.PickPosition)?.back)

    private fun standAt(place: Place, back: Sheet.Destination?) {
        insists = content?.isAway == true || venueCheck?.isActive == true
        // An answer for the time before does not count any more.
        locating?.cancel()
        val position = Position(router.nearestStart(place.point) ?: place.point, if (place.kind == PlaceKind.Stage) IN_HALL_METRES else NEXT_TO_METRES)
        place(position)
        learn(position)
        change { copy(search = null, level = place.point.level, event = event(Event.Kind.PositionSet)) }
        if (back != null) show(back.copy(from = null)) else change { copy(sheet = Sheet.Home).lookAt(place.point) }
    }

    private suspend fun onPosition(position: Position) {
        movedAt = clock.now()
        save()
        val now = content ?: return
        val nearby = now.recognisable(position.point.level).minByOrNull { it.point.planDistanceTo(position.point) }
        val movedFloor = now.position != null && now.position.point.level != position.point.level
        change { copy(position = position, nearby = nearby, level = if (movedFloor && sheet == Sheet.Home) position.point.level else level) }
        if (session != null) return guide(position)
        refreshTimes()
        followVisitor(now.sheet, position.point)
    }

    /** Somebody who walks on with the card open gets the way from the new spot. */
    private fun followVisitor(sheet: Sheet, point: MapPoint) {
        if (sheet !is Sheet.Destination || sheet.from != null || (sheet.way as? Way.Found)?.isChecking != false) return
        if (wayFrom?.isNear(point) == false && knownPosition() != null) findWay(sheet, isUpdate = true)
    }

    private fun MapPoint.isNear(other: MapPoint) = level == other.level && planDistanceTo(other) < NEAR_METRES

    private fun save() {
        saved[SAVED_POSITION] = positioning.lastKnown(followsSteps)?.run {
            val source = if (bySteps) BY_STEPS else if (byWifi) BY_WIFI else BY_HAND
            val times = listOf(clock.now().toEpochMilliseconds(), age.inWholeMilliseconds)
            position.point.run { doubleArrayOf(x, y, level.id.toDouble(), position.accuracy) } + times.map(Long::toDouble) + source
        }
    }

    /** Walking times for all lists. A few steps do not matter for them. */
    private fun refreshTimes() {
        val now = content ?: return
        if (session != null) return
        val point = knownPosition()?.point
        val last = timedFor
        val next = point?.let { TimesFor(it, now.settings.stepFree, speed.value, closed.refused(now.settings.stepFree), now.places, now.favoriteSpots) }
        if (next == last || next != null && last != null && last.point.isNear(next.point) && last == next.copy(point = last.point)) return
        timedFor = next
        timing?.cancel()
        if (next == null) return change { copy(seconds = emptyMap()) }
        timing = viewModelScope.launch {
            val reach = reachFrom(next.point, next.stepFree) ?: return@launch
            val seconds = withContext(compute) {
                buildMap {
                    for (place in next.places + next.spots) {
                        if (place.id in next.closed) continue
                        reach.metresTo(place.point)?.let { put(place.id, it / next.speed) }
                    }
                }
            }
            change { copy(seconds = seconds) }
        }
    }

    /** The ways to every place from one spot. That takes some 20 megabytes, so it goes when nobody needs it. */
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
            val answer = if (!destination.place.isSpot) data.reachability.check(destination.place.id, destination.stepFree) else Reachability.Open
            // Somebody who opened a list or picks the position meanwhile looks for something else.
            val now = content
            if (now?.search != null || (now?.sheet as? Sheet.Destination)?.place?.id != destination.place.id) return@launch updateWay(destination, way)
            when {
                answer != Reachability.Closed -> {
                    begin(destination.copy(way = way), way.summary)
                    if (answer == Reachability.Unknown) change { copy(event = event(Event.Kind.NotChecked)) }
                }
                destination.category != null -> {
                    closed = closed.plus(destination.place.id, destination.stepFree)
                    openCategory(destination.category)
                    change { copy(event = event(Event.Kind.ClosedNextOne)) }
                }
                else -> updateWay(destination, Way.None(destination.stepFree))
            }
        }
    }

    private suspend fun begin(destination: Sheet.Destination, planned: RouteSummary) {
        // The start of a link only counts if the app does not know better.
        if (knownPosition() == null) destination.from?.let { place(Position(it.point, NEXT_TO_METRES)) }
        val position = knownPosition() ?: return updateWay(destination, Way.NeedsStart)
        val places = content?.places.orEmpty()
        val planFrom = destination.from?.point ?: wayFrom
        val summary = if (planFrom?.isNear(position.point) == true) {
            planned
        } else {
            routeFrom(position.point, destination)?.let { withContext(compute) { it.summary(places) } }
                ?: return updateWay(destination, Way.None(destination.stepFree))
        }
        mustConfirm = false
        lastReach = null
        session = GuidanceSession(summary.route, places, speed, clock.now())
        val start = OnTheWay(summary.route.points.first(), position.accuracy, summary.route.metres, clock.now())
        change { copy(level = start.shown.level, sheet = Sheet.Navigation(destination.copy(from = null), summary, start)).withCurrentName() }
        guide(position)
        followByWifi()
    }

    private suspend fun guide(position: Position) {
        val session = session ?: return
        val sheet = content?.sheet as? Sheet.Navigation ?: return
        if (isRerouting) return
        val guidance = session.update(position, positioning.heading.value, clock.now())
        val progress = guidance.progress
        if (!mustConfirm) {
            if (progress.arrived) return arrive(sheet.destination.place)
            if (progress.decision == Decision.Reroute) return reroute(sheet, guidance, position)
        }
        showProgress(sheet, guidance, position)
        guidance.leftChangeAt?.let { place(Position(it, AFTER_STAIRS_METRES)) }
    }

    private fun showProgress(sheet: Sheet.Navigation, guidance: Guidance, position: Position) {
        val progress = guidance.progress
        val route = sheet.route.route
        // Steps without a direction lead nowhere, so then the visitor taps through the way as well.
        val byHand = !followsSteps || positioning.heading.value == null
        // Only as long as Wi-Fi checks it. Otherwise the app would confirm itself after a wrong start.
        val isChecked = !mustConfirm && clock.now() - wifiAt < WIFI_COUNTS_FOR
        positioning.follow(route)
        positioning.expect(progress.bearing.takeIf { isChecked && route.steps[progress.step] is RouteStep.Walk })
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
                        turn = guidance.turn,
                        landmark = guidance.landmark,
                        byHand = byHand,
                        isLost = mustConfirm || !byHand && progress.decision == Decision.AskPosition,
                        isClose = route.steps[progress.step] is RouteStep.Walk && progress.metresToChange < maxOf(CLOSE_METRES, position.accuracy),
                        walkedTo = route.pointsWithin(progress.along),
                    ),
                ),
                event = if (guidance.isAligned) event(Event.Kind.Aligned) else event,
            )
        }
    }

    private suspend fun reroute(sheet: Sheet.Navigation, guidance: Guidance, position: Position) {
        val old = session
        isRerouting = true
        try {
            val route = routeFrom(position.point, sheet.destination)
            val places = content?.places.orEmpty()
            val summary = route?.let { withContext(compute) { it.summary(places) } }
            if (session !== old) return
            if (summary == null) {
                // Most likely the position is wrong.
                mustConfirm = true
                return showProgress(sheet, guidance, position)
            }
            val next = GuidanceSession(summary.route, places, speed, clock.now())
            session = next
            showProgress(sheet.copy(route = summary), next.update(position, positioning.heading.value, clock.now()), position)
            change { copy(level = position.point.level, event = event(Event.Kind.Rerouted)) }
        } finally {
            isRerouting = false
        }
    }

    private suspend fun routeFrom(point: MapPoint, destination: Sheet.Destination): Route? {
        val reach = reachFrom(point, destination.stepFree)
        // Nobody needs the ways to all other places while walking.
        lastReach = null
        return withContext(compute) { reach?.routeTo(destination.place.point) }
    }

    private fun arrive(place: Place) {
        endSession()
        saved[SAVED_LINK] = null
        change { copy(sheet = Sheet.Arrived(place), event = event(Event.Kind.Arrived)).lookAt(place.point) }
    }

    /** «I am upstairs», or «Next» if nobody counts steps. */
    fun confirmStep() {
        val session = session ?: return
        val sheet = content?.sheet as? Sheet.Navigation ?: return
        val steps = sheet.route.route.steps
        val isLast = sheet.on.step == steps.lastIndex
        var point = session.confirmStep()
        // Close to the stairs the button already means the other floor.
        if (!isLast && !sheet.on.byHand && steps[sheet.on.step] is RouteStep.Walk) point = session.confirmStep()
        place(Position(point, AFTER_CHANGE_METRES))
        if (isLast) arrive(sheet.destination.place)
    }

    /** The visitor is still where the app thinks. */
    fun confirmPosition() {
        val sheet = content?.sheet as? Sheet.Navigation ?: return
        mustConfirm = false
        val position = Position(sheet.on.shown, NEXT_TO_METRES)
        place(position)
        viewModelScope.launch { guide(position) }
    }

    private fun endSession() {
        if (session == null) return
        session = null
        positioning.expect(null)
        positioning.follow(null)
        mustConfirm = false
        saveSpeed()
        timedFor = null
    }

    private fun saveSpeed() {
        val learned = speed.value
        viewModelScope.launch { data.settings.update { it.copy(walkingSpeed = learned) } }
    }

    // The map

    fun showLevel(level: Level) = change { copy(level = level) }

    fun setTurnsAlong(turns: Boolean) {
        viewModelScope.launch { data.settings.update { it.copy(turnsAlong = turns) } }
    }

    fun toggleNames() {
        viewModelScope.launch { data.settings.update { it.copy(allNames = !it.allNames) } }
    }

    // Links from other apps

    /** Opens a c3nav link, a link of this app or a text with one in it. Nothing starts by itself. */
    fun openLink(text: String) {
        viewModelScope.launch {
            // What was open before must not come back over the new target.
            restored.join()
            val now = content ?: return@launch
            val link = parseMapLink(text) ?: findMapLink(text)
            val place = link?.target?.let { now.resolve(it) }
            when {
                now.isOnTheWay && place != null -> change { copy(otherTarget = OtherTarget(text, place)) }
                now.isOnTheWay -> change { copy(event = event(Event.Kind.UnknownPlace)) }
                link == null || place == null -> openUnknown(link, text)
                else -> openLink(link, place)
            }
        }
    }

    /** Also while the visitor only corrects the position and goes on afterwards. */
    private val MapUiState.Content.isOnTheWay: Boolean
        get() = sheet is Sheet.Navigation || search?.back?.resumes == true || (sheet as? Sheet.PickPosition)?.back?.resumes == true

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
                from = from,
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
        change { copy(sheet = Sheet.Home, search = null) }
        openLink(other.link)
    }

    private fun MapUiState.Content.resolve(target: LinkTarget): Place? = when (target) {
        is LinkTarget.Slug -> places.firstOrNull { it.slug.equals(target.value, ignoreCase = true) }
            ?: target.value.toIntOrNull()?.let { id -> places.firstOrNull { it.id == id } }
        is LinkTarget.Spot -> spot(target.point)
    }

    // Helpers

    /** After the system ended the process, the open place and the position come back, but no navigation. */
    private suspend fun restore() {
        saved.get<DoubleArray>(SAVED_POSITION)?.takeIf { it.size == 7 && positioning.position.value == null }?.let { values ->
            val (x, y, level, accuracy, at) = values
            val point = MapPoint(x, y, Level.ofId(level.toInt()) ?: return@let)
            val pause = clock.now() - Instant.fromEpochMilliseconds(at.toLong())
            val age = pause + values[5].toLong().milliseconds
            if (pause < Duration.ZERO || age > FORGET_POSITION_AFTER) return@let
            val position = Position(point, accuracy + RESTORED_METRES).afterPause(pause)
            positioning.restore(KnownPosition(position, age, bySteps = values[6] == BY_STEPS, byWifi = values[6] == BY_WIFI))
        }
        positioning.position.value?.let {
            change { lookAt(it.point) }
            onPosition(it)
            // It is not new only because the app is.
            movedAt = clock.now() - (positioning.lastKnown(followsSteps)?.age ?: FORGET_POSITION_AFTER)
        }
        val link = saved.get<String>(SAVED_LINK)?.let(::parseMapLink) ?: return
        openLink(link, content?.resolve(link.target) ?: return)
    }

    private fun change(block: MapUiState.Content.() -> MapUiState.Content) =
        state.update { if (it is MapUiState.Content) it.block() else it }

    /** As long as the position is unknown, the map shows the whole ground floor. */
    private fun overviewOf(places: List<Place>) =
        places.filter { it.point.level == Level.Ground }.map { it.point }

    private fun focusOn(points: List<MapPoint>) = Focus(nextId(), points)

    private fun MapUiState.Content.lookAt(point: MapPoint) = copy(level = point.level, focus = focusOn(listOf(point)))

    private fun event(kind: Event.Kind) = Event(nextId(), kind)

    /** Goes on counting after the process ended, because the screen remembers what it has already shown. */
    private fun nextId(): Int = (saved.get<Int>(SAVED_ID) ?: 0).plus(1).also { saved[SAVED_ID] = it }

    private companion object {
        const val SAVED_LINK = "link"
        const val SAVED_ID = "id"
        const val SAVED_POSITION = "position"
        const val BY_HAND = 0.0
        const val BY_STEPS = 1.0
        const val BY_WIFI = 2.0
        const val MOST_RESULTS = 40
        const val MOST_QUERY = 60
        const val NEARBY = 8
        const val NEXT_TO_METRES = 4.0
        const val OTHER_FLOOR_METRES = 100.0

        /** Nobody gets far in that time. */
        val STILL_HERE = 10.seconds
        const val IN_HALL_METRES = 12.0
        const val AFTER_CHANGE_METRES = 5.0
        const val CLOSE_METRES = 10.0
        const val RESTORED_METRES = 10.0

        /** A few steps do not matter for times and for the start of a way. */
        const val NEAR_METRES = 8.0
        val LONG_PAUSE = 30.seconds

        /** Android allows four scans in two minutes, and c3nav has other visitors too. */
        val WIFI_PAUSE = 30.seconds
        val QUICK_WIFI_PAUSE = 10.seconds

        /** What Android heard in this time is most likely from the last scan of the app. */
        val OWN_SCAN = 1.minutes

        /** In metres per second. */
        const val WALKING_SPEED = 1.3

        /** Three scans. */
        val WIFI_COUNTS_FOR = 90.seconds
        val LONGEST_WIFI_PAUSE = 5.minutes
        val SHORT_PAUSE = 10.seconds
        val WALKING = 4.seconds
    }
}
