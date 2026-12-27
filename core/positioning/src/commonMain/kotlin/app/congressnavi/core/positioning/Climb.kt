package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint

/**
 * Where somebody is after a climb from around [start] to the floor [goal], also over several escalators in a row. The
 * first one may be [radius] metres away. Null if there are no such stairs.
 */
internal fun List<FloorLink>.endOfClimb(start: MapPoint, goal: Level, radius: Double): MapPoint? {
    val ways = flatMap { if (it.kind == LinkKind.Escalator) listOf(it.from to it.to) else listOf(it.from to it.to, it.to to it.from) }
    val isUp = goal > start.level

    fun search(from: MapPoint, reach: Double, walked: Double): Pair<MapPoint, Double>? = ways
        .filter { (a, b) -> a.level == from.level && (b.level > a.level) == isUp && (if (isUp) b.level <= goal else b.level >= goal) }
        .mapNotNull { (a, b) ->
            val metres = a.planDistanceTo(from)
            if (metres > reach) null else if (b.level == goal) b to walked + metres else search(b, NEXT_STAIRS, walked + metres)
        }
        .minByOrNull { it.second }

    return search(start, radius, 0.0)?.first
}

/** The way from one escalator to the next one. */
private const val NEXT_STAIRS = 40.0
