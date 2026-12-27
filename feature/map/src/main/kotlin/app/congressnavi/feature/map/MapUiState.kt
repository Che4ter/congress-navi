package app.congressnavi.feature.map

import app.congressnavi.core.data.Settings
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Route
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
        /** Walking time in seconds by place. Places without a known way are missing. */
        val seconds: Map<Int, Double> = emptyMap(),
        val sheet: Sheet = Sheet.Home,
        val search: Search? = null,
        /** Another app wants to go somewhere else while the visitor is on the way. */
        val otherTarget: OtherTarget? = null,
        val focus: Focus? = null,
        val event: Event? = null,
    ) : MapUiState {
        val favorites: List<Place> get() = settings.favorites.mapNotNull(::place)
        val recent: List<Place> get() = (settings.recent - settings.favorites.toSet()).mapNotNull(::place)

        private fun place(id: Int) = places.firstOrNull { it.id == id }
    }
}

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
        val from: Origin? = null,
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

/** Where a way starts. */
data class Origin(val name: LocalizedText?, val point: MapPoint)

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
        /** The map on the device is older than the one of c3nav. */
        val isOutdated: Boolean = false,
    ) : Way

    /** There is none, as far as anybody knows. */
    data class None(val withoutStairs: Boolean) : Way
}

/** A route with what the screen says about each step. */
data class RouteSummary(val route: Route, val halls: List<List<LocalizedText>>)

/** The changing part of a navigation. */
data class OnTheWay(
    val step: Int,
    val shown: MapPoint,
    val accuracy: Double,
    val metresToChange: Double,
    val metresLeft: Double,
    val secondsLeft: Double,
    val arrival: Instant,
    /** Direction to go on the plan. */
    val bearing: Double?,
    val turn: Turn?,
    val landmark: Place?,
    /** Nobody counts steps, so the visitor taps through the way. */
    val byHand: Boolean,
    /** The position is too vague to guide anybody. */
    val isLost: Boolean,
    /** The target or the stairs are so close that the visitor may be there before the app knows. */
    val isClose: Boolean,
    /** Points of the route behind the visitor. */
    val walkedTo: Int,
)

enum class Turn { Left, Right, Around }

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
    val thenCategory: PlaceCategory? = null,
)

/** The new target of a link, by its name if the app knows it. */
data class OtherTarget(val link: String, val place: Place?)

/** Where the map should look. Each new [id] moves it once. */
data class Focus(val id: Int, val points: List<MapPoint>)

/** Something that happens once, with a short text or a vibration. */
data class Event(val id: Int, val kind: Kind) {
    enum class Kind { PositionSet, Rerouted, Aligned, Arrived, ClosedNextOne, ClosedAfterAll, NotChecked, UnknownPlace }
}
