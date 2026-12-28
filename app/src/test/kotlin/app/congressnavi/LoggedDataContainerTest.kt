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

    private val heard = listOf(AccessPoint("aa:bb:cc:00:00:01", "40C3", -51, 5500))
    private val here = Position(MapPoint(100.0, 100.0, Level.Ground), 6.0)

    @Test
    fun locate_everyAnswer_isWrittenDown() = runTest {
        for ((answer, name) in listOf(Located.Here(here) to "here", Located.Unknown to "unknown", Located.Failed("http 500") to "failed")) {
            val log = MemoryLog(isOn = true)
            assertEquals(answer, LoggedDataContainer(FakeDataContainer(location = FakeLocationRepository(answer)), log).location.locate(heard))
            val (kind, values) = log.lines.single()
            assertEquals("c3nav", kind)
            assertEquals(name, values["answer"])
            assertEquals((answer as? Located.Here)?.position?.accuracy, values["accuracy"])
            assertEquals((answer as? Located.Failed)?.reason, values["reason"])
        }
    }
}
