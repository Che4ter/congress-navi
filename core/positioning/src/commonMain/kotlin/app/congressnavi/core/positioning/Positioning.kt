package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.WalkGrid
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.StateFlow

/**
 * The position after a time in which nobody watched. Somebody who stood still most likely looked at something else for
 * half a minute, but somebody who was walking goes on.
 */
public fun Position.afterPause(pause: Duration, wasWalking: Boolean = false): Position {
    val seconds = if (wasWalking) pause else maxOf(Duration.ZERO, pause - FREE_PAUSE)
    val strolled = seconds.inWholeMilliseconds / 1000.0 * if (wasWalking) WALKING_SPEED else STROLL_SPEED
    return copy(accuracy = maxOf(accuracy, minOf(accuracy + strolled, MOST_VAGUE)))
}

/** After this time nobody should trust an old position any more. */
public val FORGET_POSITION_AFTER: Duration = 15.minutes

/** A [position] that was right [age] ago. With [bySteps] the visitor walked since then. Otherwise it is from the visitor, or [byWifi]. */
public data class KnownPosition(val position: Position, val age: Duration, val bySteps: Boolean, val byWifi: Boolean = false)

internal const val MOST_VAGUE: Double = 60.0
private const val STROLL_SPEED = 0.5
private const val WALKING_SPEED = 1.3

/** So long nobody gets far from where they stood. */
internal val FREE_PAUSE = 30.seconds

/** Knows where the visitor is and where they look. Lives in memory only and never leaves the device. All calls come from the main thread. */
public interface Positioning {
    /** Null until the visitor said once where they are. It knows nothing of any route. */
    public val position: StateFlow<Position?>

    /** Where the phone points, in degrees clockwise from the top of the plan. Null if the compass cannot be trusted. */
    public val heading: StateFlow<Double?>

    /** True if the phone has a compass that says nothing at all. A restart of the phone may wake it up. */
    public val isCompassSilent: StateFlow<Boolean>

    /** False without a step sensor or without the permission for it. Then the position only changes by hand. */
    public val countsSteps: StateFlow<Boolean>

    /**
     * The last position for somebody who does not follow it, or null after [FORGET_POSITION_AFTER]. After a pause its
     * age counts from there on, until the visitor or Wi-Fi tells a new one. Without
     * [followsSteps] only what the visitor said counts, for example because they roll.
     */
    public fun lastKnown(followsSteps: Boolean): KnownPosition?

    /** Starts again at a known position. */
    public fun setPosition(position: Position)

    /** Goes on with what [lastKnown] told before the process ended. It keeps its age, so nobody takes it for a new one. */
    public fun restore(known: KnownPosition)

    /**
     * Takes in a position from Wi-Fi. If the visitor [isAsked] for it, it counts at once. Otherwise one that contradicts
     * the steps has to come more than once. Returns whether it counted.
     */
    public fun correct(fix: Position, isAsked: Boolean): Boolean

    /**
     * Where the way leads from here, in degrees on the plan. Steps go there as long as the compass says nothing, because
     * most people follow the way. Null without a way, then such steps only make the position vague.
     */
    public fun expect(direction: Double?)

    /**
     * Tells which [route] the app shows, null without one. The position does not depend on it, but whoever improves the
     * positioning wants to compare both in the [SignalLog].
     */
    public fun follow(route: Route?): Unit = Unit

    /** Nobody knows any more where the visitor is, for example because they left. */
    public fun forget()

    /** Listens to the sensors. The [links] tell where one can change floors. Call it again after a new permission. */
    public fun start(grid: WalkGrid, links: List<FloorLink>)

    /** Lets the sensors sleep. What happens meanwhile makes the position vague. */
    public fun stop()
}
