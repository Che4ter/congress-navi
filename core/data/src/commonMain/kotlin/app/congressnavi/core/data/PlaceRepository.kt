package app.congressnavi.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.congressnavi.core.data.network.C3navClient
import app.congressnavi.core.data.network.C3navException
import app.congressnavi.core.data.network.Tagged
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.Place
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** All places and how fresh they are. */
public data class PlaceData(
    /** Empty until the first load has finished, which takes a moment after the start. */
    val places: List<Place> = emptyList(),
    /** The current version of the map of c3nav, as far as the app knows. The places may be newer than that. */
    val version: String = "",
    /** When c3nav last confirmed the places or sent newer ones. Null if it never did. */
    val confirmedAt: Instant? = null,
    /** The numbers of places that are newer than the map in the app, or that moved since. The way there may be wrong. */
    val newerThanMap: Set<Int> = emptySet(),
)

/** How a refresh ended. */
public enum class RefreshResult { Updated, Unchanged, Failed }

/** Keeps the places. They come with the app, and c3nav has newer ones now and then. */
public interface PlaceRepository {
    public val data: StateFlow<PlaceData>

    /** Reads the places from the device. */
    public suspend fun load()

    /**
     * Asks c3nav for the version of the map, at most every 15 minutes. If it is new, it asks for the places as well, at
     * most every half an hour. Without a new version it does so every six hours. With [force]
     * somebody asked for it by hand, then it asks for both, at most every minute. In between the last result counts.
     */
    public suspend fun refresh(force: Boolean = false): RefreshResult
}

internal class C3navPlaceRepository(
    private val client: C3navClient,
    private val preferences: DataStore<Preferences>,
    private val settings: SettingsRepository,
    private val files: FileSystem,
    private val file: Path,
    private val packVersion: () -> String,
    private val levels: () -> Map<Int, Level>,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
) : PlaceRepository {
    private val state = MutableStateFlow(PlaceData())
    private val loading = Mutex()
    private val asking = Mutex()
    private var sync = Sync()

    override val data: StateFlow<PlaceData> = state.asStateFlow()

    override suspend fun load() {
        // Never waits for the network, because a running question holds another lock.
        if (state.value.places.isEmpty()) loading.withLock { if (state.value.places.isEmpty()) loadLocked() }
    }

    private suspend fun loadLocked() {
        val places = withContext(io) { readStored() } ?: withContext(io) { parsePlaces(pack().german, pack().english, levels()) }
        sync = readSync()
        val pack = packPlaces()
        settings.renumber(withContext(io) { newNumbers(pack, places) })
        state.value = PlaceData(places, sync.version ?: packVersion(), sync.confirmedAt, places.newerThan(pack))
    }

    /** Goes on if the visitor leaves the screen, so that half a download is not lost. */
    override suspend fun refresh(force: Boolean): RefreshResult = scope.async { asking.withLock { refreshLocked(force) } }.await()

    private suspend fun refreshLocked(force: Boolean): RefreshResult {
        load()
        val now = clock.now()
        fun Instant?.isWithin(pause: Duration) = this != null && now - this in Duration.ZERO..pause
        val isTooSoon = when {
            !force -> sync.askedAt.isWithin(PAUSE)
            sync.failure == Failure.NoAnswer -> sync.listAskedAt.isWithin(RETRY_PAUSE)
            else -> sync.listAskedAt.isWithin(SHORT_PAUSE)
        }
        if (isTooSoon) return if (sync.failure == null) RefreshResult.Unchanged else RefreshResult.Failed
        val isListFresh = sync.confirmedAt.isWithin(LIST_AGE) || sync.failure == Failure.Useless && sync.listAskedAt.isWithin(LIST_AGE)
        val mayAskForNewer = sync.failure != Failure.Useless && !sync.listAskedAt.isWithin(LIST_PAUSE)
        return ask(now, withList = force || !isListFresh, mayAskForNewer)
    }

    /** With [withList] it asks for the places in any case, with [mayAskForNewer] only if the map is new. */
    private suspend fun ask(now: Instant, withList: Boolean, mayAskForNewer: Boolean): RefreshResult {
        val before = sync
        // Written down first. An app that ends in the middle must not ask again at every start.
        var asked = before.copy(askedAt = now, listAskedAt = if (withList) now else before.listAskedAt, failure = Failure.NoAnswer)
        save(asked)
        return try {
            val version = client.mapVersion()
            state.value = state.value.copy(version = version)
            val isListWanted = withList || mayAskForNewer && version != before.listVersion
            if (isListWanted && !withList) {
                asked = asked.copy(listAskedAt = now)
                save(asked)
            }
            val isNew = isListWanted && loadLists()
            if (isListWanted) asked = asked.copy(confirmedAt = now, listVersion = version)
            save(asked.copy(version = version, failure = before.failure.takeIf { !isListWanted && it == Failure.Useless }))
            val failure = sync.failure
            state.value = state.value.copy(confirmedAt = sync.confirmedAt)
            if (isNew) RefreshResult.Updated else if (failure == null) RefreshResult.Unchanged else RefreshResult.Failed
        } catch (_: C3navException) {
            RefreshResult.Failed
        } catch (_: IllegalArgumentException) {
            // The answer was no list of places. Better keep the old ones, and do not load the same again soon.
            save(asked.copy(failure = Failure.Useless))
            RefreshResult.Failed
        }
    }

    /** True if there were newer lists. Each one is kept as soon as it is complete. */
    private suspend fun loadLists(): Boolean {
        val known = withContext(io) { readFile() } ?: pack()
        val german = client.locations("de", known.germanTag?.let { Tagged(known.german, it) })
        val withGerman = known.copy(german = german.body, germanTag = german.tag, pack = packVersion())
        val isNewGerman = german.tag == null || german.tag != known.germanTag
        if (isNewGerman) withContext(io) { withGerman.also { it.parse() }.let(::store) }
        val english = client.locations("en", known.englishTag?.let { Tagged(known.english, it) })
        val isNewEnglish = english.tag == null || english.tag != known.englishTag
        if (!isNewGerman && !isNewEnglish) return false
        val places = withContext(io) { withGerman.copy(english = english.body, englishTag = english.tag).let { lists -> lists.parse().also { store(lists) } } }
        val pack = packPlaces()
        val before = pack + state.value.places
        settings.renumber(withContext(io) { newNumbers(before, places) })
        state.value = state.value.copy(places = places, newerThanMap = places.newerThan(pack))
        return true
    }

    private suspend fun packPlaces() = withContext(io) { parsePlaces(pack().german, pack().english, levels()) }

    private suspend fun List<Place>.newerThan(pack: List<Place>): Set<Int> = withContext(io) {
        val known = pack.associateBy(Place::id)
        filter { place ->
            val before = known[place.id]?.point
            before == null || before.level != place.point.level || before.planDistanceTo(place.point) > MOVED_METRES
        }.mapTo(HashSet(), Place::id)
    }

    private suspend fun readSync(): Sync {
        val text = preferences.data.catch { emit(emptyPreferences()) }.first()[SYNC] ?: return Sync()
        return try {
            c3navJson.decodeFromString<Sync>(text).takeIf { it.pack == packVersion() } ?: Sync()
        } catch (_: IllegalArgumentException) {
            Sync()
        }
    }

    private suspend fun save(next: Sync) {
        sync = next.copy(pack = packVersion())
        try {
            preferences.edit { it[SYNC] = c3navJson.encodeToString(sync) }
        } catch (_: IOException) {
            // Then it only counts until the app ends.
        }
    }

    private fun pack() = StoredPlaces(readResource("$RESOURCES/locations-de.json"), readResource("$RESOURCES/locations-en.json"))

    /** The last download. A newer app comes with newer places, so older downloads do not count any more. */
    private fun readStored(): List<Place>? = try {
        readFile()?.parse()
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Null if the file is missing, broken or older than the map of the app. */
    private fun readFile(): StoredPlaces? = try {
        c3navJson.decodeFromString<StoredPlaces>(files.read(file) { readUtf8() }).takeIf { it.pack == packVersion() }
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
        val SYNC = stringPreferencesKey("places_sync")
        val PAUSE = 15.minutes

        /** The lists have 150 kilobytes, and during the congress they change several times per hour. */
        val LIST_PAUSE = 29.minutes

        /** Some changes do not count as a new version of the map. */
        val LIST_AGE = 6.hours

        /** Less is only a correction in the same spot. */
        const val MOVED_METRES = 5.0
        val SHORT_PAUSE = 1.minutes

        /** For somebody who just got back into the network. An overloaded server has its own pause, see Pauses. */
        val RETRY_PAUSE = 10.seconds

        /** Far below the real number, but enough to notice an empty or cut answer. */
        const val FEWEST_PLACES = 100
    }
}

/**
 * The numbers of [before] that c3nav gave up, with the ones that the same places have in [now]. Assemblies and projects get
 * a new number if somebody draws them again, but they keep their name in the hub, a UUID among the search terms.
 */
private fun newNumbers(before: List<Place>, now: List<Place>): Map<Int, Int> {
    val numbers = now.mapTo(HashSet(), Place::id)
    val byKey = now.mapNotNull { place -> place.hubKey()?.let { it to place.id } }.toMap()
    return before.filter { it.id !in numbers }.mapNotNull { place -> place.hubKey()?.let(byKey::get)?.let { place.id to it } }.toMap()
}

private fun Place.hubKey(): String? = UUID.find(searchTerms)?.value

private val UUID = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

@Serializable
private data class StoredPlaces(
    val german: String,
    val english: String,
    val germanTag: String? = null,
    val englishTag: String? = null,
    /** The version of the map in the app that made this file. */
    val pack: String = "",
)

private enum class Failure { NoAnswer, Useless }

/** What the app asked and when. */
@Serializable
private data class Sync(
    val askedAt: Instant? = null,
    val listAskedAt: Instant? = null,
    val confirmedAt: Instant? = null,
    /** How the last question ended, or null if it went well. */
    val failure: Failure? = null,
    val version: String? = null,
    /** The version of the map when the list came. */
    val listVersion: String? = null,
    /** The version of the map in the app. A newer app starts from the beginning. */
    val pack: String = "",
)
