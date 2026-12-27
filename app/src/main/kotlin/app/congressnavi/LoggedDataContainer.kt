package app.congressnavi

import app.congressnavi.core.data.DataContainer
import app.congressnavi.core.data.FingerprintRepository
import app.congressnavi.core.data.Located
import app.congressnavi.core.data.LocationRepository
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Fingerprint
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.learn
import app.congressnavi.core.model.recognise
import app.congressnavi.core.model.signals
import app.congressnavi.core.positioning.SignalLog

/**
 * Writes what c3nav answers and what the phone recognises itself to the [log]. While the log is on, the app also learns
 * places without the visitor, only to write down how far off that would be. Nobody uses it, and it ends with the app.
 */
internal class LoggedDataContainer(private val data: DataContainer, private val log: SignalLog) : DataContainer by data {
    private var selfTaught = emptyList<Fingerprint>()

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
            if (!log.state.value.isOn) selfTaught = emptyList()
            selfTaught.recognise(accessPoints.signals())?.let { guess ->
                val away = here?.takeIf { it.point.level == guess.point.level }?.point?.planDistanceTo(guess.point)
                log.write("trial", *guess.values(), "away" to away, "known" to selfTaught.size)
            }
        }
    }

    override val fingerprints: FingerprintRepository = object : FingerprintRepository by data.fingerprints {
        override suspend fun learn(position: Position, accessPoints: List<AccessPoint>) {
            log.write("learn", *position.values())
            data.fingerprints.learn(position, accessPoints)
        }

        override suspend fun confirm(position: Position, accessPoints: List<AccessPoint>) {
            if (!log.state.value.isOn) return
            log.write("confirm", *position.values())
            selfTaught = selfTaught.learn(Fingerprint(position, accessPoints.signals()))
        }

        override suspend fun recognise(accessPoints: List<AccessPoint>): Position? =
            data.fingerprints.recognise(accessPoints).also { log.write("recognise", *it.values()) }
    }

    private fun Position?.values() =
        arrayOf<Pair<String, Any?>>("x" to this?.point?.x, "y" to this?.point?.y, "level" to this?.point?.level?.name, "accuracy" to this?.accuracy)
}
