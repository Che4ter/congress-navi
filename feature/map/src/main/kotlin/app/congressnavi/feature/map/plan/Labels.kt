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
        PlaceKind.Sessions -> 1.2
        PlaceKind.Bar, PlaceKind.FirstAid -> 1.6
        PlaceKind.Wc, PlaceKind.AccessibleWc -> 2.4
        PlaceKind.Food -> 2.5
        PlaceKind.Help -> 3.0
        PlaceKind.Habitat, PlaceKind.Shop, PlaceKind.Elevator, PlaceKind.Smoking -> 4.0
        PlaceKind.Project, PlaceKind.Assembly -> 7.0
        PlaceKind.Other -> 8.0
        PlaceKind.Gate, PlaceKind.Room -> 9.0
    }

/** Everybody looks for these, and they are big enough to stand for a hall. */
private val Place.isLarge: Boolean get() = kind == PlaceKind.Stage || fillsHall

/** Who wins if two names want the same space. Lower is stronger. */
private val PlaceKind.rank: Int
    get() = when (this) {
        PlaceKind.Stage -> 0
        PlaceKind.Building -> 1
        PlaceKind.Sessions -> 2
        PlaceKind.Bar -> 3
        PlaceKind.Food, PlaceKind.FirstAid -> 4
        PlaceKind.Help -> 5
        PlaceKind.Wc, PlaceKind.AccessibleWc -> 6
        PlaceKind.Habitat, PlaceKind.Shop -> 7
        PlaceKind.Elevator, PlaceKind.Smoking -> 8
        PlaceKind.Project -> 9
        PlaceKind.Assembly -> 10
        PlaceKind.Gate, PlaceKind.Other -> 11
        PlaceKind.Room -> 12
    }

/** How a place appears at this [zoom], or null for not at all. */
private fun LabelRules.styleFor(place: Place, zoom: Double): LabelStyle? {
    val kind = place.kind
    if (kind == PlaceKind.Building) return LabelStyle.Text
    val from = when {
        kinds != null -> if (kind in kinds) 0.0 else null
        navigating -> null
        place.isLarge -> 0.0
        kind == PlaceKind.Sessions || kind == PlaceKind.Bar -> kind.fromZoom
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
 * against equals, so that they do not flicker while the map moves. The name of a
 * stage or another large place moves at most [aside] pixels to make space for the visitor at [me]. Further away it would name the wrong stage.
 */
internal fun placeLabels(
    places: List<Place>,
    rules: LabelRules,
    zoom: Double,
    screen: Size,
    covered: List<Rect>,
    me: Rect?,
    aside: Float,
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
            else -> rules.styleFor(place, zoom) ?: return@mapNotNull null
        }
        val at = project(place)
        if (at !in view) return@mapNotNull null
        Candidate(place, at, style, if (isSelected) -2 else if (isLandmark) -1 else if (place.isLarge) PlaceKind.Stage.rank else place.kind.rank)
    }
    val taken = (covered + listOfNotNull(me)).toMutableList()
    val result = mutableListOf<PlacedLabel>()
    val order = compareBy<Candidate>({ it.rank }, { it.place.id !in before }, { it.place.id })
    for (candidate in candidates.sortedWith(order)) {
        var style = candidate.style
        var box = boxAt(candidate.at, sizes.of(candidate.place, style))
        if (candidate.place.isLarge && style != LabelStyle.Selected && me != null && box.overlaps(me)) {
            // The visitor already marks the spot, so the name alone is enough.
            style = LabelStyle.Text
            val name = boxAt(candidate.at, sizes.of(candidate.place, style))
            box = (listOf(name) + name.nextTo(me)).firstOrNull { (it.center - candidate.at).getDistance() <= aside && taken.none(it::overlaps) } ?: continue
        } else if (style != LabelStyle.Selected && taken.any(box::overlaps)) {
            continue
        }
        taken += box
        result += PlacedLabel(
            place = candidate.place,
            box = box,
            style = style,
            isFaint = rules.navigating && candidate.rank > PlaceKind.Building.rank,
        )
        if (result.size == MOST_LABELS) break
    }
    return result
}

private fun boxAt(middle: Offset, size: Size) = Rect(middle - Offset(size.width / 2, size.height / 2), size)

/** This box moved to the four sides of [other], the shortest way first. */
private fun Rect.nextTo(other: Rect): List<Rect> = listOf(
    Offset(other.right - left, 0f),
    Offset(other.left - right, 0f),
    Offset(0f, other.bottom - top),
    Offset(0f, other.top - bottom),
).sortedBy { it.getDistanceSquared() }.map(::translate)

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

/** From here on about half a hall is on the screen. Earlier only a few random names would fit. */
private const val NAMES_ZOOM = 4.5

private const val MOST_LABELS = 120
