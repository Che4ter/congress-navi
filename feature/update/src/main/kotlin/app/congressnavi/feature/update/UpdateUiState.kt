package app.congressnavi.feature.update

import app.congressnavi.core.update.UpdateState

internal sealed interface UpdateUiState {
    data object Loading : UpdateUiState

    data class Content(val updates: UpdateState) : UpdateUiState
}
