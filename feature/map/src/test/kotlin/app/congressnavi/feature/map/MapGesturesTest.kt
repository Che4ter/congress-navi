package app.congressnavi.feature.map

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import app.congressnavi.core.testing.FakeVenue
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Fingers on the real map. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h891dp-420dpi")
class MapGesturesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val positioning = FakePositioning()
    private lateinit var viewModel: MapViewModel
    private var back: OnBackPressedDispatcher? = null
    private val content get() = viewModel.uiState.value as MapUiState.Content

    @Before
    fun showCard() {
        viewModel = MapViewModel(RealMap.container(FakeSettingsRepository()), positioning, FakeVenue(), Clock.System, SavedStateHandle(), compute = Dispatchers.Unconfined)
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            CongressTheme { MapScreen(viewModel, onSettings = {}, drawing = Dispatchers.Unconfined) }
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

    private val level = hasContentDescription("Etage wechseln", substring = true)
    private val mezzanine = hasText("Zwischengeschoss") and hasClickAction()

    /** Whoever has only one hand free taps twice and pulls. The card stays, because that is no tap on the map. */
    @Test
    fun doubleTapAndPull_zoomsWithoutLosingTheCard() {
        viewModel.toggleNames()
        composeRule.waitForIdle()
        val before = content.sheet
        composeRule.onRoot().performTouchInput {
            down(Offset(500f, 900f))
            up()
            advanceEventTime(80)
            down(Offset(500f, 900f))
            for (y in 1..10) {
                advanceEventTime(16)
                moveTo(Offset(500f, 900f - y * 30))
            }
            up()
        }
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()
        assertTrue(!isCentered())
        assertEquals(before::class, content.sheet::class)
    }

    @Test
    fun map_forScreenReaders_zooms() {
        assertTrue(isCentered())
        val actions = composeRule.onNode(hasContentDescription("Hallenplan", substring = true)).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Vergrössern", "Verkleinern", "Karte nach links", "Karte nach rechts", "Karte nach oben", "Karte nach unten"), actions.map { it.label })
        composeRule.runOnUiThread { actions[1].action() }
        composeRule.waitForIdle()
        assertTrue(!isCentered())
    }

    @Test
    fun map_withArrowKeys_moves() {
        assertTrue(isCentered())
        composeRule.onNode(hasContentDescription("Hallenplan", substring = true)).requestFocus().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitForIdle()
        assertTrue(!isCentered())
    }

    /** A wrong first result must not become the position. */
    @Test
    fun searchKey_withSeveralResults_choosesNone() {
        composeRule.runOnUiThread { viewModel.openSearch() }
        composeRule.onNode(hasSetTextAction()).performTextInput("bar")
        composeRule.waitForIdle()
        assertTrue(content.search?.results.orEmpty().size > 1)
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.waitForIdle()
        assertTrue(content.search != null)
    }

    /** Somebody who reads slowly must still learn that the way is not checked. */
    @Test
    fun message_thatMatters_staysUntilClosed() {
        val place = RealMap.places.first { it.kind == PlaceKind.Bar }
        composeRule.runOnUiThread { viewModel.choose(place) }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { viewModel.start() }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(60_000)
        composeRule.onNode(hasText("nicht geprüft", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Schliessen").performClick()
        composeRule.onNode(hasText("nicht geprüft", substring = true)).assertDoesNotExist()
    }

    @Test
    fun back_withOpenFloorList_closesOnlyTheList() {
        val before = content.sheet
        composeRule.onNode(level).performClick()
        composeRule.onNode(mezzanine).assertIsDisplayed()
        composeRule.runOnUiThread { checkNotNull(back).onBackPressed() }
        composeRule.waitForIdle()
        composeRule.onNode(mezzanine).assertDoesNotExist()
        assertEquals(before, content.sheet)
    }

    @Test
    fun tapOnTheMap_withOpenFloorList_closesOnlyTheList() {
        val before = content.sheet
        composeRule.onNode(level).performClick()
        composeRule.onRoot().performTouchInput { click(Offset(60f, 500f)) }
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()
        composeRule.onNode(mezzanine).assertDoesNotExist()
        assertEquals(before, content.sheet)
    }

    /** Half of a small phone, for example next to a chat. */
    @Test
    @Config(qualifiers = "de-w411dp-h420dp-420dpi")
    fun navigation_inAShortWindow_showsTheInstruction() {
        viewModel.start()
        composeRule.waitForIdle()
        val box = composeRule.onNode(hasText("Dann")).fetchSemanticsNode().boundsInRoot
        for (button in listOf(level, hasContentDescription("Namen der Assemblies", substring = true))) {
            val bounds = composeRule.onNode(button).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$bounds covers $box", bounds.top >= box.bottom)
        }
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
