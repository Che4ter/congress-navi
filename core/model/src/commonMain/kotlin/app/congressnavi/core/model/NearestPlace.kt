package app.congressnavi.core.model

/** A place with the length of the way in metres, or null if there is no known way. */
public data class ReachablePlace(val place: Place, val metres: Double?)

/**
 * The places of a [category] with the shortest way first. Skips [closed] ones as long as any other is left.
 * A normal toilet comes before an accessible one, unless the visitor needs a way without stairs.
 */
public fun placesOf(
    category: PlaceCategory,
    places: List<Place>,
    closed: Set<Int>,
    stepFree: Boolean,
    reach: Reach?,
): List<ReachablePlace> {
    val wanted = if (category == PlaceCategory.Wc) setOf(if (stepFree) PlaceKind.AccessibleWc else PlaceKind.Wc) else category.kinds
    return places
        .filter { it.kind in wanted }
        .map { ReachablePlace(it, if (it.id in closed) null else reach?.metresTo(it.point)) }
        .sortedWith(compareBy({ it.metres ?: Double.MAX_VALUE }, { it.place.name.de }))
}
