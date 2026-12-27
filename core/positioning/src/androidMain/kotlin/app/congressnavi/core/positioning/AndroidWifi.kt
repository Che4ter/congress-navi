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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Scans with the Wi-Fi of the phone and measures the distance to access points if both sides can. Only remembers which ones could. */
public class AndroidWifi(private val context: Context) : Wifi {
    private val wifi: WifiManager? = context.getSystemService(WifiManager::class.java)
    private val location = context.getSystemService(LocationManager::class.java)
    private val ranging: WifiRttManager? = context.getSystemService(WifiRttManager::class.java)

    /** The access points that told their distance in the last scan. */
    private var measurable: List<ScanResult> = emptyList()

    override val isLimited: Boolean get() = wifi?.isScanThrottleEnabled != false

    override suspend fun scan(suggested: Set<String>): WifiScan {
        if (!isAllowed(Manifest.permission.ACCESS_FINE_LOCATION)) return WifiScan.NotAllowed
        val wifi = wifi?.takeIf { it.canScan } ?: return WifiScan.TurnedOff
        if (!location.isLocationEnabled) return WifiScan.TurnedOff
        val isNew = wifi.listen()
        val heard = wifi.resultsOf(RECENT)
        if (!isNew && heard.isEmpty()) return WifiScan.Busy
        val ofCongress = heard.filter { it.isOfCongress }
        val startedAt = SystemClock.elapsedRealtime()
        val loudest = ofCongress.filter { it.is80211mcResponder || it.address in suggested }.sortedByDescending { it.level }.take(MOST_MEASURED)
        val measured = distancesTo(loudest)
        measurable = loudest.filter { it.address in measured }
        return WifiScan.Heard(
            ofCongress.map { it.toAccessPoint(measured[it.address]) },
            age = ofCongress.age(),
            ranging = (SystemClock.elapsedRealtime() - startedAt).milliseconds,
        )
    }

    override fun recent(): WifiScan.Heard? {
        if (!isAllowed(Manifest.permission.ACCESS_FINE_LOCATION) || !location.isLocationEnabled) return null
        val heard = wifi?.resultsOf(A_MOMENT).orEmpty().filter { it.isOfCongress }.ifEmpty { return null }
        return WifiScan.Heard(heard.map { it.toAccessPoint(null) }, age = heard.age())
    }

    override suspend fun measure(): List<AccessPoint> {
        if (measurable.size < FEWEST_MEASURED || !isAllowed(Manifest.permission.ACCESS_FINE_LOCATION)) return emptyList()
        val measured = distancesTo(measurable)
        if (measured.size < FEWEST_MEASURED) return emptyList()
        return measurable.mapNotNull { point -> measured[point.address]?.let { point.toAccessPoint(it).copy(rssi = it.rssi) } }
    }

    private fun List<ScanResult>.age(): Duration = maxOfOrNull { SystemClock.elapsedRealtime() - it.timestamp / 1000 }?.milliseconds ?: Duration.ZERO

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

    @SuppressLint("MissingPermission") // Checked in scan and recent.
    private fun WifiManager.resultsOf(time: Duration): List<ScanResult> {
        val oldest = SystemClock.elapsedRealtime() - time.inWholeMilliseconds
        return scanResults.orEmpty().filter { it.timestamp / 1000 >= oldest }
    }

    /** The distances by hardware address. Empty if the phone or the access points cannot measure any. */
    private suspend fun distancesTo(some: List<ScanResult>): Map<String, RangingResult> {
        val manager = ranging?.takeIf { it.isAvailable } ?: return emptyMap()
        if (!isAllowed(Manifest.permission.NEARBY_WIFI_DEVICES)) return emptyMap()
        return some.chunked(RangingRequest.getMaxPeers()).flatMap { manager.measure(it) }
            // Anything else is an echo or a mistake.
            .filter { it.status == RangingResult.STATUS_SUCCESS && it.distanceMm in 1..FARTHEST_MM }
            .associateBy { it.macAddress.toString() }
    }

    @SuppressLint("MissingPermission") // Checked in distancesTo, scan and measure.
    private suspend fun WifiRttManager.measure(some: List<ScanResult>): List<RangingResult> = withTimeoutOrNull(RANGING_PATIENCE) {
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

    private val ScanResult.isOfCongress: Boolean get() = network in CONGRESS_NETWORKS && level < 0
    private val ScanResult.address: String get() = BSSID.lowercase()
    private val ScanResult.network: String get() = wifiSsid?.bytes?.decodeToString().orEmpty()

    private companion object {
        val PATIENCE = 6.seconds

        /** The visitor waits for it, and without distances there is still an answer. */
        val RANGING_PATIENCE = 2.seconds

        /** Somebody who walks is 20 metres away after this time. */
        val RECENT = 15.seconds

        /** Enough for a first guess. */
        val A_MOMENT = 30.seconds

        /** The official app of c3nav measures this many too. */
        const val MOST_MEASURED = 10
        const val FARTHEST_MM = 99_999

        /** The information element in which makers send what they like. */
        const val VENDOR = 221
    }
}
