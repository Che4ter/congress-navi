package app.congressnavi.feature.map

import app.congressnavi.core.data.Settings
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.TurnHint
import app.congressnavi.core.model.slug
import kotlin.time.Instant

/** The whole screen. */
sealed interface MapUiState {
    data object Loading : MapUiState

    data class Content(
        val floors: Map<Level, FloorMap>,
        val places: List<Place>,
        val settings: Settings = Settings(),
        /** The floor on the screen. */
        val level: Level = Level.Ground,
        val position: Position? = null,
        /** The closest place with a name, to say where the visitor is. */
        val nearby: Place? = null,
        /** The phone is surely not at the congress. */
        val isAway: Boolean = false,
        /** The phone listens for access points or waits for c3nav, because the visitor asked. */
        val isLocating: Boolean = false,
        /** Walking time in seconds by place. Places without a known way are missing. */
        val seconds: Map<Int, Double> = emptyMap(),
        val sheet: Sheet = Sheet.Home,
        val search: Search? = null,
        /** Another app wants to go somewhere else while the visitor is on the way. */
        val otherTarget: OtherTarget? = null,
        val focus: Focus? = null,
        val event: Event? = null,
    ) : MapUiState {
        /** The starred spots of the plan as places, see [isSpot]. */
        val favoriteSpots: List<Place> by lazy(LazyThreadSafetyMode.PUBLICATION) { settings.favoriteSpots.map { spot(it.point) } }
        val favorites: List<Place> get() = settings.favorites.mapNotNull(::place) + favoriteSpots
        val recent: List<Place> get() = (settings.recent - settings.favorites.toSet()).mapNotNull(::place)

        /** Places that many know, for somebody who does not see what is around. */
        val landmarks: List<Place> get() = places.filter { it.kind == PlaceKind.Help || it.kind == PlaceKind.Stage }

        /** The way on the map, planned or under way. */
        val route: Route? get() = when (sheet) {
            is Sheet.Navigation -> sheet.route.route
            is Sheet.Destination -> (sheet.way as? Way.Found)?.summary?.route
            else -> null
        }

        fun isFavorite(place: Place): Boolean = if (place.isSpot) favoriteSpots.any { it.id == place.id } else place.id in settings.favorites

        /** Places of a floor that somebody next to them recognises. */
        internal fun recognisable(level: Level): List<Place> = places.filter { it.point.level == level && it.kind !in withoutSign }

        /** A bare point of the plan in the hall of what is next to it, see [isSpot]. A favorite has the name that the visitor gave it. */
        internal fun spot(point: MapPoint): Place {
            val nothing = LocalizedText("", "")
            val next = recognisable(point.level).minByOrNull { it.point.planDistanceTo(point) }
            // Every spot needs its own number, and those of c3nav are positive.
            val id = point.slug.hashCode() or Int.MIN_VALUE
            val own = settings.favoriteSpots.firstOrNull { it.isAt(point) }?.name.orEmpty()
            return Place(
                id = id,
                slug = point.slug,
                name = if (own.isEmpty()) next?.name ?: nothing else LocalizedText(own, own),
                area = next?.area ?: nothing,
                kind = PlaceKind.Other,
                point = point,
                gridSquare = next?.gridSquare,
                isUnnamed = own.isEmpty(),
            )
        }

        /** The open card shows the name that its spot has now, also if somebody changed it while the app looked for the way. */
        internal fun withCurrentName(): Content = when (sheet) {
            is Sheet.Destination -> copy(sheet = sheet.withCurrentName())
            is Sheet.Navigation -> copy(sheet = sheet.copy(destination = sheet.destination.withCurrentName()))
            else -> this
        }

        private fun Sheet.Destination.withCurrentName() = if (place.isSpot) copy(place = spot(place.point)) else this

        private fun place(id: Int) = places.firstOrNull { it.id == id }
    }
}

/** Kinds that nobody recognises as «this is next to me». */
private val withoutSign = setOf(PlaceKind.Building, PlaceKind.Gate, PlaceKind.Room, PlaceKind.Other)

/** A bare point from a link or the map. Its name and hall belong to the place next to it, and c3nav does not know it. */
internal val Place.isSpot: Boolean get() = id < 0

/** What the lower part of the screen shows. */
sealed interface Sheet {
    data object Home : Sheet

    /** A place and the way to it. */
    data class Destination(
        val place: Place,
        /** Set if the visitor asked for any place of this kind. */
        val category: PlaceCategory? = null,
        val stepFree: Boolean = false,
        /** Start of the way, if a link asked for another one than the position. */
        val from: Place? = null,
        val startsAt: Instant? = null,
        /** The visitor was already on the way and only corrected the position, so it goes on by itself. */
        val resumes: Boolean = false,
        val way: Way = Way.Searching,
    ) : Sheet

    /** Asks what is next to the visitor. */
    data class PickPosition(val nearby: List<Place>, val back: Destination?) : Sheet

    data class Navigation(val destination: Destination, val route: RouteSummary, val on: OnTheWay) : Sheet

    data class Arrived(val place: Place) : Sheet
}

/** The way of a [Sheet.Destination]. */
sealed interface Way {
    data object Searching : Way

    /** The app does not know where the visitor is. */
    data object NeedsStart : Way

    data class Found(
        val summary: RouteSummary,
        val seconds: Double,
        val arrival: Instant,
        /** c3nav is asked right now whether the place is open. */
        val isChecking: Boolean = false,
        /** The place is newer than the map in the app. */
        val isOutdated: Boolean = false,
    ) : Way

    /** There is none, as far as anybody knows. If [isOutdated], the place is newer than the map in the app. */
    data class None(val withoutStairs: Boolean, val isOutdated: Boolean = false) : Way
}

/** A route with what the screen says about each step. */
data class RouteSummary(val route: Route, val halls: List<List<LocalizedText>>)

/** The changing part of a navigation. */
data class OnTheWay(
    val shown: MapPoint,
    val accuracy: Double,
    val metresLeft: Double,
    val arrival: Instant,
    val step: Int = 0,
    val metresToChange: Double = 0.0,
    val secondsLeft: Double = 0.0,
    /** Direction to go on the plan. */
    val bearing: Double? = null,
    val turn: TurnHint? = null,
    val landmark: Place? = null,
    /** Nobody counts steps, so the visitor taps through the way. */
    val byHand: Boolean = false,
    /** The position is too vague to guide anybody. */
    val isLost: Boolean = false,
    /** The target or the stairs are so close that the visitor may be there before the app knows. */
    val isClose: Boolean = false,
    /** Points of the route behind the visitor. */
    val walkedTo: Int = 0,
)

/** The search over the whole screen. */
data class Search(
    val query: String = "",
    val results: List<Place> = emptyList(),
    /** A result becomes the position instead of the destination. */
    val forPosition: Boolean = false,
    /** Shows all places of a category without a query. */
    val category: PlaceCategory? = null,
    /** What to go on with once the position is known. */
    val back: Sheet.Destination? = null,
)

/** The new target of a link. */
data class OtherTarget(val link: String, val place: Place)

/** Where the map should look. Each new [id] moves it once. */
data class Focus(val id: Int, val points: List<MapPoint>)

/** Something that happens once, with a short text or a vibration. */
data class Event(val id: Int, val kind: Kind) {
    enum class Kind { PositionSet, Rerouted, Aligned, Arrived, ClosedNextOne, ClosedAfterAll, NotChecked, UnknownPlace, StepsDenied, Away, NotHere, Located, WifiDenied, WifiOff, WifiNone, WifiBusy, WifiThrottled, WifiUnknown, WifiFailed }
}
