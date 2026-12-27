package app.congressnavi.core.data

import app.congressnavi.core.data.network.C3navClient
import app.congressnavi.core.data.network.C3navException
import app.congressnavi.core.data.network.Tagged
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.Place
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** All places and how fresh they are. */
public data class PlaceData(
    /** Empty until the first load has finished, which takes a moment after the start. */
    val places: List<Place> = emptyList(),
    /** The map version of c3nav that the places belong to. */
    val version: String = "",
    /** When c3nav last confirmed that this is the current version, since the start of the app. */
    val confirmedAt: Instant? = null,
)

/** How a refresh ended. */
public enum class RefreshResult { Updated, Unchanged, Failed }

/** Keeps the places. They come with the app, and c3nav has newer ones now and then. */
public interface PlaceRepository {
    public val data: StateFlow<PlaceData>

    /** Reads the places from the device. */
    public suspend fun load()

    /** Asks c3nav for a newer version, at most every 15 minutes, or every minute if somebody asked for it with [force]. */
    public suspend fun refresh(force: Boolean = false): RefreshResult
}

internal class C3navPlaceRepository(
    private val client: C3navClient,
    private val files: FileSystem,
    private val file: Path,
    private val packVersion: () -> String,
    private val levels: () -> Map<Int, Level>,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
) : PlaceRepository {
    private val state = MutableStateFlow(PlaceData())
    private val lock = Mutex()
    private var askedAt: Instant? = null

    override val data: StateFlow<PlaceData> = state.asStateFlow()

    override suspend fun load(): Unit = lock.withLock { loadLocked() }

    private suspend fun loadLocked() {
        if (state.value.places.isNotEmpty()) return
        withContext(io) { state.value = readStored() ?: readPack() }
    }

    override suspend fun refresh(force: Boolean): RefreshResult = lock.withLock {
        loadLocked()
        val now = clock.now()
        if (askedAt?.let { now - it < if (force) SHORT_PAUSE else PAUSE } == true) return RefreshResult.Unchanged
        askedAt = now
        try {
            val version = client.mapVersion()
            if (version == state.value.version) {
                state.value = state.value.copy(confirmedAt = now)
                return RefreshResult.Unchanged
            }
            val known = withContext(io) { readFile() }
            val german = client.locations("de", known?.run { Tagged(german, germanTag) })
            val english = client.locations("en", known?.run { Tagged(english, englishTag) })
            val stored = StoredPlaces(version, german.body, english.body, german.tag, english.tag, packVersion())
            val places = withContext(io) { stored.parse().also { store(stored) } }
            state.value = PlaceData(places, version, now)
            RefreshResult.Updated
        } catch (_: C3navException) {
            RefreshResult.Failed
        } catch (_: IllegalArgumentException) {
            // The answer was no list of places. Better keep the old ones.
            RefreshResult.Failed
        }
    }

    private fun readPack() = PlaceData(
        places = parsePlaces(readResource("$RESOURCES/locations-de.json"), readResource("$RESOURCES/locations-en.json"), levels()),
        version = packVersion(),
    )

    /** The last download. A newer app comes with newer places, so older downloads do not count any more. */
    private fun readStored(): PlaceData? = try {
        readFile()?.takeIf { it.pack == packVersion() }?.let { PlaceData(it.parse(), it.version) }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Null if the file is missing or broken. */
    private fun readFile(): StoredPlaces? = try {
        c3navJson.decodeFromString<StoredPlaces>(files.read(file) { readUtf8() })
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun StoredPlaces.parse(): List<Place> =
        parsePlaces(german, english, levels()).also { require(it.size >= FEWEST_PLACES) { "Only ${it.size} places" } }

    /** Writes next to the file first, so that a crash never leaves half a file. A full disk is no reason to fail. */
    private fun store(places: StoredPlaces) {
        val partial = file.parent!! / "${file.name}.part"
        try {
            files.createDirectories(file.parent!!)
            files.write(partial) { writeUtf8(c3navJson.encodeToString(places)) }
            files.atomicMove(partial, file)
        } catch (_: IOException) {
            // The next start uses the older places and asks again.
        }
    }

    private companion object {
        val PAUSE = 15.minutes
        val SHORT_PAUSE = 1.minutes

        /** Far below the real number, but enough to notice an empty or cut answer. */
        const val FEWEST_PLACES = 100
    }
}

@Serializable
private class StoredPlaces(
    val version: String,
    val german: String,
    val english: String,
    val germanTag: String? = null,
    val englishTag: String? = null,
    /** The version of the map in the app that made this file. */
    val pack: String = "",
)
