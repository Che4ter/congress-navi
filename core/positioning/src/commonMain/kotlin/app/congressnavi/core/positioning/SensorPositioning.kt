package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorDetector
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.PositionFilter
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.model.turnDegrees
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

/** Follows the visitor with the sensors of the phone. All calls come from the main thread. */
public class SensorPositioning(private val sensors: MotionSensors, private val random: Random = Random.Default) : Positioning {
    private val positionState = MutableStateFlow<Position?>(null)
    private val headingState = MutableStateFlow<Double?>(null)
    private val countsStepsState = MutableStateFlow(false)
    private val headings = HeadingTracker()
    private val floors = FloorDetector()
    private var grid: WalkGrid? = null
    private var filter: PositionFilter? = null
    private var stoppedAt: Long? = null
    private var running = false

    /** The last floor that the visitor chose, as long as the air pressure may still report the same change. */
    private var chosen: ChosenFloor? = null

    /** When the first step on the current stairs was. */
    private var climbingSince: Long? = null

    private class ChosenFloor(val before: Level, val level: Level, val at: Long, val whileClimbing: Boolean)

    override val position: StateFlow<Position?> = positionState.asStateFlow()
    override val heading: StateFlow<Double?> = headingState.asStateFlow()
    override val countsSteps: StateFlow<Boolean> = countsStepsState.asStateFlow()

    override fun setPosition(position: Position) {
        rememberChosenFloor(position.point.level)
        positionState.value = position
        filter?.reset(position)
        if (filter == null) filter = grid?.let { PositionFilter(it, position, random) }
        stoppedAt = if (running) null else sensors.now()
    }

    override fun start(grid: WalkGrid) {
        if (running) {
            sensors.stop()
            forgetHeading()
        }
        running = true
        this.grid = grid
        val known = positionState.value
        if (known != null) {
            val vague = known.afterPause(((stoppedAt?.let { sensors.now() - it }) ?: 0).milliseconds)
            filter = PositionFilter(grid, vague, random)
            positionState.value = vague
        }
        stoppedAt = null
        countsStepsState.value = sensors.start(::onMeasurement)
    }

    override fun stop() {
        if (!running) return
        running = false
        sensors.stop()
        stoppedAt = sensors.now()
        forgetHeading()
    }

    /** The gyroscope counts from a new direction after every start. */
    private fun forgetHeading() {
        headings.reset()
        headingState.value = null
    }

    private fun onMeasurement(measurement: Measurement) {
        val now = sensors.now()
        when (measurement) {
            is Measurement.Turn -> {
                headings.onTurn(measurement.degrees)
                show(headings.heading(now))
            }
            is Measurement.Compass -> headings.onCompass(measurement, now)
            Measurement.Step -> onStep(now)
            is Measurement.Pressure -> floors.update(measurement.hectopascal, now)?.let { onClimb(it, now) }
        }
    }

    /** Skips trembling, so that nothing on the screen moves without a reason. */
    private fun show(heading: Double?) {
        val shown = headingState.value
        if (heading != null && shown != null && abs(turnDegrees(shown, heading)) < TREMBLING) return
        headingState.value = heading
    }

    private fun onStep(now: Long) {
        val filter = filter ?: return
        if (!floors.isClimbing) climbingSince = null
        val isOnStairs = floors.isClimbing && now - (climbingSince ?: now.also { climbingSince = it }) < RIDE_MILLIS
        val heading = headings.heading(now)
        when {
            // Somebody who already said to be upstairs, but is still on the way, does not get further by these steps.
            isOnStairs && chosen?.let { now - it.at < RIDE_MILLIS } == true -> return
            // Stairs are not on the grid of a floor, so there these steps would only lead into a wall.
            isOnStairs -> filter.blur(STEP_METRES / 2)
            heading != null -> filter.step(heading, STEP_METRES)
            // Walking somewhere unknown makes the circle grow around the same spot.
            else -> filter.blur(STEP_METRES)
        }
        positionState.value = filter.estimate
    }

    private fun PositionFilter.blur(metres: Double) {
        val before = estimate
        reset(before.copy(accuracy = minOf(before.accuracy + metres, MOST_VAGUE)))
    }

    private fun rememberChosenFloor(level: Level) {
        val before = positionState.value?.point?.level ?: return
        if (level == before) return
        val now = sensors.now()
        val last = chosen?.takeIf { it.whileClimbing && now - it.at < CHOICE_MILLIS }
        chosen = ChosenFloor(last?.before ?: before, level, now, floors.isClimbing)
    }

    /**
     * Counts [metres] from the floor where the climb began. Somebody who said on the escalator «I am on level 1»
     * already is on that floor when the air pressure tells about it.
     */
    private fun onClimb(metres: Double, now: Long) {
        val filter = filter ?: return
        val before = filter.estimate
        val choice = chosen?.takeIf { now - it.at < CHOICE_MILLIS }
        chosen = null
        val fromBefore = choice?.let { Level.ofAltitude(it.before.altitude + metres) }
        val level = when {
            fromBefore != null && (choice.whileClimbing || fromBefore == choice.level) -> fromBefore
            else -> Level.ofAltitude(before.point.level.altitude + metres)
        }
        if (level == before.point.level) return
        filter.reset(Position(before.point.copy(level = level), before.accuracy + CLIMB_ERROR))
        positionState.value = filter.estimate
    }

    private companion object {
        /** A usual step in a crowd. The filter spreads around it. */
        const val STEP_METRES = 0.7

        const val CLIMB_ERROR = 6.0

        /** Longer than any ride with an escalator or elevator in the building. */
        const val CHOICE_MILLIS = 60_000L

        /** After this time the visitor surely walks again, whatever the air pressure says. */
        const val RIDE_MILLIS = 30_000L
        const val TREMBLING = 1.0
    }
}
