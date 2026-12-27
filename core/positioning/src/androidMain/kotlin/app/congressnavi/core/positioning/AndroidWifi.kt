package app.congressnavi.core.positioning

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.MacAddress
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.rtt.RangingRequest
import android.net.wifi.rtt.RangingResult
import android.net.wifi.rtt.RangingResultCallback
import android.net.wifi.rtt.ResponderConfig
import android.net.wifi.rtt.WifiRttManager
import android.os.SystemClock
import app.congressnavi.core.model.AccessPoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds

/** Scans with the Wi-Fi of the phone and measures the distance to access points if both sides can. Keeps nothing. */
public class AndroidWifi(private val context: Context) : Wifi {
    private val wifi: WifiManager? = context.getSystemService(WifiManager::class.java)
    private val location = context.getSystemService(LocationManager::class.java)
    private val ranging: WifiRttManager? = context.getSystemService(WifiRttManager::class.java)

    override val isLimited: Boolean get() = wifi?.isScanThrottleEnabled != false

    override suspend fun scan(suggested: Set<String>): WifiScan {
        if (!isAllowed(Manifest.permission.ACCESS_FINE_LOCATION)) return WifiScan.NotAllowed
        val wifi = wifi?.takeIf { it.canScan } ?: return WifiScan.TurnedOff
        if (!location.isLocationEnabled) return WifiScan.TurnedOff
        val isNew = wifi.listen()
        val heard = wifi.recentResults()
        if (!isNew && heard.isEmpty()) return WifiScan.Busy
        val ofCongress = heard.filter { it.network in CONGRESS_NETWORKS && it.level < 0 }
        val measured = measure(ofCongress, suggested)
        return WifiScan.Heard(ofCongress.map { it.toAccessPoint(measured[it.address]) })
    }

    private fun isAllowed(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Android can also listen while Wi-Fi is off, if the visitor allows it in the settings. */
    @Suppress("DEPRECATION")
    private val WifiManager.canScan: Boolean get() = isWifiEnabled || isScanAlwaysAvailable

    /** True if there are new results. Android says no after four scans in two minutes. */
    private suspend fun WifiManager.listen(): Boolean {
        val arrived = CompletableDeferred<Unit>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                arrived.complete(Unit)
            }
        }
        context.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), Context.RECEIVER_NOT_EXPORTED)
        return try {
            // Deprecated since Android 9, but nothing replaces it and the official app of c3nav uses it too.
            @Suppress("DEPRECATION")
            startScan() && withTimeoutOrNull(PATIENCE) { arrived.await() } != null
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    @SuppressLint("MissingPermission") // Checked in scan.
    private fun WifiManager.recentResults(): List<ScanResult> {
        val oldest = SystemClock.elapsedRealtime() - RECENT_MILLIS
        return scanResults.filter { it.timestamp / 1000 >= oldest }
    }

    /** The distances by hardware address. Empty if the phone or the access points cannot measure any. */
    private suspend fun measure(heard: List<ScanResult>, suggested: Set<String>): Map<String, RangingResult> {
        val manager = ranging?.takeIf { it.isAvailable } ?: return emptyMap()
        if (!isAllowed(Manifest.permission.NEARBY_WIFI_DEVICES)) return emptyMap()
        val loudest = heard.filter { it.is80211mcResponder || it.address in suggested }.sortedByDescending { it.level }.take(MOST_MEASURED)
        return loudest.chunked(RangingRequest.getMaxPeers()).flatMap { manager.measure(it) }
            // Anything else is an echo or a mistake.
            .filter { it.status == RangingResult.STATUS_SUCCESS && it.distanceMm in 1..FARTHEST_MM }
            .associateBy { it.macAddress.toString() }
    }

    @SuppressLint("MissingPermission") // Checked in measure and scan.
    private suspend fun WifiRttManager.measure(some: List<ScanResult>): List<RangingResult> = withTimeoutOrNull(PATIENCE) {
        suspendCancellableCoroutine { continuation ->
            val request = RangingRequest.Builder().addResponders(some.map { it.toResponder() }).build()
            startRanging(
                request,
                context.mainExecutor,
                object : RangingResultCallback() {
                    override fun onRangingFailure(code: Int) = continuation.resume(emptyList())

                    override fun onRangingResults(results: List<RangingResult>) = continuation.resume(results)
                },
            )
        }
    }.orEmpty()

    /** c3nav also knows access points that can measure but do not say so. */
    private fun ScanResult.toResponder(): ResponderConfig = if (is80211mcResponder) {
        ResponderConfig.fromScanResult(this)
    } else {
        ResponderConfig.Builder()
            .setMacAddress(MacAddress.fromString(address))
            .setResponderType(ResponderConfig.RESPONDER_AP)
            .set80211mcSupported(true)
            .setFrequencyMhz(frequency)
            .setPreamble(ScanResult.PREAMBLE_VHT)
            .build()
    }

    private fun ScanResult.toAccessPoint(measured: RangingResult?) = AccessPoint(
        bssid = address,
        ssid = network,
        rssi = level,
        frequency = frequency,
        offersRanging = is80211mcResponder,
        name = informationElements.orEmpty().filter { it.id == VENDOR }.firstNotNullOfOrNull { element ->
            arubaName(ByteArray(element.bytes.remaining()).also { element.bytes.get(it) })
        },
        distance = measured?.let { it.distanceMm / 1000.0 },
        distanceSpread = measured?.let { it.distanceStdDevMm / 1000.0 },
    )

    private val ScanResult.address: String get() = BSSID.lowercase()
    private val ScanResult.network: String get() = wifiSsid?.bytes?.decodeToString().orEmpty()

    private companion object {
        val PATIENCE = 6.seconds

        /** Somebody who walks is 20 metres away after this time. */
        const val RECENT_MILLIS = 15_000L

        /** The official app of c3nav measures this many too. */
        const val MOST_MEASURED = 10
        const val FARTHEST_MM = 99_999

        /** The information element in which makers send what they like. */
        const val VENDOR = 221
    }
}
