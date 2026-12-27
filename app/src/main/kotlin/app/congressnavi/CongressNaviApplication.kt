package app.congressnavi

import android.app.Application
import app.congressnavi.core.data.createDataContainer
import app.congressnavi.core.positioning.AndroidMotionSensors
import app.congressnavi.core.positioning.AndroidVenue
import app.congressnavi.core.positioning.AndroidWifi
import app.congressnavi.core.positioning.SensorPositioning
import app.congressnavi.core.update.AppUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okio.FileSystem
import okio.Path.Companion.toOkioPath

class CongressNaviApplication : Application(), AppContainerOwner {
    /** For work that no screen owns. It ends with the process. */
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val container: AppContainer by lazy {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        AppContainer(
            data = createDataContainer(FileSystem.SYSTEM, filesDir.toOkioPath(), applicationScope, version),
            positioning = SensorPositioning(AndroidMotionSensors(this)),
            venue = AndroidVenue(this),
            wifi = AndroidWifi(this),
            updates = AppUpdates(this, applicationScope),
            version = version,
        )
    }
}
