package app.congressnavi

import android.content.pm.PermissionInfo
import android.database.Cursor
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.data.Settings
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import app.congressnavi.core.testing.FakeSignalLog
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PositionProviderTest {
    private val app = ApplicationProvider.getApplicationContext<TestApplication>()
    private val positioning = FakePositioning()
    private val settings = FakeSettingsRepository(Settings(walkingSpeed = 1.2))
    private val now = Instant.parse("2026-12-27T13:37:00Z")

    @Before
    fun setUp() {
        val clock = object : Clock {
            override fun now() = now
        }
        app.container = AppContainer(FakeDataContainer(settings = settings), positioning, FakeVenue(), FakeWifi(), FakeAppUpdates(), FakeSignalLog(), "test", clock)
        positioning.position.value = Position(MapPoint(250.5, 300.25, Level.Mezzanine), 6.0)
    }

    private fun <T> query(vararg columns: String, path: String = "current", read: (Cursor) -> T): T? =
        app.contentResolver.query("content://app.congressnavi.position/$path".toUri(), columns.takeIf { it.isNotEmpty() }, null, null, null)?.use(read)

    @Test
    fun query_foundByWifi_saysSo() {
        positioning.countsSteps.value = false
        positioning.byWifi = true
        assertEquals("wifi", query("source") { cursor ->
            cursor.moveToFirst()
            cursor.getString(0)
         })
    }

    @Test
    fun query_knownPosition_isOneRow() {
        positioning.age = 2.minutes
        query {
            assertEquals(1, it.count)
            it.moveToFirst()
            val names = listOf("level", "x", "y", "accuracy_m", "measured_at", "source", "speed_mps")
            assertEquals(names, it.columnNames.toList())
            assertEquals("z", it.getString(0))
            assertEquals(listOf(250.5, 300.25, 6.0), (1..3).map(it::getDouble))
            assertEquals((now - 2.minutes).toEpochMilliseconds(), it.getLong(4))
            assertEquals("steps", it.getString(5))
            assertEquals(1.2, it.getDouble(6), 0.0)
        }
    }

    @Test
    fun query_someColumns_hasOnlyThose() {
        assertEquals(listOf("y", "level"), query("y", "unknown", "level") { it.columnNames.toList() })
    }

    @Test
    fun query_withoutPosition_isEmpty() {
        positioning.position.value = null
        assertEquals(0, query { it.count })
    }

    @Test
    fun query_oldPosition_isEmpty() {
        positioning.age = 16.minutes
        assertEquals(0, query { it.count })
    }

    @Test
    fun query_neverStartsTheSensors() {
        query { it.count }
        assertEquals(false, positioning.running)
    }

    @Test
    fun query_otherPath_isNothing() = assertNull(query(path = "history") { it.count })

    /** Without this every app on the phone could follow the visitor. */
    @Test
    fun manifest_letsOnlyTaktfahrplanRead() {
        val provider = checkNotNull(app.packageManager.resolveContentProvider("app.congressnavi.position", 0))
        assertEquals("app.congressnavi.permission.READ_POSITION", provider.readPermission)
        assertEquals("app.congressnavi.permission.READ_POSITION", provider.writePermission)
        val permission = app.packageManager.getPermissionInfo(provider.readPermission, 0)
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, permission.protection)
        assertEquals(KNOWN_SIGNER, permission.protectionFlags)
    }

    private companion object {
        /** PermissionInfo.PROTECTION_FLAG_KNOWN_SIGNER, which the SDK hides. */
        const val KNOWN_SIGNER = 0x8000000
    }
}
