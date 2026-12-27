package app.congressnavi.core.model

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** What the phone hears of an access point on one band. */
public data class Signal(
    /** In dBm, always below zero. */
    val rssi: Int,
    /** The measured distance in metres, if both sides can. */
    val distance: Double? = null,
)

/**
 * What the phone heard at a [position] that the visitor gave themselves. [signals] are by access point and band, see
 * [signals].
 */
public data class Fingerprint(val position: Position, val signals: Map<String, Signal>)

/** The loudest signal of each access point and band. One access point sends several networks with nearly the same strength. */
public fun List<AccessPoint>.signals(): Map<String, Signal> =
    groupBy { "${it.name ?: it.bssid} ${it.frequency / 1000}" }.mapValues { (_, same) ->
        Signal(same.maxOf { it.rssi }, same.mapNotNull { it.distance }.minOrNull())
    }

/**
 * Recognises where the visitor is by what the phone heard at places before, or returns null. All limits are first
 * values that have to prove themselves at the congress.
 */
public fun List<Fingerprint>.recognise(heard: Map<String, Signal>): Position? {
    val alike = mapNotNull { print -> differenceOf(print.signals, heard)?.takeIf { it <= MOST_DIFFERENT }?.let { print to it } }
    val (best, least) = alike.minByOrNull { it.second } ?: return null
    fun Fingerprint.isNearBest() = position.point.level == best.position.point.level && position.point.planDistanceTo(best.position.point) <= NEAR_METRES
    // Two places that sound the same are worse than no answer.
    if (alike.any { (print, difference) -> difference < least + CLEARLY && !print.isNearBest() }) return null
    val near = alike.filter { it.first.isNearBest() }
    val weights = near.map { (_, difference) -> 1 / ((1 + difference) * (1 + difference)) }
    fun mean(value: (MapPoint) -> Double) = near.indices.sumOf { value(near[it].first.position.point) * weights[it] } / weights.sum()
    val point = MapPoint(mean { it.x }, mean { it.y }, best.position.point.level)
    val spread = near.maxOf { it.first.position.point.planDistanceTo(point) }
    val moved = movedBetween(best.signals, heard)
    return Position(point, maxOf(hypot(best.position.accuracy, least), spread, moved))
}

/** With [new], and without what contradicts it. The visitor may have been wrong before, or somebody moved an access point. */
public fun List<Fingerprint>.learn(new: Fingerprint): List<Fingerprint> {
    if (new.signals.size < FEWEST) return this
    val kept = filterNot { old ->
        val isElsewhere = old.position.point.level != new.position.point.level || old.position.point.planDistanceTo(new.position.point) > NEAR_METRES
        isElsewhere && differenceOf(old.signals, new.signals)?.let { it <= SAME_PLACE } == true
    }
    return (kept + new).takeLast(MOST_FINGERPRINTS)
}

/**
 * Whether the steps and Wi-Fi, which know nothing of each other, found the visitor at the same place so precisely that
 * the app may learn from it without asking.
 */
public fun agree(bySteps: Position, byWifi: Position): Boolean =
    maxOf(bySteps.accuracy, byWifi.accuracy) <= PRECISE_METRES &&
        bySteps.point.level == byWifi.point.level &&
        bySteps.point.planDistanceTo(byWifi.point) <= byWifi.accuracy

/** c3nav only gets this close with measured distances. */
public const val PRECISE_METRES: Double = 10.0

/** How different two places sound in dB, or null if they are surely not the same. */
private fun differenceOf(one: Map<String, Signal>, other: Map<String, Signal>): Double? {
    if (one.keys.count { it in other } < FEWEST) return null
    if (movedBetween(one, other) > NEAR_METRES) return null
    val squares = (one.keys + other.keys).sumOf { key ->
        // A phone misses quiet access points now and then, so a single one must not decide.
        val apart = abs((one[key]?.rssi ?: SILENCE) - (other[key]?.rssi ?: SILENCE)).coerceAtMost(MOST_PER_SIGNAL)
        apart * apart
    }
    return sqrt(squares.toDouble() / (one.keys + other.keys).size)
}

/** The distance to an access point cannot change more than the visitor moved. */
private fun movedBetween(one: Map<String, Signal>, other: Map<String, Signal>): Double = one.maxOfOrNull { (key, signal) ->
    val before = signal.distance
    val now = other[key]?.distance
    if (before == null || now == null) 0.0 else abs(before - now)
} ?: 0.0

/** What an access point counts that the phone does not hear. */
private const val SILENCE = -90
private const val MOST_PER_SIGNAL = 10

/** In dB. Two scans one after the other at the same place differ by about 5. */
private const val SAME_PLACE = 5.5
private const val MOST_DIFFERENT = 7.0

/** Another place has to differ by this much more than the best one. */
private const val CLEARLY = 0.7
private const val NEAR_METRES = 15.0

/** Fewer signals are the same in too many places. */
private const val FEWEST = 4
private const val MOST_FINGERPRINTS = 500
