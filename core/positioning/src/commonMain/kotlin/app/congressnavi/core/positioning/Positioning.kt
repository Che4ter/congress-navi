package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.WalkGrid
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The position after a time in which nobody watched. Somebody who stood still most likely looked at something else for
 * half a minute, but somebody who was walking goes on.
 */
public fun Position.afterPause(pause: Duration, wasWalking: Boolean = false): Position {
    val seconds = if (wasWalking) pause else maxOf(Duration.ZERO, pause - FREE_PAUSE)
    val strolled = seconds.inWholeMilliseconds / 1000.0 * if (wasWalking) WALKING_SPEED else STROLL_SPEED
    return copy(accuracy = maxOf(accuracy, minOf(accuracy + strolled, MOST_VAGUE)))
}

internal const val MOST_VAGUE: Double = 60.0
private const val STROLL_SPEED = 0.5
private const val WALKING_SPEED = 1.3
private val FREE_PAUSE = 30.seconds

/** Knows where the visitor is and where they look. Lives in memory only and never leaves the device. */
public interface Positioning {
    /** Null until the visitor said once where they are. It knows nothing of any route. */
    public val position: StateFlow<Position?>

    /** Where the phone points, in degrees clockwise from the top of the plan. Null if the compass cannot be trusted. */
    public val heading: StateFlow<Double?>

    /** False without a step sensor or without the permission for it. Then the position only changes by hand. */
    public val countsSteps: StateFlow<Boolean>

    /** Starts again at a known position. */
    public fun setPosition(position: Position)

    /** Listens to the sensors. The [links] tell where one can change floors. Call it again after a new permission. */
    public fun start(grid: WalkGrid, links: List<FloorLink>)

    /** Lets the sensors sleep. What happens meanwhile makes the position vague. */
    public fun stop()
}
