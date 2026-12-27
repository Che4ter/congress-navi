package app.congressnavi

import android.app.Application
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakePositioning

/** Stands in for [CongressNaviApplication], so that no test needs sensors or a network. */
class TestApplication : Application(), AppContainerOwner {
    override var container = AppContainer(FakeDataContainer(), FakePositioning(), "test")
}
