package app.congressnavi.core.positioning

import app.congressnavi.core.model.normalizeDegrees

/**
 * Tells where somebody walks from how they hold the phone. As long as they look at it, it points ahead. When the hand
 * goes down or the phone into a pocket, the last direction stays and only turns with the body.
 */
internal class WalkingDirection {
    private class Seen(val at: Long, val degrees: Double)

    /** From the moment when the phone went down. */
    private class Carried(val since: Long, val degrees: Double) {
        /** How the phone hangs once it is where it stays. */
        var rest: Attitude? = null
    }

    private val seen = ArrayDeque<Seen>()
    private var carried: Carried? = null
    private var readSince: Long? = null

    /** True if the direction is only a guess. */
    val isCarried: Boolean get() = carried != null

    fun update(attitude: Attitude, at: Long): Double {
        val pointing = attitude.pointing
        if (attitude.isRead) readSince = readSince ?: at else readSince = null
        val isBack = readSince?.let { at - it >= MOVING_MILLIS / 2 } == true
        val before = carried
        if (attitude.isRead && (before == null || isBack)) {
            carried = null
            seen += Seen(at, pointing)
            while (seen.first().at < at - MOVING_MILLIS) seen.removeFirst()
            return pointing
        }
        // The hand already turns the phone while the screen still looks up, so the last moment does not count.
        val now = before ?: Carried(at, seen.firstOrNull()?.degrees ?: pointing).also {
            carried = it
            seen.clear()
        }
        if (at - now.since < MOVING_MILLIS) return now.degrees
        val rest = now.rest ?: attitude.also { now.rest = it }
        return normalizeDegrees(now.degrees + attitude.turnSince(rest))
    }

    fun reset() {
        seen.clear()
        carried = null
        readSince = null
    }

    private companion object {
        /** How long it takes to put a phone away. */
        const val MOVING_MILLIS = 1_000L
    }
}
