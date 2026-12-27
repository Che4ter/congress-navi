package app.congressnavi.feature.map

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Leads to the switch of Android that makes the app wait between two scans, and goes away once it is off. */
@Composable
internal fun ThrottleDialog(isThrottled: () -> Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var isDeveloper by remember { mutableStateOf(context.hasDeveloperOptions) }
    // Somebody may come back from the settings now.
    LifecycleResumeEffect(Unit) {
        isDeveloper = context.hasDeveloperOptions
        if (!isThrottled()) onClose()
        onPauseOrDispose {}
    }
    QuestionDialog(
        title = stringResource(R.string.throttle_title),
        text = listOfNotNull(
            stringResource(R.string.throttle_why),
            if (isDeveloper) null else stringResource(R.string.throttle_unlock),
            stringResource(R.string.throttle_switch),
            stringResource(R.string.throttle_note),
        ).joinToString("\n\n"),
        yes = stringResource(R.string.throttle_open),
        no = stringResource(R.string.close),
    ) { isWanted ->
        if (isWanted) context.openThrottleSettings(isDeveloper) else onClose()
    }
}

private val Context.hasDeveloperOptions: Boolean
    get() = Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0

/** Not every phone has every page, but all have the first one. */
private fun Context.openThrottleSettings(isDeveloper: Boolean) {
    val page = if (isDeveloper) Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS else Settings.ACTION_DEVICE_INFO_SETTINGS
    try {
        startActivity(Intent(page))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
