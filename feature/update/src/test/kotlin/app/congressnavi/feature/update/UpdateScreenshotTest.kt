package app.congressnavi.feature.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.update.UpdateFailure
import app.congressnavi.core.update.UpdateSearch
import app.congressnavi.core.update.UpdateState
import app.congressnavi.core.update.UpdateStep
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class UpdateScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val actions = UpdateActions({}, {}, {}, {}, {})
    private val downloading = UpdateStep.Downloading(received = 5_100_000)

    @Test
    fun updateBanner_light() = capture { Banner(UpdateStep.Idle) }

    @Test
    @Config(qualifiers = "+de-night")
    fun updateBanner_germanDark() = capture { Banner(UpdateStep.Idle) }

    @Test
    @Config(qualifiers = "+de-night")
    fun updateBanner_openNotes_germanDark() = capture(prepare = {
        // A tap by a screen reader, because a finger leaves a shade that fades at its own pace.
        onNodeWithText("Mehr anzeigen").performSemanticsAction(SemanticsActions.OnClick)
    }) {
        UpdateBanner(UpdateState(enabled = true, offer.copy(notes = List(6) { offer.notes }.joinToString("\n"))), actions, onHide = {})
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi", fontScale = 2f)
    fun updateBanner_germanFontScale200() = capture { Banner(UpdateStep.Idle) }

    @Test
    @Config(qualifiers = "+de")
    fun updateBanner_downloadingGerman() = capture { Banner(downloading) }

    @Test
    @Config(qualifiers = "+night")
    fun updateBanner_failedDark() = capture { Banner(UpdateStep.Failed(UpdateFailure.Intercepted)) }

    @Test
    fun updateNotice_everyStep_light() = capture(checkAccessibility = false) { EveryStep() }

    @Test
    @Config(qualifiers = "de-w360dp-h3000dp-420dpi", fontScale = 2f)
    fun updateNotice_everyStep_germanFontScale200() = capture(checkAccessibility = false) { EveryStep() }

    @Test
    @Config(qualifiers = "+de")
    fun updateSettings_german() = capture { UpdateSettings(UpdateState(enabled = true, offer), {}, {}, actions) }

    @Test
    @Config(qualifiers = "+de")
    fun updateSettings_upToDate_german() =
        capture { UpdateSettings(UpdateState(enabled = true, offer = null, search = UpdateSearch.UpToDate), {}, {}, actions) }

    @Test
    @Config(qualifiers = "ru-w360dp-h1700dp-420dpi")
    fun updateNotice_everyStep_russian() = capture(checkAccessibility = false) { EveryStep() }

    @Composable
    private fun Banner(step: UpdateStep) = UpdateBanner(UpdateState(enabled = true, offer, step), actions, onHide = {})

    @Composable
    private fun EveryStep() = Column(Modifier.verticalScroll(rememberScrollState())) {
        listOf(
            UpdateStep.NeedsPermission,
            UpdateStep.NeedsMeteredConsent,
            downloading,
            UpdateStep.Ready,
            UpdateStep.Failed(UpdateFailure.Untrusted),
            UpdateStep.Failed(UpdateFailure.Storage),
        ).forEach {
            UpdateNotice(offer, it, actions)
            HorizontalDivider()
        }
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(checkAccessibility: Boolean = true, prepare: ComposeContentTestRule.() -> Unit = {}, content: @Composable () -> Unit) {
        composeRule.setContent { CongressTheme { Surface(content = content) } }
        composeRule.prepare()
        composeRule.onRoot().captureRoboImage()
        // Several notices at once have the same buttons, which the check would report.
        if (!checkAccessibility) return
        composeRule.onRoot().checkRoboAccessibility(RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning))
    }
}
