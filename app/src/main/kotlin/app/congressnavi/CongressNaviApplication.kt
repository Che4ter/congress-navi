package app.congressnavi

import android.app.Application
import app.congressnavi.core.data.createDataContainer
import app.congressnavi.core.positioning.AndroidMotionSensors
import app.congressnavi.core.positioning.AndroidVenue
import app.congressnavi.core.positioning.AndroidWifi
import app.congressnavi.core.positioning.FileSignalLog
import app.congressnavi.core.positioning.LoggedMotionSensors
import app.congressnavi.core.positioning.LoggedPositioning
import app.congressnavi.core.positioning.LoggedWifi
import app.congressnavi.core.positioning.SensorPositioning
import app.congressnavi.core.update.AppUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.plus
import okio.FileSystem
import okio.Path.Companion.toOkioPath

class CongressNaviApplication : Application(), AppContainerOwner {
    /** For work that no screen owns. It ends with the process. */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val container: AppContainer by lazy {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        // Android never backs up the cache, and the log must not leave the phone by itself.
        val signals = FileSignalLog(cacheDir.resolve(SIGNALS), version, applicationScope, Dispatchers.IO.limitedParallelism(1))
        AppContainer(
            data = LoggedDataContainer(createDataContainer(FileSystem.SYSTEM, filesDir.toOkioPath(), applicationScope, version), signals),
            positioning = LoggedPositioning(
                SensorPositioning(LoggedMotionSensors(AndroidMotionSensors(this), signals)),
                signals,
                applicationScope + Dispatchers.Main,
            ),
            venue = AndroidVenue(this),
            wifi = LoggedWifi(AndroidWifi(this), signals),
            updates = AppUpdates(this, applicationScope),
            signals = signals,
            version = version,
        )
    }

    private companion object {
        /** Also in signal_paths.xml. */
        const val SIGNALS = "signals"
    }
}
