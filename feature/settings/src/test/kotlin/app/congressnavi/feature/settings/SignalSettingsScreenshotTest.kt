package app.congressnavi.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.CongressTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SignalSettingsScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "de-w411dp-h600dp-420dpi")
    fun signals_recording_light() = capture(isOn = true, bytes = 1_200_000)

    @Test
    @Config(qualifiers = "ru-w360dp-h600dp-night-420dpi")
    fun signals_recorded_darkRussian() = capture(isOn = false, bytes = 340_000)

    private fun capture(isOn: Boolean, bytes: Long) {
        composeRule.setContent {
            CongressTheme {
                Column(Modifier.background(MaterialTheme.colorScheme.background).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SignalSettings(isOn, bytes, onChange = {}, onShare = {}, onDelete = {})
                }
            }
        }
        composeRule.onRoot().captureRoboImage()
    }
}
