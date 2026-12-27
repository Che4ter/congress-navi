package app.congressnavi.core.positioning

import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class SignalLogTest {
    private class MemoryLog(isOn: Boolean) : SignalLog {
        override val state = MutableStateFlow(SignalLog.State(isOn))
        val lines = mutableListOf<Pair<String, Map<String, Any?>>>()

        override fun start() = Unit

        override fun stop() = Unit

        override suspend fun save(): String? = null

        override fun delete() = Unit

        override fun write(kind: String, vararg values: Pair<String, Any?>) {
            if (state.value.isOn) lines += kind to values.toMap()
        }
    }

    private class Sensors : MotionSensors {
        lateinit var report: (Measurement) -> Unit

        override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
            report = onMeasurement
            return true
        }

        override fun stop() = Unit

        override fun now() = 0L
    }

    @Test
    fun sensors_logged_passesAllOnButWritesPressureSeldom() {
        val log = MemoryLog(isOn = true)
        val sensors = Sensors()
        val heard = mutableListOf<Measurement>()
        LoggedMotionSensors(sensors, log).start { heard += it }
        repeat(10) { sensors.report(Measurement.Pressure(1_000L + it * 50, 1013.0)) }
        repeat(3) { sensors.report(Measurement.Step(2_000L + it)) }
        assertEquals(13, heard.size)
        assertEquals(3, log.lines.count { it.first == "pressure" })
        assertEquals(3, log.lines.count { it.first == "step" })
    }

    @Test
    fun route_logged_isWrittenOncePerRoute() = runTest {
        val log = MemoryLog(isOn = true)
        val positioning = LoggedPositioning(SensorPositioning(Sensors()), log, backgroundScope)
        val route = Route(listOf(MapPoint(1.0, 2.0, Level.Ground), MapPoint(1.0, 9.0, Level.Ground)), listOf(RouteStep.Walk(0, 1, 7.0)))
        repeat(3) { positioning.follow(route) }
        positioning.follow(null)
        assertEquals(listOf(listOf(listOf(1.0, 2.0, "Ground"), listOf(1.0, 9.0, "Ground")), null), log.lines.filter { it.first == "route" }.map { it.second["points"] })
    }

    @Test
    fun wifi_logged_writesWhatThePhoneHears() = runTest {
        val scan = WifiScan.Heard(listOf(AccessPoint("aa:bb:cc:00:00:01", "40C3", -60, 5500, distance = 3.5)))
        val wifi = object : Wifi {
            override val isLimited = false

            override suspend fun scan(suggested: Set<String>) = scan

            override fun recent() = scan

            override suspend fun measure() = scan.accessPoints
        }
        for (isOn in listOf(true, false)) {
            val log = MemoryLog(isOn)
            assertEquals(scan, LoggedWifi(wifi, log).scan())
            assertEquals(scan, LoggedWifi(wifi, log).recent())
            assertEquals(scan.accessPoints, LoggedWifi(wifi, log).measure())
            assertEquals(if (isOn) listOf("scan", "heard", "recent", "range", "ranged") else emptyList(), log.lines.map { it.first })
            assertEquals(if (isOn) 3 else 0, log.lines.count { "aa:bb:cc:00:00:01" in "${it.second}" })
        }
    }
}
