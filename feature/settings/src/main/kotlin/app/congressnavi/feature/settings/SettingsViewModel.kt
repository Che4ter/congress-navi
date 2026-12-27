package app.congressnavi.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.RefreshResult
import app.congressnavi.core.data.Settings
import app.congressnavi.core.model.PlaceCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.time.Instant

/** What the settings show. */
data class SettingsUiState(
    val settings: Settings,
    /** When c3nav last said that the places are up to date. */
    val confirmedAt: Instant? = null,
    val refresh: Refresh = Refresh.Idle,
    /** How many places the phone recognises by itself. */
    val learnedPlaces: Int = 0,
)

/** The state of the button that asks c3nav for new places. */
enum class Refresh { Idle, Running, Failed }

/** Changes take effect at once, there is nothing to save. */
class SettingsViewModel(private val data: DataContainer) : ViewModel() {
    private val refresh = MutableStateFlow(Refresh.Idle)

    /** Null until the settings are read. */
    val uiState: StateFlow<SettingsUiState?> = combine(data.settings.settings, data.places.data, refresh, data.fingerprints.count) { settings, places, refresh, learned ->
        SettingsUiState(settings, places.confirmedAt, refresh, learned)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Puts [category] on the button [index] of the start screen. If it is on another one, the two swap. */
    fun setQuickCategory(index: Int, category: PlaceCategory) = update { settings ->
        val quick = settings.quickCategories.toMutableList()
        val before = quick.indexOf(category)
        if (before >= 0) quick[before] = quick[index]
        quick[index] = category
        settings.copy(quickCategories = quick)
    }

    fun setStepFree(on: Boolean) = update { it.copy(stepFree = on) }

    fun setAllNames(on: Boolean) = update { it.copy(allNames = on) }

    fun setZoomButtons(on: Boolean) = update { it.copy(zoomButtons = on) }

    fun setTurnsAlong(on: Boolean) = update { it.copy(turnsAlong = on) }

    fun setOnWheels(on: Boolean) = update { it.copy(onWheels = on) }

    fun setWifiPositioning(on: Boolean) = update { it.copy(wifiPositioning = on) }

    fun setLearnsPlaces(on: Boolean) = update { it.copy(learnsPlaces = on) }

    fun forgetLearnedPlaces() {
        viewModelScope.launch { data.fingerprints.forget() }
    }

    fun setSimpleFont(on: Boolean) = update { it.copy(simpleFont = on) }

    /** Forgets the speed that the app learned. */
    fun resetSpeed() = update { it.copy(walkingSpeed = Settings().walkingSpeed) }

    fun forgetRecent() = update { it.copy(recent = emptyList()) }

    fun refresh() {
        if (refresh.value == Refresh.Running) return
        refresh.value = Refresh.Running
        viewModelScope.launch {
            refresh.value = if (data.places.refresh(force = true) == RefreshResult.Failed) Refresh.Failed else Refresh.Idle
        }
    }

    private fun update(change: (Settings) -> Settings) {
        viewModelScope.launch { data.settings.update(change) }
    }
}
