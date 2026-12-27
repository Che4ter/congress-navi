package app.congressnavi.feature.map

import app.congressnavi.core.model.Decision
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Progress
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.RouteTracker
import app.congressnavi.core.model.TurnHint
import app.congressnavi.core.model.WalkingSpeed
import app.congressnavi.core.model.landmarkAhead
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Everything the screen says on the way. */
internal data class Guidance(
    val progress: Progress,
    /** Null as long as the visitor walks in the right direction or nobody knows. */
    val turn: TurnHint?,
    val landmark: Place?,
    val secondsLeft: Double,
    val arrival: Instant,
    /** The visitor passed stairs or an elevator without pressing a button, so the position has to jump to its end. */
    val leftChangeAt: MapPoint? = null,
    /** The visitor just turned to the right direction. */
    val isAligned: Boolean = false,
)

/** Guides along one [route]. A new way gets a new session. */
internal class GuidanceSession(
    val route: Route,
    private val places: List<Place>,
    private val speed: WalkingSpeed,
    startedAt: Instant,
) {
    private val tracker = RouteTracker(route, startedAt.toEpochMilliseconds())
    private var isStarting = true
    private var farthest = 0.0
    private var landmark: Place? = null
    private var arrival: Instant? = null
    private var measuredAt = startedAt
    private var measuredAlong = 0.0
    private var currentStep = 0
    private var lastTurn: TurnHint? = null

    fun update(position: Position, heading: Double?, now: Instant): Guidance {
        val stepBefore = currentStep
        val progress = tracker.update(position.point, position.accuracy, now.toEpochMilliseconds())
        currentStep = progress.step
        val turnBefore = lastTurn
        val turn = turnHint(progress, heading)
        lastTurn = turn
        landmark = landmarkAhead(tracker, progress, places, landmark)
        learnSpeed(progress, now)
        val secondsLeft = tracker.secondsLeft(progress, speed.value)
        return Guidance(
            progress = progress,
            turn = turn,
            landmark = landmark,
            secondsLeft = secondsLeft,
            arrival = steadyArrival(now + secondsLeft.seconds),
            leftChangeAt = (route.steps[stepBefore] as? RouteStep.Change)?.takeIf { progress.step > stepBefore }?.let { route.points[it.last] },
            isAligned = turnBefore != null && turn == null && heading != null && progress.decision == Decision.Keep,
        )
    }

    /** Ends the current step by hand and returns where the visitor is now. */
    fun confirmStep(): MapPoint {
        isStarting = false
        return tracker.confirmStep().also { if (currentStep < route.steps.lastIndex) currentStep++ }
    }

    /** At the start every wrong direction counts. Later only walking back does, because people look around. */
    private fun turnHint(progress: Progress, heading: Double?): TurnHint? {
        val bearing = progress.bearing
        if (heading == null || bearing == null || route.steps[progress.step] is RouteStep.Change) return null
        val hint = TurnHint.of(heading, bearing)
        if (hint == TurnHint.Ahead) {
            isStarting = false
            farthest = progress.along
            return null
        }
        if (progress.along > farthest) farthest = progress.along
        if (isStarting && progress.along > STARTED_METRES) isStarting = false
        val walksBack = hint == TurnHint.Around && progress.along < farthest - BACK_METRES
        return hint.takeIf { isStarting || walksBack }
    }

    private fun learnSpeed(progress: Progress, now: Instant) {
        val seconds = (now - measuredAt).inWholeMilliseconds / 1000.0
        if (seconds < MEASURE_SECONDS) return
        if (route.steps[progress.step] is RouteStep.Walk) speed.add(progress.along - measuredAlong, seconds)
        measuredAt = now
        measuredAlong = progress.along
    }

    /** Changes only by whole minutes, so that the time does not flicker. */
    private fun steadyArrival(estimate: Instant): Instant {
        val shown = arrival
        if (shown != null && (estimate - shown).absoluteValue < 60.seconds) return shown
        return estimate.also { arrival = it }
    }

    private companion object {
        const val STARTED_METRES = 6.0
        const val BACK_METRES = 4.0
        const val MEASURE_SECONDS = 10
    }
}
