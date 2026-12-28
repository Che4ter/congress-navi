package app.congressnavi.core.positioning

import app.congressnavi.core.model.Level

/**
 * Tells whether the floor is so sure that Wi-Fi only counts for the place on it. Through open halls and stairs Wi-Fi often
 * hears another floor, but nobody gets there without a change of the air pressure.
 */
internal class FloorTrust {
    private var floor: Level? = null
    private var agreed = 0
    private var disagreed = 0
    private var pressureAt: Long? = null

    /** The air pressure was heard at [now]. After a pause nobody knows what happened in between. */
    fun onPressure(now: Long) {
        if (!hasPressure(now)) agreed = 0
        pressureAt = now
    }

    /** Wi-Fi heard [level] while the app was on the floor [here]. Returns true if it is surely wrong about that. */
    fun isWrong(level: Level, here: Level, now: Long): Boolean {
        if (here != floor) {
            floor = here
            agreed = 0
            disagreed = 0
        }
        if (level == here) {
            agreed++
            disagreed = 0
            return false
        }
        disagreed++
        return agreed >= ENOUGH && disagreed <= MOST_WRONG && hasPressure(now)
    }

    private fun hasPressure(now: Long) = pressureAt.let { it != null && now - it < PAUSE_MILLIS }

    private companion object {
        /** So many positions from Wi-Fi on the same floor make it sure. */
        const val ENOUGH = 3

        /** If Wi-Fi keeps telling the other floor for longer, the app was wrong. On real walks it was up to four times. */
        const val MOST_WRONG = 4

        /** After such a pause the air pressure starts anew too. */
        const val PAUSE_MILLIS = 60_000L
    }
}
