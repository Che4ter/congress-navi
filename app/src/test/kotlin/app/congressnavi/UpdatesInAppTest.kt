package app.congressnavi

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSignalLog
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import app.congressnavi.core.update.Offer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class UpdatesInAppTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestApplication>()
    private val updates = FakeAppUpdates(Offer("9.9.9", size = 12_000_000, notes = "Better", isHidden = false))
    private val notice get() = composeRule.onNodeWithText("New version 9.9.9 available")

    @Before
    fun offerAnUpdate() {
        app.container = AppContainer(FakeDataContainer(), FakePositioning(), FakeVenue(), FakeWifi(), updates, FakeSignalLog(), "test")
    }

    private fun launch(action: String = Intent.ACTION_MAIN, link: String? = null) =
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).setAction(action).setData(link?.toUri()))

    private fun waitFor(text: String) = composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun start_newVersion_isAboveTheSearch() {
        launch().use {
            waitFor("Where to?")
            notice.assertIsDisplayed()
            composeRule.onNodeWithText("Where to?").performScrollTo().assertIsDisplayed()
            assertEquals(1, updates.checks)
        }
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi", fontScale = 2f)
    fun start_smallPhoneAndLargeText_reachesTheSearch() {
        launch().use {
            waitFor("Wohin?")
            composeRule.onNodeWithText("Aktualisieren").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Wohin?").performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun placeIsOpen_newVersion_staysQuiet() {
        launch(Intent.ACTION_VIEW, "https://40c3.c3nav.de/l/stage/").use {
            waitFor("Stage")
            composeRule.onNode(hasText("Stage") and isHeading()).assertIsDisplayed()
            notice.assertDoesNotExist()
        }
    }

    @Test
    fun settings_newVersion_isThereToo() {
        launch().use {
            waitFor("Where to?")
            composeRule.onNodeWithContentDescription("Settings").performClick()
            waitFor("Look for updates")
            notice.performScrollTo().assertIsDisplayed()
        }
    }
}
