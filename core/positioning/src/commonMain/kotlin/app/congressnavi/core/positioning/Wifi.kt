package app.congressnavi.core.positioning

import app.congressnavi.core.model.AccessPoint
import kotlin.time.Duration

/** Hears the access points of the congress. Private networks around never get out of here. */
public interface Wifi {
    /** Android allows only four scans in two minutes, unless somebody turned that off in the developer options. */
    public val isLimited: Boolean

    /**
     * Listens once for a few seconds. c3nav [suggested] access points, by hardware address, that can measure distances
     * without saying so.
     */
    public suspend fun scan(suggested: Set<String> = emptySet()): WifiScan

    /** What Android heard by itself a moment ago, without waiting for anything. Null if there is nothing of the congress. */
    public fun recent(): WifiScan.Heard?

    /**
     * Measures the distance to the access points that answered in the last scan. Android does not limit that while the
     * app is open. Returns only those that answer again, and nothing if they are too few to say where the visitor is.
     */
    public suspend fun measure(): List<AccessPoint>
}

/** c3nav needs the distance to this many access points. */
internal const val FEWEST_MEASURED = 3

/** What came out of a [Wifi.scan]. */
public sealed interface WifiScan {
    /**
     * Only access points of the congress. Empty if there are none around. The oldest was heard [age] ago, and [ranging]
     * is how long it took to measure the distances.
     */
    public data class Heard(val accessPoints: List<AccessPoint>, val age: Duration = Duration.ZERO, val ranging: Duration = Duration.ZERO) : WifiScan

    /** The app may not know the precise location. Android then hides all access points. */
    public data object NotAllowed : WifiScan

    /** Location or Wi-Fi is turned off in Android. */
    public data object TurnedOff : WifiScan

    /** Android allows only four scans in two minutes. */
    public data object Busy : WifiScan
}

/** The networks of the congress, see https://events.ccc.de/congress/2026/infos/network/ */
internal val CONGRESS_NETWORKS: Set<String> = setOf("40C3", "40C3-open", "40C3-legacy")

/** The name of an access point in the vendor part of its beacon. Aruba sends it, and c3nav knows some by that name only. */
internal fun arubaName(vendorData: ByteArray): String? {
    if (vendorData.size <= ARUBA_NAME.size + 1 || ARUBA_NAME.indices.any { vendorData[it] != ARUBA_NAME[it] }) return null
    return vendorData.decodeToString(startIndex = ARUBA_NAME.size + 1).ifBlank { null }
}

/** The maker, the type and what follows. After one more byte comes the name. */
private val ARUBA_NAME = byteArrayOf(0x00, 0x0b, 0x86.toByte(), 0x01, 0x03)
