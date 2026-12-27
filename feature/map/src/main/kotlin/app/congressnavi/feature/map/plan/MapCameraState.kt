package app.congressnavi.feature.map.plan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The camera of the map on the screen, and everything that moves it. */
@Stable
internal class MapCameraState(initial: MapCamera, private val density: Float, private val scope: CoroutineScope) {
    var camera by mutableStateOf(initial)
        private set

    var size by mutableStateOf(Size.Zero)

    /** The part of the screen that no box covers. */
    var free by mutableStateOf(Rect.Zero)
        private set

    /** Puts the visitor into the lower part of the screen, so that more of the way ahead is visible. */
    var looksAhead by mutableStateOf(false)
        private set

    /** The boxes around the map changed. The map itself stays where it is. */
    fun layOut(free: Rect = this.free, looksAhead: Boolean = this.looksAhead) {
        if (free == this.free && looksAhead == this.looksAhead) return
        val before = anchor
        val isFirst = this.free == Rect.Zero
        this.free = free
        this.looksAhead = looksAhead
        if (!isFirst) camera = camera.panned(before - anchor)
    }

    private var animation: Job? = null

    /** Where [MapCamera.x] and [MapCamera.y] are on the screen. */
    val anchor: Offset
        get() = Offset(free.center.x, if (looksAhead) free.top + free.height * AHEAD else free.center.y)

    /** Zoom in dp per metre, the same on every screen. */
    val zoom: Double get() = camera.scale / density

    fun project(point: MapPoint): Offset = camera.project(point) + anchor

    /** The spot of the plan under [at], which is on the floor that the map shows. */
    fun unproject(at: Offset, level: Level): MapPoint = camera.unproject(at - anchor).copy(level = level)

    fun stop() {
        animation?.cancel()
    }

    fun gesture(at: Offset, pan: Offset, zoom: Float, turn: Float) {
        val around = at - anchor
        camera = camera.panned(pan).changed(limited(camera.scale * zoom), camera.up - turn, around)
    }

    fun fling(velocity: Offset) {
        animate {
            var last = Offset.Zero
            Animatable(Offset.Zero, Offset.VectorConverter).animateDecay(velocity, exponentialDecay(frictionMultiplier = 1.6f)) {
                camera = camera.panned(value - last)
                last = value
            }
        }
    }

    /** Moves by a third of the screen, to the right for a positive [x] and down for a positive [y]. */
    fun panBy(x: Int, y: Int) = animateTo(camera.panned(Offset(-x * size.width / 3, -y * size.height / 3)))

    /** Zooms by [factor], while the spot at [at] stays where it is. */
    fun zoomBy(factor: Double, at: Offset = anchor) = animateTo(camera.changed(limited(camera.scale * factor), camera.up, at - anchor))

    fun animateTo(target: MapCamera) {
        val start = camera
        animate {
            Animatable(0f).animateTo(1f, tween(FLIGHT_MILLIS, easing = FastOutSlowInEasing)) {
                camera = start.towards(target, value.toDouble())
            }
        }
    }

    private fun animate(block: suspend () -> Unit) {
        stop()
        animation = scope.launch { block() }
    }

    fun jumpTo(target: MapCamera) {
        stop()
        camera = target
    }

    /** Looks at one spot with at least [zoom] dp per metre. */
    fun at(point: MapPoint, zoom: Double): MapCamera = MapCamera(point.x, point.y, limited(zoom * density))

    /** Shows all [points] at once, but never closer than [CLOSEST_FIT] dp per metre. */
    fun fitting(points: List<MapPoint>): MapCamera {
        val left = points.minOf { it.x }
        val right = points.maxOf { it.x }
        val bottom = points.minOf { it.y }
        val top = points.maxOf { it.y }
        val margin = 48 * density
        val scale = minOf(
            maxOf(free.width - 2 * margin, margin) / maxOf(right - left, SMALLEST_VIEW),
            maxOf(free.height - 2 * margin, margin) / maxOf(top - bottom, SMALLEST_VIEW),
            CLOSEST_FIT * density,
        )
        return MapCamera((left + right) / 2, (bottom + top) / 2, limited(scale))
    }

    private fun limited(scale: Double) = scale.coerceIn(MIN_ZOOM * density, MAX_ZOOM * density)

    companion object {
        const val MIN_ZOOM = 0.55
        private const val CLOSEST_FIT = 7.0
        const val MAX_ZOOM = 26.0
        private const val AHEAD = 0.68f
        private const val FLIGHT_MILLIS = 450
        private const val SMALLEST_VIEW = 12.0

        /** The middle of hall A1, for the very first look. */
        val Start = MapCamera(300.0, 280.0, 2.0)

        fun saver(density: Float, scope: CoroutineScope): Saver<MapCameraState, Any> = Saver(
            save = { state -> state.camera.let { listOf(it.x, it.y, it.scale / density, it.up) } },
            restore = { saved ->
                @Suppress("UNCHECKED_CAST")
                val (x, y, zoom, up) = saved as List<Double>
                MapCameraState(MapCamera(x, y, zoom * density, up), density, scope)
            },
        )
    }
}

@Composable
internal fun rememberMapCameraState(): MapCameraState {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val saver = remember(density, scope) { MapCameraState.saver(density, scope) }
    return rememberSaveable(density, saver = saver) {
        MapCameraState(MapCameraState.Start.run { copy(scale = scale * density) }, density, scope)
    }
}
