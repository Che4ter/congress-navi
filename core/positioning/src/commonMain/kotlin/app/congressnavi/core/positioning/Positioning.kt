package app.congressnavi.core.positioning

import app.congressnavi.core.model.Position
import app.congressnavi.core.model.WalkGrid
import kotlinx.coroutines.flow.StateFlow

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

    /** Listens to the sensors. Call it again after a new permission. */
    public fun start(grid: WalkGrid)

    /** Lets the sensors sleep. What happens meanwhile makes the position vague. */
    public fun stop()
}
