package app.congressnavi.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.congressnavi.core.data.network.C3navClient
import app.congressnavi.core.data.network.C3navException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Whether c3nav knows a way to a place. */
public enum class Reachability {
    Open,

    /** c3nav says that there is no way, for example because a door is locked. */
    Closed,

    /** Nobody could be asked. The way on the device may still be right. */
    Unknown,
}

/** What is known about places without a way, for the current map. */
public data class ClosedPlaces(
    val always: Set<Int> = emptySet(),
    /** Nobody can reach these without stairs. With stairs they may be fine. */
    val withoutStairs: Set<Int> = emptySet(),
    /** These had no way in an older map. Better do not suggest them, but [ReachabilityRepository.check] may find out more. */
    val likely: Set<Int> = emptySet(),
) {
    /** Whether c3nav surely knows no way to this place. */
    public fun isClosed(id: Int, stepFree: Boolean): Boolean = id in always || stepFree && id in withoutStairs

    /** All places that are not worth a suggestion. */
    public fun refused(stepFree: Boolean): Set<Int> = always + likely + if (stepFree) withoutStairs else emptySet()

    /** Also with this answer. */
    public fun plus(id: Int, stepFree: Boolean): ClosedPlaces =
        if (stepFree) copy(withoutStairs = withoutStairs + id) else copy(always = always + id)
}

/** Knows which places are closed. The map on the device has no doors, only c3nav does. */
public interface ReachabilityRepository {
    public val closed: Flow<ClosedPlaces>

    /**
     * Asks c3nav once per place, options and map version. The question always starts at the same place of the map, so
     * it says nothing about where the visitor is. Takes two seconds at most. A later answer still gets into [closed].
     */
    public suspend fun check(placeId: Int, stepFree: Boolean): Reachability
}

internal class C3navReachabilityRepository(
    private val client: C3navClient,
    private val store: DataStore<Preferences>,
    private val scope: CoroutineScope,
    private val places: PlaceRepository,
    private val packVersion: () -> String,
    private val closedInPack: () -> Set<Int>,
    private val openInPack: () -> Set<Int>,
) : ReachabilityRepository {
    private val lock = Mutex()
    private val running = HashMap<Pair<String, Key>, Deferred<Boolean?>>()

    override val closed: Flow<ClosedPlaces> = combine(answers(), places.data) { answers, data ->
        // An older version of the app may still have asked about these.
        val known = answers.of(data.version).filterKeys { it.place !in openInPack() }
        fun refused(stepFree: Boolean) = known.filter { (key, open) -> !open && key.stepFree == stepFree }.keys.mapTo(mutableSetOf()) { it.place }
        val isPackCurrent = data.version == packVersion()
        ClosedPlaces(
            always = refused(stepFree = false) + if (isPackCurrent) closedInPack() else emptySet(),
            withoutStairs = refused(stepFree = true),
            likely = if (isPackCurrent) emptySet() else closedInPack().filterTo(mutableSetOf()) { Key(it, stepFree = false) !in known },
        )
    }.distinctUntilChanged()

    override suspend fun check(placeId: Int, stepFree: Boolean): Reachability {
        if (placeId in openInPack()) return Reachability.Open
        val version = places.data.value.version
        if (version == packVersion() && placeId in closedInPack()) return Reachability.Closed
        val key = Key(placeId, stepFree)
        val known = answers().first().of(version)[key]
        val open = known ?: withTimeoutOrNull(PATIENCE) { ask(version, key).await() }
        return when (open) {
            true -> Reachability.Open
            false -> Reachability.Closed
            null -> Reachability.Unknown
        }
    }

    /** Goes on after the visitor stopped waiting, so that a slow network does not lead to the same question again. */
    private suspend fun ask(version: String, key: Key): Deferred<Boolean?> = lock.withLock {
        running.getOrPut(version to key) {
            scope.async {
                try {
                    val open = client.hasRoute(REFERENCE_PLACE, key.place, key.stepFree)
                    if (open || canBelieve(version, key.place)) open.also { remember(version, key, it) } else null
                } catch (_: C3navException) {
                    null
                } finally {
                    withContext(NonCancellable) { lock.withLock { running -= version to key } }
                }
            }
        }
    }

    /**
     * c3nav also says no if the reference place itself is cut off, for example because somebody moved it. Then no
     * place would have a way. So the first no for each map version needs a lecture hall that is open.
     */
    private suspend fun canBelieve(version: String, place: Int): Boolean {
        val control = Key(if (place == CONTROL_PLACE) OTHER_CONTROL_PLACE else CONTROL_PLACE, stepFree = false)
        answers().first().of(version)[control]?.let { return it }
        return client.hasRoute(REFERENCE_PLACE, control.place, control.stepFree).also { if (it) remember(version, control, true) }
    }

    /** An answer for an older map comes too late to count. */
    private suspend fun remember(version: String, key: Key, open: Boolean) {
        if (version != places.data.value.version) return
        try {
            store.edit { preferences ->
                val old = preferences[ANSWERS].toAnswers().of(version)
                preferences[ANSWERS] = Answers(version, old + (key to open)).toText()
            }
        } catch (_: IOException) {
            // Then the app asks again next time.
        }
    }

    private fun answers(): Flow<Answers> = store.data.catch { emit(emptyPreferences()) }.map { it[ANSWERS].toAnswers() }

    private data class Key(val place: Int, val stepFree: Boolean)

    private class Answers(val version: String, val byKey: Map<Key, Boolean>) {
        /** Answers for another version of the map do not count. */
        fun of(version: String): Map<Key, Boolean> = if (version == this.version) byKey else emptyMap()

        fun toText() = version + byKey.entries.joinToString("") { (key, open) -> " ${key.place}:${key.stepFree}:$open" }
    }

    private fun String?.toAnswers(): Answers {
        val parts = orEmpty().split(' ')
        val byKey = parts.drop(1).mapNotNull { entry ->
            val (place, stepFree, open) = entry.split(':').takeIf { it.size == 3 } ?: return@mapNotNull null
            place.toIntOrNull()?.let { Key(it, stepFree.toBoolean()) to open.toBoolean() }
        }
        return Answers(parts.first(), byKey.toMap())
    }

    private companion object {
        val ANSWERS = stringPreferencesKey("reachability")
        val PATIENCE = 2.seconds

        /** An assembly in hall A1, in the middle of the ground floor. */
        const val REFERENCE_PLACE = 1674

        /** The lecture halls «access» and «distribute» in the halls A4 and B7. */
        const val CONTROL_PLACE = 867
        const val OTHER_CONTROL_PLACE = 868
    }
}
