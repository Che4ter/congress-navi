package app.congressnavi

import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.FingerprintRepository
import app.congressnavi.core.data.Located
import app.congressnavi.core.data.LocationRepository
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.positioning.SignalLog

/** Writes what c3nav answers and what the phone recognises itself to the [log]. */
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
                    Located.Failed -> "failed"
                },
                "x" to here?.point?.x,
                "y" to here?.point?.y,
                "level" to here?.point?.level?.name,
                "accuracy" to here?.accuracy,
            )
        }
    }

    override val fingerprints: FingerprintRepository = object : FingerprintRepository by data.fingerprints {
        override suspend fun learn(position: Position, accessPoints: List<AccessPoint>) {
            log.write("learn", *position.values())
            data.fingerprints.learn(position, accessPoints)
        }

        override suspend fun recognise(accessPoints: List<AccessPoint>): Position? =
            data.fingerprints.recognise(accessPoints).also { log.write("recognise", *it.values()) }
    }

    private fun Position?.values() =
        arrayOf<Pair<String, Any?>>("x" to this?.point?.x, "y" to this?.point?.y, "level" to this?.point?.level?.name, "accuracy" to this?.accuracy)
}
