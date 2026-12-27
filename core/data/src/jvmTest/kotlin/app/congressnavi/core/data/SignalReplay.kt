package app.congressnavi.core.data

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.positioning.Attitude
import app.congressnavi.core.positioning.KnownPosition
import app.congressnavi.core.positioning.Measurement
import app.congressnavi.core.positioning.MotionSensors
import app.congressnavi.core.positioning.SensorPositioning
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Sends the signal log of a real walk through the positioning of today, to see whether a change makes it better.
 *
 *     ./gradlew -q :core:data:replay --args="LOG [no-taps]"
 *
 * Each line has the time, what happened, where the app is now, and how far that is from where the phone was back then.
 * «New» means that the phone did the opposite with the same position from Wi-Fi.
 * The filter is random, so the floors at the end come from several runs. The log has five directions per second and not
 * how the phone was tilted, so a replay never is exactly the walk.
 */
internal fun main(args: Array<String>) {
    val file = args.firstOrNull()?.let(::File)
    if (file?.isFile != true || args.drop(1).any { it != NO_TAPS }) {
        System.err.println("Usage: ./gradlew -q :core:data:replay --args=\"LOG [$NO_TAPS]\", with the whole path of the log")
        exitProcess(2)
    }
    val pack = MapPackLoader().pack
    val events = parseSignalLog(file.readLines())
    fun replay(seed: Int) = SignalReplay(pack.grid.withStairs(pack.links), pack.links, seed, hasTaps = NO_TAPS !in args).run(events)
    val runs = (1..RUNS).map(::replay)
    runs.first().lines.forEach(::println)
    println("\nFloors")
    runs.forEachIndexed { i, run -> println("  run ${i + 1}: ${run.floors.joinToString(", ")}") }
}

private const val NO_TAPS = "no-taps"
private const val RUNS = 3

/** One line of a signal log. */
internal class SignalEvent(private val json: JsonObject) {
    val at: Long = checkNotNull(long("ms"))
    val kind: String = checkNotNull(text("kind"))

    fun text(name: String): String? = json[name]?.jsonPrimitive?.contentOrNull
    fun long(name: String): Long? = json[name]?.jsonPrimitive?.longOrNull
    fun number(name: String): Double? = json[name]?.jsonPrimitive?.doubleOrNull
    fun isTrue(name: String): Boolean = json[name]?.jsonPrimitive?.booleanOrNull == true

    fun position(): Position? {
        val point = MapPoint(number("x") ?: return null, number("y") ?: return null, Level.valueOf(text("level") ?: return null))
        return Position(point, number("accuracy") ?: return null)
    }
}

/** Skips lines that broke off because the app ended while it wrote them. */
internal fun parseSignalLog(lines: List<String>): List<SignalEvent> =
    lines.mapNotNull { line -> runCatching { SignalEvent(Json.parseToJsonElement(line).jsonObject) }.getOrNull() }

/** Without [hasTaps] the positions do not count that the visitor chose, or that the app set at the end of stairs on the way. */
internal class SignalReplay(private val grid: WalkGrid, private val links: List<FloorLink>, seed: Int, private val hasTaps: Boolean) {
    class Result(val lines: List<String>, val floors: List<String>, val end: Position?)

    private class LoggedSensors : MotionSensors {
        var time = 0L
        var countsSteps = true
        var report: ((Measurement) -> Unit)? = null

        override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
            report = onMeasurement
            return countsSteps
        }

        override fun stop() {
            report = null
        }

        override fun now() = time
    }

    private val random = Random(seed)
    private val sensors = LoggedSensors()
    private var positioning = SensorPositioning(sensors, random)

    /** Where the phone was at that time. */
    private var phone: Position? = null

    /** What to add to the clock of the log for the time of day. */
    private var clock: Long? = null
    private var steps = 0
    private val lines = mutableListOf<String>()
    private val floors = mutableListOf<String>()

    fun run(events: List<SignalEvent>): Result {
        var level: Level? = null
        for (event in events) {
            sensors.time = event.at
            event.text("at")?.let { clock = Instant.parse(it).toEpochMilli() - event.at }
            handle(event)
            val now = positioning.position.value?.point?.level
            if (now != null && now != level) {
                floors += "${time()} $now"
                say("floor $now")
            }
            level = now ?: level
        }
        return Result(lines, floors, positioning.position.value)
    }

    private fun handle(event: SignalEvent) {
        when (event.kind) {
            "resume" -> {
                // Another process, which knows nothing but what it restores.
                positioning = SensorPositioning(sensors, random)
                phone = null
                say("app started")
            }
            "sensors" -> if (event.isTrue("on")) {
                sensors.countsSteps = event.isTrue("steps")
                positioning.start(grid, links)
            } else {
                positioning.stop()
            }
            // The log may start in the middle of a walk, and old versions did not tell when they restored a position.
            "known" -> if (positioning.position.value == null) event.position()?.let(positioning::setPosition)
            "restore" -> event.position()?.let {
                positioning.restore(KnownPosition(it, (event.long("age") ?: 0).milliseconds, bySteps = false))
                say("restored")
            }
            "set" -> if (hasTaps) event.position()?.let {
                positioning.setPosition(it)
                say("set to ${it.short()}")
            }
            "fix" -> event.position()?.let {
                val isTaken = positioning.correct(it, event.isTrue("asked"))
                say("Wi-Fi ${it.short()} ${if (isTaken) "taken" else "refused"}${if (isTaken == event.isTrue("taken")) "" else " (new)"}")
            }
            "way" -> positioning.expect(event.number("deg"))
            "position" -> phone = event.position()
            else -> measurement(event)?.let {
                sensors.report?.invoke(it)
                if (it is Measurement.Step && ++steps % STEPS_PER_LINE == 0) say("$steps steps")
            }
        }
    }

    private fun measurement(event: SignalEvent): Measurement? {
        val at = event.long("t") ?: return null
        return when (event.kind) {
            "step" -> Measurement.Step(at)
            "turn" -> event.number("deg")?.let { Measurement.Turn(at, held(it)) }
            "pressure" -> event.number("hpa")?.let { Measurement.Pressure(at, it) }
            "compass" -> event.number("deg")?.let {
                val expected = event.number("expected") ?: 0.0
                Measurement.Compass(
                    at,
                    degrees = it,
                    field = event.number("field") ?: expected,
                    expectedField = expected,
                    dipError = event.number("dip") ?: 0.0,
                    error = event.number("error"),
                    isCalibrated = event.isTrue("calibrated"),
                )
            }
            else -> null
        }
    }

    /** A phone in front of the chest that points to [degrees]. */
    private fun held(degrees: Double): Attitude {
        val h = degrees * PI / 180
        val t = 30 * PI / 180
        return Attitude(
            floatArrayOf(
                cos(h).toFloat(), (sin(h) * cos(t)).toFloat(), (-sin(h) * sin(t)).toFloat(),
                (-sin(h)).toFloat(), (cos(h) * cos(t)).toFloat(), (-cos(h) * sin(t)).toFloat(),
                0f, sin(t).toFloat(), cos(t).toFloat(),
            ),
            screenTurn = 0,
        )
    }

    private fun say(what: String) {
        val here = positioning.position.value
        val there = phone
        val away = when {
            here == null || there == null -> ""
            here.point.level != there.point.level -> ", phone was on ${there.point.level}"
            else -> ", phone was ${here.point.planDistanceTo(there.point).roundToInt()} m away"
        }
        val heading = positioning.heading.value?.let { ", looks to ${it.roundToInt()}°" }.orEmpty()
        lines += "${time()}  ${what.padEnd(WIDTH)} ${here?.short() ?: "nowhere"}$heading$away"
    }

    private fun Position.short() = "${point.level} ${point.x.roundToInt()} ${point.y.roundToInt()} ±${accuracy.roundToInt()}"

    private fun time(): String = clock?.let { TIME.format(Instant.ofEpochMilli(it + sensors.time)) } ?: "${sensors.time / 1000} s"

    private companion object {
        const val STEPS_PER_LINE = 20
        const val WIDTH = 44
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Europe/Berlin"))
    }
}
