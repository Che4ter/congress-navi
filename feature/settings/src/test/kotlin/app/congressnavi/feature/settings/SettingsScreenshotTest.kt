package app.congressnavi.feature.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.testing.FakeDataContainer
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import kotlinx.coroutines.runBlocking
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

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun learned_light() = capture(R.string.settings_learn_forget) { data ->
        data.settings.update { it.copy(wifiPositioning = true, learnsPlaces = true) }
        data.fingerprints.count.value = 12
    }

    /** The instruction for shared links is further down. */
    @Test
    @Config(qualifiers = "de-w411dp-h700dp-420dpi")
    fun links_light() = capture(R.string.settings_links_open)

    @Test
    @Config(qualifiers = "ru-w360dp-h700dp-night-420dpi")
    fun links_russian_dark() = capture(R.string.settings_links_open)

    @Test
    @Config(qualifiers = "fr-w360dp-h700dp-420dpi", fontScale = 2f)
    fun links_french_fontScale200() = capture(R.string.settings_links_open)

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(@StringRes scrollTo: Int? = null, before: suspend (FakeDataContainer) -> Unit = {}) {
        val data = FakeDataContainer()
        runBlocking { before(data) }
        val viewModel = SettingsViewModel(data)
        composeRule.setContent { CongressTheme { SettingsScreen(viewModel, "1.2.3", onBack = {}) } }
        composeRule.waitForIdle()
        scrollTo?.let {
            composeRule.onNodeWithText(ApplicationProvider.getApplicationContext<Context>().getString(it)).performScrollTo()
            composeRule.waitForIdle()
        }
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(
                checker = RoborazziATFAccessibilityChecker(preset = AccessibilityCheckPreset.LATEST),
                failureLevel = CheckLevel.Warning,
            ),
        )
    }
}
