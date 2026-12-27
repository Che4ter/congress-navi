package app.congressnavi.core.data.network

import app.congressnavi.core.data.c3navJson
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.suspendCancellableCoroutine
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
    private val http: Deferred<OkHttpClient>,
    private val baseUrl: HttpUrl,
    private val userAgent: String,
    private val pauses: Pauses,
) {
    /** The version of the map, a few hundred bytes. */
    suspend fun mapVersion(): String = decode<UpdatesDto>(get("updates/fetch/", "en").body).mapVersion

    /**
     * All locations in one language. Returns [known] again if they are still the same. The tag of c3nav belongs to the
     * whole map, so every small change of the map leads to a new download.
     */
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

    private suspend fun call(path: String, language: String, build: Request.Builder.() -> Unit): Answer {
        if (pauses.isPaused(path)) throw C3navException("c3nav needs a pause")
        val request = Request.Builder()
            .url(baseUrl.newBuilder().addPathSegments("api/v2/$path").build())
            .apply(build)
            .header("User-Agent", userAgent)
            .header("Accept-Language", language)
            .header("X-API-Key", GUEST_KEY)
            .build()
        val answer = try {
            http.await().newCall(request).await()
        } catch (e: IOException) {
            throw C3navException("c3nav cannot be reached", e)
        }
        // An overloaded server often just hangs. Without a network the phone notices long before.
        if (answer == null) {
            pauses.onFailure(path)
            throw C3navException("c3nav took too long")
        }
        val isGood = answer.code in 200..299 || answer.code == NOT_MODIFIED
        if (isGood) pauses.onSuccess(path) else pauses.onFailure(path, answer.retryAfter)
        if (!isGood) throw C3navException("c3nav answered ${answer.code}")
        return answer
    }

    private inline fun <reified T> decode(text: String): T = try {
        c3navJson.decodeFromString<T>(text)
    } catch (e: IllegalArgumentException) {
        throw C3navException("c3nav sent something unexpected", e)
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        const val NOT_MODIFIED = 304

        /** What c3nav offers to everybody without an account. A session would only store something on the server. */
        const val GUEST_KEY = "anonymous"
        val NO_WAY = setOf("Unreachable location.", "No route found.")
    }
}

private class Answer(val code: Int, val body: String, val tag: String?, val retryAfter: String?)

/** Reads the whole answer, so that a cancelled question also ends a slow download. Null after the timeout of the call. */
private suspend fun Call.await(): Answer? = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) =
                if (call.isCanceled()) continuation.resume(null) else continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) = response.use {
                val body = try {
                    response.body.source().run { if (request(MOST_BYTES)) null else readUtf8() }
                } catch (_: IOException) {
                    null
                }
                if (call.isCanceled()) return@use continuation.resume(null)
                if (body == null) return@use continuation.resumeWithException(IOException("The answer is cut or far too long"))
                continuation.resume(Answer(response.code, body, response.header("ETag"), response.header("Retry-After")))
            }
        },
    )
}

/** Ten times the longest answer today. */
private const val MOST_BYTES = 5_000_000L

@Serializable
private class UpdatesDto(@SerialName("last_map_update") val mapVersion: String)
