package app.congressnavi.core.positioning

import app.congressnavi.core.model.AFTER_STAIRS_METRES
import app.congressnavi.core.model.FloorDetector
import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.NorthFinder
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.PositionFilter
import app.congressnavi.core.model.VAGUE_METRES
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
    private var trust = FloorTrust()
    private var grid: WalkGrid? = null
    private var links: List<FloorLink> = emptyList()
    private var filter: PositionFilter? = null

    /** Starts again on every floor. */
    private var norths: NorthFinder? = null
    private var stoppedAt: Long? = null

    /** When the app last knew all steps, if there was a long pause after it. The steps since then began somewhere else. */
    private var knownUntil: Long? = null
    private var running = false

    /** The last floor that the visitor chose, as long as the air pressure may still report the same change. */
    private var chosen: ChosenFloor? = null

    /** When the first step on the current stairs was. */
    private var climbingSince: Long? = null

    /** Directions of the steps since the air pressure started to change. If it was only a ramp or a door, they count after all. */
    private val held = mutableListOf<HeldStep>()
    private var expected: Double? = null
    private var positionSetAt = 0L
    private var lastStep: Long? = null

    /** The last position that is not from steps came from Wi-Fi. */
    private var isByWifi = false

    /** The last position from Wi-Fi that cannot be true if the steps are right. */
    private var contradiction: Contradiction? = null

    /** After a long pause the visitor may be anywhere, so the old position does not speak against a new one. */
    private var isOutdated = false

    private class ChosenFloor(
        /** Null if the first position of all came in the middle of a ride. */
        val before: Level?,
        val level: Level,
        val at: Long,
        val whileClimbing: Boolean,
        /** Where the climb began, if the app chose the floor and not the visitor. */
        val start: Position? = null,
        /** The metres that the air pressure already reported. */
        val climbed: Double = 0.0,
        /** How far the ride already was. */
        val passed: Double = 0.0,
    )

    private class HeldStep(val at: Long, val heading: Double?)

    /** The [count]th [fix] in a row that did not fit to where the steps led. The [steps] are those since then. */
    private class Contradiction(val fix: Position, val count: Int, var steps: Int = 0)

    override val position: StateFlow<Position?> = positionState.asStateFlow()
    override val heading: StateFlow<Double?> = headingState.asStateFlow()
    override val countsSteps: StateFlow<Boolean> = countsStepsState.asStateFlow()
    override val isCompassSilent: StateFlow<Boolean> = isCompassSilentState.asStateFlow()

    override fun lastKnown(followsSteps: Boolean): KnownPosition? {
        val position = positionState.value ?: return null
        val counts = followsSteps && countsStepsState.value
        // While steps count, a visitor without any is still at the same place.
        val seenAt = if (counts) knownUntil ?: stoppedAt ?: sensors.now() else positionSetAt
        val age = (sensors.now() - seenAt).milliseconds
        if (age > FORGET_POSITION_AFTER) return null
        return KnownPosition(position, age, bySteps = counts && lastStep.let { it != null && it > positionSetAt }, byWifi = isByWifi)
    }

    override fun setPosition(position: Position): Unit = startAt(position, sensors.now(), byWifi = false)

    override fun restore(known: KnownPosition) {
        val at = sensors.now() - known.age.inWholeMilliseconds
        if (known.bySteps) lastStep = at + 1
        startAt(known.position, at, known.byWifi)
        if (known.age > FREE_PAUSE) knownUntil = at
    }

    /** Whoever hears about the new position may ask for [lastKnown] at once, so that has to be right before. */
    private fun startAt(position: Position, at: Long, byWifi: Boolean) {
        rememberChosenFloor(position.point.level)
        contradiction = null
        isOutdated = false
        isByWifi = byWifi
        positionSetAt = at
        knownUntil = null
        positionState.value = position
        filter?.reset(position)
        if (filter == null) filter = grid?.let { PositionFilter(it, position, random) }
        arrive(position)
        held.clear()
        stoppedAt = if (running) null else sensors.now()
    }

    override fun correct(fix: Position, isAsked: Boolean): Boolean {
        val filter = filter
        if (filter != null && !isOutdated && floors.isClimbing && !isOnTheWayTo(fix.point.level, isAsked)) {
            return isOnOtherStairs(fix, filter)
        }
        return take(if (isAsked || isOutdated) fix else fix.onSureFloor(), isAsked)
    }

    private fun Position.onSureFloor(): Position {
        val here = filter?.estimate?.point?.level ?: return this
        if (!trust.isWrong(point.level, here, sensors.now())) return this
        val below = point.copy(level = here)
        return if (grid?.hasFloorNear(below, accuracy) == true) Position(below, accuracy) else this
    }

    private fun take(fix: Position, isAsked: Boolean): Boolean {
        val filter = filter
        if (filter?.correct(fix) == true) {
            contradiction = null
            isOutdated = false
            positionSetAt = sensors.now()
            knownUntil = null
            isByWifi = true
            positionState.value = filter.estimate
            arrive(fix)
        } else {
            if (filter != null && !isAsked && !isOutdated && !isBelievable(fix, filter.estimate.point)) return false
            startAt(fix, sensors.now(), byWifi = true)
        }
        return true
    }

    /** A choice from before the last ride says nothing about this one. */
    private fun recentChoice(now: Long = sensors.now()): ChosenFloor? = chosen?.takeIf { now - it.at < CHOICE_MILLIS }

    /** On an escalator Wi-Fi hears both floors, so only the one ahead counts, once the app knows it. */
    private fun isOnTheWayTo(level: Level, isAsked: Boolean): Boolean {
        val ahead = recentChoice()?.takeIf { it.start != null } ?: return isAsked
        return level == ahead.level
    }

    /**
     * Somebody on the way up already hears the floor above. That does not end the ride, but if it keeps telling another
     * place, the ride is over the stairs there. True if the position moved to them.
     */
    private fun isOnOtherStairs(fix: Position, filter: PositionFilter): Boolean {
        val here = filter.estimate
        val isAhead = if (floors.climbed > 0) fix.point.level > here.point.level else fix.point.level < here.point.level
        if (recentChoice() != null || !isAhead || fix.point.planDistanceTo(here.point) <= fix.accuracy + here.accuracy) return false
        if (!isBelievable(fix, here.point)) return false
        contradiction = null
        filter.reset(Position(fix.point.copy(level = here.point.level), fix.accuracy))
        positionState.value = filter.estimate
        return true
    }

    /** One position from Wi-Fi may be wrong, but hardly two that somebody can walk between with the steps in between. */
    private fun isBelievable(fix: Position, here: MapPoint): Boolean {
        val last = contradiction
        val count = (last?.count ?: 0) + 1
        contradiction = Contradiction(fix, count)
        // The floor is easy to get wrong through an open hall, and the air pressure knows it well.
        val enough = if (fix.point.level == here.level) 2 else 3
        return count >= if (last != null && last.leadsTo(fix)) enough else enough + 1
    }

    /** The direction of the steps does not count, because a wrong one often is why the positions do not fit to them. */
    private fun Contradiction.leadsTo(next: Position): Boolean =
        next.point.level == fix.point.level && fix.point.planDistanceTo(next.point) <= maxOf(fix.accuracy, next.accuracy) + steps * STEP_METRES

    override fun expect(direction: Double?) {
        expected = direction
    }

    override fun forget() {
        positionState.value = null
        filter = null
        norths = null
        contradiction = null
        chosen = null
        climbingSince = null
        knownUntil = null
        trust = FloorTrust()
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
            val pause = (stopped?.let { sensors.now() - it } ?: 0).milliseconds
            if (pause > FREE_PAUSE) knownUntil = knownUntil ?: stopped
            val vague = known.afterPause(pause, wasWalking)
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
        norths = null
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
            is Measurement.Pressure -> {
                trust.onPressure(measurement.at)
                val climbed = floors.update(measurement.hectopascal, measurement.at)
                if (climbed != null) onClimb(climbed, measurement.at) else if (floors.isClimbing) onStairs(floors.climbed, measurement.at)
            }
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
        contradiction?.let { it.steps++ }
        if (!floors.isClimbing) climbingSince = null
        val isOnStairs = floors.isClimbing && now - (climbingSince ?: now.also { climbingSince = it }) < RIDE_MILLIS
        val heading = headings.heading(now)
        followTurns(now)
        when {
            // Somebody who already said to be upstairs, but is still on the way, does not get further by these steps.
            isOnStairs && chosen?.let { now - it.at < RIDE_MILLIS } == true -> {
                held += HeldStep(now, heading)
                return
            }
            // Stairs are not on the grid of a floor, so there these steps would only lead into a wall.
            isOnStairs -> {
                held += HeldStep(now, heading)
                filter.blur(STEP_METRES / 2)
            }
            else -> {
                held.forEach { filter.walk(it.heading) }
                held.clear()
                filter.walk(heading)
            }
        }
        positionState.value = filter.estimate
    }

    /** The way between two known positions tells where north is, even if the compass is wrong or silent. */
    private fun followTurns(now: Long) {
        val turned = headings.turned(now) ?: return
        val norths = norths ?: NorthFinder().also { finder ->
            norths = finder
            filter?.estimate?.takeIf { it.accuracy <= USEFUL_ACCURACY }?.let(finder::arrive)
        }
        norths.step(turned, STEP_METRES)
    }

    private fun arrive(known: Position) {
        val norths = norths ?: return
        if (norths.arrive(known)) norths.north?.let { headings.onNorth(it, sensors.now()) }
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
        val before = positionState.value?.point?.level
        if (level == before || before == null && !floors.isClimbing) return
        val now = sensors.now()
        val last = recentChoice(now)?.takeIf { it.whileClimbing }
        chosen = ChosenFloor(if (last != null) last.before else before, level, now, floors.isClimbing, passed = floors.climbed)
    }

    /** Changes the floor halfway on the stairs, because at their end it is too late to see where to go. */
    private fun onStairs(metres: Double, now: Long) {
        val filter = filter ?: return
        if (recentChoice(now) != null) return
        val before = filter.estimate
        val (level, climbs) = nextFloor(before, metres) ?: return
        if (abs(metres) < maxOf(abs(level.altitude - before.point.level.altitude) / 2, LEAST_CLIMB)) return
        chosen = ChosenFloor(before.point.level, level, now, whileClimbing = true, start = before)
        arriveUpstairs(filter, before, level, climbs)
    }

    /**
     * The floor to which the closest stairs lead. People leave them at their end, and only a few in between. An elevator
     * may go to any floor, so there the next one counts until the ride is longer.
     */
    private fun nextFloor(from: Position, metres: Double): Pair<Level, List<Climb>>? = Level.entries
        .filter { if (metres > 0) it > from.point.level else it < from.point.level }
        .map { it to links.climbs(from.point, it, from.accuracy + STAIRS_NEARBY) }
        .filter { (_, climbs) -> climbs.isNotEmpty() }
        .minWithOrNull(
            compareBy({ (_, climbs) -> climbs.first().walked }, { (level, climbs) ->
                abs(level.altitude - from.point.level.altitude) * if (climbs.first().isElevator) 1 else -1
            }),
        )

    /**
     * Counts [metres] from the floor where the climb began. Somebody who said on the escalator «I am on level 1»
     * already is on that floor when the air pressure tells about it.
     */
    private fun onClimb(metres: Double, now: Long) {
        val filter = filter ?: return
        val before = filter.estimate
        val choice = recentChoice(now)?.takeIf {
            it.whileClimbing || it.before != null && Level.ofAltitude(it.before.altitude + it.climbed + metres) == it.level
        }
        chosen = null
        val start = choice?.start ?: before.copy(point = before.point.copy(level = choice?.startOf(metres) ?: before.point.level))
        val climbed = metres + (choice?.climbed ?: 0.0)
        // On some escalators the ride is so slow for a moment that it looks like a floor in between.
        val next = if (choice == null || choice.start != null) nextFloor(start, climbed)?.first else null
        val isBetween = next != null && abs(climbed) < abs(next.altitude - start.point.level.altitude) - BETWEEN_FLOORS
        val level = if (next != null && isBetween) next else Level.ofAltitude(start.point.level.altitude + climbed)
        if (isBetween) chosen = ChosenFloor(start.point.level, level, now, whileClimbing = true, start = start, climbed = climbed)
        val climbs = if (choice == null || choice.start != null) links.climbs(start.point, level, start.accuracy + STAIRS_NEARBY) else emptyList()
        // The air inside a hall can differ from the one outside by as much as from the next floor, for example in hall A4.
        val staysOnFloor = choice == null && climbs.isEmpty() && grid?.hasFloorNear(start.point.copy(level = level), start.accuracy + STAIRS_NEARBY) == false
        if (level == before.point.level || staysOnFloor) {
            // It took the air pressure this long to be steady, and meanwhile the visitor already left the stairs.
            held.removeAll { now - it.at > SETTLING_MILLIS }
            return
        }
        if (climbs.isEmpty() && choice != null) {
            filter.reset(Position(before.point.copy(level = level), before.accuracy + CLIMB_ERROR))
            held.clear()
            positionState.value = filter.estimate
        } else {
            arriveUpstairs(filter, start, level, climbs)
        }
    }

    /** Where a ride over [metres] began. In its first half Wi-Fi rather heard the floor below, and later the one ahead. */
    private fun ChosenFloor.startOf(metres: Double): Level =
        before ?: if (abs(passed) < abs(metres) / 2) level else Level.ofAltitude(level.altitude - metres)

    private fun arriveUpstairs(filter: PositionFilter, start: Position, level: Level, climbs: List<Climb>) {
        held.clear()
        // Nobody counts steps on an escalator, so the way over it tells nothing about north.
        norths = null
        contradiction = null
        filter.reset(
            if (climbs.isNotEmpty()) {
                Position(climbs.first().end, minOf(start.accuracy + CLIMB_ERROR, climbs.doubt(start.accuracy) + AFTER_STAIRS_METRES))
            } else {
                // Nobody knows any stairs here. Either the plan lacks them or a heavy door changed the pressure, so ask.
                Position(start.point.copy(level = level), maxOf(start.accuracy + CLIMB_ERROR, UNSURE_FLOOR))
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

        /** Longer than any ride with an escalator or elevator in the building. */
        const val CHOICE_MILLIS = 60_000L

        /** After this time the visitor surely walks again, whatever the air pressure says. */
        const val RIDE_MILLIS = 30_000L

        /** So long after the end of a ride the height is steady enough to tell about it. */
        const val SETTLING_MILLIS = 3_500L
        const val TREMBLING = 1.0

        /** In degrees, for steps with the phone in a pocket. */
        const val GUESSED_ERROR = 20.0

        /** In degrees, for steps that only the way gives a direction. */
        const val EXPECTED_ERROR = 40.0
        const val STAIRS_NEARBY = 25.0

        /** A heavy door changes the air pressure by less. */
        const val LEAST_CLIMB = 2.5

        /** A climb that ends this far before the floor is not over yet. */
        const val BETWEEN_FLOORS = 2.0

        /** Always so vague that the app asks before it leads anybody from there. */
        const val UNSURE_FLOOR = VAGUE_METRES + 5
        const val WALKING_MILLIS = 4_000L
    }
}
