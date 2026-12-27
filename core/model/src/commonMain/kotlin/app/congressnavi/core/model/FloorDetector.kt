package app.congressnavi.core.model

import kotlin.math.abs
import kotlin.math.pow

/**
 * Notices from the air pressure when somebody changed floors. Feed it regularly with [update]. The reference follows
 * slow changes of the weather, but not the quick ones of an escalator.
 */
public class FloorDetector {
    private class Height(val at: Long, val metres: Double)

    private var reference: Double? = null
    private var smoothed = 0.0
    private var lastAt = 0L
    private var steadySince = 0L
    private var isSteady = true

    /** The smoothed heights of the last seconds, the oldest first. */
    private val window = ArrayDeque<Height>()

    /** True from the first metre up or down until the height is steady again. */
    public val isClimbing: Boolean get() = !isSteady && reference?.let { abs(smoothed - it) >= SAME_FLOOR } == true

    /** How many metres the height differs from the last floor right now, negative below it. */
    public val climbed: Double get() = reference?.let { smoothed - it } ?: 0.0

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
            isSteady = true
            window.clear()
            return null
        }
        val seconds = (now - lastAt) / 1000.0
        lastAt = now
        smoothed += (height - smoothed) * (seconds / (seconds + SMOOTHING_SECONDS))
        // Sensors tremble by some decimetres, so only a whole window tells whether somebody still goes up or down.
        isSteady = checkSteady(now)
        if (!isSteady) steadySince = now
        val climbed = climbed
        if (abs(climbed) < SAME_FLOOR) {
            reference = before + climbed * (seconds / (seconds + WEATHER_SECONDS))
            return null
        }
        if (abs(climbed) < ONE_FLOOR) {
            // A ramp or a big door, but no floor.
            if (now - steadySince > SETTLED_MILLIS) reference = smoothed
            return null
        }
        if (!isSteady) return null
        reference = smoothed
        return climbed
    }

    private fun checkSteady(now: Long): Boolean {
        if (window.isEmpty() || now - window.last().at >= SAMPLE_MILLIS) window += Height(now, smoothed)
        while (window.size > 1 && window[1].at <= now - WINDOW_MILLIS) window.removeFirst()
        val oldest = window.first()
        return oldest.at <= now - WINDOW_MILLIS && abs(smoothed - oldest.metres) < STEADY_METRES
    }

    private companion object {
        const val SEA_LEVEL_METRES = 44330.0
        const val SEA_LEVEL_PRESSURE = 1013.25
        const val GAP_MILLIS = 60_000L
        const val SMOOTHING_SECONDS = 1.5
        const val WEATHER_SECONDS = 60.0
        const val SAME_FLOOR = 1.2
        const val ONE_FLOOR = 2.3
        const val WINDOW_MILLIS = 2_000L
        const val SAMPLE_MILLIS = 200L

        /** An escalator makes twice as much in the same time. */
        const val STEADY_METRES = 0.25
        const val SETTLED_MILLIS = 10_000L
    }
}
