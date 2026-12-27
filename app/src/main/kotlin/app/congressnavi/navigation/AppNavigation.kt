package app.congressnavi.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import app.congressnavi.AppContainer
import app.congressnavi.core.positioning.SignalLog
import app.congressnavi.feature.map.MapScreen
import app.congressnavi.feature.map.MapViewModel
import app.congressnavi.feature.settings.SettingsScreen
import app.congressnavi.feature.settings.SettingsViewModel
import app.congressnavi.feature.settings.SignalSettings
import app.congressnavi.feature.update.UpdateBanner
import app.congressnavi.feature.update.UpdateSettings
import app.congressnavi.feature.update.UpdateViewModel
import app.congressnavi.shareSignals
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The map, always at the bottom of the stack. */
@Serializable
internal data object MapKey : NavKey

@Serializable
internal data object SettingsKey : NavKey

/** The map and the settings on top of it. A [link] of another app always goes to the map. */
@Composable
internal fun AppNavigation(container: AppContainer, link: String?, onLinkTaken: () -> Unit) {
    val backStack = rememberNavBackStack(MapKey)
    val openSettings = { if (SettingsKey !in backStack) backStack += SettingsKey }
    LaunchedEffect(link) { if (link != null) backStack.removeAll { it != MapKey } }
    NavDisplay(
        backStack = backStack,
        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        entryProvider = entryProvider {
            entry<MapKey> {
                val viewModel = viewModel {
                    MapViewModel(container.data, container.positioning, container.venue, container.wifi, container.clock, createSavedStateHandle())
                }
                LaunchedEffect(link) {
                    if (link == null) return@LaunchedEffect
                    viewModel.openLink(link)
                    onLinkTaken()
                }
                MapScreen(viewModel, onSettings = openSettings, homeNotice = { UpdateBanner(viewModel { UpdateViewModel(container.updates) }) })
            }
            entry<SettingsKey> {
                SettingsScreen(
                    viewModel = viewModel { SettingsViewModel(container.data) },
                    appVersion = container.version,
                    onBack = { backStack.remove(SettingsKey) },
                    updates = { UpdateSettings(viewModel { UpdateViewModel(container.updates) }) },
                    signals = { Signals(container.signals) },
                )
            }
        },
    )
}

@Composable
private fun Signals(log: SignalLog) {
    val state by log.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    SignalSettings(
        isOn = state.isOn,
        bytes = state.bytes,
        onChange = { if (it) log.start() else log.stop() },
        onShare = { scope.launch { log.finish()?.let(context::shareSignals) } },
        onDelete = log::delete,
    )
}
