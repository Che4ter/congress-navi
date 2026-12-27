package app.congressnavi.core.model

/** How one gets from floor to floor. */
public enum class LinkKind { Stairs, Escalator, Elevator }

/** Stairs, an escalator or an elevator between two spots. With [isOneWay], as every escalator, only from [from] to [to]. */
public data class FloorLink(
    val kind: LinkKind,
    val from: MapPoint,
    val to: MapPoint,
    val metres: Double,
    val isOneWay: Boolean = kind == LinkKind.Escalator,
)

/**
 * Doors that lead only one way, as a line on the plan. Looking along it from [from] to [to], one may cross it from the
 * right to the left, but not back.
 */
public data class OneWay(val from: MapPoint, val to: MapPoint) {
    /** True if somebody who walks straight from [start] to [end] would go through against the direction. */
    public fun blocks(start: MapPoint, end: MapPoint): Boolean {
        if (start.level != from.level || end.level != from.level) return false
        val isBack = sideOf(from, to, start) > 0 && sideOf(from, to, end) <= 0
        return isBack && sideOf(start, end, from) * sideOf(start, end, to) <= 0
    }

    /** Above zero if [point] is on the left, looking from [a] to [b]. */
    private fun sideOf(a: MapPoint, b: MapPoint, point: MapPoint) = (b.x - a.x) * (point.y - a.y) - (b.y - a.y) * (point.x - a.x)
}

/** A part of a route. [first] and [last] are indexes into [Route.points]. */
public sealed interface RouteStep {
    public val first: Int
    public val last: Int
    public val metres: Double

    /** Walking on one floor. With [hasSteps] there are some stairs on the way that do not lead to another floor. */
    public data class Walk(
        override val first: Int,
        override val last: Int,
        override val metres: Double,
        val hasSteps: Boolean = false,
    ) : RouteStep

    /** Stairs, an escalator or an elevator from [from] to [to]. A few of them stay on the same floor. */
    public data class Change(
        override val first: Int,
        override val last: Int,
        override val metres: Double,
        val kind: LinkKind,
        val from: Level,
        val to: Level,
    ) : RouteStep
}

/** A way through the building, never empty. Walks and changes take turns. */
public data class Route(val points: List<MapPoint>, val steps: List<RouteStep>) {
    /** Length of all steps. */
    public val metres: Double = steps.sumOf { it.metres }

    /** Walking time at [speed] metres per second, with waiting for elevators. */
    public fun seconds(speed: Double): Double = metres / speed + ELEVATOR_WAIT_SECONDS * steps.count(::isElevator)

    public companion object {
        /** A guess for the wait and the ride. */
        public const val ELEVATOR_WAIT_SECONDS: Double = 40.0

        internal fun isElevator(step: RouteStep): Boolean = step is RouteStep.Change && step.kind == LinkKind.Elevator
    }
}
