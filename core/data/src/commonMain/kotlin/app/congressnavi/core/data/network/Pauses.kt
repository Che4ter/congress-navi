package app.congressnavi.core.data.network

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.IOException
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Remembers for each endpoint how long to leave the server alone after a failure, even after a restart of the app.
 * Nothing is repeated by itself.
 */
internal class Pauses(private val clock: Clock, private val store: DataStore<Preferences>, private val random: Random = Random.Default) {
    private class Pause(val until: Instant, val failures: Int)

    private val lock = Mutex()
    private var loaded: MutableMap<String, Pause>? = null

    suspend fun isPaused(path: String): Boolean =
        lock.withLock { byPath()[path]?.let { it.until - clock.now() in Duration.ZERO..LONGEST_OF_ALL } == true }

    suspend fun onSuccess(path: String): Unit = lock.withLock {
        val byPath = byPath()
        if (byPath.remove(path) != null) save(byPath)
    }

    /**
     * After a refusal, an error or no answer in time. Each failure in a row doubles the pause, which starts with [first].
     * [retryAfter] is the header of the server, if there is one.
     */
    suspend fun onFailure(path: String, retryAfter: String? = null, first: Duration = FIRST): Unit = lock.withLock {
        val byPath = byPath()
        val failures = (byPath[path]?.failures ?: 0) + 1
        // Phones that failed together should not come back together.
        val own = minOf(first * (1 shl minOf(failures - 1, 10)), LONGEST) * random.nextDouble(1.0, 1.5)
        byPath[path] = Pause(clock.now() + maxOf(own, retryAfter.toWait()), failures)
        save(byPath)
    }

    private suspend fun byPath(): MutableMap<String, Pause> = loaded ?: read().also { loaded = it }

    private suspend fun read(): MutableMap<String, Pause> {
        val lines = store.data.catch { emit(emptyPreferences()) }.first()[PAUSES].orEmpty().lines()
        return lines.mapNotNull { line ->
            val (path, until, failures) = line.split(' ').takeIf { it.size == 3 } ?: return@mapNotNull null
            path to Pause(Instant.fromEpochMilliseconds(until.toLongOrNull() ?: return@mapNotNull null), failures.toIntOrNull() ?: 1)
        }.toMap(HashMap())
    }

    private suspend fun save(pauses: Map<String, Pause>) {
        try {
            store.edit { it[PAUSES] = pauses.entries.joinToString("\n") { (path, pause) -> "$path ${pause.until.toEpochMilliseconds()} ${pause.failures}" } }
        } catch (_: IOException) {
            // The pause then only holds until the app ends.
        }
    }

    /** The header may also hold a date, but the own pause is good enough then. */
    private fun String?.toWait(): Duration = minOf(this?.trim()?.toLongOrNull()?.seconds ?: Duration.ZERO, LONGEST_OF_ALL)

    companion object {
        private val FIRST = 30.seconds

        /** For an error of a server that is not overloaded, where the visitor waits for the answer on the way. */
        val SHORT = 10.seconds
        private val LONGEST = 15.minutes

        /** Anything further away comes from a changed clock. */
        private val LONGEST_OF_ALL = 1.hours
        private val PAUSES = stringPreferencesKey("pauses")
    }
}
