package app.congressnavi.core.model

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Finds north without a compass, or while steel fools it. The gyroscope knows the shape of a walk, but not how it lies on the
 * plan. Two known positions that are far apart tell that. Walls do not count, because in a wide hall they fit many
 * directions. That led real walks astray.
 */
public class NorthFinder {
    /** The [x] and [y] are where the steps led to so far, with the north of the gyroscope. */
    private class Known(val x: Double, val y: Double, val position: Position, val steps: Int)

    private class Hint(val turn: Double, val weight: Double, val steps: Int)

    private val known = ArrayDeque<Known>()
    private val hints = ArrayDeque<Hint>()
    private var x = 0.0
    private var y = 0.0
    private var steps = 0

    /** What to add to the directions of the steps to get degrees on the plan. Null as long as nobody can tell. */
    public var north: Double? = null
        private set

    /** One step of [metres] in the direction [turned] against an unknown north. */
    public fun step(turned: Double, metres: Double) {
        x += metres * sin(turned * PI / 180)
        y += metres * cos(turned * PI / 180)
        steps++
    }

    /** The visitor is at [position], for example because of Wi-Fi. Returns true if that tells something new about [north]. */
    public fun arrive(position: Position): Boolean {
        while (known.isNotEmpty() && steps - known.first().steps > MEMORY_STEPS) known.removeFirst()
        while (hints.isNotEmpty() && steps - hints.first().steps > MEMORY_STEPS) hints.removeFirst()
        val new = known.mapNotNull { hintFrom(it, position) }
        hints += new
        known += Known(x, y, position, steps)
        north = agreed()
        return new.isNotEmpty() && north != null
    }

    private fun hintFrom(from: Known, to: Position): Hint? {
        if (from.position.point.level != to.point.level) return null
        val metres = from.position.point.planDistanceTo(to.point)
        val walked = hypot(x - from.x, y - from.y)
        val error = atan2(hypot(from.position.accuracy, to.accuracy) / 2, metres) * 180 / PI
        // If the steps lead somewhere else, one of the positions is wrong or the phone missed too many steps.
        if (error > MOST_ERROR || walked < metres * LEAST_SHARE || walked > metres * MOST_SHARE) return null
        val turn = from.position.point.bearingTo(to.point) - atan2(x - from.x, y - from.y) * 180 / PI
        return Hint(turn, 1 / (error * error), steps)
    }

    /** The mean of all hints, or null if they contradict each other. */
    private fun agreed(): Double? {
        if (hints.isEmpty()) return null
        val east = hints.sumOf { it.weight * sin(it.turn * PI / 180) }
        val north = hints.sumOf { it.weight * cos(it.turn * PI / 180) }
        val agreement = hypot(east, north) / hints.sumOf(Hint::weight)
        return if (agreement < LEAST_AGREEMENT) null else normalizeDegrees(atan2(east, north) * 180 / PI)
    }

    private companion object {
        /** In degrees. Two positions from Wi-Fi with 15 metres each have to be 40 metres apart for that. */
        const val MOST_ERROR = 15.0

        /** Phones miss steps in a crowd, but they hardly ever count too many. */
        const val LEAST_SHARE = 0.55
        const val MOST_SHARE = 1.35

        /** The mean of directions that are about 25 degrees apart. */
        const val LEAST_AGREEMENT = 0.9

        /** The gyroscope may drift by 20 degrees per minute, so old positions soon stop counting. */
        const val MEMORY_STEPS = 130
    }
}
