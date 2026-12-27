package app.congressnavi.core.positioning

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Asks Android once for the approximate location. The answer is neither kept nor written down anywhere. */
public class AndroidVenue(private val context: Context) : Venue {
    private val manager = context.getSystemService(LocationManager::class.java)

    override suspend fun isAway(): Boolean {
        val location = currentLocation() ?: return false
        return isAway(location.latitude, location.longitude, if (location.hasAccuracy()) location.accuracy.toDouble() else UNKNOWN_ACCURACY)
    }

    private suspend fun currentLocation(): Location? {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull(manager::isProviderEnabled) ?: return null
        return suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            manager.getCurrentLocation(provider, signal, context.mainExecutor) { continuation.resume(it) }
        }
    }

    private companion object {
        /** Android makes approximate locations wrong by about this much. */
        const val UNKNOWN_ACCURACY = 3_000.0
    }
}
