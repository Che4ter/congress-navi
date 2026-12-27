package app.congressnavi.feature.map.plan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind

/** Which names the map shows right now. */
internal data class LabelRules(
    val level: Level,
    /** The place of the open card or the target. Always visible, whatever its floor. */
    val selected: Place? = null,
    /** A place ahead that the instruction mentions. */
    val landmark: Place? = null,
    /** With a chosen category all other kinds step back. */
    val kinds: Set<PlaceKind>? = null,
    /** On the way only what helps is visible. */
    val navigating: Boolean = false,
    /** The visitor wants to read the names of all assemblies, habitats and projects. */
    val allNames: Boolean = false,
)

/** A name on the map. */
internal data class PlacedLabel(
    val place: Place,
    /** The box of icon and text on the screen. */
    val box: Rect,
    val style: LabelStyle,
    /** Names that only [LabelRules.allNames] shows stay in the background on the way. */
    val isFaint: Boolean = false,
)

internal enum class LabelStyle {
    Icon,
    IconAndText,

    /** Small text without an icon, so that many names fit. */
    Text,

    /** A large icon with a frame. */
    Selected,
}

/** How big a label gets. */
internal fun interface LabelSizes {
    fun of(place: Place, style: LabelStyle): Size
}

private val named = setOf(PlaceKind.Assembly, PlaceKind.Habitat, PlaceKind.Project)

/** From which zoom in dp per metre a kind is worth its space. */
private val PlaceKind.fromZoom: Double
    get() = when (this) {
        PlaceKind.Building, PlaceKind.Stage -> 0.0
        PlaceKind.Bar, PlaceKind.FirstAid -> 1.6
        PlaceKind.Wc, PlaceKind.AccessibleWc -> 2.4
        PlaceKind.Food -> 2.5
        PlaceKind.Sessions, PlaceKind.Help -> 3.0
        PlaceKind.Habitat, PlaceKind.Shop, PlaceKind.Elevator, PlaceKind.Smoking -> 4.0
        PlaceKind.Project, PlaceKind.Assembly -> 7.0
        PlaceKind.Other -> 8.0
        PlaceKind.Gate, PlaceKind.Room -> 9.0
    }

/** Who wins if two names want the same space. Lower is stronger. */
private val PlaceKind.rank: Int
    get() = when (this) {
        PlaceKind.Building -> 0
        PlaceKind.Stage -> 1
        PlaceKind.Bar -> 2
        PlaceKind.Food, PlaceKind.FirstAid, PlaceKind.Sessions -> 3
        PlaceKind.Help -> 4
        PlaceKind.Wc, PlaceKind.AccessibleWc -> 5
        PlaceKind.Habitat, PlaceKind.Shop -> 6
        PlaceKind.Elevator, PlaceKind.Smoking -> 7
        PlaceKind.Project -> 8
        PlaceKind.Assembly -> 9
        PlaceKind.Gate, PlaceKind.Other -> 10
        PlaceKind.Room -> 11
    }

/** How a place appears at this [zoom], or null for not at all. */
private fun LabelRules.styleFor(kind: PlaceKind, zoom: Double): LabelStyle? {
    if (kind == PlaceKind.Building) return LabelStyle.Text
    val from = when {
        kinds != null -> if (kind in kinds) 0.0 else null
        navigating -> null
        kind == PlaceKind.Stage || kind == PlaceKind.Bar -> kind.fromZoom
        else -> kind.fromZoom * 1.9
    }
    return when {
        from != null && zoom >= from -> if (kinds != null || zoom >= from * 1.25) LabelStyle.IconAndText else LabelStyle.Icon
        allNames && kind in named && zoom >= NAMES_ZOOM -> LabelStyle.Text
        else -> null
    }
}

/**
 * Chooses the names for the map so that none covers another or one of the [covered] areas. Names from [before] win
 * against equals, so that they do not flicker while the map moves.
 */
internal fun placeLabels(
    places: List<Place>,
    rules: LabelRules,
    zoom: Double,
    screen: Size,
    covered: List<Rect>,
    before: Set<Int>,
    sizes: LabelSizes,
    project: (Place) -> Offset,
): List<PlacedLabel> {
    class Candidate(val place: Place, val at: Offset, val style: LabelStyle, val rank: Int)

    val view = Rect(-EDGE, -EDGE, screen.width + EDGE, screen.height + EDGE)
    val candidates = places.mapNotNull { place ->
        val isSelected = place.id == rules.selected?.id
        val isLandmark = place.id == rules.landmark?.id
        if (!isSelected && place.point.level != rules.level) return@mapNotNull null
        val style = when {
            isSelected -> LabelStyle.Selected
            isLandmark -> LabelStyle.IconAndText
            else -> rules.styleFor(place.kind, zoom) ?: return@mapNotNull null
        }
        val at = project(place)
        if (at !in view) return@mapNotNull null
        Candidate(place, at, style, if (isSelected) -2 else if (isLandmark) -1 else place.kind.rank)
    }
    val taken = covered.toMutableList()
    val result = mutableListOf<PlacedLabel>()
    val order = compareBy<Candidate>({ it.rank }, { it.place.id !in before }, { it.place.id })
    for (candidate in candidates.sortedWith(order)) {
        val size = sizes.of(candidate.place, candidate.style)
        val box = Rect(candidate.at - Offset(size.width / 2, size.height / 2), size)
        if (candidate.style != LabelStyle.Selected && taken.any(box::overlaps)) continue
        taken += box
        result += PlacedLabel(
            place = candidate.place,
            box = box,
            style = candidate.style,
            isFaint = rules.navigating && candidate.rank > PlaceKind.Building.rank,
        )
        if (result.size == MOST_LABELS) break
    }
    return result
}

/** The place under a finger. A visible name counts first, then the closest place within [reach] pixels. */
internal fun placeAt(
    tap: Offset,
    labels: List<PlacedLabel>,
    places: List<Place>,
    level: Level,
    reach: Float,
    project: (Place) -> Offset,
): Place? = labels.firstOrNull { tap in it.box && it.place.kind != PlaceKind.Building }?.place
    ?: places
        .filter { it.point.level == level && it.kind != PlaceKind.Building }
        .map { it to (project(it) - tap).getDistance() }
        .filter { it.second <= reach }
        .minByOrNull { it.second }
        ?.first

private const val EDGE = 40f
private const val NAMES_ZOOM = 1.4
private const val MOST_LABELS = 120
