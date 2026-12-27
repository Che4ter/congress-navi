package app.congressnavi.feature.map

import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.positioning.Attitude
import app.congressnavi.core.positioning.Measurement
import app.congressnavi.core.positioning.MotionSensors
import app.congressnavi.core.positioning.SensorPositioning
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Somebody walks through the real building, and everything from the sensors to the screen works together. */
@OptIn(ExperimentalCoroutinesApi::class)
class WalkTest {
    private val main = StandardTestDispatcher()
    private val start = Instant.parse("2026-12-27T13:37:00Z")
    private var now = start
    private val clock = object : Clock {
        override fun now() = now
    }

    /** With [isReal] the field changes from place to place, steps come late, and the hand with the phone goes down now and then. */
    private inner class Phone(val hasBarometer: Boolean, val isReal: Boolean, seed: Int) : MotionSensors {
        private var report: (Measurement) -> Unit = {}
        private val noise = Random(7 + seed)
        private var wrongBy = 4.0
        private var steps = 0
        private val late = ArrayDeque<Long>()

        override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
            report = onMeasurement
            return true
        }

        override fun stop() {
            report = {}
        }

        override fun now() = (now - start).inWholeMilliseconds

        fun feel(bearing: Double, altitude: Double) {
            // The top of the plan is not north. The compass is a bit off, as always.
            if (isReal) wrongBy = wrongBy * 0.972 + noise.nextDouble(-1.0, 1.0) * 4
            val north = bearing + 36.92
            val isDown = isReal && steps % 60 in 35..50
            // Ten times between two steps, as a phone does.
            for (i in 9 downTo 0) {
                val at = now() - i * STEP_MILLIS / 10
                report(Measurement.Turn(at, attitude(north, if (isDown) -80.0 else 45.0)))
                report(Measurement.Compass(at, north + wrongBy, 49.0, 49.0))
            }
            // Real sensors tremble by about a decimetre.
            val felt = altitude + noise.nextDouble(-0.2, 0.2)
            if (hasBarometer) report(Measurement.Pressure(now(), 1013.25 * (1 - felt / 44330).pow(5.255)))
        }

        /** Held in front of the chest, or down with the upper edge to the floor. */
        private fun attitude(degrees: Double, tilt: Double): Attitude {
            val h = degrees * PI / 180
            val t = tilt * PI / 180
            return Attitude(
                floatArrayOf(
                    cos(h).toFloat(), (sin(h) * cos(t)).toFloat(), (-sin(h) * sin(t)).toFloat(),
                    (-sin(h)).toFloat(), (cos(h) * cos(t)).toFloat(), (-cos(h) * sin(t)).toFloat(),
                    0f, sin(t).toFloat(), cos(t).toFloat(),
                ),
                screenTurn = 0,
            )
        }

        fun step() {
            steps++
            late += now()
            if (!isReal || late.size > 2) report(Measurement.Step(late.removeFirst()))
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class Walk(val reroutes: Int, val sheet: Sheet, val questions: Int, val level: Level?, val metresLeft: Double, val seesButton: Boolean)

    /** Walks to [target] along the way that the app showed at the start. Taps on the button at [tapAt] of each change. */
    private fun TestScope.walk(from: Place, target: Place, hasBarometer: Boolean, tapAt: Double?, seed: Int, isReal: Boolean = false): Walk {
        val phone = Phone(hasBarometer, isReal, seed)
        val positioning = SensorPositioning(phone, Random(seed))
        val viewModel = MapViewModel(RealMap.container(), positioning, FakeVenue(), FakeWifi(), clock, SavedStateHandle(), main)
        fun content() = viewModel.uiState.value as MapUiState.Content
        viewModel.onVisible()
        runCurrent()
        viewModel.standAt(from)
        viewModel.choose(target)
        runCurrent()
        phone.feel(0.0, from.point.level.altitude)
        viewModel.start()
        runCurrent()
        val route = (content().sheet as Sheet.Navigation).route.route
        val events = mutableSetOf<Event>()
        var questions = 0

        fun look() {
            runCurrent()
            content().event?.let(events::add)
            if ((content().sheet as? Sheet.Navigation)?.on?.isLost == true) questions++
        }

        /** What is left of a step at the end of a stretch counts for the next one. */
        var rest = 0.0

        fun go(a: MapPoint, b: MapPoint, metres: Double, isChange: Boolean) {
            var tapped = false
            var walked = STEP - rest
            while (walked <= metres) {
                now += STEP_MILLIS.milliseconds
                val part = walked / metres
                phone.feel(
                    bearing = if (a.planDistanceTo(b) > 0.1) a.bearingTo(b) else 0.0,
                    altitude = a.level.altitude + (b.level.altitude - a.level.altitude) * part,
                )
                phone.step()
                look()
                if (isChange && tapAt != null && !tapped && part >= tapAt) {
                    tapped = true
                    val sheet = content().sheet as? Sheet.Navigation
                    if (sheet != null && (sheet.on.isClose || sheet.route.route.steps[sheet.on.step] is RouteStep.Change)) viewModel.confirmStep()
                    look()
                }
                walked += STEP
            }
            rest = metres - (walked - STEP)
        }

        for (step in route.steps) follow(route, step, ::go)
        // The visitor stands at the target and looks around.
        repeat(20) {
            now += 500.milliseconds
            phone.feel(90.0, target.point.level.altitude)
            look()
        }
        val end = content().sheet as? Sheet.Navigation
        return Walk(events.count { it.kind == Event.Kind.Rerouted }, content().sheet, questions, positioning.position.value?.point?.level, end?.on?.metresLeft ?: 0.0, end?.on?.isClose != false)
    }

    private fun follow(route: Route, step: RouteStep, go: (MapPoint, MapPoint, Double, Boolean) -> Unit) {
        for (i in step.first + 1..step.last) {
            val a = route.points[i - 1]
            val b = route.points[i]
            // On stairs every stair is a step.
            go(a, b, if (step is RouteStep.Change) maxOf(step.metres, 25.0) else a.planDistanceTo(b), step is RouteStep.Change)
        }
    }

    private val hackerspace = RealMap.places.first { it.id == 1674 }
    private val upstairs = RealMap.places.first { it.kind == PlaceKind.Stage && it.point.level == Level.First }

    private fun check(name: String, target: Place, walk: (seed: Int) -> Walk) {
        val walks = List(WALKS, walk)
        val summary = "$name: " + walks.joinToString { "${it.reroutes} new ways, ${it.questions} questions, ${it.metresLeft.toInt()} m left" }
        println(summary)
        assertTrue(summary, walks.all { it.reroutes == 0 && it.level == target.point.level })
        assertTrue(summary, walks.count { it.questions > 0 } <= 1)
        // Nobody can be sure of the last metres after 400 metres of steps, so the button has to be there.
        assertTrue(summary, walks.all { it.seesButton })
    }

    @Test
    fun walk_withBarometer_needsNoTouch() = runTest(main) {
        check("barometer", upstairs) { walk(hackerspace, upstairs, hasBarometer = true, tapAt = null, seed = it) }
    }

    @Test
    fun walk_withBarometerAndTap_countsTheFloorOnce() = runTest(main) {
        for (tapAt in listOf(0.3, 0.7, 0.95)) {
            check("tap at $tapAt", upstairs) { walk(hackerspace, upstairs, hasBarometer = true, tapAt = tapAt, seed = it) }
        }
    }

    @Test
    fun walk_withoutBarometer_waitsForTheTap() = runTest(main) {
        check("no barometer", upstairs) { walk(hackerspace, upstairs, hasBarometer = false, tapAt = 0.95, seed = it) }
    }

    @Test
    fun walk_withARealPhone_rarelyNeedsHelp() = runTest(main) {
        val walks = List(WALKS) { walk(hackerspace, upstairs, hasBarometer = true, tapAt = null, seed = it, isReal = true) }
        val summary = "real: " + walks.joinToString { "${it.reroutes} new ways, ${it.questions} questions, ${it.metresLeft.toInt()} m left" }
        println(summary)
        assertTrue(summary, walks.all { it.level == upstairs.point.level })
        assertTrue(summary, walks.sumOf { it.reroutes + it.questions } <= WALKS / 4)
    }

    private companion object {
        const val WALKS = 16
        const val STEP = 0.7
        const val STEP_MILLIS = 550
    }
}
