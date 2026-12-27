package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorDetector
import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.NorthFinder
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
    private val isCompassSilentState = MutableStateFlow(false)
    private val headings = HeadingTracker()
    private val floors = FloorDetector()
    private var grid: WalkGrid? = null
    private var links: List<FloorLink> = emptyList()
    private var filter: PositionFilter? = null

    /** Only as long as the compass says nothing. */
    private var norths: NorthFinder? = null
    private var stoppedAt: Long? = null
    private var running = false

    /** The last floor that the visitor chose, as long as the air pressure may still report the same change. */
    private var chosen: ChosenFloor? = null

    /** When the first step on the current stairs was. */
    private var climbingSince: Long? = null

    /** Directions of the steps since the air pressure started to change. If it was only a ramp or a door, they count after all. */
    private val held = mutableListOf<Double?>()
    private var expected: Double? = null
    private var positionSetAt = 0L
    private var lastStep: Long? = null

    /** The last position that is not from steps came from Wi-Fi. */
    private var isByWifi = false

    /** How many positions from Wi-Fi in a row cannot be true if the steps are right. */
    private var contradictions = 0

    /** After a long pause the visitor may be anywhere, so the old position does not speak against a new one. */
    private var isOutdated = false

    private class ChosenFloor(val before: Level, val level: Level, val at: Long, val whileClimbing: Boolean)

    override val position: StateFlow<Position?> = positionState.asStateFlow()
    override val heading: StateFlow<Double?> = headingState.asStateFlow()
    override val countsSteps: StateFlow<Boolean> = countsStepsState.asStateFlow()
    override val isCompassSilent: StateFlow<Boolean> = isCompassSilentState.asStateFlow()

    override fun lastKnown(followsSteps: Boolean): KnownPosition? {
        val position = positionState.value ?: return null
        val counts = followsSteps && countsStepsState.value
        // While steps count, a visitor without any is still at the same place.
        val seenAt = if (counts) stoppedAt ?: sensors.now() else positionSetAt
        val age = (sensors.now() - seenAt).milliseconds
        if (age > FORGET_POSITION_AFTER) return null
        return KnownPosition(position, age, bySteps = counts && lastStep.let { it != null && it > positionSetAt }, byWifi = isByWifi)
    }

    override fun setPosition(position: Position) {
        rememberChosenFloor(position.point.level)
        contradictions = 0
        isOutdated = false
        isByWifi = false
        positionState.value = position
        filter?.reset(position)
        if (filter == null) filter = grid?.let { PositionFilter(it, position, random) }
        arrive(position)
        held.clear()
        positionSetAt = sensors.now()
        stoppedAt = if (running) null else sensors.now()
    }

    override fun correct(fix: Position, isAsked: Boolean): Boolean {
        val filter = filter
        if (filter?.correct(fix) == true) {
            contradictions = 0
            isOutdated = false
            positionSetAt = sensors.now()
            positionState.value = filter.estimate
            arrive(fix)
        } else {
            // The floor is easy to get wrong through an open hall, and the air pressure knows it well.
            val enough = if (fix.point.level == positionState.value?.point?.level) 2 else 3
            if (filter != null && !isAsked && !isOutdated && ++contradictions < enough) return false
            setPosition(fix)
        }
        isByWifi = true
        return true
    }

    override fun expect(direction: Double?) {
        expected = direction
    }

    override fun forget() {
        positionState.value = null
        filter = null
        forgetNorth()
        chosen = null
        climbingSince = null
        held.clear()
    }

    override fun start(grid: WalkGrid, links: List<FloorLink>) {
        if (running) {
            sensors.stop()
            forgetHeading()
        }
        running = true
        this.grid = grid
        this.links = links.filter { it.from.level != it.to.level }
        held.clear()
        val known = positionState.value
        if (known != null) {
            val stopped = stoppedAt
            val wasWalking = stopped != null && lastStep?.let { stopped - it < WALKING_MILLIS } == true
            val vague = known.afterPause((stopped?.let { sensors.now() - it } ?: 0).milliseconds, wasWalking)
            filter = PositionFilter(grid, vague, random)
            positionState.value = vague
            isOutdated = isOutdated || vague.accuracy >= MOST_VAGUE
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
        forgetNorth()
    }

    private fun forgetNorth() {
        norths = null
        headings.northBySteps = null
    }

    private fun onMeasurement(measurement: Measurement) {
        when (measurement) {
            is Measurement.Turn -> {
                headings.onTurn(measurement)
                isCompassSilentState.value = sensors.isCompassSilent
                show(headings.heading(measurement.at))
            }
            is Measurement.Compass -> {
                headings.onCompass(measurement)
                if (headings.isCompassOnly) show(headings.heading(measurement.at))
            }
            is Measurement.Step -> onStep(measurement.at)
            is Measurement.Pressure -> floors.update(measurement.hectopascal, measurement.at)?.let { onClimb(it, measurement.at) }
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
        // A late step from before the visitor said where they are.
        if (now < positionSetAt) return
        lastStep = now
        if (!floors.isClimbing) climbingSince = null
        val isOnStairs = floors.isClimbing && now - (climbingSince ?: now.also { climbingSince = it }) < RIDE_MILLIS
        val heading = headings.heading(now)
        followTurns(now)
        when {
            // Somebody who already said to be upstairs, but is still on the way, does not get further by these steps.
            isOnStairs && chosen?.let { now - it.at < RIDE_MILLIS } == true -> return
            // Stairs are not on the grid of a floor, so there these steps would only lead into a wall.
            isOnStairs -> {
                held += heading
                filter.blur(STEP_METRES / 2)
            }
            else -> {
                held.forEach { filter.walk(it) }
                held.clear()
                filter.walk(heading)
            }
        }
        positionState.value = filter.estimate
    }

    /** Without a compass the way between two known positions tells where north is. */
    private fun followTurns(now: Long) {
        if (headings.knowsNorth(now)) return forgetNorth()
        val turned = headings.turned(now) ?: return
        val norths = norths ?: NorthFinder().also { finder ->
            norths = finder
            filter?.estimate?.takeIf { it.accuracy <= USEFUL_ACCURACY }?.let(finder::arrive)
        }
        norths.step(turned, STEP_METRES)
    }

    private fun arrive(known: Position) {
        val norths = norths ?: return
        norths.arrive(known)
        headings.northBySteps = norths.north
    }

    private fun PositionFilter.walk(heading: Double?) {
        val ahead = expected
        when {
            heading != null -> step(heading, STEP_METRES, doubt = if (headings.isGuess) GUESSED_ERROR else 0.0)
            ahead != null -> step(ahead, STEP_METRES, doubt = EXPECTED_ERROR)
            else -> blur(STEP_METRES) // Walking somewhere unknown makes the circle grow around the same spot.
        }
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
        held.clear()
        val from = before.point.copy(level = choice?.before ?: before.point.level)
        val climbs = if (choice == null) links.climbs(from, level, before.accuracy + STAIRS_NEARBY) else emptyList()
        filter.reset(
            when {
                climbs.isNotEmpty() -> Position(climbs.first().end, minOf(before.accuracy + CLIMB_ERROR, climbs.doubt(before.accuracy) + WALKED_ON))
                choice != null -> Position(before.point.copy(level = level), before.accuracy + CLIMB_ERROR)
                // Nobody knows any stairs here. Either the plan lacks them or a heavy door changed the pressure, so ask.
                else -> Position(before.point.copy(level = level), maxOf(before.accuracy + CLIMB_ERROR, UNSURE_FLOOR))
            },
        )
        positionState.value = filter.estimate
    }

    private companion object {
        /** A position that is less precise does not tell where a walk began. */
        const val USEFUL_ACCURACY = 20.0

        /** A usual step in a crowd. The filter spreads around it. */
        const val STEP_METRES = 0.7

        const val CLIMB_ERROR = 6.0

        /** Until the air pressure is steady the visitor already walks on from the stairs. With less the app gets lost now and then. */
        const val WALKED_ON = 9.0

        /** Longer than any ride with an escalator or elevator in the building. */
        const val CHOICE_MILLIS = 60_000L

        /** After this time the visitor surely walks again, whatever the air pressure says. */
        const val RIDE_MILLIS = 30_000L
        const val TREMBLING = 1.0

        /** In degrees, for steps with the phone in a pocket. */
        const val GUESSED_ERROR = 20.0

        /** In degrees, for steps that only the way gives a direction. */
        const val EXPECTED_ERROR = 40.0
        const val STAIRS_NEARBY = 25.0

        /** So vague that the app asks before it leads anybody from there. */
        const val UNSURE_FLOOR = 30.0
        const val WALKING_MILLIS = 4_000L
    }
}
