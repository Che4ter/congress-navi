package app.congressnavi.core.positioning

import app.congressnavi.core.model.normalizeDegrees
import app.congressnavi.core.model.planBearingOf
import app.congressnavi.core.model.turnDegrees
import kotlin.math.abs
import kotlin.math.pow

/**
 * Joins two weak sources into one good direction. The gyroscope follows every turn but does not know north, the compass
 * knows north but steel fools it. So the compass only sets the reference, slowly and only as far as its field looks right.
 * It has to keep up, because some gyroscopes drift by a quarter turn within minutes.
 */
internal class HeadingTracker {
    private class Sample(val at: Long, val pointing: Double, val walking: Double)

    private val walking = WalkingDirection()
    private val samples = ArrayDeque<Sample>()
    private var reference: Double? = null

    /** How far off [reference] may be, as the square of degrees. */
    private var vagueness = 0.0
    private var lastCompass = 0L
    private var lastGood = 0L

    /** The smoothed compass, for phones without a gyroscope. */
    private var compassOnly: Double? = null

    /** True if the phone hangs or is in a pocket, so that the direction is only a guess. */
    val isGuess: Boolean get() = isCarried || compassOnly != null

    val isCarried: Boolean get() = walking.isCarried

    val isCompassOnly: Boolean get() = compassOnly != null

    fun onTurn(turn: Measurement.Turn) {
        compassOnly = null
        samples += Sample(turn.at, turn.attitude.pointing, walking.update(turn.attitude, turn.at))
        while (samples.first().at < turn.at - HISTORY_MILLIS) samples.removeFirst()
    }

    fun onCompass(compass: Measurement.Compass) {
        val weight = weightOf(compass)
        if (weight <= 0) return
        val bearing = planBearingOf(compass.degrees)
        val turned = samples.lastOrNull()?.takeIf { compass.at - it.at < HISTORY_MILLIS }
        if (turned == null) {
            samples.clear()
            compassOnly = compassOnly?.let { normalizeDegrees(it + turnDegrees(it, bearing) * COMPASS_SHARE) } ?: bearing
            lastGood = compass.at
            return
        }
        val before = reference?.takeIf { compass.at - lastGood <= TRUST_MILLIS }
        // While the phone turns, the compass lags behind. In a pocket it says nothing about the way.
        if (walking.isCarried || before != null && isTurning(compass.at)) return
        val seconds = (compass.at - lastCompass).coerceIn(LEAST_MILLIS, MOST_MILLIS) / 1000.0
        learn(bearing - sampleAt(compass.at).pointing, COMPASS_NOISE / (seconds * weight), compass.at)
        lastCompass = compass.at
    }

    /** The steps between two known positions tell that [north] is what to add to [turned]. */
    fun onNorth(north: Double, at: Long) {
        if (samples.isNotEmpty()) learn(north, NORTH_ERROR * NORTH_ERROR, at)
    }

    /** Moves the reference to [measured], the more the vaguer it got since the last time. Both noises are squares of degrees. */
    private fun learn(measured: Double, noise: Double, at: Long) {
        val before = reference?.takeIf { at - lastGood <= TRUST_MILLIS }
        if (before == null) {
            reference = normalizeDegrees(measured)
            vagueness = FIRST_ERROR * FIRST_ERROR
        } else {
            val vague = minOf(vagueness + DRIFT * (at - lastGood).coerceAtLeast(0) / 1000, MOST_ERROR * MOST_ERROR)
            val share = vague / (vague + noise)
            reference = normalizeDegrees(before + turnDegrees(before, measured) * share)
            vagueness = vague * (1 - share)
        }
        lastGood = maxOf(lastGood, at)
    }

    /** Where the visitor went at [at] on the plan. Null if nothing told about north for too long. */
    fun heading(at: Long): Double? {
        if (at - lastGood > TRUST_MILLIS) return null
        val reference = compassOnly?.let { return it } ?: reference ?: return null
        return turned(at)?.let { normalizeDegrees(it + reference) }
    }

    /** Where the visitor went at [at] against an unknown north, or null without a gyroscope. */
    fun turned(at: Long): Double? = if (samples.isEmpty()) null else sampleAt(at).walking

    /** Forgets everything, because the phone may have turned unseen. */
    fun reset() {
        samples.clear()
        walking.reset()
        reference = null
        compassOnly = null
    }

    private fun sampleAt(at: Long): Sample = samples.lastOrNull { it.at <= at } ?: samples.first()

    private fun isTurning(at: Long) =
        abs(turnDegrees(sampleAt(at - TURN_MILLIS).pointing, sampleAt(at).pointing)) > MOST_TURN || abs(turnDegrees(sampleAt(at).pointing, samples.last().pointing)) > MOST_TURN

    /** From 0 for a field that cannot be the one of the earth to 1 for one that looks perfect. */
    private fun weightOf(compass: Measurement.Compass): Double {
        val strength = abs(compass.field - compass.expectedField) / compass.expectedField
        if (strength > MOST_STRENGTH_ERROR) return 0.0
        fun trust(error: Double, usual: Double) = 1 / (1 + (error / usual).pow(2))
        // What the phone says about its own error is always the same, so it does not help.
        val own = if (compass.isCalibrated) 1.0 else UNCALIBRATED
        return maxOf(LEAST_WEIGHT, trust(strength, USUAL_STRENGTH_ERROR) * trust(compass.dipError, USUAL_DIP_ERROR) * own)
    }

    private companion object {
        const val HISTORY_MILLIS = 3_000L

        /** How fast the gyroscope drifts, in square degrees per second. A real one went 130 degrees in seven minutes. */
        const val DRIFT = 20.0

        /** The square of the degrees that a perfect compass is off, if one asks it for one second. */
        const val COMPASS_NOISE = 4000.0

        /** In degrees, for a direction from steps between two known positions. */
        const val NORTH_ERROR = 10.0
        const val FIRST_ERROR = 40.0
        const val MOST_ERROR = 60.0

        /** After that the direction is worth nothing. */
        const val TRUST_MILLIS = 180_000L
        const val LEAST_MILLIS = 60L
        const val MOST_MILLIS = 200L

        /** Faster than 20 degrees per second is a turn. */
        const val TURN_MILLIS = 300L
        const val MOST_TURN = 6.0
        const val COMPASS_SHARE = 0.1

        const val MOST_STRENGTH_ERROR = 0.25
        const val USUAL_STRENGTH_ERROR = 0.1
        const val USUAL_DIP_ERROR = 6.0
        const val UNCALIBRATED = 0.1
        const val LEAST_WEIGHT = 0.02
    }
}
