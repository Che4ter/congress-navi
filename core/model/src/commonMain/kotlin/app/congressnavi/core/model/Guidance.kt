package app.congressnavi.core.model

import kotlin.math.abs

/** Which way to turn before walking on. */
public enum class TurnHint {
    Left,
    Right,
    Around,
    ;

    public companion object {
        /** Compares where somebody looks with where they have to go, both in degrees on the plan. Null if they go ahead. */
        public fun of(heading: Double, bearing: Double): TurnHint? {
            val turn = turnDegrees(heading, bearing)
            return when {
                abs(turn) < 35 -> null
                abs(turn) > 135 -> Around
                turn < 0 -> Left
                else -> Right
            }
        }
    }
}

/** How easy a kind of place is to spot from afar, or null if it is no help. */
private val PlaceKind.visibility: Int?
    get() = when (this) {
        PlaceKind.Bar, PlaceKind.Stage, PlaceKind.Food -> 1
        PlaceKind.Habitat, PlaceKind.Help, PlaceKind.Wc, PlaceKind.Shop, PlaceKind.Sessions -> 2
        PlaceKind.Assembly, PlaceKind.Project -> 4
        else -> null
    }

private const val MAX_LANDMARK_NAME = 24

/**
 * Something visible at the end of the straight stretch ahead, for «towards DDoS Bar». Keeps [current] as long as it
 * still helps, so that the name does not flicker. Returns null close to the next change of floor or the end.
 */
public fun landmarkAhead(tracker: RouteTracker, progress: Progress, places: List<Place>, current: Place?): Place? {
    val here = progress.shown
    val bearing = progress.bearing ?: return null
    if (progress.metresToChange < 12) return null
    val end = straightEnd(tracker, progress, bearing)
    val turn = { place: Place -> abs(turnDegrees(bearing, here.bearingTo(place.point))) }
    if (current != null && current.point.level == here.level && here.planDistanceTo(current.point) > 9 && turn(current) < 35) {
        return current
    }
    return places
        .filter { place ->
            place.kind.visibility != null && place.point.level == here.level && place.name.de.length <= MAX_LANDMARK_NAME &&
                here.planDistanceTo(place.point) > 12 && place.point.planDistanceTo(end) < 22 && turn(place) < 26
        }
        .minByOrNull { checkNotNull(it.kind.visibility) * 8 + it.point.planDistanceTo(end) }
}

/** Where the route bends for the first time, at most 45 metres ahead. */
private fun straightEnd(tracker: RouteTracker, progress: Progress, bearing: Double): MapPoint {
    val limit = minOf(progress.metresToChange, 45.0)
    var metres = 6.0
    while (metres < limit) {
        val point = tracker.pointAt(progress.along + metres)
        if (progress.shown.planDistanceTo(point) > 5 && abs(turnDegrees(bearing, progress.shown.bearingTo(point))) > 35) break
        metres += 4
    }
    return tracker.pointAt(progress.along + minOf(metres, limit))
}

/** Learns how fast somebody walks. Standing still does not count as slow walking. */
public class WalkingSpeed(initial: Double) {
    /** Metres per second. */
    public var value: Double = initial.coerceIn(SLOWEST, FASTEST)
        private set

    /** Adds a measured stretch. */
    public fun add(metres: Double, seconds: Double) {
        if (seconds <= 0) return
        val measured = metres / seconds
        if (measured < STANDING) return
        value += (measured.coerceIn(SLOWEST, FASTEST) - value) * WEIGHT
    }

    private companion object {
        const val STANDING = 0.35
        const val SLOWEST = 0.5
        const val FASTEST = 2.0
        const val WEIGHT = 0.08
    }
}
