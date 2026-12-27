package app.congressnavi.core.positioning

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Notices when the visitor is not at the congress at all. It is far too vague to guide anybody. */
public interface Venue {
    /** True only if the phone is surely somewhere else. False also if nobody knows or if the app may not ask. */
    public suspend fun isAway(): Boolean
}

/** Whether somebody at this place is outside of the venue, even if the place is wrong by [accuracy] metres. */
internal fun isAway(latitude: Double, longitude: Double, accuracy: Double): Boolean =
    metresToVenue(latitude, longitude) - accuracy > VENUE_RADIUS

private fun metresToVenue(latitude: Double, longitude: Double): Double {
    val north = sin(radians(latitude - VENUE_LATITUDE) / 2).pow(2)
    val east = sin(radians(longitude - VENUE_LONGITUDE) / 2).pow(2)
    return 2 * EARTH_RADIUS * asin(sqrt(north + cos(radians(latitude)) * cos(radians(VENUE_LATITUDE)) * east))
}

private fun radians(degrees: Double) = degrees * PI / 180

/** The middle of the plan, from the projection of c3nav. */
internal const val VENUE_LATITUDE: Double = 53.5612
internal const val VENUE_LONGITUDE: Double = 9.9771

/** The corners of the plan are 370 metres away. The rest is for the way to the tram. */
private const val VENUE_RADIUS = 600.0
private const val EARTH_RADIUS = 6_371_000.0
