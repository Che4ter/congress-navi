package app.congressnavi

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun intent(action: String) = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java).setAction(action)

    private fun view(link: String) = intent(Intent.ACTION_VIEW).setData(link.toUri())

    private fun waitFor(text: String) = composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun launch_showsSearchAndPosition() {
        ActivityScenario.launch<MainActivity>(intent(Intent.ACTION_MAIN)).use {
            waitFor("Where to?")
            composeRule.onNodeWithText("Where are you?").assertIsDisplayed()
        }
    }

    @Test
    fun link_ofC3nav_opensThePlace() {
        ActivityScenario.launch<MainActivity>(view("https://40c3.c3nav.de/l/stage/")).use {
            waitFor("Stage")
            composeRule.onNode(hasText("Stage") and isHeading()).assertIsDisplayed()
        }
    }

    /** The oldest Android the app runs on has another way to go back. */
    @Test
    @Config(sdk = [34])
    fun link_onTheOldestAndroid_opensThePlace() {
        ActivityScenario.launch<MainActivity>(view("https://40c3.c3nav.de/l/stage/")).use { waitFor("Stage") }
    }

    @Test
    fun link_afterARotation_staysOpen() {
        ActivityScenario.launch<MainActivity>(view("https://40c3.c3nav.de/l/stage/")).use {
            waitFor("Stage")
            it.recreate()
            waitFor("Stage")
            composeRule.onNode(hasText("Stage") and isHeading()).assertIsDisplayed()
        }
    }

    @Test
    fun link_ofAnotherApp_opensThePlace() {
        ActivityScenario.launch<MainActivity>(view("congressnavi://to/ddos-bar")).use { waitFor("DDoS Bar") }
    }

    @Test
    fun sharedText_withLink_opensThePlace() {
        val share = intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Komm vorbei! https://40c3.c3nav.de/l/soldering-corner/ bis gleich")
        ActivityScenario.launch<MainActivity>(share).use { waitFor("Soldering corner") }
    }

    @Test
    fun link_whileSettingsAreOpen_returnsToTheMap() {
        ActivityScenario.launch<MainActivity>(intent(Intent.ACTION_MAIN)).use { scenario ->
            waitFor("Where to?")
            composeRule.onNodeWithText("Where to?").performClick()
            composeRule.onNodeWithContentDescription("Settings").performClick()
            waitFor("Map data")

            scenario.onActivity {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, view("https://40c3.c3nav.de/l/stage/"))
            }
            waitFor("Stage")
        }
    }

    @Test
    fun settings_back_returnsToTheSearch() {
        ActivityScenario.launch<MainActivity>(intent(Intent.ACTION_MAIN)).use {
            waitFor("Where to?")
            composeRule.onNodeWithText("Where to?").performClick()
            composeRule.onNodeWithContentDescription("Settings").performClick()
            waitFor("Map data")
            composeRule.onNodeWithContentDescription("Back").performClick()
            waitFor("More")
        }
    }
}
