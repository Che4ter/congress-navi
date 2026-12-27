package app.congressnavi.feature.map

import android.Manifest
import android.app.Activity
import android.provider.Settings
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.model.Position
import app.congressnavi.core.positioning.WifiScan
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Fingers on the real map. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h891dp-420dpi")
class MapGesturesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val positioning = FakePositioning()
    private val wifi = FakeWifi()
    private lateinit var viewModel: MapViewModel
    private var back: OnBackPressedDispatcher? = null
    private var activity: Activity? = null
    private var settingsOpened = 0
    private val content get() = viewModel.uiState.value as MapUiState.Content

    @Before
    fun showCard() {
        viewModel = MapViewModel(RealMap.container(FakeSettingsRepository()), positioning, FakeVenue(), wifi, Clock.System, SavedStateHandle(), compute = Dispatchers.Unconfined)
        composeRule.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            activity = LocalActivity.current
            CongressTheme { MapScreen(viewModel, onSettings = { settingsOpened++ }, drawing = Dispatchers.Unconfined) }
        }
        composeRule.waitForIdle()
        positioning.position.value = Position(RealMap.place("inspect").point, 4.0)
        composeRule.waitForIdle()
        viewModel.choose(RealMap.place("Burger"))
        composeRule.waitForIdle()
    }

    /** Only on the way. Otherwise the button is always there. */
    private fun isCentered() = composeRule.onAllNodes(hasContentDescription("Auf mich zentrieren")).fetchSemanticsNodes().isEmpty()

    @Test
    fun pan_beforeStart_isForgottenOnTheWay() {
        composeRule.onRoot().performTouchInput { swipe(Offset(300f, 700f), Offset(700f, 900f)) }
        composeRule.waitForIdle()
        startWalking()
        assertTrue(isCentered())
    }

    /** Nobody finds a button that hides until the map moves. */
    @Test
    fun locationButton_withPosition_isThereBeforeTheMapMoves() {
        composeRule.onNodeWithContentDescription("Auf mich zentrieren").assertIsDisplayed()
        composeRule.runOnUiThread { viewModel.close() }
        composeRule.onNodeWithContentDescription("Auf mich zentrieren").assertIsDisplayed()
    }

    /** In landscape the boxes stand in a column with the sheet, and the map goes on behind it. */
    @Test
    @Config(qualifiers = "de-w891dp-h411dp-420dpi")
    fun longPress_besideTheBoxesInLandscape_doesNotReachTheMap() {
        composeRule.runOnUiThread { viewModel.close() }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput { longClick(Offset(10f, 60f)) }
        composeRule.waitForIdle()
        assertEquals(Sheet.Home, content.sheet)
        composeRule.onRoot().performTouchInput { longClick(Offset(width * 0.6f, height * 0.5f)) }
        composeRule.waitForIdle()
        assertTrue(content.sheet is Sheet.Destination)
    }

    @Test
    fun locationButton_firstTap_offersWifi() {
        composeRule.onNodeWithContentDescription("Auf mich zentrieren").performClick()
        composeRule.onNodeWithText("Per WLAN orten?").assertIsDisplayed()
        composeRule.onNodeWithText("Orte mich").performClick()
        composeRule.waitForIdle()
        assertEquals(true, content.settings.wifiPositioning)
        val asked = shadowOf(checkNotNull(activity)).lastRequestedPermission.requestedPermissions.toList()
        val expected = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.NEARBY_WIFI_DEVICES)
        assertEquals(expected, asked)
    }

    @Test
    fun locationButton_withoutPosition_asksForIt() {
        shadowOf(checkNotNull(activity).application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        composeRule.runOnUiThread {
            viewModel.close()
            viewModel.forgetPosition()
            viewModel.useWifi(false)
        }
        composeRule.onNodeWithContentDescription("Standort setzen").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(true, content.search?.forPosition)
    }

    @Test
    fun program_ofAHall_opensTaktfahrplanThere() {
        val hall = RealMap.place("inspect")
        composeRule.runOnUiThread { viewModel.choose(hall) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Programm").performClick()
        val opened = shadowOf(checkNotNull(activity)).nextStartedActivity
        assertEquals("taktfahrplan://room/${hall.slug}", opened.dataString)
        assertEquals("app.taktfahrplan", opened.`package`)
    }

    @Test
    fun program_withoutTaktfahrplan_offersTheApp() {
        shadowOf(checkNotNull(activity).application).checkActivities(true)
        composeRule.runOnUiThread { viewModel.choose(RealMap.place("inspect")) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Programm").performClick()
        composeRule.onNodeWithText("Taktfahrplan fehlt").assertIsDisplayed()
    }

    @Test
    fun program_ofAnAssembly_isOfferedIfThereIsOne() {
        for ((slug, count) in listOf("komona" to 1, "milliways" to 0)) {
            composeRule.runOnUiThread { viewModel.choose(RealMap.places.first { it.slug == slug }) }
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("Programm").assertCountEquals(count)
        }
    }

    private fun showCardWithoutPosition() {
        composeRule.runOnUiThread {
            viewModel.forgetPosition()
            viewModel.choose(RealMap.place("Burger"))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Wo bist du?").assertIsDisplayed()
    }

    @Test
    fun card_withoutPosition_offersToFindTheVisitor() {
        showCardWithoutPosition()
        composeRule.onNodeWithText("Mich orten").performClick()
        composeRule.onNodeWithText("Orte mich").performClick()
        composeRule.waitForIdle()
        assertEquals(true, content.settings.wifiPositioning)
        assertEquals(null, content.search)
    }

    @Test
    fun card_withoutPosition_offersToChooseAPlace() {
        showCardWithoutPosition()
        composeRule.onNodeWithText("Einen Ort in deiner Nähe wählen").performClick()
        composeRule.waitForIdle()
        assertEquals(true, content.search?.forPosition)
    }

    @Test
    fun card_withoutPositionAndWifiOff_onlyAsks() {
        composeRule.runOnUiThread { viewModel.useWifi(false) }
        showCardWithoutPosition()
        composeRule.onNodeWithText("Mich orten").assertDoesNotExist()
        composeRule.onNodeWithText("Einen Ort in deiner Nähe wählen").assertIsDisplayed()
    }

    @Test
    fun locationButton_wifiRefused_asksAndroidForTheApproximateLocation() {
        composeRule.runOnUiThread { viewModel.useWifi(false) }
        composeRule.onNodeWithContentDescription("Auf mich zentrieren").performClick()
        composeRule.waitForIdle()
        val asked = shadowOf(checkNotNull(activity)).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.ACCESS_COARSE_LOCATION), asked.requestedPermissions.toList())
    }

    @Test
    fun home_settingsButton_opensTheSettings() {
        composeRule.runOnUiThread { viewModel.close() }
        composeRule.onNodeWithContentDescription("Einstellungen").assertIsDisplayed().performClick()
        assertEquals(1, settingsOpened)
    }

    private fun startWalking() {
        composeRule.runOnUiThread { viewModel.start() }
        composeRule.waitForIdle()
        assertTrue(content.sheet is Sheet.Navigation)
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
        val mapBefore = composeRule.onRoot().captureToImage().asAndroidBitmap()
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
        assertTrue(!composeRule.onRoot().captureToImage().asAndroidBitmap().sameAs(mapBefore))
        assertEquals(before::class, content.sheet::class)
    }

    @Test
    fun map_forScreenReaders_zooms() {
        startWalking()
        assertTrue(isCentered())
        val actions = composeRule.onNode(hasContentDescription("Hallenplan", substring = true)).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Vergrössern", "Verkleinern", "Karte nach links", "Karte nach rechts", "Karte nach oben", "Karte nach unten"), actions.map { it.label })
        composeRule.runOnUiThread { actions[1].action() }
        composeRule.waitForIdle()
        assertTrue(!isCentered())
    }

    @Test
    fun map_withArrowKeys_moves() {
        startWalking()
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

    private fun searchWhileAndroidPauses() {
        wifi.scan = WifiScan.Busy
        composeRule.runOnUiThread {
            viewModel.useWifi(true)
            viewModel.locate()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun message_pause_explainsHowToEndIt() {
        searchWhileAndroidPauses()
        composeRule.onNode(hasText("Android braucht eine Pause", substring = true)).performClick()
        // The developer options are hidden at first.
        composeRule.onNode(hasText("siebenmal", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText("Einstellungen öffnen").performClick()
        assertEquals(Settings.ACTION_DEVICE_INFO_SETTINGS, shadowOf(checkNotNull(activity)).nextStartedActivity.action)
    }

    @Test
    fun message_pauseWithDeveloperOptions_opensThem() {
        Settings.Global.putInt(checkNotNull(activity).contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
        searchWhileAndroidPauses()
        composeRule.onNode(hasText("Android braucht eine Pause", substring = true)).performClick()
        composeRule.onNode(hasText("siebenmal", substring = true)).assertDoesNotExist()
        composeRule.onNode(hasText("Drosselung der WLAN-Suche", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithText("Einstellungen öffnen").performClick()
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, shadowOf(checkNotNull(activity)).nextStartedActivity.action)
    }

    /** Then the pause has another reason, and the explanation would not help. */
    @Test
    fun message_pauseWithoutThrottling_explainsNothing() {
        wifi.isLimited = false
        searchWhileAndroidPauses()
        composeRule.onNode(hasText("Android braucht eine Pause", substring = true)).assertIsDisplayed().assertHasNoClickAction()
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

    @Test
    fun longPressOnTheMap_opensTheSpotUnderTheFinger() {
        composeRule.runOnUiThread { viewModel.close() }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput { longClick(Offset(60f, 900f)) }
        composeRule.waitForIdle()
        val place = (content.sheet as Sheet.Destination).place
        assertTrue(place.isSpot)

        composeRule.onNodeWithContentDescription("Als Favorit merken").performClick()
        composeRule.onNodeWithText("Speichern").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(place), content.favorites)

        composeRule.onNodeWithContentDescription("Umbenennen").performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Unser Zelt")
        composeRule.onNodeWithText("Speichern").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Unser Zelt").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Favorit entfernen").assertIsDisplayed()
    }

    @Test
    fun longPressOnTheMap_onTheWay_changesNothing() {
        startWalking()
        composeRule.onRoot().performTouchInput { longClick(Offset(60f, 900f)) }
        composeRule.waitForIdle()
        assertTrue(content.sheet is Sheet.Navigation)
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
