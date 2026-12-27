package app.congressnavi.feature.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import app.congressnavi.core.designsystem.CheckRow
import app.congressnavi.core.designsystem.FrameDivider
import app.congressnavi.core.designsystem.FramedButton
import app.congressnavi.core.update.UpdateSearch
import app.congressnavi.core.update.UpdateState
import app.congressnavi.core.update.UpdateStep

/** A new version on the start screen, or nothing. Elsewhere the app stays quiet about it, above all on the way. */
@Composable
fun UpdateBanner(viewModel: UpdateViewModel, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updates = (uiState as? UpdateUiState.Content)?.updates ?: return
    SystemScreens(viewModel, updates.step)
    UpdateBanner(updates, actionsOf(viewModel, updates.step), viewModel::hide, modifier)
}

@Composable
internal fun UpdateBanner(updates: UpdateState, actions: UpdateActions, onHide: () -> Unit, modifier: Modifier = Modifier) {
    val offer = updates.offer?.takeIf { !it.isHidden || updates.step != UpdateStep.Idle } ?: return
    Column(modifier) {
        UpdateNotice(offer, updates.step, actions, Modifier.padding(14.dp), onHide, isShort = true)
        FrameDivider()
    }
}

/** The section of the settings about updates. */
@Composable
fun UpdateSettings(viewModel: UpdateViewModel, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updates = (uiState as? UpdateUiState.Content)?.updates ?: return
    SystemScreens(viewModel, updates.step)
    UpdateSettings(updates, viewModel::setEnabled, viewModel::checkNow, actionsOf(viewModel, updates.step), modifier)
}

@Composable
internal fun UpdateSettings(
    updates: UpdateState,
    onSetEnabled: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    actions: UpdateActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.update_title),
            Modifier.padding(top = 18.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        CheckRow(stringResource(R.string.update_search), updates.enabled, onSetEnabled)
        Text(
            stringResource(R.string.update_search_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        updates.offer?.let { UpdateNotice(it, updates.step, actions) }
        if (updates.enabled) Search(updates, onCheckNow)
    }
}

@Composable
private fun Search(updates: UpdateState, onCheckNow: () -> Unit) {
    val result = when (updates.search) {
        UpdateSearch.Idle -> null
        UpdateSearch.Running -> R.string.update_searching
        UpdateSearch.UpToDate -> R.string.update_up_to_date
        UpdateSearch.Failed -> R.string.update_search_failed
    }
    if (result != null) {
        Text(
            stringResource(result),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    FramedButton(stringResource(R.string.update_search_now), onCheckNow)
}

/** Opens the question of Android once, where the visitor sees what it is about, and goes on after a visit to the settings. */
@Composable
private fun SystemScreens(viewModel: UpdateViewModel, step: UpdateStep) {
    LifecycleResumeEffect(viewModel) {
        viewModel.onReturnToApp()
        onPauseOrDispose {}
    }
    if (step !is UpdateStep.Confirm || step.isOpened) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(step.intent) {
        // From the background Android would not show it.
        lifecycle.withResumed { viewModel.onSystemScreenOpened(context.open(step.intent)) }
    }
}

@Composable
private fun actionsOf(viewModel: UpdateViewModel, step: UpdateStep): UpdateActions {
    val context = LocalContext.current
    return UpdateActions(
        onUpdate = viewModel::update,
        onInstall = viewModel::install,
        onCancel = viewModel::cancel,
        onOpenPermission = {
            // The name of the package leads to the page of this app instead of the list of all.
            val page = Uri.fromParts("package", context.packageName, null)
            viewModel.onSystemScreenOpened(context.open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, page)))
        },
        onOpenConfirmation = {
            if (step is UpdateStep.Confirm) viewModel.onSystemScreenOpened(context.open(step.intent))
        },
    )
}

private fun Context.open(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}
