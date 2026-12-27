package app.congressnavi.feature.update

import app.congressnavi.core.update.AppUpdates
import app.congressnavi.core.update.Offer
import app.congressnavi.core.update.UpdateState
import app.congressnavi.core.update.UpdateStep
import kotlinx.coroutines.flow.MutableStateFlow

internal val offer = Offer(
    versionName = "0.0.6",
    size = 12_400_000,
    notes = "- The app can find you by Wi-Fi. Tap the location button and agree.\n" +
        "- After that it looks again when you open the app, and every 30 seconds at most while you walk.\n" +
        "- If c3nav does not know the access points around you, the app says so.",
    isHidden = false,
)

/** Shows what the test sets and notes down what it was asked for. */
internal class FakeAppUpdates(state: UpdateState = UpdateState(enabled = true, offer)) : AppUpdates {
    override val downloadPage = "https://example.org/releases"
    override val state = MutableStateFlow(state)
    val calls = mutableListOf<String>()

    fun step(step: UpdateStep) {
        state.value = state.value.copy(step = step)
    }

    override fun checkIfDue() {
        calls += "check"
    }

    override fun checkNow() {
        calls += "check now"
    }

    override fun setEnabled(enabled: Boolean) {
        calls += "enabled $enabled"
    }

    override fun hideOffer() {
        calls += "hide"
    }

    override fun update(allowMetered: Boolean) {
        calls += "update $allowMetered"
    }

    override fun install() {
        calls += "install"
    }

    override fun cancel() {
        calls += "cancel"
    }

    override fun onReturnToApp() {
        calls += "return"
    }

    override fun onSystemScreenOpened(opened: Boolean) {
        calls += "opened $opened"
        val step = state.value.step
        if (opened && step is UpdateStep.Confirm) step(step.copy(isOpened = true))
    }
}
