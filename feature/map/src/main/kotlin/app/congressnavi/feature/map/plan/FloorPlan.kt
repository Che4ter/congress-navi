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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.MapColors
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.turnDegrees
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/** A drawn part of the floor, larger than the screen. */
private class Frame(
    val image: ImageBitmap,
    /** Shows the middle of [image]. Its scale is in pixels of the screen. */
    val camera: MapCamera,
    /** Pixels of [image] per pixel of the screen. */
    val resolution: Float,
)

/**
 * The floor under everything else. A background thread draws it, and until the next picture is ready the last one is
 * moved, turned and scaled along. So every gesture is smooth, however much there is to draw.
 */
@Composable
internal fun FloorPlan(state: MapCameraState, floor: FloorMap?, drawing: CoroutineDispatcher, modifier: Modifier = Modifier) {
    val colors = CongressTheme.colors.map
    val density = LocalDensity.current.density
    var frame by remember { mutableStateOf<Frame?>(null) }
    LaunchedEffect(floor, colors, density, drawing) {
        if (floor == null) {
            frame = null
            return@LaunchedEffect
        }
        val renderer = withContext(drawing) { FrameRenderer(floor, colors, density) }
        snapshotFlow { Triple(state.camera, state.anchor, state.size) }.conflate().collect { (camera, anchor, size) ->
            if (size.minDimension < 1) return@collect
            val isCurrent = { state.camera == camera && state.anchor == anchor && state.size == size }
            val middle = camera.unproject(Offset(size.width / 2, size.height / 2) - anchor)
            val view = camera.copy(x = middle.x, y = middle.y)
            if (density > SHARP_DENSITY) {
                frame = withContext(drawing) { renderer.render(view, size, resolution = 0.5f) }
                // Full resolution takes four times as long, so it waits until nothing moves.
                if (isCurrent()) delay(REST_MILLIS)
            }
            if (density <= SHARP_DENSITY || isCurrent()) frame = withContext(drawing) { renderer.render(view, size, resolution = 1f) }
        }
    }
    Canvas(modifier) {
        drawRect(colors.outside)
        val shown = frame ?: return@Canvas
        val camera = state.camera
        val middle = camera.project(shown.camera.x, shown.camera.y) + state.anchor
        val scale = (camera.scale / shown.camera.scale / shown.resolution).toFloat()
        withTransform({
            translate(middle.x, middle.y)
            rotate(turnDegrees(camera.up, shown.camera.up).toFloat(), Offset.Zero)
            scale(scale, scale, Offset.Zero)
            translate(-shown.image.width / 2f, -shown.image.height / 2f)
        }) {
            drawImage(shown.image, filterQuality = FilterQuality.Low)
        }
    }
}

private const val SHARP_DENSITY = 1.5f
private const val REST_MILLIS = 60L

private class FrameRenderer(floor: FloorMap, colors: MapColors, private val density: Float) {
    private val painter = FloorPainter(FloorShapes(floor), colors)
    private val pools = HashMap<Float, ArrayDeque<Bitmap>>()

    fun render(view: MapCamera, screen: Size, resolution: Float): Frame {
        val size = IntSize((screen.width * MARGIN * resolution).toInt(), (screen.height * MARGIN * resolution).toInt())
        val bitmap = nextBitmap(size, resolution)
        painter.paint(bitmap, view.copy(scale = view.scale * resolution), density * resolution)
        return Frame(bitmap.asImageBitmap(), view, resolution)
    }

    /** Takes turns between three bitmaps per resolution. The last two may still be on their way to the screen. */
    private fun nextBitmap(size: IntSize, resolution: Float): Bitmap {
        val pool = pools.getOrPut(resolution) { ArrayDeque() }
        pool.removeAll { it.width != size.width || it.height != size.height }
        val bitmap = if (pool.size < 3) createBitmap(size.width, size.height) else pool.removeFirst()
        pool.addLast(bitmap)
        return bitmap
    }

    private companion object {
        /** How much larger than the screen a frame is, so that there is something to show while moving. */
        const val MARGIN = 1.25f
    }
}
