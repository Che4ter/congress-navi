package app.congressnavi.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS
import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.congressnavi.core.designsystem.CategoryTile
import app.congressnavi.core.designsystem.CheckRow
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FrameDivider
import app.congressnavi.core.designsystem.FramedButton
import app.congressnavi.core.designsystem.PlainIconButton
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.framed
import app.congressnavi.core.designsystem.isMotionReduced
import app.congressnavi.core.designsystem.label
import app.congressnavi.core.designsystem.style
import app.congressnavi.core.model.PlaceCategory
import java.text.DateFormat

/**
 * Everything that can be changed, on one page. [updates] is the section about new versions of the app and [signals] the
 * one about the log for the positioning, see [SignalSettings].
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    appVersion: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    updates: @Composable () -> Unit = {},
    signals: @Composable () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val steps = rememberPermission(Manifest.permission.ACTIVITY_RECOGNITION)
    val location = rememberPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
    // Android wants to be asked for both together.
    val precise = rememberPermission(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlainIconButton(CongressIcons.ArrowBack, stringResource(DesignR.string.common_back), onBack)
            Text(stringResource(DesignR.string.common_settings), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        }
        FrameDivider()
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
            CheckRow(stringResource(R.string.settings_step_free), content.settings.stepFree, viewModel::setStepFree)
            CheckRow(stringResource(DesignR.string.common_show_names), content.settings.allNames, viewModel::setAllNames)
            CheckRow(stringResource(R.string.settings_turns_along), content.settings.turnsAlong ?: !context.isMotionReduced, viewModel::setTurnsAlong)
            Hint(stringResource(R.string.settings_speed, content.settings.walkingSpeed * 3.6))
            FramedButton(stringResource(R.string.settings_speed_reset), viewModel::resetSpeed)
            FramedButton(stringResource(R.string.settings_forget_recent), viewModel::forgetRecent)

            Section(R.string.settings_easier)
            CheckRow(stringResource(R.string.settings_on_wheels), content.settings.onWheels, viewModel::setOnWheels)
            Hint(stringResource(R.string.settings_on_wheels_hint, stringResource(DesignR.string.common_next)))
            CheckRow(stringResource(R.string.settings_zoom_buttons), content.settings.zoomButtons, viewModel::setZoomButtons)
            CheckRow(stringResource(R.string.settings_simple_font), content.settings.simpleFont, viewModel::setSimpleFont)

            Section(R.string.settings_position)
            Hint(stringResource(R.string.settings_position_explain, stringResource(DesignR.string.common_wrong_position)))
            if (!steps.isGranted) {
                Hint(stringResource(R.string.settings_steps_denied, stringResource(DesignR.string.common_next)))
                FramedButton(stringResource(R.string.settings_steps_allow), steps.ask)
            }
            val byWifi = content.settings.wifiPositioning == true
            CheckRow(stringResource(R.string.settings_wifi), byWifi, viewModel::setWifiPositioning)
            Hint(stringResource(R.string.settings_wifi_explain))
            if (byWifi && !precise.isGranted) FramedButton(stringResource(R.string.settings_wifi_allow), precise.ask)
            if (byWifi) CheckRow(stringResource(R.string.settings_learn), content.settings.learnsPlaces, viewModel::setLearnsPlaces)
            if (byWifi) Hint(stringResource(R.string.settings_learn_explain, stringResource(DesignR.string.common_wrong_position)))
            // Also without the experiment, because it says where somebody was.
            if (content.learnedPlaces > 0) {
                Hint(stringResource(R.string.settings_learn_count, content.learnedPlaces))
                FramedButton(stringResource(R.string.settings_learn_forget), viewModel::forgetLearnedPlaces)
            }
            Hint(stringResource(if (location.isGranted) R.string.settings_venue_allowed else R.string.settings_venue_explain))
            if (!location.isGranted) FramedButton(stringResource(R.string.settings_venue_allow), location.ask)
            Hint(stringResource(R.string.settings_position_shared))

            signals()

            Section(R.string.settings_links)
            Hint(stringResource(R.string.settings_links_explain))
            for ((i, step) in listOf(R.string.settings_links_step1, R.string.settings_links_step2, R.string.settings_links_step3).withIndex()) {
                Step(i + 1, stringResource(step))
            }
            Hint(stringResource(R.string.settings_links_other_app))
            FramedButton(stringResource(R.string.settings_links_open), { context.openAppSettings(ACTION_APP_OPEN_BY_DEFAULT_SETTINGS) })

            Section(R.string.settings_data)
            Hint(
                when (content.refresh) {
                    Refresh.Running -> stringResource(R.string.settings_data_running)
                    Refresh.Failed -> stringResource(R.string.settings_data_failed)
                    Refresh.Idle -> content.confirmedAt?.let {
                        // Only the time today, else the date.
                        @Suppress("NoClockSystemOutsideContainer") // reason: only decides between time and date in a text
                        val time = DateUtils.formatSameDayTime(it.toEpochMilliseconds(), System.currentTimeMillis(), DateFormat.MEDIUM, DateFormat.SHORT)
                        stringResource(R.string.settings_data_confirmed, time)
                    } ?: stringResource(R.string.settings_data_unknown)
                },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            FramedButton(stringResource(R.string.settings_data_refresh), viewModel::refresh)

            updates()

            Section(R.string.settings_about)
            Hint(stringResource(R.string.settings_about_text, appVersion))
            Hint(stringResource(if (byWifi) R.string.settings_privacy_wifi else R.string.settings_privacy, stringResource(DesignR.string.common_go)))
            Hint(stringResource(R.string.settings_licences))
        }
    }
}

private class Permission(val isGranted: Boolean, val ask: () -> Unit)

@Composable
private fun rememberPermission(name: String, vararg others: String): Permission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun isAllowed() = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
    var isGranted by remember { mutableStateOf(isAllowed()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        isGranted = isAllowed()
        // Android does not ask a third time, so only its settings help then.
        if (!isGranted && activity?.shouldShowRequestPermissionRationale(name) == false) context.openAppSettings(ACTION_APPLICATION_DETAILS_SETTINGS)
    }
    // The visitor may come back from the settings of Android.
    LifecycleResumeEffect(Unit) {
        isGranted = isAllowed()
        onPauseOrDispose {}
    }
    return Permission(isGranted) { request.launch(arrayOf(name, *others)) }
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
            CategoryTile(
                category,
                Modifier
                    .weight(1f)
                    .border(3.dp, if (index == picked) colors.line else MaterialTheme.colorScheme.background)
                    .padding(6.dp)
                    .framed(category.style.color, colors.onMe)
                    .selectable(selected = index == picked, role = Role.RadioButton) { picked = index },
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (category in PlaceCategory.entries - quick.toSet()) {
            FramedButton(category.label(), { onSet(picked, category) }, icon = category.style.icon)
        }
    }
}

@Composable
internal fun Section(title: Int) {
    Text(
        stringResource(title),
        Modifier.padding(top = 18.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
    )
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** One line of an instruction. */
@Composable
private fun Step(number: Int, text: String) {
    // One sentence for a screen reader, not a number and a text.
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$number.", style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium)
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
