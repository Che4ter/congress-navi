package app.congressnavi.core.model

/** An access point of the congress that the phone hears right now. */
public data class AccessPoint(
    /** The hardware address in small letters. */
    val bssid: String,
    /** The name of the network. */
    val ssid: String,
    /** The signal strength in dBm, always below zero. */
    val rssi: Int,
    /** In megahertz. */
    val frequency: Int,
    /** Whether it says that phones can measure how far away it is. */
    val offersRanging: Boolean = false,
    /** What the technicians call it, if it tells. */
    val name: String? = null,
    /** The measured distance in metres. */
    val distance: Double? = null,
    /** How much the measured distances differ, in metres. */
    val distanceSpread: Double? = null,
)
