package app.congressnavi.feature.map

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import app.congressnavi.core.designsystem.isMotionReduced
import app.congressnavi.core.model.turnDegrees
import app.congressnavi.feature.map.plan.MapCameraState
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.flow.collectLatest

/** Moves the camera to what is new, or along with the visitor. */
@Composable
internal fun CameraMoves(
    content: MapUiState.Content,
    camera: MapCameraState,
    heading: State<Double?>,
    isFollowing: Boolean,
    turns: Boolean,
    onFocus: () -> Unit,
) {
    val focus = content.focus
    OnceEffect(focus?.id) {
        if (focus == null || focus.points.isEmpty()) return@OnceEffect
        // The sheet has to get its new size first, because the map uses the rest.
        repeat(2) { withFrameNanos {} }
        onFocus()
        camera.animateTo(if (focus.points.size == 1) camera.at(focus.points.first(), PLACE_ZOOM) else camera.fitting(focus.points))
    }
    val current by rememberUpdatedState(content)
    val isMotionReduced = LocalContext.current.isMotionReduced
    LaunchedEffect(isFollowing, turns) {
        if (!isFollowing) return@LaunchedEffect
        camera.stop()
        var up = camera.camera.up
        snapshotFlow {
            val shown = (current.sheet as? Sheet.Navigation)?.on?.shown
            val wanted = if (turns) heading.value ?: up else 0.0
            if (abs(turnDegrees(up, wanted)) > QUIET_DEGREES || !turns) up = wanted
            shown?.let { camera.at(it, NAVIGATION_ZOOM).copy(up = up) }
        }.collectLatest { target ->
            if (target == null) return@collectLatest
            if (isMotionReduced) return@collectLatest camera.jumpTo(target)
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val part = 1 - exp((last - now) / 1e9 * FOLLOW_SPEED)
                last = now
                val next = camera.camera.towards(target, part)
                val isThere = abs(turnDegrees(next.up, target.up)) < 0.1 && maxOf(abs(next.x - target.x), abs(next.y - target.y)) * target.scale < 0.5 &&
                    abs(next.scale / target.scale - 1) < 0.002
                camera.jumpTo(if (isThere) target else next)
                if (isThere) break
            }
        }
    }
}

private const val PLACE_ZOOM = 6.0
private const val NAVIGATION_ZOOM = 8.0
private const val FOLLOW_SPEED = 5.0
private const val QUIET_DEGREES = 3.0
