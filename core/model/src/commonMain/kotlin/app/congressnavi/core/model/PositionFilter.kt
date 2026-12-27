package app.congressnavi.core.model

import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

/** A position with the radius in metres in which the visitor most likely is. */
public data class Position(val point: MapPoint, val accuracy: Double)

/**
 * Keeps track of a visitor from steps, directions and occasional fixes. It moves many guesses at once and drops those
 * that walk through walls, so that corners correct small errors. It knows nothing about routes.
 */
public class PositionFilter(private val grid: WalkGrid, start: Position, private val random: Random = Random.Default) {
    private class Guess(val x: Double, val y: Double, val turn: Double, val stride: Double)

    private var level = start.point.level
    private var guesses = scatter(start)
    private var farFixes = 0

    /** The middle of all guesses and how far they spread. */
    public val estimate: Position
        get() {
            val x = guesses.sumOf { it.x } / guesses.size
            val y = guesses.sumOf { it.y } / guesses.size
            val spread = sqrt(guesses.sumOf { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) } / guesses.size)
            return Position(MapPoint(x, y, level), MIN_ACCURACY + SPREAD_FACTOR * spread)
        }

    /** Starts again at a known position. */
    public fun reset(position: Position) {
        level = position.point.level
        guesses = scatter(position)
        farFixes = 0
    }

    /** One step of [metres] in the direction [bearing] on the plan. If the direction is a guess, [doubt] is its error in degrees. */
    public fun step(bearing: Double, metres: Double, doubt: Double = 0.0) {
        val moved = guesses.mapNotNull { guess ->
            val from = MapPoint(guess.x, guess.y, level)
            val length = metres * guess.stride * (1 + gaussian() * STEP_STRIDE)
            // At a wall it tries to get around. Otherwise the fast ones would drop out first and the rest fall behind.
            STEP_TURNS.firstNotNullOfOrNull { spread ->
                val to = from.moved(bearing + guess.turn + gaussian() * (spread + doubt), length)
                if (grid.isClear(from, to)) guess.movedTo(to) else null
            }
        }
        guesses = if (moved.size >= COUNT / 20) {
            resample(moved)
        } else {
            // The map and the steps disagree, for example at a moved table. Follow the steps and trust them less.
            guesses.map { guess ->
                val to = MapPoint(guess.x, guess.y, level).moved(bearing + guess.turn, metres)
                guess.movedTo(MapPoint(to.x + gaussian() * metres, to.y + gaussian() * metres, level))
            }
        }
    }

    /** The compass error changes along the way, so every guess slowly tries others. Otherwise all share a few old ones. */
    private fun Guess.movedTo(to: MapPoint) = Guess(
        x = to.x,
        y = to.y,
        turn = turn * TURN_KEEPS + gaussian() * TURN_DRIFT,
        stride = stride,
    )

    /** A measured position, for example from Wi-Fi. A single fix far away is ignored, a second one is believed. */
    public fun fix(position: Position) {
        val now = estimate
        val far = position.point.level != level ||
            now.point.planDistanceTo(position.point) > FAR_FACTOR * (now.accuracy + position.accuracy)
        if (far) {
            farFixes++
            if (farFixes >= 2) reset(position)
            return
        }
        farFixes = 0
        val width = 2 * position.accuracy * position.accuracy
        val weights = guesses.map { guess ->
            val dx = guess.x - position.point.x
            val dy = guess.y - position.point.y
            exp(-(dx * dx + dy * dy) / width)
        }
        guesses = resample(guesses, weights)
    }

    private fun scatter(position: Position): List<Guess> {
        val radius = ((position.accuracy - MIN_ACCURACY) / SPREAD_FACTOR).coerceAtLeast(0.3) / sqrt(2.0)
        return List(COUNT) {
            Guess(
                x = position.point.x + gaussian() * radius,
                y = position.point.y + gaussian() * radius,
                turn = gaussian() * HEADING_ERROR,
                stride = MEAN_STRIDE + gaussian() * STRIDE_ERROR,
            )
        }
    }

    private fun resample(from: List<Guess>, weights: List<Double>? = null): List<Guess> {
        val total = weights?.sum() ?: 0.0
        if (weights != null && total <= 1e-9) return guesses
        val step = if (weights == null) from.size.toDouble() / COUNT else total / COUNT
        var position = random.nextDouble() * step
        var index = 0
        var sum = weights?.first() ?: 1.0
        return List(COUNT) {
            while (position > sum && index < from.lastIndex) sum += weights?.get(++index) ?: 1.0.also { index++ }
            position += step
            from[index]
        }
    }

    private fun gaussian(): Double {
        // Marsaglia's polar method, because kotlin.random has only even distributions.
        while (true) {
            val u = random.nextDouble(-1.0, 1.0)
            val v = random.nextDouble(-1.0, 1.0)
            val s = u * u + v * v
            if (s > 0 && s < 1) return u * sqrt(-2 * kotlin.math.ln(s) / s)
        }
    }

    private companion object {
        // Tuned with simulated walks on the real map, see SimulatedWalksTest.
        const val COUNT = 1500
        const val MIN_ACCURACY = 2.0
        const val SPREAD_FACTOR = 1.5
        const val HEADING_ERROR = 12.0
        const val TURN_DRIFT = 1.5
        const val TURN_KEEPS = 0.99

        /** Makes up for the wrong directions, because a zigzag gets less far. */
        const val MEAN_STRIDE = 1.03
        const val STRIDE_ERROR = 0.1

        /** First a normal step, then more and more to the side. */
        val STEP_TURNS = listOf(6.0, 25.0, 50.0, 70.0)
        const val STEP_STRIDE = 0.1
        const val FAR_FACTOR = 1.5
    }
}
