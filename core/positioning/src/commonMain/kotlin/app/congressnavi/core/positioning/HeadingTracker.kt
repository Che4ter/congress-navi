package app.congressnavi.core.positioning

import app.congressnavi.core.model.normalizeDegrees
import app.congressnavi.core.model.planBearingOf
import app.congressnavi.core.model.turnDegrees
import kotlin.math.abs

/**
 * Joins two weak sources into one good direction. The gyroscope follows every turn but does not know north, the compass
 * knows north but steel fools it. So the compass sets the reference only while the magnetic field looks right.
 */
internal class HeadingTracker {
    private var turn: Double? = null
    private var reference: Double? = null
    private var weight = 0.0
    private var lastGood = 0L

    /** A new direction of the gyroscope. */
    fun onTurn(degrees: Double) {
        turn = degrees
    }

    /** A new direction of the compass. */
    fun onCompass(compass: Measurement.Compass, now: Long) {
        val turn = turn ?: return
        if (abs(compass.field - compass.expectedField) > compass.expectedField * TOLERANCE) return
        val measured = planBearingOf(compass.degrees) - turn
        val before = reference
        if (before == null || now - lastGood > TRUST_MILLIS) {
            reference = normalizeDegrees(measured)
            weight = 1.0
        } else {
            // An average that starts quickly and then gets steady.
            weight = minOf(weight + 1, STEADY_WEIGHT)
            reference = normalizeDegrees(before + turnDegrees(before, measured) / weight)
        }
        lastGood = now
    }

    /** The direction on the plan, or null if the compass was off for too long. */
    fun heading(now: Long): Double? {
        val turn = turn ?: return null
        val reference = reference ?: return null
        return if (now - lastGood > TRUST_MILLIS) null else normalizeDegrees(turn + reference)
    }

    /** Forgets everything, because the phone may have turned unseen. */
    fun reset() {
        turn = null
        reference = null
    }

    private companion object {
        const val TOLERANCE = 0.25
        const val TRUST_MILLIS = 60_000L
        const val STEADY_WEIGHT = 40.0
    }
}
