package app.congressnavi

import android.app.Application
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSignalLog
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi

/** Stands in for [CongressNaviApplication], so that no test needs sensors or a network. */
class TestApplication : Application(), AppContainerOwner {
    override var container = AppContainer(FakeDataContainer(), FakePositioning(), FakeVenue(), FakeWifi(), FakeAppUpdates(), FakeSignalLog(), "test")
}
