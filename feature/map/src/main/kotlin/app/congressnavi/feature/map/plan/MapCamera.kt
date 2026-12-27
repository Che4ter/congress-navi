package app.congressnavi.feature.map.plan

import androidx.compose.ui.geometry.Offset
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.normalizeDegrees
import app.congressnavi.core.model.turnDegrees
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * How the plan lies on the screen. [x] and [y] in metres are at the anchor of the screen, [scale] is pixels per metre
 * and [up] the direction on the plan, in degrees, that points to the top of the screen.
 */
internal data class MapCamera(val x: Double, val y: Double, val scale: Double, val up: Double = 0.0) {
    private val cos = cos(up * PI / 180)
    private val sin = sin(up * PI / 180)

    /** Where a spot of the plan is on the screen, seen from the anchor. */
    fun project(planX: Double, planY: Double): Offset {
        val right = (planX - x) * scale
        val down = (y - planY) * scale
        return Offset((right * cos + down * sin).toFloat(), (down * cos - right * sin).toFloat())
    }

    fun project(point: MapPoint): Offset = project(point.x, point.y)

    /** The spot of the plan at [offset] from the anchor. */
    fun unproject(offset: Offset, level: Level = Level.Ground): MapPoint = MapPoint(
        x = x + (offset.x * cos - offset.y * sin) / scale,
        y = y - (offset.y * cos + offset.x * sin) / scale,
        level = level,
    )

    /** The content follows a finger that moves by [pan]. */
    fun panned(pan: Offset): MapCamera = unproject(-pan).let { copy(x = it.x, y = it.y) }

    /** Changes scale and direction, while the spot at [around] stays under the finger. */
    fun changed(scale: Double, up: Double, around: Offset): MapCamera {
        val fixed = unproject(around)
        val next = copy(scale = scale, up = normalizeDegrees(up))
        val moved = next.unproject(around)
        return next.copy(x = next.x + fixed.x - moved.x, y = next.y + fixed.y - moved.y)
    }

    /** A camera between this one and [other]. Zooming feels even if it grows by factors. */
    fun towards(other: MapCamera, part: Double): MapCamera = MapCamera(
        x = x + (other.x - x) * part,
        y = y + (other.y - y) * part,
        scale = scale * Math.pow(other.scale / scale, part),
        up = normalizeDegrees(up + turnDegrees(up, other.up) * part),
    )
}
