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

/** Follows the visitor with the sensors of the phone. All calls come from the main thread. */
public class SensorPositioning(private val sensors: MotionSensors) : Positioning {
    private val positionState = MutableStateFlow<Position?>(null)
    private val headingState = MutableStateFlow<Double?>(null)
    private val countsStepsState = MutableStateFlow(false)
    private val headings = HeadingTracker()
    private val floors = FloorDetector()
    private var grid: WalkGrid? = null
    private var filter: PositionFilter? = null
    private var stoppedAt: Long? = null
    private var running = false

    override val position: StateFlow<Position?> = positionState.asStateFlow()
    override val heading: StateFlow<Double?> = headingState.asStateFlow()
    override val countsSteps: StateFlow<Boolean> = countsStepsState.asStateFlow()

    override fun setPosition(position: Position) {
        positionState.value = position
        filter?.reset(position)
        if (filter == null) filter = grid?.let { PositionFilter(it, position) }
        stoppedAt = if (running) null else sensors.now()
    }

    override fun start(grid: WalkGrid) {
        if (running) sensors.stop()
        running = true
        this.grid = grid
        val known = positionState.value
        if (known != null) {
            val away = stoppedAt?.let { (sensors.now() - it) / 1000.0 } ?: 0.0
            val vague = known.copy(accuracy = minOf(known.accuracy + maxOf(0.0, away - FREE_SECONDS) * STROLL, MOST_VAGUE))
            filter = PositionFilter(grid, vague)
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
            is Measurement.Pressure -> floors.update(measurement.hectopascal, now)?.let(::onClimb)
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
        val heading = headings.heading(now)
        if (heading != null) {
            filter.step(heading, STEP_METRES)
        } else {
            // Walking somewhere unknown makes the circle grow around the same spot.
            val before = filter.estimate
            filter.reset(before.copy(accuracy = minOf(before.accuracy + STEP_METRES, MOST_VAGUE)))
        }
        positionState.value = filter.estimate
    }

    private fun onClimb(metres: Double) {
        val filter = filter ?: return
        val before = filter.estimate
        val level = Level.ofAltitude(before.point.level.altitude + metres)
        if (level == before.point.level) return
        filter.reset(Position(before.point.copy(level = level), before.accuracy + CLIMB_ERROR))
        positionState.value = filter.estimate
    }

    private companion object {
        /** A usual step in a crowd. The filter spreads around it. */
        const val STEP_METRES = 0.7

        /** Nobody gets far in half a minute, and most pauses are shorter. */
        const val FREE_SECONDS = 30.0
        const val STROLL = 0.5
        const val MOST_VAGUE = 60.0
        const val CLIMB_ERROR = 6.0
        const val TREMBLING = 1.0
    }
}
