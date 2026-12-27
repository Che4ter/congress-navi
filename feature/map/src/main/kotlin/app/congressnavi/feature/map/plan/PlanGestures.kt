package app.congressnavi.feature.map.plan

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlin.math.abs

/**
 * Moves the map with one finger, zooms and turns it with two. Turning needs a clear twist first, so that nobody turns
 * the map while zooming. A tap goes to [onTap], a double tap zooms in.
 */
internal suspend fun PointerInputScope.planGestures(state: MapCameraState, onMove: () -> Unit, onTap: (Offset) -> Unit) {
    var lastTapAt = 0L
    var lastTap = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown()
        state.stop()
        val velocity = VelocityTracker().apply { addPointerInputChange(down) }
        var moved = Offset.Zero
        var twist = 0f
        var isMoving = false
        var fingers = 1
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.count { it.pressed }
            // The system took over, for example for its back gesture, so this was no tap.
            if (event.changes.any { it.isConsumed }) return@awaitEachGesture
            if (pressed == 0) break
            fingers = maxOf(fingers, pressed)
            val pan = event.calculatePan()
            val turn = event.calculateRotation()
            moved += pan
            twist += turn
            if (!isMoving && (fingers > 1 || moved.getDistance() > viewConfiguration.touchSlop)) {
                isMoving = true
                onMove()
            }
            if (isMoving) {
                state.gesture(
                    at = event.calculateCentroid(),
                    pan = pan,
                    zoom = event.calculateZoom(),
                    turn = if (abs(twist) > TWIST_SLOP) turn else 0f,
                )
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
            if (fingers == 1) velocity.addPointerInputChange(event.changes.first())
        }
        if (isMoving) {
            val speed = velocity.calculateVelocity()
            if (fingers == 1) state.fling(Offset(speed.x, speed.y))
            return@awaitEachGesture
        }
        val isDouble = down.uptimeMillis - lastTapAt < viewConfiguration.doubleTapTimeoutMillis &&
            (down.position - lastTap).getDistance() < viewConfiguration.touchSlop * 4
        lastTapAt = if (isDouble) 0 else down.uptimeMillis
        lastTap = down.position
        if (isDouble) state.zoomIn(down.position) else onTap(down.position)
    }
}

private const val TWIST_SLOP = 12f
