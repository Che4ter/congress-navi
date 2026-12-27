package app.congressnavi.feature.map

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.PlainIconButton
import app.congressnavi.core.designsystem.R as DesignR
import kotlinx.coroutines.delay

/** Vibrations, and a screen that stays on during the navigation. */
@Composable
internal fun ScreenEvents(event: Event?, isNavigating: Boolean, signOfLife: Any?) {
    val view = LocalView.current
    // A phone that lies forgotten on a table would be empty soon.
    LaunchedEffect(view, isNavigating, signOfLife) {
        view.keepScreenOn = isNavigating
        delay(FORGOTTEN_MILLIS)
        view.keepScreenOn = false
    }
    DisposableEffect(view) { onDispose { view.keepScreenOn = false } }
    OnceEffect(event?.id) {
        when (event?.kind) {
            Event.Kind.Aligned -> view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            Event.Kind.Rerouted -> view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            Event.Kind.Arrived -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            else -> Unit
        }
    }
}

/** The last event with a text, as long as somebody may still want to read it. Null again after a tap or some time. */
@Composable
internal fun rememberMessage(event: Event?): MutableState<Event?> {
    // An event without a text leaves the current message alone.
    val shown = remember { mutableStateOf<Event?>(null) }
    OnceEffect(event?.id) { if (event?.kind?.message != null) shown.value = event }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(shown.value) {
        if (shown.value?.kind?.isImportant != false) return@LaunchedEffect
        val isButton = shown.value?.kind == Event.Kind.WifiThrottled
        val millis = if (isButton) BUTTON_MILLIS else MESSAGE_MILLIS
        // Some people set a longer time for this in Android.
        delay(accessibility?.calculateRecommendedTimeoutMillis(millis, containsText = true, containsControls = isButton) ?: millis)
        shown.value = null
    }
    return shown
}

/** Shows the text of [event]. A tap on the one about the pause of Android calls [onExplainPause]. */
@Composable
internal fun Message(event: MutableState<Event?>, onExplainPause: () -> Unit, modifier: Modifier = Modifier) {
    val text = event.value?.kind?.message ?: return
    val explains = if (event.value?.kind != Event.Kind.WifiThrottled) Modifier else {
        Modifier.clickable(role = Role.Button) {
            event.value = null
            onExplainPause()
        }
    }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.inverseOnSurface) {
        Row(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.inverseSurface).then(explains), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(text, stringResource(DesignR.string.common_next)),
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge,
            )
            if (event.value?.kind?.isImportant == true) {
                PlainIconButton(CongressIcons.Close, stringResource(R.string.close), { event.value = null })
            }
        }
    }
}

/** Runs [block] once for each new [id], also if the screen is built again. */
@Composable
internal fun OnceEffect(id: Int?, block: suspend () -> Unit) {
    var done by rememberSaveable { mutableIntStateOf(0) }
    val current by rememberUpdatedState(block)
    LaunchedEffect(id) {
        if (id == null || id <= done) return@LaunchedEffect
        current()
        done = id
    }
}

/** Whoever misses these might walk to a closed door. */
private val Event.Kind.isImportant: Boolean
    get() = this == Event.Kind.NotChecked || this == Event.Kind.ClosedNextOne || this == Event.Kind.ClosedAfterAll

private val Event.Kind.message: Int?
    get() = when (this) {
        Event.Kind.PositionSet -> R.string.message_position_set
        Event.Kind.Rerouted -> R.string.message_rerouted
        Event.Kind.ClosedNextOne -> R.string.message_closed_next
        Event.Kind.ClosedAfterAll -> R.string.message_closed_after_all
        Event.Kind.NotChecked -> R.string.message_not_checked
        Event.Kind.UnknownPlace -> R.string.message_unknown_place
        Event.Kind.StepsDenied -> R.string.message_steps_denied
        Event.Kind.Away -> R.string.message_away
        Event.Kind.NotHere -> R.string.position_away
        Event.Kind.Located -> R.string.message_located
        Event.Kind.WifiDenied -> R.string.message_wifi_denied
        Event.Kind.WifiOff -> R.string.message_wifi_off
        Event.Kind.WifiNone -> R.string.message_wifi_none
        Event.Kind.WifiBusy -> R.string.message_wifi_busy
        Event.Kind.WifiThrottled -> R.string.message_wifi_throttled
        Event.Kind.WifiUnknown -> R.string.message_wifi_unknown
        Event.Kind.WifiFailed -> R.string.message_wifi_failed
        Event.Kind.Aligned, Event.Kind.Arrived -> null
    }

private const val MESSAGE_MILLIS = 4_000L

/** Long enough to read it and then tap on it. */
private const val BUTTON_MILLIS = 8_000L
private const val FORGOTTEN_MILLIS = 300_000L
