package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint

/** An [end] of stairs, and how far one walks between stairs to get there. An elevator also stops on the floors before. */
internal data class Climb(val end: MapPoint, val walked: Double, val isElevator: Boolean = false)

/**
 * Where somebody may be after a climb from around [start] to the floor [goal], also over several escalators in a row.
 * The first one may be [radius] metres away. The shortest way comes first. In a staircase over several floors the climb
 * may begin and end at any of them.
 */
internal fun List<FloorLink>.climbs(start: MapPoint, goal: Level, radius: Double): List<Climb> {
    val isUp = goal > start.level
    fun Level.isBefore(other: Level) = if (isUp) this < other else this > other

    fun search(from: MapPoint, reach: Double, walked: Double): List<Climb> = flatMap { link ->
        val ways = if (link.isOneWay) listOf(link.from to link.to) else listOf(link.from to link.to, link.to to link.from)
        ways.flatMap { (a, b) ->
            val isInside = a.level.isBefore(from.level) && from.level.isBefore(b.level)
            val metres = if (isInside) minOf(a.planDistanceTo(from), b.planDistanceTo(from)) else a.planDistanceTo(from)
            when {
                metres > reach -> emptyList()
                a.level != from.level && !(isInside && link.kind == LinkKind.Stairs) -> emptyList()
                b.level == goal -> listOf(Climb(b, walked + metres, isElevator = link.kind == LinkKind.Elevator))
                // Somebody takes a rest on the stairs, or leaves them on a floor in between.
                goal.isBefore(b.level) -> if (link.kind == LinkKind.Stairs) listOf(Climb(b.copy(level = goal), walked + metres)) else emptyList()
                a.level.isBefore(b.level) -> search(b, NEXT_STAIRS, walked + metres)
                else -> emptyList()
            }
        }
    }

    return search(start, radius, 0.0).sortedBy { it.walked }
}

/**
 * How far apart the ends are that somebody may have reached who knew where they were by [accuracy] metres. With only one
 * such end the stairs tell better than anything else where the visitor is. If even the closest stairs are farther away,
 * the plan most likely lacks the right ones.
 */
internal fun List<Climb>.doubt(accuracy: Double): Double {
    val likely = first()
    if (likely.walked > accuracy) return Double.POSITIVE_INFINITY
    return filter { it.walked <= likely.walked + 2 * accuracy }.maxOf { it.end.planDistanceTo(likely.end) }
}

/** The way from one escalator to the next one. */
private const val NEXT_STAIRS = 40.0
