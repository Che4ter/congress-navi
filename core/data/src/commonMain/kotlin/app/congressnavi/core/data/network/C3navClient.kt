package app.congressnavi.core.data.network

import app.congressnavi.core.data.c3navJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** c3nav could not be reached or gave no usable answer. */
internal class C3navException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** An answer that the server can compare with a newer one by its [tag]. */
internal class Tagged(val body: String, val tag: String?)

/**
 * The part of the public c3nav API that the app needs. Asks as a guest and as rarely as possible. An overloaded server
 * is left alone for a while, see [Pauses].
 */
internal class C3navClient(
    private val http: OkHttpClient,
    private val baseUrl: HttpUrl,
    private val userAgent: String,
    private val pauses: Pauses,
) {
    private val keyLock = Mutex()
    private var key: String? = null

    /** The version of the map, a few hundred bytes. */
    suspend fun mapVersion(): String = decode<UpdatesDto>(get("updates/fetch/", "en").body).mapVersion

    /** All locations in one language. Returns [known] again if they are still the same. */
    suspend fun locations(language: String, known: Tagged?): Tagged {
        val answer = get("map/locations/", language, known?.tag)
        return if (known != null && answer.code == NOT_MODIFIED) known else Tagged(answer.body, answer.tag)
    }

    /**
     * True if there is a way between two places, false if c3nav says there is none. Both are places of the map, never
     * the position of the visitor.
     */
    suspend fun hasRoute(origin: Int, destination: Int, stepFree: Boolean): Boolean {
        val answer = call("routing/route/", "en") {
            post(routeRequest(origin, destination, stepFree).toRequestBody(JSON))
        }
        val route = decode<JsonObject>(answer.body)
        return when {
            "result" in route -> true
            // There are other errors, for example for a place that c3nav cannot route to yet.
            (route["error"] as? JsonPrimitive)?.contentOrNull in NO_WAY -> false
            else -> throw C3navException("Unknown answer about a route")
        }
    }

    private fun routeRequest(origin: Int, destination: Int, stepFree: Boolean): String {
        val stairs = if (stepFree) "avoid" else "allow"
        return """{"origin":$origin,"destination":$destination,"options_override":{"mode":"fastest","walk_speed":"default",""" +
            """"restrictions":"normal","way_types":{"1":"$stairs","2":"$stairs","3":"allow","34":"avoid"}}}"""
    }

    private suspend fun get(path: String, language: String, tag: String? = null): Answer =
        call(path, language) { if (tag != null) header("If-None-Match", tag) }

    /** Sends a request with the guest key. An expired key is renewed once. */
    private suspend fun call(path: String, language: String, request: Request.Builder.() -> Unit): Answer {
        val usedKey = guestKey(expired = null)
        val answer = send(path, usedKey, language, request)
        val renewed = if (answer.code == 401 || answer.code == 403) send(path, guestKey(expired = usedKey), language, request) else answer
        if (renewed.code !in 200..299 && renewed.code != NOT_MODIFIED) throw C3navException("c3nav answered ${renewed.code}")
        return renewed
    }

    private suspend fun guestKey(expired: String?): String = keyLock.withLock {
        key?.takeIf { it != expired } ?: run {
            val answer = send("auth/session/", null, "en") {}
            if (answer.code !in 200..299) throw C3navException("c3nav gave no key, but ${answer.code}")
            decode<KeyDto>(answer.body).key.also { key = it }
        }
    }

    private class Answer(val code: Int, val body: String, val tag: String?, val retryAfter: String?)

    private suspend fun send(path: String, key: String?, language: String, build: Request.Builder.() -> Unit): Answer {
        if (pauses.isPaused(path)) throw C3navException("c3nav needs a pause")
        val request = Request.Builder()
            .url(baseUrl.newBuilder().addPathSegments("api/v2/$path").build())
            .apply(build)
            .header("User-Agent", userAgent)
            .header("Accept-Language", language)
            .apply { if (key != null) header("X-API-Key", key) }
            .build()
        return try {
            val response = http.newCall(request).await()
            withContext(Dispatchers.IO) { response.use { Answer(it.code, it.body.string(), it.header("ETag"), it.header("Retry-After")) } }
                .also { pauses.onAnswer(path, it.code, it.retryAfter) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw C3navException("c3nav cannot be reached", e)
        }
    }

    private inline fun <reified T> decode(text: String): T = try {
        c3navJson.decodeFromString<T>(text)
    } catch (e: IllegalArgumentException) {
        throw C3navException("c3nav sent something unexpected", e)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        const val NOT_MODIFIED = 304
        val NO_WAY = setOf("Unreachable location.", "No route found.")
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) =
                continuation.resume(response) { _, late, _ -> late.close() }
        },
    )
}

@Serializable
private class UpdatesDto(@SerialName("last_map_update") val mapVersion: String)

@Serializable
private class KeyDto(val key: String)
