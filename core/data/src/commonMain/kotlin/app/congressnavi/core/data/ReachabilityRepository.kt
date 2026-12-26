package app.congressnavi.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.congressnavi.core.data.network.C3navClient
import app.congressnavi.core.data.network.C3navException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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

/** Knows which places are closed. The map on the device has no doors, only c3nav does. */
public interface ReachabilityRepository {
    /** Places without a way, as far as known. */
    public val closed: Flow<Set<Int>>

    /**
     * Asks c3nav once per place, options and map version. The question always starts at the same place of the map, so
     * it says nothing about where the visitor is. Takes two seconds at most.
     */
    public suspend fun check(placeId: Int, stepFree: Boolean): Reachability
}

internal class C3navReachabilityRepository(
    private val client: C3navClient,
    private val store: DataStore<Preferences>,
    private val places: PlaceRepository,
    private val packVersion: () -> String,
    private val closedInPack: () -> Set<Int>,
) : ReachabilityRepository {
    override val closed: Flow<Set<Int>> = combine(answers(), places.data) { answers, data ->
        val current = answers.takeIf { it.version == data.version }?.byKey.orEmpty()
        val closedNow = current.filterValues { open -> !open }.keys.filter { !it.stepFree }.map { it.place }.toSet()
        val known = if (data.version == packVersion()) closedInPack() else emptySet()
        closedNow + known
    }.distinctUntilChanged()

    override suspend fun check(placeId: Int, stepFree: Boolean): Reachability {
        val version = places.data.value.version
        if (version == packVersion() && placeId in closedInPack()) return Reachability.Closed
        val key = Key(placeId, stepFree)
        val known = answers().first().takeIf { it.version == version }?.byKey?.get(key)
        val open = known ?: withTimeoutOrNull(PATIENCE) {
            try {
                client.hasRoute(REFERENCE_PLACE, placeId, stepFree)
            } catch (_: C3navException) {
                null
            }
        }?.also { remember(version, key, it) }
        return when (open) {
            true -> Reachability.Open
            false -> Reachability.Closed
            null -> Reachability.Unknown
        }
    }

    private suspend fun remember(version: String, key: Key, open: Boolean) {
        try {
            store.edit { preferences ->
                val old = preferences[ANSWERS].toAnswers().takeIf { it.version == version }?.byKey.orEmpty()
                preferences[ANSWERS] = Answers(version, old + (key to open)).toText()
            }
        } catch (_: IOException) {
            // Then the app asks again next time.
        }
    }

    private fun answers(): Flow<Answers> = store.data.catch { emit(emptyPreferences()) }.map { it[ANSWERS].toAnswers() }

    private data class Key(val place: Int, val stepFree: Boolean)

    private class Answers(val version: String, val byKey: Map<Key, Boolean>) {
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
    }
}
