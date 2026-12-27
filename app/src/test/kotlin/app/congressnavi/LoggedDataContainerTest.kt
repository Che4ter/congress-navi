package app.congressnavi

import app.congressnavi.core.data.Located
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.positioning.SignalLog
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakeLocationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LoggedDataContainerTest {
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

    private val heard = (1..5).map { AccessPoint("aa:bb:cc:00:00:0$it", "40C3", -50 - it, 5500) }
    private val here = Position(MapPoint(100.0, 100.0, Level.Ground), 6.0)

    @Test
    fun confirm_logOn_writesHowFarOffTheAppWouldBe() = runTest {
        val log = MemoryLog(isOn = true)
        val data = LoggedDataContainer(FakeDataContainer(location = FakeLocationRepository(Located.Here(here.copy(point = here.point.copy(x = 104.0))))), log)
        data.location.locate(heard)
        assertEquals(listOf("c3nav"), log.lines.map { it.first })
        data.fingerprints.confirm(here, heard)
        data.location.locate(heard)
        val (kind, values) = log.lines.last()
        assertEquals("trial", kind)
        assertEquals(4.0, values["away"] as Double, 0.01)
        assertEquals(null, data.fingerprints.recognise(heard))
    }

    /** Somebody who wants no log leaves no traces either. */
    @Test
    fun confirm_logOff_remembersNothing() = runTest {
        val log = MemoryLog(isOn = false)
        val data = LoggedDataContainer(FakeDataContainer(location = FakeLocationRepository(Located.Here(here))), log)
        data.fingerprints.confirm(here, heard)
        log.state.value = SignalLog.State(isOn = true)
        data.location.locate(heard)
        assertEquals(listOf("c3nav"), log.lines.map { it.first })
    }
}
