package app.congressnavi.feature.map

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.model.Position
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Clock

/** Fingers on the real map. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h891dp-420dpi")
class MapGesturesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val positioning = FakePositioning()
    private lateinit var viewModel: MapViewModel
    private val content get() = viewModel.uiState.value as MapUiState.Content

    @Before
    fun showCard() {
        viewModel = MapViewModel(RealMap.container(FakeSettingsRepository()), positioning, Clock.System, SavedStateHandle(), compute = Dispatchers.Unconfined)
        composeRule.setContent {
            CongressTheme { MapScreen(viewModel, onSettings = {}, onEditQuick = {}, drawing = Dispatchers.Unconfined) }
        }
        composeRule.waitForIdle()
        positioning.position.value = Position(RealMap.place("inspect").point, 4.0)
        composeRule.waitForIdle()
        viewModel.choose(RealMap.place("Burger"))
        composeRule.waitForIdle()
    }

    private fun isCentered() = composeRule.onAllNodes(hasContentDescription("Auf mich zentrieren")).fetchSemanticsNodes().isEmpty()

    @Test
    fun pan_beforeStart_isForgottenOnTheWay() {
        composeRule.onRoot().performTouchInput { swipe(Offset(300f, 700f), Offset(700f, 900f)) }
        composeRule.waitForIdle()
        assertTrue(!isCentered())
        viewModel.start()
        composeRule.waitForIdle()
        assertTrue(content.sheet is Sheet.Navigation)
        assertTrue(isCentered())
    }

    @Test
    fun search_betterMatches_areOnTheScreen() {
        positioning.position.value = null
        viewModel.close()
        viewModel.openSearch()
        for (query in listOf("ha", "hal", "hall")) {
            viewModel.search(query)
            composeRule.waitForIdle()
            val best = checkNotNull(content.search).results.first().name.de
            composeRule.onAllNodes(hasText(best)).onFirst().assertIsDisplayed()
        }
    }

    @Test
    fun touch_cancelledBySystem_changesNothing() {
        val before = content.sheet
        for (y in 300..1_200 step 100) {
            composeRule.onRoot().performTouchInput {
                down(Offset(20f, y.toFloat()))
                cancel()
            }
            composeRule.waitForIdle()
        }
        assertEquals(before, content.sheet)
    }

    @Test
    fun link_withStart_showsTheWayFromThere() {
        positioning.position.value = null
        viewModel.close()
        viewModel.openLink("https://40c3.c3nav.de/r/c:0:290:250/uptime-bar/")
        composeRule.waitForIdle()
        assertTrue((content.sheet as Sheet.Destination).way is Way.Found)
    }

    @Test
    fun card_forScreenReaders_hasSeparateParts() {
        assertEquals(1, composeRule.onAllNodes(hasText("Burger")).fetchSemanticsNodes().size)
        assertTrue(composeRule.onAllNodes(hasText("Burger") and hasText("Ankunft", substring = true)).fetchSemanticsNodes().isEmpty())
    }
}
