package app.congressnavi.core.data

import app.congressnavi.core.data.network.C3navClient
import app.congressnavi.core.data.network.C3navException
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position

/** Lets c3nav work out where the visitor is. Only c3nav knows where the access points hang. */
public interface LocationRepository {
    /** Hardware addresses of access points to which c3nav would like to know the distance. */
    public val suggested: Set<String>

    /** Sends the [accessPoints] to c3nav, which then knows about where the visitor is. */
    public suspend fun locate(accessPoints: List<AccessPoint>): Located
}

/** The answer of c3nav. */
public sealed interface Located {
    public data class Here(val position: Position) : Located

    /** c3nav does not know these access points. */
    public data object Unknown : Located

    /** Nobody could be asked, or c3nav needs a pause. The [reason] is only for the log. */
    public data class Failed(val reason: String) : Located
}

internal class C3navLocationRepository(private val client: C3navClient, private val levels: () -> Map<Int, Level>) : LocationRepository {
    override var suggested: Set<String> = emptySet()
        private set

    override suspend fun locate(accessPoints: List<AccessPoint>): Located {
        val answer = try {
            client.locate(accessPoints)
        } catch (e: C3navException) {
            return Located.Failed(e.reason)
        }
        suggested = answer.suggested.mapTo(mutableSetOf()) { it.bssid.lowercase() }
        val location = answer.location ?: return Located.Unknown
        val level = levels()[location.level] ?: return Located.Unknown
        val (x, y) = location.geometry.coordinates
        return Located.Here(Position(MapPoint(x, y, level), maxOf(answer.precision ?: BY_LOUDNESS, BEST)))
    }

    private companion object {
        /** In metres. Without distances c3nav only takes the middle of the loudest access points. */
        const val BY_LOUDNESS = 15.0

        /** Nobody stands still enough for less. */
        const val BEST = 3.0
    }
}
