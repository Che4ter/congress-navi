package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint

/** An [end] of stairs, and how far one walks between stairs to get there. */
internal data class Climb(val end: MapPoint, val walked: Double)

/**
 * Where somebody may be after a climb from around [start] to the floor [goal], also over several escalators in a row.
 * The first one may be [radius] metres away. The shortest way comes first.
 */
internal fun List<FloorLink>.climbs(start: MapPoint, goal: Level, radius: Double): List<Climb> {
    val ways = flatMap { if (it.kind == LinkKind.Escalator) listOf(it.from to it.to) else listOf(it.from to it.to, it.to to it.from) }
    val isUp = goal > start.level

    fun search(from: MapPoint, reach: Double, walked: Double): List<Climb> = ways
        .filter { (a, b) -> a.level == from.level && (b.level > a.level) == isUp && (if (isUp) b.level <= goal else b.level >= goal) }
        .flatMap { (a, b) ->
            val metres = a.planDistanceTo(from)
            if (metres > reach) emptyList() else if (b.level == goal) listOf(Climb(b, walked + metres)) else search(b, NEXT_STAIRS, walked + metres)
        }

    return search(start, radius, 0.0).sortedBy { it.walked }
}

/**
 * How far apart the ends are that somebody may have reached who knew where they were by [accuracy] metres. With only one
 * such end the stairs tell better than anything else where the visitor is.
 */
internal fun List<Climb>.doubt(accuracy: Double): Double {
    val likely = first()
    return filter { it.walked <= likely.walked + 2 * accuracy }.maxOf { it.end.planDistanceTo(likely.end) }
}

/** The way from one escalator to the next one. */
private const val NEXT_STAIRS = 40.0
