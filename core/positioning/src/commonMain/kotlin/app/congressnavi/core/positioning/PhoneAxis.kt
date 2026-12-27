package app.congressnavi.core.positioning

import app.congressnavi.core.model.normalizeDegrees
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/**
 * How a phone is held. [rotation] is a matrix as in Android's `SensorManager`, its columns are the axes of the phone
 * and its rows are east, north and up. [screenTurn] is the rotation of the screen in quarter turns, as in Android's
 * `Display.getRotation()`.
 */
public class Attitude(private val rotation: FloatArray, private val screenTurn: Int) {
    /** The upper edge of the screen as somebody sees it, in the given row. */
    private fun upperEdge(row: Int): Float = when (screenTurn) {
        1 -> rotation[row * 3]
        2 -> -rotation[row * 3 + 1]
        3 -> -rotation[row * 3]
        else -> rotation[row * 3 + 1]
    }

    private fun sideEdge(row: Int): Float = if (screenTurn % 2 == 1) rotation[row * 3 + 1] else rotation[row * 3]

    /**
     * Where the phone points, in degrees clockwise from north.
     *
     * Lying flat, a phone points with its upper edge, and held upright with its back. The sum of both works for every
     * angle between.
     */
    public val pointing: Double
        get() = normalizeDegrees(atan2(upperEdge(0) - rotation[2], upperEdge(1) - rotation[5]) * 180 / PI)

    /**
     * True if somebody most likely looks at the screen while walking, so the phone points where they go. In a pocket or
     * a hand that hangs down it points anywhere.
     */
    internal val isRead: Boolean
        get() = rotation[8] > SCREEN_UP && upperEdge(2) > EDGE_DOWN && abs(sideEdge(2)) < TILTED

    /** How far the phone turned around the vertical since [before], in degrees clockwise, whatever else it did. */
    internal fun turnSince(before: Attitude): Double {
        fun part(row: Int, column: Int) = (0..2).sumOf { (rotation[row * 3 + it] * before.rotation[column * 3 + it]).toDouble() }
        return -atan2(part(1, 0) - part(0, 1), part(0, 0) + part(1, 1)) * 180 / PI
    }

    private companion object {
        const val SCREEN_UP = 0.2f
        const val EDGE_DOWN = -0.3f
        const val TILTED = 0.6f
    }
}
