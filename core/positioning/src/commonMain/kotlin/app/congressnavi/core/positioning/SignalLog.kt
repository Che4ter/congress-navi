package app.congressnavi.core.positioning

import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.WalkGrid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Writes down what the phone measures and what the app makes of it, so that somebody can improve the positioning with
 * it. It says where the visitor was, so only they can start it, and it stays on the phone until they share it. Once
 * started it goes on until they turn it off, even if the app was closed in between.
 */
public interface SignalLog {
    public val state: StateFlow<State>

    /** Starts a new log in place of the old one. */
    public fun start()

    public fun stop()

    /** Returns the path of the file once everything so far is in it, or null if there is none. The log goes on. */
    public suspend fun save(): String?

    /** Stops as well. */
    public fun delete()

    /** Adds a line if the log is on. The [values] are texts, numbers, booleans, null, and lists or maps of them. */
    public fun write(kind: String, vararg values: Pair<String, Any?>)

    /** [bytes] is the size of the log, 0 if there is none. */
    public data class State(val isOn: Boolean = false, val bytes: Long = 0)
}

private val SignalLog.isOn: Boolean get() = state.value.isOn

/** Writes the measurements of [sensors] to the [log]. */
public class LoggedMotionSensors(private val sensors: MotionSensors, private val log: SignalLog) : MotionSensors by sensors {
    private val writtenAt = HashMap<String, Long>()

    override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
        writtenAt.clear()
        val countsSteps = sensors.start { measurement ->
            write(measurement)
            onMeasurement(measurement)
        }
        log.write("sensors", "on" to true, "steps" to countsSteps, "parts" to partValues())
        return countsSteps
    }

    override fun stop() {
        val parts = partValues()
        sensors.stop()
        log.write("sensors", "on" to false, "parts" to parts)
    }

    private fun partValues() = sensors.parts.map { mapOf("kind" to it.kind, "name" to it.name, "runs" to it.isRunning, "reports" to it.reports) }

    private fun write(measurement: Measurement) {
        if (!log.isOn) return
        when (measurement) {
            is Measurement.Step -> log.write("step", "t" to measurement.at)
            is Measurement.Turn -> seldom("turn", measurement) { arrayOf("deg" to measurement.attitude.pointing) }
            is Measurement.Pressure -> seldom("pressure", measurement) { arrayOf("hpa" to measurement.hectopascal) }
            is Measurement.Compass -> seldom("compass", measurement) {
                arrayOf(
                    "deg" to measurement.degrees,
                    "field" to measurement.field,
                    "expected" to measurement.expectedField,
                    "dip" to measurement.dipError,
                    "error" to measurement.error,
                    "calibrated" to measurement.isCalibrated,
                )
            }
        }
    }

    /** Some sensors report 15 times per second, which is more than anybody needs to follow them later. */
    private inline fun seldom(kind: String, measurement: Measurement, values: () -> Array<Pair<String, Any?>>) {
        if (measurement.at - (writtenAt[kind] ?: Long.MIN_VALUE / 2) < PAUSE_MILLIS) return
        writtenAt[kind] = measurement.at
        log.write(kind, "t" to measurement.at, *values())
    }

    private companion object {
        const val PAUSE_MILLIS = 200L
    }
}

/** Writes what [wifi] hears to the [log]. That is only access points of the congress, like everywhere in the app. */
public class LoggedWifi(private val wifi: Wifi, private val log: SignalLog) : Wifi by wifi {
    override suspend fun scan(suggested: Set<String>): WifiScan {
        log.write("scan", "limited" to isLimited, "suggested" to suggested.toList())
        return wifi.scan(suggested).also { scan ->
            when (scan) {
                is WifiScan.Heard -> write("heard", scan)
                WifiScan.NotAllowed, WifiScan.TurnedOff, WifiScan.Busy -> log.write("missed", "why" to scan.toString())
            }
        }
    }

    override fun recent(): WifiScan.Heard? = wifi.recent()?.also { write("recent", it) }

    override suspend fun measure(): List<AccessPoint> {
        log.write("range")
        return wifi.measure().also { log.write("ranged", "aps" to it.map(::valuesOf)) }
    }

    private fun write(kind: String, heard: WifiScan.Heard) = log.write(
        kind,
        "age" to heard.age.inWholeMilliseconds,
        "ranging" to heard.ranging.inWholeMilliseconds,
        "aps" to heard.accessPoints.map(::valuesOf),
    )

    private fun valuesOf(point: AccessPoint) = mapOf(
        "bssid" to point.bssid,
        "ssid" to point.ssid,
        "name" to point.name,
        "rssi" to point.rssi,
        "mhz" to point.frequency,
        "rtt" to point.offersRanging,
        "metres" to point.distance,
        "spread" to point.distanceSpread,
    )
}

/** Writes where [positioning] sees the visitor to the [log]. The [scope] runs on the main thread. */
public class LoggedPositioning(private val positioning: Positioning, private val log: SignalLog, scope: CoroutineScope) : Positioning by positioning {
    private var expected: Double? = null
    private var followed: Route? = null

    init {
        scope.launch {
            positioning.position.filterNotNull().collect { log.write("position", *it.values(), "heading" to positioning.heading.value) }
        }
    }

    /** From a tap of the visitor, or from the end of some stairs. */
    override fun setPosition(position: Position) {
        log.write("set", *position.values())
        positioning.setPosition(position)
    }

    override fun restore(known: KnownPosition) {
        log.write("restore", *known.position.values(), "age" to known.age.inWholeMilliseconds)
        positioning.restore(known)
    }

    override fun correct(fix: Position, isAsked: Boolean): Boolean {
        val before = positioning.position.value
        return positioning.correct(fix, isAsked).also { isTaken ->
            log.write("fix", *fix.values(), "asked" to isAsked, "taken" to isTaken, "away" to before?.point?.planDistanceTo(fix.point), "before" to before?.point?.level?.name)
        }
    }

    override fun expect(direction: Double?) {
        if (direction != expected) log.write("way", "deg" to direction)
        expected = direction
        positioning.expect(direction)
    }

    /** The whole line once per route, as points of x, y and level. The last one is the target. */
    override fun follow(route: Route?) {
        if (route !== followed) {
            log.write("route", "metres" to route?.metres, "points" to route?.points?.map { listOf(it.x, it.y, it.level.name) })
        }
        followed = route
        positioning.follow(route)
    }

    override fun start(grid: WalkGrid, links: List<FloorLink>) {
        positioning.start(grid, links)
        positioning.position.value?.let { log.write("known", *it.values()) }
    }

    private fun Position.values() = arrayOf<Pair<String, Any?>>("x" to point.x, "y" to point.y, "level" to point.level.name, "accuracy" to accuracy)
}
