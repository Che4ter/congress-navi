package app.congressnavi.feature.update

import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.update.UpdateFailure
import app.congressnavi.core.update.UpdateSearch
import app.congressnavi.core.update.UpdateState
import app.congressnavi.core.update.UpdateStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UpdateRoutesTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val updates = FakeAppUpdates()
    private val viewModel = UpdateViewModel(updates)
    private var atStart by mutableStateOf(true)

    private val activity
        get() = shadowOf(composeRule.activity)

    private fun showBanner() = composeRule.setContent {
        CongressTheme { if (atStart) UpdateBanner(viewModel) }
    }

    private fun click(text: String) = composeRule.onNodeWithText(text).performClick()

    private fun callsAfter(action: () -> Unit): List<String> {
        composeRule.waitForIdle()
        updates.calls.clear()
        action()
        composeRule.waitForIdle()
        return updates.calls.toList()
    }

    @Test
    fun updateBanner_nothingNewOrHidden_showsNothing() {
        updates.state.value = UpdateState(enabled = true, offer = null)
        showBanner()
        composeRule.onNodeWithText("Update").assertDoesNotExist()

        updates.state.value = UpdateState(enabled = true, offer.copy(isHidden = true))
        composeRule.onNodeWithText("Update").assertDoesNotExist()

        updates.step(UpdateStep.Downloading(received = 1))
        composeRule.onNodeWithText("New version 0.0.6 available").assertIsDisplayed()
    }

    @Test
    fun updateBanner_longNotes_openAndCloseWithATap() {
        updates.state.value = UpdateState(enabled = true, offer.copy(notes = List(30) { "- Change $it" }.joinToString("\n")))
        showBanner()
        click("Show more")
        click("Show less")
        composeRule.onNodeWithText("Show more").assertIsDisplayed()
        composeRule.onNodeWithText("Update").assertIsDisplayed()
    }

    @Test
    fun updateBanner_shortNotes_needNoTap() {
        updates.state.value = UpdateState(enabled = true, offer.copy(notes = "- One change"))
        showBanner()
        composeRule.onNodeWithText("Show more").assertDoesNotExist()
    }

    @Test
    fun updateBanner_buttons_askForWhatTheySay() {
        showBanner()
        assertEquals(listOf("hide"), callsAfter { click("Later") })
        assertEquals(listOf("update false"), callsAfter { click("Update") })

        updates.step(UpdateStep.NeedsMeteredConsent)
        assertEquals(listOf("update true"), callsAfter { click("Download anyway") })

        updates.step(UpdateStep.Downloading(received = 0))
        assertEquals(listOf("cancel"), callsAfter { click("Cancel") })

        updates.step(UpdateStep.Ready)
        assertEquals(listOf("install"), callsAfter { click("Install") })

        updates.step(UpdateStep.Failed(UpdateFailure.Offline))
        assertEquals(listOf("update false"), callsAfter { click("Try again") })
        assertEquals(listOf("cancel"), callsAfter { click("Close") })
    }

    @Test
    fun updateBanner_needsPermission_leadsToThePageOfThisApp() {
        updates.step(UpdateStep.NeedsPermission)
        showBanner()
        composeRule.waitForIdle()
        assertNull(activity.nextStartedActivity)

        assertEquals(listOf("opened true"), callsAfter { click("Open settings") })

        val page = checkNotNull(activity.nextStartedActivity)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, page.action)
        assertEquals("package:${composeRule.activity.packageName}", page.dataString)
    }

    @Test
    fun updateBanner_returnToTheApp_isReported() {
        showBanner()

        val calls = callsAfter {
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }

        assertEquals(listOf("return"), calls)
    }

    @Test
    fun updateBanner_androidAsks_opensTheQuestionOnce() {
        showBanner()

        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.waitForIdle()

        assertEquals("confirm", activity.nextStartedActivity?.action)
        assertNull(activity.nextStartedActivity)

        click("Continue")
        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateBanner_androidAsksWhileTheVisitorIsElsewhere_waitsUntilTheReturn() {
        atStart = false
        showBanner()

        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.waitForIdle()
        assertNull(activity.nextStartedActivity)

        atStart = true
        composeRule.waitForIdle()
        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateSettings_androidAsks_opensTheQuestion() {
        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.setContent { CongressTheme { UpdateSettings(viewModel) } }
        composeRule.waitForIdle()

        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateBanner_androidAsksInTheBackground_waitsForTheVisitor() {
        showBanner()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)

        updates.step(UpdateStep.Confirm(Intent("confirm")))
        composeRule.waitForIdle()
        assertNull(activity.nextStartedActivity)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        assertEquals("confirm", activity.nextStartedActivity?.action)
    }

    @Test
    fun updateSettings_hiddenVersion_isShownWithoutLater() {
        updates.state.value = UpdateState(enabled = true, offer.copy(isHidden = true))
        composeRule.setContent { CongressTheme { UpdateSettings(viewModel) } }

        composeRule.onNodeWithText("New version 0.0.6 available").assertIsDisplayed()
        composeRule.onNodeWithText("Later").assertDoesNotExist()
        assertEquals(listOf("update false"), callsAfter { click("Update") })
    }

    @Test
    fun updateSettings_switch_turnsTheSearchOff() {
        composeRule.setContent { CongressTheme { UpdateSettings(viewModel) } }

        composeRule.onNodeWithText("Look for updates").assertIsOn()
        assertEquals(listOf("enabled false"), callsAfter { click("Look for updates") })
    }

    @Test
    fun updateSettings_searchNow_asksAndTellsTheResult() {
        updates.state.value = UpdateState(enabled = true, offer = null)
        composeRule.setContent { CongressTheme { UpdateSettings(viewModel) } }

        assertEquals(listOf("check now"), callsAfter { click("Search now") })
        updates.state.value = UpdateState(enabled = true, offer = null, search = UpdateSearch.Failed)
        composeRule.onNodeWithText("The search did not work. Try again later.").assertIsDisplayed()
    }

    @Test
    fun updateSettings_off_hasNoSearch() {
        updates.state.value = UpdateState(enabled = false, offer = null)
        composeRule.setContent { CongressTheme { UpdateSettings(viewModel) } }

        composeRule.onNodeWithText("Search now").assertDoesNotExist()
    }
}
