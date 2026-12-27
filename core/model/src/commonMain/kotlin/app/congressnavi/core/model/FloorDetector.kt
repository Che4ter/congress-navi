package app.congressnavi.core.model

import kotlin.math.abs
import kotlin.math.pow

/**
 * Notices from the air pressure when somebody changed floors. Feed it regularly with [update]. The reference follows
 * slow changes of the weather, but not the quick ones of an escalator.
 */
public class FloorDetector {
    private var reference: Double? = null
    private var smoothed = 0.0
    private var lastAt = 0L
    private var steadySince = 0L

    /** True from the first metre up or down until [update] has told about it. */
    public val isClimbing: Boolean get() = reference?.let { abs(smoothed - it) >= SAME_FLOOR } == true

    /**
     * Takes a pressure in hectopascal at [now] in milliseconds. Returns the metres climbed, negative on the way down,
     * once the height is steady again after a change of at least one floor.
     */
    public fun update(hectopascal: Double, now: Long): Double? {
        val height = SEA_LEVEL_METRES * (1 - (hectopascal / SEA_LEVEL_PRESSURE).pow(1 / 5.255))
        val before = reference
        if (before == null || now - lastAt > GAP_MILLIS) {
            reference = height
            smoothed = height
            lastAt = now
            steadySince = now
            return null
        }
        val seconds = (now - lastAt) / 1000.0
        lastAt = now
        val previous = smoothed
        smoothed += (height - smoothed) * (seconds / (seconds + SMOOTHING_SECONDS))
        if (seconds > 0 && abs(smoothed - previous) / seconds > MOVING) steadySince = now
        val climbed = smoothed - before
        if (abs(climbed) < SAME_FLOOR) {
            reference = before + climbed * (seconds / (seconds + WEATHER_SECONDS))
            return null
        }
        if (abs(climbed) < ONE_FLOOR) {
            // A ramp or a big door, but no floor.
            if (now - steadySince > SETTLED_MILLIS) reference = smoothed
            return null
        }
        if (now - steadySince < STEADY_MILLIS) return null
        reference = smoothed
        return climbed
    }

    private companion object {
        const val SEA_LEVEL_METRES = 44330.0
        const val SEA_LEVEL_PRESSURE = 1013.25
        const val GAP_MILLIS = 60_000L
        const val SMOOTHING_SECONDS = 1.0
        const val WEATHER_SECONDS = 60.0
        const val MOVING = 0.12
        const val SAME_FLOOR = 1.2
        const val ONE_FLOOR = 2.3
        const val STEADY_MILLIS = 2_000L
        const val SETTLED_MILLIS = 15_000L
    }
}
