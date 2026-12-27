package app.congressnavi.core.data.network

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Remembers for each endpoint how long to leave the server alone after 429 and 5xx. Nothing is repeated by itself. */
internal class Pauses(private val clock: Clock, private val random: Random = Random.Default) {
    private class Pause(val until: Instant, val failures: Int)

    private val lock = Mutex()
    private val byPath = HashMap<String, Pause>()

    suspend fun isPaused(path: String): Boolean = lock.withLock { byPath[path]?.let { clock.now() < it.until } == true }

    /** Each failure in a row doubles the pause. [retryAfter] is the header of the server, if there is one. */
    suspend fun onAnswer(path: String, code: Int, retryAfter: String?): Unit = lock.withLock {
        if (code != TOO_MANY && code < SERVER_ERROR) {
            byPath -= path
            return@withLock
        }
        val failures = (byPath[path]?.failures ?: 0) + 1
        // Phones that failed together should not come back together.
        val own = minOf(FIRST * (1 shl minOf(failures - 1, 10)), LONGEST) * random.nextDouble(1.0, 1.5)
        byPath[path] = Pause(clock.now() + maxOf(own, retryAfter.toWait()), failures)
    }

    /** The header may also hold a date, but the own pause is good enough then. */
    private fun String?.toWait(): Duration = minOf(this?.trim()?.toLongOrNull()?.seconds ?: Duration.ZERO, 1.hours)

    private companion object {
        const val TOO_MANY = 429
        const val SERVER_ERROR = 500
        val FIRST = 30.seconds
        val LONGEST = 15.minutes
    }
}
