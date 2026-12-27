package app.congressnavi.feature.map.plan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.CongressColors
import kotlin.math.PI
import kotlin.math.atan2

/**
 * Where a mark of [side] pixels at the edge of the [free] part of the map tells in which direction [target] is, seen from
 * [from]. Null if the target itself is visible.
 */
internal fun targetMark(target: Offset, from: Offset, free: Rect, covered: List<Rect>, side: Float): Rect? {
    if (target in free || free.width < 2 * side || free.height < 2 * side) return null
    val way = target - from
    val steps = (way.getDistance() / (side / 4)).toInt()
    var last: Rect? = null
    for (i in 0..steps) {
        val box = Rect(from + way * (i.toFloat() / maxOf(steps, 1)), side / 2)
        if (box.left < free.left || box.top < free.top || box.right > free.right || box.bottom > free.bottom) break
        if (covered.none(box::overlaps)) last = box
    }
    return last
}

/** The flag of the target with a tip that points to it. */
internal fun DrawScope.drawTargetMark(flag: Painter, mark: Rect, target: Offset, colors: CongressColors) {
    val side = LabelPainter.ICON.dp.toPx()
    val way = target - mark.center
    rotate((atan2(way.y, way.x) * 180 / PI).toFloat(), mark.center) {
        // The corners of the box stick out when the tip is turned, so it starts behind them.
        val start = mark.center.x + side * 0.72f
        val tip = Path().apply {
            moveTo(mark.right, mark.center.y)
            lineTo(start, mark.center.y - side * 0.3f)
            lineTo(start, mark.center.y + side * 0.3f)
            close()
        }
        drawPath(tip, colors.onMe, style = Stroke(4.dp.toPx()))
        drawPath(tip, colors.me)
    }
    drawIconBox(flag, mark.center - Offset(side / 2, side / 2), side, colors.me, colors.onMe)
}

/** The size of the mark with its tip. */
internal val TargetMarkSide = 58.dp
