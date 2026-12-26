package app.congressnavi.core.model

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/** A spot on a floor in metres. [x] grows to the right and [y] upwards on the plan of c3nav. */
public data class MapPoint(val x: Double, val y: Double, val level: Level) {
    /** Distance on the plan in metres, whatever the floors. */
    public fun planDistanceTo(other: MapPoint): Double = hypot(other.x - x, other.y - y)

    /** Direction to [other] in degrees, clockwise from the top of the plan. */
    public fun bearingTo(other: MapPoint): Double = normalizeDegrees(atan2(other.x - x, other.y - y) * 180 / PI)
}

/** The same direction between 0 and 360. */
public fun normalizeDegrees(degrees: Double): Double = ((degrees % 360) + 360) % 360

/** The shortest turn from [from] to [to] between -180 and 180, positive to the right. */
public fun turnDegrees(from: Double, to: Double): Double = normalizeDegrees(to - from + 180) - 180

/**
 * Where the top of the plan points, in degrees clockwise from true north.
 *
 * c3nav turns UTM zone 33 by 40.94 degrees, and at the venue the grid lies 4.02 degrees west of true north.
 */
public const val PLAN_TOP_TRUE_BEARING: Double = 40.94 - 4.02

/** Turns a compass direction from true north into a direction on the plan. */
public fun planBearingOf(trueBearing: Double): Double = normalizeDegrees(trueBearing - PLAN_TOP_TRUE_BEARING)
