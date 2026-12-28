package app.congressnavi.core.data

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import app.congressnavi.core.data.network.C3navClient
import app.congressnavi.core.data.network.Pauses
import app.congressnavi.core.model.MapPack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** Everything the screens need to know. */
public interface DataContainer {
    public val places: PlaceRepository
    public val settings: SettingsRepository
    public val reachability: ReachabilityRepository
    public val location: LocationRepository

    /** The map. The first call takes some hundred milliseconds. */
    public suspend fun map(): MapPack
}

/** Opens the real data below [directory]. There may only be one container per process. */
public fun createDataContainer(files: FileSystem, directory: Path, scope: CoroutineScope, appVersion: String): DataContainer =
    RealDataContainer(files, directory, scope, appVersion, "https://40c3.c3nav.de/".toHttpUrl(), Clock.System)

internal class RealDataContainer(
    private val files: FileSystem,
    private val directory: Path,
    scope: CoroutineScope,
    appVersion: String,
    baseUrl: HttpUrl,
    clock: Clock,
) : DataContainer {
    private val loader = MapPackLoader()
    private val store = PreferenceDataStoreFactory.createWithPath(ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope) { directory / "settings.preferences_pb" }
    private val client = C3navClient(
        // Takes its time, and the first screen needs no network. Only the timeout of the whole call counts.
        http = scope.async(Dispatchers.IO, CoroutineStart.LAZY) { OkHttpClient.Builder().callTimeout(CALL_TIMEOUT).readTimeout(0.seconds).build() },
        baseUrl = baseUrl,
        userAgent = "CongressNavi/$appVersion",
        pauses = Pauses(clock, store),
    )

    override val settings: SettingsRepository = DataStoreSettingsRepository(store)
    override val places: PlaceRepository = C3navPlaceRepository(
        client = client,
        preferences = store,
        settings = settings,
        files = files,
        file = directory / "places.json",
        packVersion = { loader.pack.version },
        levels = { loader.levels },
        clock = clock,
        scope = scope,
        io = Dispatchers.IO,
    )
    override val reachability: ReachabilityRepository = C3navReachabilityRepository(
        client = client,
        store = store,
        scope = scope,
        places = places,
        packVersion = { loader.pack.version },
        closedInPack = { loader.pack.closedPlaces },
        openInPack = { loader.pack.openPlaces },
    )

    override val location: LocationRepository = C3navLocationRepository(client, levels = { loader.levels })

    override suspend fun map(): MapPack = withContext(Dispatchers.IO) {
        forgetLearnedPlaces()
        loader.pack
    }

    /** Up to 0.13.2 the app could learn places. The file says where the visitor was, so it must not stay behind. */
    private fun forgetLearnedPlaces() {
        for (name in listOf("learned-places.json", "learned-places.json.part")) {
            try {
                files.delete(directory / name)
            } catch (_: IOException) {
                // Then the next start tries again.
            }
        }
    }

    private companion object {
        val CALL_TIMEOUT = 20.seconds
    }
}
