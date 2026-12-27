package app.congressnavi.feature.settings

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.congressnavi.core.designsystem.CheckRow
import app.congressnavi.core.designsystem.FramedButton

/** Lets the visitor record a log for the positioning and give it away. [bytes] is the size of the one that is there, or 0. */
@Composable
fun SignalSettings(isOn: Boolean, bytes: Long, onChange: (Boolean) -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Section(R.string.settings_signals)
    Hint(stringResource(R.string.settings_signals_explain))
    CheckRow(stringResource(R.string.settings_signals_record), isOn, onChange)
    if (!isOn && bytes == 0L) return
    Hint(stringResource(R.string.settings_signals_size, Formatter.formatShortFileSize(LocalContext.current, bytes)))
    FramedButton(stringResource(R.string.settings_signals_share), onShare)
    FramedButton(stringResource(R.string.settings_signals_delete), onDelete)
}
