package app.congressnavi.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS
import android.text.format.DateFormat
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FramedButton
import app.congressnavi.core.designsystem.PlainIconButton
import app.congressnavi.core.designsystem.TouchSize
import app.congressnavi.core.designsystem.framed
import app.congressnavi.core.designsystem.label
import app.congressnavi.core.designsystem.style
import app.congressnavi.core.model.PlaceCategory
import java.util.Date

/** Everything that can be changed, on one page. */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, appVersion: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun mayCountSteps() = context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    var countsSteps by remember { mutableStateOf(mayCountSteps()) }
    val activity = LocalActivity.current
    val askSteps = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        countsSteps = isGranted
        // Android does not ask a third time, so only its settings help then.
        if (!isGranted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACTIVITY_RECOGNITION) == false) {
            context.openAppSettings(ACTION_APPLICATION_DETAILS_SETTINGS)
        }
    }
    // The visitor may come back from the settings of Android.
    LifecycleResumeEffect(Unit) {
        countsSteps = mayCountSteps()
        onPauseOrDispose {}
    }
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlainIconButton(CongressIcons.ArrowBack, stringResource(R.string.back), onBack)
            Text(stringResource(R.string.settings_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 2.dp)
        val content = state ?: return@Column
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .widthIn(max = 640.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuickButtons(content.settings.quickCategories, viewModel::setQuickCategory)

            Section(R.string.settings_ways)
            Toggle(stringResource(R.string.settings_step_free), content.settings.stepFree, viewModel::setStepFree)
            Toggle(stringResource(R.string.settings_all_names), content.settings.allNames, viewModel::setAllNames)
            Toggle(stringResource(R.string.settings_zoom_buttons), content.settings.zoomButtons, viewModel::setZoomButtons)
            Hint(stringResource(R.string.settings_speed, content.settings.walkingSpeed * 3.6))
            FramedButton(stringResource(R.string.settings_speed_reset), viewModel::resetSpeed)
            FramedButton(stringResource(R.string.settings_forget_recent), viewModel::forgetRecent)

            Section(R.string.settings_position)
            Hint(stringResource(R.string.settings_position_explain))
            if (!countsSteps) {
                Hint(stringResource(R.string.settings_steps_denied))
                FramedButton(stringResource(R.string.settings_steps_allow), { askSteps.launch(Manifest.permission.ACTIVITY_RECOGNITION) })
            }

            Section(R.string.settings_links)
            Hint(stringResource(R.string.settings_links_explain))
            FramedButton(stringResource(R.string.settings_links_open), { context.openAppSettings(ACTION_APP_OPEN_BY_DEFAULT_SETTINGS) })

            Section(R.string.settings_data)
            Hint(
                when (content.refresh) {
                    Refresh.Running -> stringResource(R.string.settings_data_running)
                    Refresh.Failed -> stringResource(R.string.settings_data_failed)
                    Refresh.Idle -> content.confirmedAt?.let {
                        val time = DateFormat.getTimeFormat(context).format(Date(it.toEpochMilliseconds()))
                        stringResource(R.string.settings_data_confirmed, time)
                    } ?: stringResource(R.string.settings_data_unknown)
                },
            )
            FramedButton(stringResource(R.string.settings_data_refresh), viewModel::refresh)

            Section(R.string.settings_about)
            Hint(stringResource(R.string.settings_about_text, appVersion))
            Hint(stringResource(R.string.settings_privacy))
            Hint(stringResource(R.string.settings_licences))
        }
    }
}

/** The four buttons as they are on the start screen. A tap picks one, a second tap below gives it a new category. */
@Composable
private fun QuickButtons(quick: List<PlaceCategory>, onSet: (Int, PlaceCategory) -> Unit) {
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val colors = CongressTheme.colors
    Section(R.string.settings_buttons)
    Hint(stringResource(R.string.settings_buttons_explain))
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        quick.forEachIndexed { index, category ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .border(3.dp, if (index == picked) colors.line else MaterialTheme.colorScheme.background)
                    .padding(6.dp)
                    .framed(category.style.color, colors.onMe)
                    .selectable(selected = index == picked, role = Role.RadioButton) { picked = index }
                    .defaultMinSize(minHeight = 76.dp)
                    .padding(horizontal = 2.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Icon(painterResource(category.style.icon), null, Modifier.size(28.dp), tint = colors.onMe)
                Text(category.label(), color = colors.onMe, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (category in PlaceCategory.entries - quick.toSet()) {
            FramedButton(category.label(), { onSet(picked, category) }, icon = category.style.icon)
        }
    }
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        Modifier.padding(top = 18.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Toggle(text: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(isOn, role = Role.Checkbox, onValueChange = onChange).defaultMinSize(minHeight = TouchSize),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(if (isOn) CongressIcons.CheckBox else CongressIcons.CheckBoxBlank), null)
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Not every phone has every page, but all have the one with the details of an app. */
private fun Context.openAppSettings(action: String) {
    val app = Uri.fromParts("package", packageName, null)
    try {
        startActivity(Intent(action, app))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }
}
