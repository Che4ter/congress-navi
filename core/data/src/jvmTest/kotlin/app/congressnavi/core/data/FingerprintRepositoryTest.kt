package app.congressnavi.core.data

import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath

class FingerprintRepositoryTest {
    private val file = Files.createTempDirectory("congress-navi").toOkioPath() / "places.json"
    private val here = Position(MapPoint(100.0, 200.0, Level.First), 4.0)
    private val heard = (1..5).map { AccessPoint("aa:$it", "40C3", -50 - 5 * it, 5500, name = "AP$it", distance = if (it == 1) 12.5 else null) }

    /** Like after a new start of the app. */
    private fun open() = FileFingerprintRepository(FileSystem.SYSTEM, file, Dispatchers.Unconfined)

    @Test
    fun recognise_afterANewStart_stillKnowsThePlace() = runTest {
        open().learn(here, heard)
        val repository = open()
        assertEquals(1, repository.count.first())
        assertEquals(here.point, repository.recognise(heard)?.point)
    }

    @Test
    fun forget_learned_leavesNothing() = runTest {
        val repository = open()
        repository.learn(here, heard)
        repository.forget()
        assertEquals(0, repository.count.first())
        assertNull(repository.recognise(heard))
        assertFalse(FileSystem.SYSTEM.exists(file))
    }

    @Test
    fun recognise_brokenFile_startsAgain() = runTest {
        FileSystem.SYSTEM.write(file) { writeUtf8("[{") }
        assertNull(open().recognise(heard))
    }
}
