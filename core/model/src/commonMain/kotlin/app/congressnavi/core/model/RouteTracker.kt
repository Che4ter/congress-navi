package app.congressnavi.core.model

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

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
    /** Seconds left, see [RouteTracker.secondsLeft]. */
    val elevatorsLeft: Int,
    /** Direction to go in degrees clockwise from the top of the plan, or null at the end. */
    val bearing: Double?,
    /** Where to draw the visitor. On the route while close to it, else the raw position. */
    val shown: MapPoint,
    /** Distance of the raw position from the route in metres. */
    val offRoute: Double,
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

    /** Takes the next [raw] position with its [accuracy] in metres. */
    public fun update(raw: MapPoint, accuracy: Double, now: Long): Progress {
        val change = route.steps[step] as? RouteStep.Change
        // On the stairs nothing can be measured, unless a sensor already saw the other floor.
        if (change != null && raw.level == change.to && change.to != change.from) confirmStep()
        val walk = route.steps[step] as? RouteStep.Walk
        val match = walk?.let { project(raw, it) }
        val offRoute = match?.distance ?: raw.planDistanceTo(route.points[route.steps[step].first])
        if (match != null && match.distance < SNAP_METRES * 2) {
            along = match.along
            // The stairs begin a bit early, because positions are vague.
            if (step < route.steps.lastIndex && distances[walk.last] - along < NEAR_CHANGE) step++
        }
        val decision = decide(raw, offRoute, accuracy, now)
        val onRoute = pointAt(along)
        val shown = if (offRoute <= SNAP_METRES || route.steps[step] is RouteStep.Change) onRoute else raw
        return progress(shown, offRoute, decision)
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
        return MapPoint(a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part, a.level)
    }

    private class Match(val along: Double, val distance: Double)

    /** The closest point of the current [walk], not far from the last one, so that loops do not confuse it. */
    private fun project(raw: MapPoint, walk: RouteStep.Walk): Match? {
        var best: Match? = null
        for (i in walk.first + 1..walk.last) {
            if (distances[i] < along - LOOK_BACK || distances[i - 1] > along + LOOK_AHEAD) continue
            val a = route.points[i - 1]
            val b = route.points[i]
            if (a.level != raw.level) continue
            val dx = b.x - a.x
            val dy = b.y - a.y
            val square = dx * dx + dy * dy
            val part = if (square == 0.0) 0.0 else (((raw.x - a.x) * dx + (raw.y - a.y) * dy) / square).coerceIn(0.0, 1.0)
            val distance = hypot(a.x + dx * part - raw.x, a.y + dy * part - raw.y)
            if (distance < (best?.distance ?: Double.MAX_VALUE) - 0.01) {
                best = Match(distances[i - 1] + (distances[i] - distances[i - 1]) * part, distance)
            }
        }
        return best
    }

    private fun decide(raw: MapPoint, offRoute: Double, accuracy: Double, now: Long): Decision {
        if (accuracy >= VAGUE_METRES) return Decision.AskPosition
        val current = route.steps[step]
        val expected = if (current is RouteStep.Change) setOf(current.from, current.to) else setOf(route.points[current.first].level)
        val wrongFloor = raw.level !in expected
        val limit = if (current is RouteStep.Change) LEFT_CHANGE_METRES else maxOf(OFF_ROUTE_METRES, accuracy * OFF_ROUTE_ACCURACY)
        if (!wrongFloor && offRoute <= limit) {
            offSince = null
            return Decision.Keep
        }
        val since = offSince ?: now.also { offSince = it }
        val sure = wrongFloor || now - since >= OFF_ROUTE_MILLIS
        return if (sure && now - startedAt >= REROUTE_PAUSE_MILLIS) Decision.Reroute else Decision.Keep
    }

    private fun progress(shown: MapPoint, offRoute: Double, decision: Decision): Progress {
        val nextChange = (step..route.steps.lastIndex).firstOrNull { route.steps[it] is RouteStep.Change }
        val changeAt = nextChange?.let { distances[route.steps[it].first] } ?: total
        val ahead = pointAt(minOf(total, along + LOOK_FORWARD, maxOf(changeAt, along + 0.1)))
        return Progress(
            along = along,
            step = step,
            metresToChange = maxOf(0.0, changeAt - along),
            metresLeft = maxOf(0.0, total - along),
            elevatorsLeft = route.steps.drop(step).count(Route::isElevator),
            bearing = shown.takeIf { it.planDistanceTo(ahead) > 0.3 }?.bearingTo(ahead),
            shown = shown,
            offRoute = offRoute,
            arrived = route.steps[step] is RouteStep.Walk && step == route.steps.lastIndex && total - along < ARRIVED_METRES,
            decision = decision,
        )
    }

    private companion object {
        const val SNAP_METRES = 5.0
        const val OFF_ROUTE_METRES = 8.0
        const val OFF_ROUTE_ACCURACY = 1.4
        const val OFF_ROUTE_MILLIS = 4_000L
        const val REROUTE_PAUSE_MILLIS = 10_000L
        const val VAGUE_METRES = 25.0
        const val LEFT_CHANGE_METRES = 20.0
        const val NEAR_CHANGE = 4.0
        const val ARRIVED_METRES = 4.0
        const val LOOK_BACK = 15.0
        const val LOOK_AHEAD = 25.0
        const val LOOK_FORWARD = 7.0
    }
}

/** A step of [metres] in the direction of [bearing] on the plan. */
internal fun MapPoint.moved(bearing: Double, metres: Double): MapPoint {
    val angle = bearing * kotlin.math.PI / 180
    return copy(x = x + sin(angle) * metres, y = y + cos(angle) * metres)
}
