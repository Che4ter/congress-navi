package app.congressnavi.feature.map.plan

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp

/**
 * Moves the map with one finger, zooms and turns it with two. Turning needs a clear twist first, so that nobody turns
 * the map while zooming. A tap goes to [onTap], a double tap zooms in. Whoever has only one finger free taps twice and
 * moves it down or up on the second tap. A finger that stays goes to [onLongPress], and if that returns false it is a tap.
 */
internal suspend fun PointerInputScope.planGestures(
    state: MapCameraState,
    onMove: () -> Unit,
    onLongPress: (Offset) -> Boolean,
    onTap: (Offset) -> Unit,
) = coroutineScope {
    // Waits a moment, because the first half of a double tap is no tap.
    var tap: Job? = null
    var lastTapAt = 0L
    var lastTap = Offset.Zero
    var hold: Job? = null
    awaitEachGesture {
        // Also if the system ended the last gesture.
        hold?.cancel()
        val down = awaitFirstDown()
        state.stop()
        val isSecond = down.uptimeMillis - lastTapAt < viewConfiguration.doubleTapTimeoutMillis &&
            (down.position - lastTap).getDistance() < viewConfiguration.touchSlop * 4
        if (isSecond) tap?.cancel()
        val velocity = VelocityTracker().apply { addPointerInputChange(down) }
        var moved = Offset.Zero
        var twist = 0f
        var isMoving = false
        var fingers = 1
        var isDone = false
        hold = if (isSecond) {
            null
        } else {
            launch {
                delay(viewConfiguration.longPressTimeoutMillis)
                isDone = onLongPress(down.position)
            }
        }
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.count { it.pressed }
            // The system took over, for example for its back gesture, so this was no tap.
            if (event.changes.any { it.isConsumed }) {
                hold?.cancel()
                return@awaitEachGesture
            }
            if (pressed == 0) break
            // The card of the spot is open now, so the map stays where it is.
            if (isDone) continue
            fingers = maxOf(fingers, pressed)
            val pan = event.calculatePan()
            val turn = event.calculateRotation()
            moved += pan
            twist += turn
            if (!isMoving && (fingers > 1 || moved.getDistance() > viewConfiguration.touchSlop)) {
                isMoving = true
                hold?.cancel()
                onMove()
            }
            if (isMoving && isSecond && fingers == 1) {
                state.gesture(at = down.position, pan = Offset.Zero, zoom = exp(pan.y / (ONE_FINGER_ZOOM * density)), turn = 0f)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            } else if (isMoving) {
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
        hold?.cancel()
        if (isDone) {
            lastTapAt = 0
            return@awaitEachGesture
        }
        if (isMoving) {
            val speed = velocity.calculateVelocity()
            lastTapAt = 0
            if (fingers == 1 && !isSecond) state.fling(Offset(speed.x, speed.y))
            return@awaitEachGesture
        }
        lastTapAt = if (isSecond) 0 else down.uptimeMillis
        lastTap = down.position
        if (isSecond) {
            state.zoomBy(2.0, down.position)
        } else {
            tap = launch {
                delay(viewConfiguration.doubleTapTimeoutMillis)
                onTap(down.position)
            }
        }
    }
}

/** Zooms with the wheel of a mouse or two fingers on a touchpad. */
internal suspend fun PointerInputScope.planWheel(state: MapCameraState, onMove: () -> Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type != PointerEventType.Scroll) continue
            val change = event.changes.first()
            state.stop()
            state.gesture(at = change.position, pan = Offset.Zero, zoom = exp(-change.scrollDelta.y * WHEEL_ZOOM), turn = 0f)
            change.consume()
            onMove()
        }
    }
}

private const val TWIST_SLOP = 12f

/** The way of the finger in dp that zooms by a factor of e. */
private const val ONE_FINGER_ZOOM = 150
private const val WHEEL_ZOOM = 0.15f
