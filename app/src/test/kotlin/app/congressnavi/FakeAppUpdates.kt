package app.congressnavi

import app.congressnavi.core.update.AppUpdates
import app.congressnavi.core.update.Offer
import app.congressnavi.core.update.UpdateState
import kotlinx.coroutines.flow.MutableStateFlow

/** Has at most an [offer] and does nothing about it. */
internal class FakeAppUpdates(offer: Offer? = null) : AppUpdates {
    var checks = 0
        private set

    override val downloadPage = "https://example.org/releases"
    override val state = MutableStateFlow(UpdateState(enabled = true, offer))

    override fun checkIfDue() {
        checks++
    }

    override fun checkNow() = Unit

    override fun setEnabled(enabled: Boolean) = Unit

    override fun hideOffer() = Unit

    override fun update(allowMetered: Boolean) = Unit

    override fun install() = Unit

    override fun cancel() = Unit

    override fun onReturnToApp() = Unit

    override fun onSystemScreenOpened(opened: Boolean) = Unit
}
