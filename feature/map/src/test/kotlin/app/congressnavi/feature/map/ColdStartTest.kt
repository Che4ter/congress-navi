package app.congressnavi.feature.map

import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import kotlin.time.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Runs on the main thread of Android, which goes on at once where the test dispatchers wait for their turn. */
@RunWith(RobolectricTestRunner::class)
class ColdStartTest {
    private fun openAtStart(saved: SavedStateHandle): Sheet.Destination {
        val viewModel = MapViewModel(RealMap.container(), FakePositioning(), FakeVenue(), FakeWifi(), Clock.System, saved)
        viewModel.openLink("https://40c3.c3nav.de/r/1674/uptime-bar/")
        val deadline = System.nanoTime() + 20_000_000_000
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            val card = (viewModel.uiState.value as? MapUiState.Content)?.sheet as? Sheet.Destination
            if (card != null && card.place.slug == "uptime-bar" && card.way != Way.Searching) return card
            @Suppress("NoSleepInTests") // reason: waits for a condition while other threads load the map
            Thread.sleep(10)
        }
        error("No way after 20 seconds in ${viewModel.uiState.value::class}")
    }

    @Test
    fun link_atColdStart_keepsItsStart() {
        val card = openAtStart(SavedStateHandle())
        assertEquals(RealMap.places.first { it.id == 1674 }.point, card.from?.point)
        assertTrue(card.way is Way.Found)
    }

    @Test
    fun link_afterTheProcessEnded_winsOverTheLastPlace() {
        val card = openAtStart(SavedStateHandle(mapOf("link" to "congressnavi://to/access")))
        assertTrue(card.way is Way.Found)
    }
}
