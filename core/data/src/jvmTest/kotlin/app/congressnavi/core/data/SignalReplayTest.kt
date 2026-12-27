package app.congressnavi.core.data

import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.WalkGrid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** All of these logs are made up. */
class SignalReplayTest {
    private val grid = WalkGrid(200, 200, 0.0, 100.0, 0.5, Level.entries.associateWith { BooleanArray(200 * 200) { true } })

    private val start = """
        {"ms":1000,"kind":"start","app":"0.13.2","at":"2026-12-27T18:00:00Z"}
        {"ms":1000,"kind":"sensors","on":true,"steps":true,"parts":[]}
        {"ms":1000,"kind":"known","x":20,"y":50,"level":"Ground","accuracy":5}
    """.trimIndent()

    private fun replay(log: String, hasTaps: Boolean = true) = SignalReplay(grid, emptyList(), seed = 1, hasTaps).run(parseSignalLog(log.lines()))

    @Test
    fun replay_steps_moveThePositionAhead() {
        val walk = (1..40).joinToString("\n") {
            val at = 1000 + it * 550
            """
            {"ms":$at,"kind":"turn","t":$at,"deg":126.92}
            {"ms":$at,"kind":"compass","t":$at,"deg":126.92,"field":49,"expected":49,"dip":0,"error":null,"calibrated":true}
            {"ms":$at,"kind":"step","t":$at}
            """.trimIndent()
        }
        val result = replay("$start\n$walk")
        assertEquals(0.0, assertNotNull(result.end).point.planDistanceTo(MapPoint(48.0, 50.0, Level.Ground)), 5.0)
        assertEquals(listOf("19:00:00 Ground"), result.floors)
        assertTrue(result.lines.any { it.startsWith("19:00:22  40 steps") }, "${result.lines}")
    }

    @Test
    fun replay_tap_countsOnlyIfWanted() {
        val log = "$start\n" + """{"ms":2000,"kind":"set","x":70,"y":70,"level":"First","accuracy":5}"""
        assertEquals(Level.First, replay(log).end?.point?.level)
        assertEquals(Level.Ground, replay(log, hasTaps = false).end?.point?.level)
    }

    @Test
    fun replay_appStartedAgain_forgetsWhatItDoesNotRestore() {
        val resume = """{"ms":9000,"kind":"resume","app":"0.13.2","at":"2026-12-27T18:00:08Z"}"""
        assertEquals(null, replay("$start\n$resume").end)
        val restore = """{"ms":9100,"kind":"restore","x":30,"y":50,"level":"Ground","accuracy":15,"age":8000}"""
        assertEquals(30.0, replay("$start\n$resume\n$restore").end?.point?.x)
    }

    @Test
    fun parse_lineThatBrokeOff_isSkipped() = assertEquals(3, parseSignalLog("$start\n{\"ms\":2000,\"ki".lines()).size)
}
