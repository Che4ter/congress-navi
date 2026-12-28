package app.congressnavi

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.positioning.FileSignalLog
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class FileSignalLogTest {
    private val app = ApplicationProvider.getApplicationContext<TestApplication>()
    private val directory = File(app.cacheDir, "signals")
    private val log = openLog()

    /** Like after a new start of the app. */
    private fun openLog() = FileSignalLog(directory, "1.2.3", CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined)

    private fun lines(log: FileSignalLog = this.log) = runBlocking { File(checkNotNull(log.save())).readLines().map(::JSONObject) }

    @Test
    fun write_neverStarted_leavesNothing() {
        log.write("step", "t" to 1L)
        assertNull(runBlocking { log.save() })
    }

    @Test
    fun write_started_keepsEveryValue() {
        log.start()
        log.write("fix", "x" to 1.23456, "level" to null, "bad" to Double.NaN, "aps" to listOf(mapOf("rssi" to -60, "name" to "a")))
        log.stop()
        val lines = lines()
        assertEquals(listOf("start", "fix", "stop"), lines.map { it.getString("kind") })
        assertEquals("1.2.3", lines[0].getString("app"))
        assertEquals(1.235, lines[1].getDouble("x"), 0.0)
        assertTrue(lines[1].isNull("level") && lines[1].isNull("bad"))
        assertEquals(-60, lines[1].getJSONArray("aps").getJSONObject(0).getInt("rssi"))
        assertFalse(log.state.value.isOn)
        assertTrue(log.state.value.bytes > 0)
    }

    @Test
    fun start_again_replacesTheOldLog() {
        log.start()
        log.write("old")
        log.start()
        assertFalse(lines().any { it.getString("kind") == "old" })
        log.stop()
        assertEquals(1, directory.listFiles()?.size)
    }

    @Test
    fun save_recording_goesOn() {
        log.start()
        lines()
        assertTrue(log.state.value.isOn)
        log.write("step")
        assertEquals(listOf("start", "step"), lines().map { it.getString("kind") })
    }

    /** Several copies of a long log had the same name, so nobody knew which one was new. */
    @Test
    fun save_startedLongAgo_nameBeginsWithTheTimeOfNow() {
        directory.mkdirs()
        File(directory, "on").createNewFile()
        File(directory, "congress-navi-signals-20261227-1903.txt").writeText("{\"kind\":\"start\"}\n")
        val log = openLog()
        val before = LocalDateTime.now().minusMinutes(1)
        val name = File(checkNotNull(runBlocking { log.save() })).name
        assertTrue(name, name.endsWith("-congress-navi-signals.txt"))
        val time = LocalDateTime.parse(name.substringBefore("-congress"), DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        assertTrue(name, time in before..LocalDateTime.now())
        log.write("step")
        assertEquals(listOf("start", "resume", "step"), lines(log).map { it.getString("kind") })
        assertEquals(2, directory.listFiles()?.size)
    }

    @Test
    fun open_afterTheAppWasClosed_goesOnInTheSameLog() {
        log.start()
        log.write("sensors", "on" to false)
        val next = openLog()
        assertTrue(next.state.value.isOn)
        assertTrue(next.state.value.bytes > 0)
        next.write("step")
        assertEquals(listOf("start", "sensors", "resume", "step"), lines(next).map { it.getString("kind") })
    }

    @Test
    fun open_afterStop_staysOff() {
        log.start()
        log.stop()
        val next = openLog()
        assertFalse(next.state.value.isOn)
        assertEquals(listOf("start", "stop"), lines(next).map { it.getString("kind") })
    }

    @Test
    fun write_severalHours_staysOn() {
        log.start()
        val long = "x".repeat(1_000_000)
        repeat(11) { log.write("long", "text" to long) }
        assertTrue(log.state.value.isOn)
    }

    @Test
    fun write_cacheWasCleared_goesOnInANewFile() {
        log.start()
        lines()
        directory.deleteRecursively()
        log.write("step")
        assertEquals(listOf("step"), lines().map { it.getString("kind") })
        assertTrue(openLog().state.value.isOn)
    }

    @Test
    fun delete_recorded_leavesNothing() {
        log.start()
        log.stop()
        log.delete()
        assertNull(runBlocking { log.save() })
        assertEquals(0L, log.state.value.bytes)
    }

    @Test
    fun share_recorded_letsTheOtherAppRead() {
        log.start()
        val path = checkNotNull(runBlocking { log.save() })
        Robolectric.buildActivity(Activity::class.java).get().shareSignals(path)
        val send = checkNotNull(shadowOf(app).nextStartedActivity.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
        val uri = checkNotNull(send.clipData?.getItemAt(0)?.uri ?: send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertNotNull(app.contentResolver.openInputStream(uri)?.use { it.readBytes() })
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
