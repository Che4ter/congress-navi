package app.congressnavi.core.positioning

import app.congressnavi.core.model.normalizeDegrees
import kotlin.math.PI
import kotlin.math.atan2

/**
 * Where a phone points, in degrees clockwise from the north of [rotation], a matrix as in Android's `SensorManager`.
 *
 * Lying flat, a phone points with its upper edge, and held upright with its back. The sum of both works for every
 * angle between. [screenTurn] is the rotation of the screen in quarter turns, as in Android's `Display.getRotation()`.
 */
internal fun pointingDirection(rotation: FloatArray, screenTurn: Int): Double {
    // The columns are the axes of the phone, the rows are east and north.
    val upperEdge = when (screenTurn) {
        1 -> rotation[0] to rotation[3]
        2 -> -rotation[1] to -rotation[4]
        3 -> -rotation[0] to -rotation[3]
        else -> rotation[1] to rotation[4]
    }
    val east = upperEdge.first - rotation[2]
    val north = upperEdge.second - rotation[5]
    return normalizeDegrees(atan2(east, north) * 180 / PI)
}
