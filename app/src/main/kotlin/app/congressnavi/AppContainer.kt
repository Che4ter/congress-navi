package app.congressnavi

import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.positioning.Positioning
import app.congressnavi.core.positioning.SignalLog
import app.congressnavi.core.positioning.Venue
import app.congressnavi.core.positioning.Wifi
import app.congressnavi.core.update.AppUpdates
import kotlin.time.Clock

/** Wires the app by hand and holds what lives as long as its process. Only the navigation reads it. */
class AppContainer(
    val data: DataContainer,
    val positioning: Positioning,
    val venue: Venue,
    val wifi: Wifi,
    val updates: AppUpdates,
    val signals: SignalLog,
    val version: String,
    val clock: Clock = Clock.System,
)

/** The application, as seen by what the system creates itself, such as activities. */
interface AppContainerOwner {
    val container: AppContainer
}
