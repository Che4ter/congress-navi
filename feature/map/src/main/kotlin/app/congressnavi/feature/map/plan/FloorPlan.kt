package app.congressnavi.feature.map.plan

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.LifecycleStartEffect
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.MapColors
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.Zone
import app.congressnavi.core.model.turnDegrees
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** What the screen shows. The anchor of [camera] is in the middle of the screen. */
internal data class PlanView(val camera: MapCamera, val screen: Size)

/** A drawn part of the floor, larger than the screen. */
private class Frame(
    val bitmap: Bitmap,
    val view: PlanView,
    /** Pixels of [bitmap] per pixel of the screen. */
    val resolution: Float,
) {
    val image = bitmap.asImageBitmap()
}

/** How badly the screen needs a new picture. */
internal enum class Need { Nothing, Soon, Now }

/** Whether a picture of [drawn] still does for [wanted]. Moved, turned and scaled a bit, it looks the same. */
internal fun needOf(drawn: PlanView, wanted: PlanView): Need {
    if (drawn.screen != wanted.screen) return Need.Now
    val zoomed = wanted.camera.scale / drawn.camera.scale
    // How far the corners of the screen are outside of the drawn one, where 1 is the edge of the picture.
    val used = listOf(-1f to -1f, -1f to 1f, 1f to -1f, 1f to 1f).maxOf { (x, y) ->
        val corner = wanted.camera.unproject(Offset(x * wanted.screen.width / 2, y * wanted.screen.height / 2))
        val at = drawn.camera.project(corner)
        max(abs(at.x) / drawn.screen.width, abs(at.y) / drawn.screen.height) * 2 / MARGIN
    }
    return when {
        used > 1 || zoomed > BLURRED -> Need.Now
        used > 1 - (1 - 1 / MARGIN) / 2 || zoomed > COARSE || zoomed < 1 / COARSE -> Need.Soon
        abs(turnDegrees(drawn.camera.up, wanted.camera.up)) > MOST_TURN -> Need.Soon
        else -> Need.Nothing
    }
}

/** True if nobody can tell the picture from a new one. */
private fun Frame.isPerfectFor(wanted: PlanView) = resolution == 1f && needOf(view, wanted) == Need.Nothing &&
    abs(wanted.camera.scale / view.camera.scale - 1) < 0.005 && abs(turnDegrees(view.camera.up, wanted.camera.up)) < 0.5

private fun MapCameraState.view(): PlanView {
    val middle = camera.unproject(Offset(size.width / 2, size.height / 2) - anchor)
    return PlanView(camera.copy(x = middle.x, y = middle.y), size)
}

/**
 * The floor under everything else. A background thread draws it, and until the next picture is ready the last one is
 * moved, turned and scaled along. So every gesture is smooth, however much there is to draw. Below it lies a small
 * picture of the whole floor for swipes that are faster than the drawing.
 */
@Composable
internal fun FloorPlan(state: MapCameraState, floor: FloorMap?, drawing: CoroutineDispatcher, modifier: Modifier = Modifier) {
    val colors = CongressTheme.colors.map
    val density = LocalDensity.current.density
    val studio = remember { Studio() }
    var isStarted by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<Frame?>(null) }
    var overview by remember { mutableStateOf<Frame?>(null) }
    LifecycleStartEffect(studio) {
        isStarted = true
        // Other apps need the memory more as long as nobody looks.
        onStopOrDispose {
            isStarted = false
            frame = null
            studio.clear()
        }
    }
    LaunchedEffect(isStarted, floor, colors, density, drawing) {
        if (!isStarted) return@LaunchedEffect
        overview = null
        if (floor == null) {
            frame = null
            return@LaunchedEffect
        }
        val painter = withContext(drawing) { FloorPainter(studio.shapesOf(floor), colors) }
        suspend fun draw(view: PlanView, resolution: Float) {
            frame = withContext(drawing) { studio.draw(painter, view, density, resolution, shown = frame?.bitmap) }
            // The picture before may still be on its way to the screen, and it is the next one to be painted over.
            repeat(2) { withFrameNanos {} }
        }
        var isFresh = false
        snapshotFlow { state.view() }.conflate().collect { view ->
            if (view.screen.minDimension < 1) return@collect
            val need = frame?.takeIf { isFresh }?.let { needOf(it.view, view) } ?: Need.Now
            // Full resolution takes four times as long, so it has to wait if something is missing on the screen.
            if (need != Need.Nothing) draw(view, if (need == Need.Now && density > SHARP_DENSITY) 0.5f else 1f)
            isFresh = true
            if (frame?.isPerfectFor(view) == false) {
                val isResting = withTimeoutOrNull(REST_MILLIS) { snapshotFlow { state.view() }.first { it != view } } == null
                if (isResting) draw(view, 1f)
            }
            if (overview == null) overview = withContext(drawing) { studio.drawAll(painter, floor) }
        }
    }
    Canvas(modifier) {
        drawRect(colors.outside)
        val shown = frame
        if (shown == null || needOf(shown.view, state.view()) == Need.Now) overview?.let { draw(it, state) }
        if (shown != null) draw(shown, state)
    }
}

private fun DrawScope.draw(frame: Frame, state: MapCameraState) {
    val camera = state.camera
    val drawn = frame.view.camera
    val middle = camera.project(drawn.x, drawn.y) + state.anchor
    val scale = (camera.scale / drawn.scale / frame.resolution).toFloat()
    val turn = turnDegrees(camera.up, drawn.up).toFloat()
    val corner = Offset(frame.image.width / 2f, frame.image.height / 2f)
    if (scale == 1f && turn == 0f) {
        // Whole pixels keep thin lines sharp.
        val at = middle - corner
        drawImage(frame.image, Offset(at.x.roundToInt().toFloat(), at.y.roundToInt().toFloat()))
        return
    }
    withTransform({
        translate(middle.x, middle.y)
        rotate(turn, Offset.Zero)
        scale(scale, scale, Offset.Zero)
        translate(-corner.x, -corner.y)
    }) {
        drawImage(frame.image, filterQuality = FilterQuality.Low)
    }
}

private const val SHARP_DENSITY = 1.5f
private const val REST_MILLIS = 60L

/** How much larger than the screen a frame is, so that there is something to show while moving. */
private const val MARGIN = 1.25f

/** From here on a scaled picture looks coarse, and later blurred. */
private const val COARSE = 1.2
private const val BLURRED = 2.0

/** The low walls always show their side to the bottom of the screen, so a turned picture is slightly wrong. */
private const val MOST_TURN = 5.0

/** Keeps what is expensive to make: the shapes of the floors and the large bitmaps. */
private class Studio {
    private val shapes = HashMap<FloorMap, FloorShapes>()
    private val bitmaps = mutableListOf<Bitmap>()
    private var screen = Size.Zero

    fun shapesOf(floor: FloorMap): FloorShapes = shapes.getOrPut(floor) { FloorShapes(floor) }

    fun draw(painter: FloorPainter, view: PlanView, density: Float, resolution: Float, shown: Bitmap?): Frame {
        val bitmap = nextBitmap(view.screen, resolution, shown)
        painter.paint(bitmap, view.camera.copy(scale = view.camera.scale * resolution), density * resolution)
        // Sends it to the graphics chip now, else the next picture on the screen would have to wait for that.
        bitmap.prepareToDraw()
        return Frame(bitmap, view, resolution)
    }

    /** The whole floor in a few pixels. */
    fun drawAll(painter: FloorPainter, floor: FloorMap): Frame? {
        val inside = shapesOf(floor).zones[Zone.Inside]?.takeIf { it.isNotEmpty() } ?: return null
        val left = inside.minOf { it.left } - OVERVIEW_EDGE
        val right = inside.maxOf { it.right } + OVERVIEW_EDGE
        val top = inside.minOf { it.top } - OVERVIEW_EDGE
        val bottom = inside.maxOf { it.bottom } + OVERVIEW_EDGE
        val screen = Size((right - left) * OVERVIEW_SCALE, (bottom - top) * OVERVIEW_SCALE)
        val bitmap = createBitmap(screen.width.roundToInt(), screen.height.roundToInt())
        val camera = MapCamera((left + right) / 2.0, -(top + bottom) / 2.0, OVERVIEW_SCALE.toDouble())
        painter.paint(bitmap, camera, density = 1f)
        return Frame(bitmap, PlanView(camera, screen), resolution = 1f)
    }

    @Synchronized
    fun clear() = bitmaps.clear()

    /** Never the one on the screen, so there are at most two of each size. */
    @Synchronized
    private fun nextBitmap(screen: Size, resolution: Float, shown: Bitmap?): Bitmap {
        if (screen != this.screen) bitmaps.clear()
        this.screen = screen
        val width = (screen.width * MARGIN * resolution).toInt()
        val height = (screen.height * MARGIN * resolution).toInt()
        return bitmaps.firstOrNull { it !== shown && it.width == width && it.height == height }
            ?: createBitmap(width, height).also { bitmaps += it }
    }

    private companion object {
        const val OVERVIEW_SCALE = 1.5f
        const val OVERVIEW_EDGE = 20f
    }
}
