package app.congressnavi.feature.update

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.FramedButton
import app.congressnavi.core.update.Offer
import app.congressnavi.core.update.UpdateFailure
import app.congressnavi.core.update.UpdateStep

private const val SHORT_NOTES_LINES = 2
private val MOST_NOTES_HEIGHT = 220.dp

/** What the visitor can do about a new version. */
internal class UpdateActions(
    val onUpdate: (allowMetered: Boolean) -> Unit,
    val onInstall: () -> Unit,
    val onCancel: () -> Unit,
    val onOpenPermission: () -> Unit,
    val onOpenConfirmation: () -> Unit,
)

/** A new version and how far its installation is. With [onHide] the visitor can put it off. [isShort] cuts the notes. */
@Composable
internal fun UpdateNotice(
    offer: Offer,
    step: UpdateStep,
    actions: UpdateActions,
    modifier: Modifier = Modifier,
    onHide: (() -> Unit)? = null,
    isShort: Boolean = false,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Texts(offer, step, isShort)
        Buttons(step, actions, onHide)
    }
}

@Composable
private fun Texts(offer: Offer, step: UpdateStep, isShort: Boolean) {
    Text(
        text = stringResource(R.string.update_available, offer.versionName),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
    )
    if (step == UpdateStep.Idle) {
        if (isShort) ShortNotes(offer) else Notes(offer)
    } else {
        Text(
            text = textOf(step, offer),
            // Each percent read aloud would leave no room for anything else.
            modifier = if (step is UpdateStep.Downloading) {
                Modifier
            } else {
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            },
            color = if (step is UpdateStep.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Progress(step, offer.size)
}

/** The notes are always in English, which a screen reader has to know. */
@Composable
private fun Notes(offer: Offer, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, onLayout: (TextLayoutResult) -> Unit = {}) {
    if (offer.notes.isEmpty()) return
    Text(
        text = AnnotatedString(offer.notes, SpanStyle(localeList = LocaleList("en"))),
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
        onTextLayout = onLayout,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** The first lines, and all of them after a tap. They scroll, so that the buttons below stay on the screen. */
@Composable
private fun ShortNotes(offer: Offer) {
    var isOpen by rememberSaveable(offer.versionName) { mutableStateOf(false) }
    var isCut by remember(offer) { mutableStateOf(false) }
    if (!isOpen && !isCut) return Notes(offer, maxLines = SHORT_NOTES_LINES) { isCut = it.hasVisualOverflow }
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { isOpen = !isOpen }) {
        if (isOpen) {
            Notes(offer, Modifier.heightIn(max = MOST_NOTES_HEIGHT).verticalScroll(rememberScrollState()))
        } else {
            Notes(offer, maxLines = SHORT_NOTES_LINES)
        }
        Text(
            text = stringResource(if (isOpen) R.string.update_notes_less else R.string.update_notes_more),
            modifier = Modifier.padding(vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = TextDecoration.Underline,
        )
    }
}

@Composable
private fun Progress(step: UpdateStep, size: Long) {
    val modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
    // Visible on each surface that the notice stands on.
    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    when (step) {
        is UpdateStep.Downloading ->
            LinearProgressIndicator({ step.received.toFloat() / size }, modifier, trackColor = trackColor)
        UpdateStep.Verifying, UpdateStep.Installing -> LinearProgressIndicator(modifier, trackColor = trackColor)
        else -> Unit
    }
}

@Composable
private fun Buttons(step: UpdateStep, actions: UpdateActions, onHide: (() -> Unit)?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (step) {
            UpdateStep.Idle -> {
                Choice(R.string.update_start) { actions.onUpdate(false) }
                if (onHide != null) Choice(R.string.update_later, onHide)
            }
            UpdateStep.NeedsPermission -> {
                Choice(R.string.update_open_settings, actions.onOpenPermission)
                Choice(R.string.update_cancel, actions.onCancel)
            }
            UpdateStep.NeedsMeteredConsent -> {
                Choice(R.string.update_load_anyway) { actions.onUpdate(true) }
                Choice(R.string.update_cancel, actions.onCancel)
            }
            UpdateStep.Ready -> {
                Choice(R.string.update_install, actions.onInstall)
                Choice(R.string.update_cancel, actions.onCancel)
            }
            is UpdateStep.Downloading -> Choice(R.string.update_cancel, actions.onCancel)
            is UpdateStep.Confirm -> {
                Choice(R.string.update_continue, actions.onOpenConfirmation)
                Choice(R.string.update_cancel, actions.onCancel)
            }
            is UpdateStep.Failed -> {
                Choice(R.string.update_retry) { actions.onUpdate(false) }
                Choice(R.string.update_close, actions.onCancel)
            }
            // Too short to stop, or no longer possible.
            UpdateStep.Verifying, UpdateStep.Installing -> Unit
        }
    }
}

@Composable
private fun Choice(@StringRes text: Int, onClick: () -> Unit) = FramedButton(stringResource(text), onClick)

@Composable
private fun textOf(step: UpdateStep, offer: Offer): String = when (step) {
    UpdateStep.Idle -> ""
    UpdateStep.NeedsPermission -> stringResource(R.string.update_needs_permission)
    UpdateStep.NeedsMeteredConsent -> stringResource(R.string.update_metered, sizeText(offer.size))
    is UpdateStep.Downloading -> stringResource(R.string.update_downloading, sizeText(step.received), sizeText(offer.size))
    UpdateStep.Verifying -> stringResource(R.string.update_verifying)
    UpdateStep.Ready -> stringResource(R.string.update_ready)
    is UpdateStep.Confirm -> stringResource(R.string.update_confirm)
    UpdateStep.Installing -> stringResource(R.string.update_installing)
    is UpdateStep.Failed -> stringResource(textOf(step.reason))
}

@StringRes
private fun textOf(failure: UpdateFailure): Int = when (failure) {
    UpdateFailure.Offline -> R.string.update_failed_offline
    UpdateFailure.Intercepted -> R.string.update_failed_intercepted
    UpdateFailure.Server -> R.string.update_failed_server
    UpdateFailure.Storage -> R.string.update_failed_storage
    UpdateFailure.Damaged -> R.string.update_failed_damaged
    UpdateFailure.Untrusted -> R.string.update_failed_untrusted
    UpdateFailure.Declined -> R.string.update_failed_declined
    UpdateFailure.Blocked -> R.string.update_failed_blocked
    UpdateFailure.Installation -> R.string.update_failed_installation
}

@Composable
private fun sizeText(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
