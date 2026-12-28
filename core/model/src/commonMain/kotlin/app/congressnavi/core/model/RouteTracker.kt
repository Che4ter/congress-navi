package app.congressnavi.core.model

import kotlin.math.cos
import kotlin.math.sin

/** From this accuracy on nobody can say where somebody is, so the app has to ask. */
public const val VAGUE_METRES: Double = 25.0

/**
 * How well the app knows where somebody is after stairs. Until the air pressure is steady they already walk on. With
 * less the app gets lost now and then.
 */
public const val AFTER_STAIRS_METRES: Double = 9.0

/** What to do after a new position. */
public enum class Decision {
    /** Everything is fine, or it is too early to tell. */
    Keep,

    /** The visitor left the route, so it needs a new one from here. */
    Reroute,

    /** The position is too vague to judge anything, so the visitor has to help. */
    AskPosition,
}

/** Where somebody is on a route. */
public data class Progress(
    /** Metres walked along the route. */
    val along: Double,
    /** Index of the current step in [Route.steps]. */
    val step: Int,
    /** Metres to the next stairs, escalator or elevator, or to the end. */
    val metresToChange: Double,
    val metresLeft: Double,
    /** Elevators still to come, because each one means waiting. */
    val elevatorsLeft: Int,
    /** Direction to go in degrees clockwise from the top of the plan, or null at the end. */
    val bearing: Double?,
    /** Where to draw the visitor. On the route while close to it, else the raw position. */
    val shown: MapPoint,
    val arrived: Boolean,
    val decision: Decision,
)

/**
 * Follows a visitor along one [route]. It only looks at raw positions that know nothing of the route, because a
 * position glued to the route could never leave it. [startedAt] and all other times are in milliseconds.
 */
public class RouteTracker(public val route: Route, private val startedAt: Long) {
    private val distances = DoubleArray(route.points.size).also { result ->
        for (step in route.steps) {
            when (step) {
                is RouteStep.Walk -> for (i in step.first + 1..step.last) {
                    result[i] = result[i - 1] + route.points[i - 1].planDistanceTo(route.points[i])
                }
                is RouteStep.Change -> result[step.last] = result[step.first] + step.metres
            }
        }
    }
    private val total = distances.last()
    private var along = 0.0
    private var step = 0
    private var offSince: Long? = null

    /** Some targets are right behind the last stairs or elevator, so no walk follows. */
    private val isBehindLastChange get() = step == route.steps.lastIndex && route.steps[step] is RouteStep.Change && along >= total

    /** Takes the next [raw] position with its [accuracy] in metres. */
    public fun update(raw: MapPoint, accuracy: Double, now: Long): Progress {
        // On the stairs nothing can be measured, unless a sensor already saw the other floor.
        val change = nextChange()
        if (change != null && raw.level == change.to && change.to != change.from && hasTaken(change, raw, accuracy)) {
            while (route.steps[step] != change) confirmStep()
            confirmStep()
        }
        val walk = route.steps[step] as? RouteStep.Walk
        val match = walk?.let { project(raw, it) }
        val offRoute = match?.distance ?: raw.distanceToStep()
        if (match != null && match.distance < SNAP_METRES * 2) {
            along = match.along
            // The stairs begin a bit early, because positions are vague.
            if (step < route.steps.lastIndex && distances[walk.last] - along < NEAR_CHANGE) step++
        }
        val decision = decide(raw, offRoute, accuracy, now)
        val onRoute = pointAt(along)
        val isOn = if (route.steps[step] is RouteStep.Change) offRoute <= LEFT_CHANGE_METRES else offRoute <= SNAP_METRES
        val shown = if (isOn && !isWrongFloor(raw)) onRoute else raw
        return progress(shown, decision)
    }

    /**
     * Jumps to the end of the current step, for the button «I am on level 1». Returns where the visitor is now, so
     * that the positioning can start again from there.
     */
    public fun confirmStep(): MapPoint {
        val end = route.steps[step].last
        along = distances[end]
        if (step < route.steps.lastIndex) step++
        offSince = null
        return route.points[end]
    }

    /**
     * Where somebody is who left [change]. If the sensors already moved the [position] to its end, they may still ride.
     * Otherwise the air pressure told it some seconds late, and meanwhile they walked on.
     */
    internal fun endOf(change: RouteStep.Change, position: Position): MapPoint {
        val end = distances[change.last]
        if (position.point.planDistanceTo(route.points[change.last]) <= position.accuracy) return route.points[change.last]
        val walk = route.steps.filterIsInstance<RouteStep.Walk>().firstOrNull { it.first == change.last } ?: return route.points[change.last]
        return pointAt(minOf(end + WALKED_ON, distances[walk.last]))
    }

    /**
     * Whether somebody who now is at [raw] on the other floor took this [change]. They may still seem to be some metres
     * in front of it, or already walk on behind it. Otherwise they took other stairs and need a new way.
     */
    private fun hasTaken(change: RouteStep.Change, raw: MapPoint, accuracy: Double): Boolean {
        val limit = onRouteLimit(accuracy)
        if (raw.distanceTo(change) <= limit) return true
        val next = route.steps.filterIsInstance<RouteStep.Walk>().firstOrNull { it.first == change.last } ?: return false
        return project(raw, next, from = distances[change.last])?.let { it.distance <= limit } == true
    }

    /** Time to the end at [speed] metres per second. */
    public fun secondsLeft(progress: Progress, speed: Double): Double =
        progress.metresLeft / speed + progress.elevatorsLeft * Route.ELEVATOR_WAIT_SECONDS

    /** The point after [metres] on the route. */
    public fun pointAt(metres: Double): MapPoint {
        val next = distances.indexOfFirst { it >= metres }.takeIf { it > 0 } ?: return if (metres <= 0) route.points.first() else route.points.last()
        val a = route.points[next - 1]
        val b = route.points[next]
        if (distances[next] == metres) return b
        if (a.level != b.level) return a
        val part = (metres - distances[next - 1]) / (distances[next] - distances[next - 1])
        return a.towards(b, part)
    }

    /** The stairs that somebody is on or that come next. */
    private fun nextChange(): RouteStep.Change? = route.steps[step] as? RouteStep.Change ?: route.steps.getOrNull(step + 1) as? RouteStep.Change

    /** How far somebody is from the current step. Stairs are up to 34 m long, and each stair counts as a step. */
    private fun MapPoint.distanceToStep(): Double {
        val current = route.steps[step]
        return if (current is RouteStep.Change) distanceTo(current) else planDistanceTo(route.points[current.first])
    }

    private fun MapPoint.distanceTo(change: RouteStep.Change): Double {
        val start = route.points[change.first]
        val end = route.points[change.last]
        return planDistanceTo(start.towards(end, partAlong(start, end)))
    }

    private class Match(val along: Double, val distance: Double)

    /** The closest point of the current [walk], not far from the last one, so that loops do not confuse it. */
    private fun project(raw: MapPoint, walk: RouteStep.Walk, from: Double = along): Match? {
        var best: Match? = null
        for (i in walk.first + 1..walk.last) {
            if (distances[i] < from - LOOK_BACK || distances[i - 1] > from + LOOK_AHEAD) continue
            val a = route.points[i - 1]
            val b = route.points[i]
            if (a.level != raw.level) continue
            val part = raw.partAlong(a, b)
            val distance = raw.planDistanceTo(a.towards(b, part))
            if (distance < (best?.distance ?: Double.MAX_VALUE) - 0.01) {
                best = Match(distances[i - 1] + (distances[i] - distances[i - 1]) * part, distance)
            }
        }
        return best
    }

    private fun decide(raw: MapPoint, offRoute: Double, accuracy: Double, now: Long): Decision {
        if (accuracy >= HOPELESS_METRES) return Decision.AskPosition
        val isVague = accuracy >= VAGUE_METRES
        val current = route.steps[step]
        val wrongFloor = isWrongFloor(raw)
        val limit = when {
            current is RouteStep.Change -> LEFT_CHANGE_METRES
            // Nobody knows for sure, but it is worth a question.
            isVague -> OFF_ROUTE_METRES
            else -> onRouteLimit(accuracy)
        }
        if (!wrongFloor && offRoute <= limit) {
            offSince = null
            return Decision.Keep
        }
        val since = offSince ?: now.also { offSince = it }
        val sure = wrongFloor || now - since >= OFF_ROUTE_MILLIS
        if (isVague) return if (sure) Decision.AskPosition else Decision.Keep
        return if (sure && now - startedAt >= REROUTE_PAUSE_MILLIS) Decision.Reroute else Decision.Keep
    }

    /** An elevator may stop in between. But whoever is at the other floor and still not behind the stairs took other ones. */
    private fun isWrongFloor(raw: MapPoint) = when (val current = route.steps[step]) {
        is RouteStep.Change -> when {
            isBehindLastChange -> raw.level != current.to
            raw.level == current.to -> current.to != current.from
            else -> raw.level !in minOf(current.from, current.to)..maxOf(current.from, current.to)
        }
        is RouteStep.Walk -> raw.level != route.points[current.first].level
    }

    /** Whoever is farther away than this is not on the route. */
    private fun onRouteLimit(accuracy: Double) = maxOf(OFF_ROUTE_METRES, accuracy * OFF_ROUTE_ACCURACY)

    private fun progress(shown: MapPoint, decision: Decision): Progress {
        val nextChange = (step..route.steps.lastIndex).firstOrNull { route.steps[it] is RouteStep.Change }
        val changeAt = nextChange?.let { distances[route.steps[it].first] } ?: total
        val ahead = pointAt(minOf(total, along + LOOK_FORWARD, maxOf(changeAt, along + 0.1)))
        return Progress(
            along = along,
            step = step,
            metresToChange = maxOf(0.0, changeAt - along),
            metresLeft = maxOf(0.0, total - along),
            elevatorsLeft = route.steps.drop(if (isBehindLastChange) step + 1 else step).count(Route::isElevator),
            bearing = shown.takeIf { it.planDistanceTo(ahead) > 0.3 }?.bearingTo(ahead),
            shown = shown,
            arrived = isBehindLastChange || route.steps[step] is RouteStep.Walk && step == route.steps.lastIndex && total - along < ARRIVED_METRES,
            decision = decision,
        )
    }

    private companion object {
        const val SNAP_METRES = 5.0
        const val OFF_ROUTE_METRES = 8.0
        const val OFF_ROUTE_ACCURACY = 1.4
        const val OFF_ROUTE_MILLIS = 4_000L
        const val REROUTE_PAUSE_MILLIS = 10_000L
        const val LEFT_CHANGE_METRES = 20.0
        const val NEAR_CHANGE = 4.0
        const val ARRIVED_METRES = 4.0
        const val HOPELESS_METRES = 40.0
        const val WALKED_ON = 5.0
        const val LOOK_BACK = 15.0
        const val LOOK_AHEAD = 25.0
        const val LOOK_FORWARD = 7.0
    }
}

/** The spot after [part] of the straight line to [end], on the floor of this point. */
private fun MapPoint.towards(end: MapPoint, part: Double) = copy(x = x + (end.x - x) * part, y = y + (end.y - y) * part)

/** Which part of the line from [start] to [end] is closest to this point, from 0 to 1. */
private fun MapPoint.partAlong(start: MapPoint, end: MapPoint): Double {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val square = dx * dx + dy * dy
    return if (square == 0.0) 0.0 else (((x - start.x) * dx + (y - start.y) * dy) / square).coerceIn(0.0, 1.0)
}

/** A step of [metres] in the direction of [bearing] on the plan. */
internal fun MapPoint.moved(bearing: Double, metres: Double): MapPoint {
    val angle = bearing * kotlin.math.PI / 180
    return copy(x = x + sin(angle) * metres, y = y + cos(angle) * metres)
}
