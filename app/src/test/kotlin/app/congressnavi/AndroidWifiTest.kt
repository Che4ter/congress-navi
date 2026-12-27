package app.congressnavi

import android.Manifest
import android.app.Application
import android.content.Intent
import android.location.LocationManager
import android.net.MacAddress
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.rtt.RangingResult
import android.net.wifi.rtt.WifiRttManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.positioning.AndroidWifi
import app.congressnavi.core.positioning.WifiScan
import java.time.Duration
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class AndroidWifiTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val manager = application.getSystemService(WifiManager::class.java)
    private val location = shadowOf(application.getSystemService(LocationManager::class.java))

    @Before
    fun setUp() {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        location.setLocationEnabled(true)
        shadowOf(manager).setWifiState(WifiManager.WIFI_STATE_ENABLED)
        shadowOf(manager).setStartScanSucceeds(true)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
    }

    @Test
    fun scan_severalNetworks_keepsOnlyTheCongress() {
        hear(heard("40C3", "AA:BB:CC:00:00:01"), heard("Che4ter Hotspot", "aa:bb:cc:00:00:02"), heard("40C3-open", "aa:bb:cc:00:00:03"))
        val expected = listOf("aa:bb:cc:00:00:01" to "40C3", "aa:bb:cc:00:00:03" to "40C3-open").map { (bssid, ssid) -> AccessPoint(bssid, ssid, -61, 5500, name = "ap-7") }
        assertEquals(WifiScan.Heard(expected), scan())
    }

    @Test
    fun scan_oldResults_areNoAnswer() {
        hear(heard("40C3", "aa:bb:cc:00:00:01", age = 60_000))
        assertEquals(WifiScan.Heard(emptyList()), scan())
    }

    @Test
    fun scan_suggestedByC3nav_measuresTheDistance() {
        shadowOf(application).grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        hear(heard("40C3", "aa:bb:cc:00:00:01"), heard("40C3", "aa:bb:cc:00:00:02"))
        shadowOf(application.getSystemService(WifiRttManager::class.java)).setRangeResults(
            listOf(
                measured("aa:bb:cc:00:00:01", RangingResult.STATUS_SUCCESS, 8_500),
                measured("aa:bb:cc:00:00:02", RangingResult.STATUS_SUCCESS, -300),
            ),
        )
        val heard = (scan(setOf("aa:bb:cc:00:00:01", "aa:bb:cc:00:00:02")) as WifiScan.Heard).accessPoints
        assertEquals(listOf(8.5 to 0.4, null to null), heard.map { it.distance to it.distanceSpread })
    }

    private fun measured(bssid: String, status: Int, millimetres: Int) = RangingResult.Builder()
        .setStatus(status)
        .setMacAddress(MacAddress.fromString(bssid))
        .setDistanceMm(millimetres)
        .setDistanceStdDevMm(400)
        .build()

    /** After four scans in two minutes Android refuses the next one. */
    @Test
    fun scan_refusedByAndroid_isBusy() {
        hear(heard("40C3", "aa:bb:cc:00:00:01", age = 60_000))
        shadowOf(manager).setStartScanSucceeds(false)
        assertEquals(WifiScan.Busy, scan())
    }

    @Test
    fun scan_refusedButHeardJustNow_takesThat() {
        hear(heard("40C3", "aa:bb:cc:00:00:01", age = 5_000))
        shadowOf(manager).setStartScanSucceeds(false)
        assertEquals(WifiScan.Heard(listOf(AccessPoint("aa:bb:cc:00:00:01", "40C3", -61, 5500, name = "ap-7"))), scan())
    }

    @Test
    fun scan_withoutPreciseLocation_isNotAllowed() {
        shadowOf(application).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(WifiScan.NotAllowed, scan())
    }

    @Test
    fun scan_locationTurnedOff_isTurnedOff() {
        location.setLocationEnabled(false)
        assertEquals(WifiScan.TurnedOff, scan())
    }

    private fun hear(vararg results: ScanResult) = shadowOf(manager).setScanResults(results.toList())

    private fun heard(ssid: String, bssid: String, age: Long = 0) = ScanResult().apply {
        BSSID = bssid
        level = -61
        frequency = 5500
        timestamp = (SystemClock.elapsedRealtime() - age) * 1000
        // Only the system can set the name.
        val name = Class.forName("android.net.wifi.WifiSsid")
        val value = ReflectionHelpers.callStaticMethod<Any>(name, "fromBytes", ReflectionHelpers.ClassParameter.from(ByteArray::class.java, ssid.encodeToByteArray()))
        ReflectionHelpers.callInstanceMethod<Unit>(this, "setWifiSsid", ReflectionHelpers.ClassParameter(name, value))
        val vendor = byteArrayOf(0x00, 0x0b, 0x86.toByte(), 0x01, 0x03, 0x00) + "ap-7".encodeToByteArray()
        ReflectionHelpers.setField(this, "informationElements", arrayOf(ScanResult.InformationElement(221, 0, vendor)))
    }

    private fun scan(suggested: Set<String> = emptySet()): WifiScan = runBlocking {
        val answer = async(start = CoroutineStart.UNDISPATCHED) { AndroidWifi(application).scan(suggested) }
        application.sendBroadcast(Intent(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        while (answer.isActive) {
            shadowOf(application.mainLooper).idle()
            yield()
        }
        answer.await()
    }
}
