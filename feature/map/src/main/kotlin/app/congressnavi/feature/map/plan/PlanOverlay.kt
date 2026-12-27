package app.congressnavi.feature.map.plan

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.CongressColors
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.drawBarbara
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep
import app.congressnavi.feature.map.icon

/** The visitor on the map. */
internal data class Me(
    val point: MapPoint,
    val accuracy: Double,
    /** Where to go from here, in degrees on the plan. */
    val bearing: Double? = null,
)

/** What lies over the floor: the way, the names and the visitor. */
internal class Overlay(
    val level: Level,
    val places: List<Place>,
    val rules: LabelRules,
    val route: Route? = null,
    /** The way already done, in points of [route]. The line starts at [me] then. */
    val walkedTo: Int = 0,
    val me: Me? = null,
)

/** Remembers which names are on the screen, for taps and against flicker. */
internal class ShownLabels {
    var labels: List<PlacedLabel> = emptyList()
}

/** From the middle of a stage to its closest wall, in metres. */
private const val HALF_STAGE = 20

@Composable
internal fun PlanOverlay(
    state: MapCameraState,
    overlay: Overlay,
    heading: () -> Double?,
    covered: () -> List<Rect>,
    labels: LabelPainter,
    shown: ShownLabels,
    modifier: Modifier = Modifier,
) {
    val colors = CongressTheme.colors
    val changes = LinkKind.entries.associateWith { painterResource(it.icon) }
    val flag = painterResource(CongressIcons.Flag)
    val line = remember { Path() }
    Canvas(modifier) {
        val me = overlay.me?.takeIf { it.point.level == overlay.level }
        val here = me?.let { state.project(it.point) }
        if (me != null && here != null) {
            val radius = (me.accuracy * state.camera.scale).toFloat()
            drawCircle(colors.me, radius, here, alpha = 0.2f)
            // The dark line below makes it visible on a light floor.
            drawCircle(colors.onMe, radius, here, style = Stroke(3.5.dp.toPx()), alpha = 0.6f)
            drawCircle(colors.me, radius, here, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        }
        val changeBoxes = mutableListOf<Pair<LinkKind, Rect>>()
        overlay.route?.let { route ->
            drawRoute(route, overlay, state, here.takeIf { overlay.walkedTo > 0 }, line, colors)
            val side = LabelPainter.ICON.dp.toPx()
            for (step in route.steps) {
                if (step !is RouteStep.Change || step.last <= overlay.walkedTo) continue
                val end = listOf(step.first, step.last).map(route.points::get).firstOrNull { it.level == overlay.level } ?: continue
                changeBoxes += step.kind to Rect(state.project(end) - Offset(side / 2, side / 2), Size(side, side))
            }
        }
        val target = overlay.rules.selected?.takeIf { overlay.rules.navigating }?.let { state.project(it.point) }
        val mark = target?.let { targetMark(it, state.anchor, state.free, covered() + changeBoxes.map { (_, box) -> box }, TargetMarkSide.toPx()) }
        val meBox = here?.let { Rect(it, 26.dp.toPx()) }
        shown.labels = placeLabels(
            places = overlay.places,
            rules = overlay.rules,
            zoom = state.zoom,
            screen = size,
            covered = covered() + changeBoxes.map { it.second } + listOfNotNull(mark),
            me = meBox,
            aside = (HALF_STAGE * state.camera.scale).toFloat(),
            before = shown.labels.mapTo(HashSet()) { it.place.id },
            sizes = labels,
            project = { state.project(it.point) },
        )
        for (label in shown.labels.asReversed()) with(labels) { draw(label) }
        for ((kind, box) in changeBoxes) drawIconBox(changes.getValue(kind), box.topLeft, box.width, colors.me, colors.onMe)
        if (target != null && mark != null) drawTargetMark(flag, mark, target, colors)
    }
    // Apart from the rest, because the direction changes many times per second and nothing else has to follow.
    Canvas(modifier) {
        val me = overlay.me?.takeIf { it.point.level == overlay.level } ?: return@Canvas
        val up = state.camera.up
        val facing = heading()
        drawBarbara(
            center = state.project(me.point),
            radius = 18.dp.toPx(),
            ring = colors.me,
            facing = facing?.let { (it - up).toFloat() },
            looking = (me.bearing ?: facing)?.let { (it - up).toFloat() },
        )
    }
}

/** A yellow line on a black one, only the parts on this floor. */
private fun DrawScope.drawRoute(route: Route, overlay: Overlay, state: MapCameraState, start: Offset?, line: Path, colors: CongressColors) {
    line.rewind()
    var isOpen = false
    if (start != null) {
        line.moveTo(start.x, start.y)
        isOpen = true
    }
    for (i in overlay.walkedTo..route.points.lastIndex) {
        val point = route.points[i]
        if (point.level != overlay.level) {
            isOpen = false
            continue
        }
        val at = state.project(point)
        if (isOpen) line.lineTo(at.x, at.y) else line.moveTo(at.x, at.y)
        isOpen = true
    }
    drawPath(line, colors.onMe, style = Stroke(13.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Round))
    drawPath(line, colors.me, style = Stroke(7.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Round))
}

internal fun Position.asMe(): Me = Me(point, accuracy)
