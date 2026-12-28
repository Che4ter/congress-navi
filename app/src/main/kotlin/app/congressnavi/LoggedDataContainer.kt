package app.congressnavi

import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.Located
import app.congressnavi.core.data.LocationRepository
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.positioning.SignalLog

/** Writes what c3nav answers to the [log]. */
internal class LoggedDataContainer(private val data: DataContainer, private val log: SignalLog) : DataContainer by data {
    override val location: LocationRepository = object : LocationRepository by data.location {
        override suspend fun locate(accessPoints: List<AccessPoint>): Located = data.location.locate(accessPoints).also { answer ->
            val here = (answer as? Located.Here)?.position
            log.write(
                "c3nav",
                // The names of the classes are gone in a release.
                "answer" to when (answer) {
                    is Located.Here -> "here"
                    Located.Unknown -> "unknown"
                    is Located.Failed -> "failed"
                },
                "reason" to (answer as? Located.Failed)?.reason,
                "x" to here?.point?.x,
                "y" to here?.point?.y,
                "level" to here?.point?.level?.name,
                "accuracy" to here?.accuracy,
            )
        }
    }
}
