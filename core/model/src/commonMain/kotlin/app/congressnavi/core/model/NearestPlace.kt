package app.congressnavi.core.model

/**
 * The place of a [category] with the shortest way, or null if there is no known way to any. Skips [closed] ones. A
 * normal toilet comes before an accessible one, unless the visitor needs a way without stairs.
 */
public fun nearestOf(category: PlaceCategory, places: List<Place>, closed: Set<Int>, stepFree: Boolean, reach: Reach): Place? {
    val wanted = if (category == PlaceCategory.Wc) setOf(if (stepFree) PlaceKind.AccessibleWc else PlaceKind.Wc) else category.kinds
    return places
        .filter { it.kind in wanted && it.id !in closed }
        .mapNotNull { place -> reach.metresTo(place.point)?.let { place to it } }
        .minByOrNull { it.second }
        ?.first
}
