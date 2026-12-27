package app.congressnavi

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import app.congressnavi.core.positioning.AndroidVenue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AndroidVenueTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val manager = shadowOf(application.getSystemService(LocationManager::class.java))

    @Before
    fun setUp() {
        manager.setProviderEnabled(LocationManager.FUSED_PROVIDER, false)
        manager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
    }

    @Test
    fun isAway_otherCity_isTrue() {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(true, isAwayAt(52.52, 13.405))
    }

    @Test
    fun isAway_atTheVenue_isFalse() {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(false, isAwayAt(53.5612, 9.9771))
    }

    @Test
    fun isAway_withoutPermission_isFalse() = assertEquals(false, isAwayAt(52.52, 13.405))

    @Test
    fun isAway_locationTurnedOff_isFalse() {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        manager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        assertEquals(false, isAwayAt(52.52, 13.405))
    }

    private fun isAwayAt(latitude: Double, longitude: Double): Boolean = runBlocking {
        val answer = async(start = CoroutineStart.UNDISPATCHED) { AndroidVenue(application).isAway() }
        manager.simulateLocation(
            Location(LocationManager.NETWORK_PROVIDER).also {
                it.latitude = latitude
                it.longitude = longitude
                it.accuracy = 2_000f
                it.time = System.currentTimeMillis()
                it.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        shadowOf(Looper.getMainLooper()).idle()
        answer.await()
    }
}
