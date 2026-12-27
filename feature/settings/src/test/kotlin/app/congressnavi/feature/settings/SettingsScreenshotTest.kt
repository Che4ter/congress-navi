package app.congressnavi.feature.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.testing.FakeDataContainer
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SettingsScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "de-w411dp-h1500dp-420dpi")
    fun settings_light() = capture()

    @Test
    @Config(qualifiers = "w411dp-h1500dp-night-420dpi")
    fun settings_dark() = capture()

    @Test
    @Config(qualifiers = "fr-w360dp-h1700dp-420dpi")
    fun settings_french() = capture()

    @Test
    @Config(qualifiers = "ru-w360dp-h1700dp-420dpi")
    fun settings_russian() = capture()

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi", fontScale = 2f)
    fun settings_fontScale200() = capture()

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture() {
        val viewModel = SettingsViewModel(FakeDataContainer())
        composeRule.setContent { CongressTheme { SettingsScreen(viewModel, "1.2.3", onBack = {}) } }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(
                checker = RoborazziATFAccessibilityChecker(preset = AccessibilityCheckPreset.LATEST),
                failureLevel = CheckLevel.Warning,
            ),
        )
    }
}
