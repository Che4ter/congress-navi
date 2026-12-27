package app.congressnavi.core.data

import app.congressnavi.core.model.PlaceCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class RepositoriesTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<Pair<String, String>>()
    private var version = "bcg_tqoa5u"
    private var locations = "[]"
    private var route = MockResponse(body = """{"result":{}}""")
    private var unchanged = 0
    private var validKey = "session:a"
    private var now = Instant.parse("2026-12-27T10:00:00Z")
    private lateinit var directory: Path
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val clock = object : Clock {
        override fun now() = this@RepositoriesTest.now
    }

    @BeforeTest
    fun start() {
        directory = Files.createTempDirectory("congress-navi").toOkioPath()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath.removePrefix("/api/v2/")
                synchronized(requests) { requests += path to request.body?.utf8().orEmpty() }
                if (path == "auth/session/") return MockResponse(body = """{"key":"$validKey"}""")
                if (request.headers["X-API-Key"] != validKey) return MockResponse(code = 401)
                return when (path) {
                    "updates/fetch/" -> MockResponse(body = """{"last_map_update":"$version","user_data":{}}""")
                    "map/locations/" -> {
                        val tag = "\"${locations.hashCode()}-${request.headers["Accept-Language"]}\""
                        if (request.headers["If-None-Match"] == tag) {
                            unchanged++
                            MockResponse(code = 304)
                        } else {
                            MockResponse.Builder().body(locations).setHeader("ETag", tag).build()
                        }
                    }
                    "routing/route/" -> route
                    else -> MockResponse(code = 404)
                }
            }
        }
        server.start()
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        server.close()
        FileSystem.SYSTEM.deleteRecursively(directory)
    }

    private fun container() = RealDataContainer(FileSystem.SYSTEM, directory, scope, "test", server.url("/"), clock)

    private fun asked(path: String) = requests.count { it.first == path }

    @Test
    fun places_withoutNetwork_comeFromPack() = runBlocking {
        server.close()
        val places = container().places
        places.load()
        assertTrue(places.data.value.places.size > 950)
        assertEquals(RefreshResult.Failed, places.refresh())
        assertTrue(places.data.value.places.size > 950)
    }

    @Test
    fun refresh_sameVersion_asksOnlyOnce() = runBlocking {
        val places = container().places
        assertEquals(RefreshResult.Unchanged, places.refresh())
        assertEquals(now, places.data.value.confirmedAt)
        now += 14.minutes
        places.refresh()
        assertEquals(1, asked("updates/fetch/"))
        now += 2.minutes
        places.refresh()
        assertEquals(2, asked("updates/fetch/"))
        assertEquals(0, asked("map/locations/"))
    }

    @Test
    fun refresh_newVersion_isKeptForTheNextStart() = runBlocking {
        version = "new"
        locations = manyPlaces()
        assertEquals(RefreshResult.Updated, container().places.refresh())
        assertEquals(2, asked("map/locations/"))

        val afterRestart = restarted().places
        afterRestart.load()
        assertEquals("new" to 200, afterRestart.data.value.let { it.version to it.places.size })
    }

    @Test
    fun refresh_newVersionWithSamePlaces_downloadsNothing() = runBlocking {
        version = "new"
        locations = manyPlaces()
        container().places.refresh()
        version = "newer"
        now += 16.minutes
        val places = restarted().places
        assertEquals(RefreshResult.Updated, places.refresh())
        assertEquals(2, unchanged)
        assertEquals("newer" to 200, places.data.value.let { it.version to it.places.size })
    }

    @Test
    fun load_afterAppUpdate_ignoresOldDownload() = runBlocking {
        version = "new"
        locations = manyPlaces()
        container().places.refresh()
        val file = directory / "places.json"
        val text = FileSystem.SYSTEM.read(file) { readUtf8() }
        FileSystem.SYSTEM.write(file) { writeUtf8(text.replace(""""pack":"bcg_tqoa5u"""", """"pack":"older"""")) }
        val places = restarted().places
        places.load()
        assertTrue(places.data.value.places.size > 950)
    }

    @Test
    fun refresh_byHand_waitsAMinute() = runBlocking {
        val places = container().places
        repeat(5) { places.refresh(force = true) }
        assertEquals(1, asked("updates/fetch/"))
    }

    @Test
    fun check_overloadedServer_isLeftAlone() = runBlocking {
        val container = container()
        container.places.load()
        route = MockResponse.Builder().code(429).setHeader("Retry-After", "600").build()
        repeat(3) { assertEquals(Reachability.Unknown, container.reachability.check(1720 + it, stepFree = false)) }
        assertEquals(1, asked("routing/route/"))

        route = MockResponse(body = """{"result":{}}""")
        now += 9.minutes
        assertEquals(Reachability.Unknown, container.reachability.check(1720, stepFree = false))
        now += 2.minutes
        assertEquals(Reachability.Open, container.reachability.check(1720, stepFree = false))
    }

    @Test
    fun check_overloadedServer_isLeftAloneAfterRestart() = runBlocking {
        route = MockResponse.Builder().code(429).setHeader("Retry-After", "600").build()
        container().reachability.check(27, stepFree = false)
        val before = asked("routing/route/")
        route = MockResponse(body = """{"result":{}}""")
        val reachability = restarted().reachability
        now += 9.minutes
        reachability.check(27, stepFree = false)
        assertEquals(before, asked("routing/route/"))
        now += 2.minutes
        reachability.check(27, stepFree = false)
        assertEquals(before + 1, asked("routing/route/"))
    }

    @Test
    fun check_notYetRoutable_isNoAnswer() = runBlocking {
        route = MockResponse(body = """{"error":"Not yet routable, try again shortly."}""")
        val reachability = container().reachability
        assertEquals(Reachability.Unknown, reachability.check(27, stepFree = false))
        route = MockResponse(body = """{"error":"No route found."}""")
        assertEquals(Reachability.Closed, reachability.check(27, stepFree = false))
    }

    @Test
    fun refresh_byHandAfterFailure_staysFailedThenTriesAgainSoon() = runBlocking {
        version = "new"
        val places = container().places
        assertEquals(RefreshResult.Failed, places.refresh())
        val before = requests.size
        assertEquals(RefreshResult.Failed, places.refresh(force = true))
        assertEquals(before, requests.size)
        locations = manyPlaces()
        now += 11.seconds
        assertEquals(RefreshResult.Updated, places.refresh(force = true))
    }

    @Test
    fun refresh_restartedAfterAMinute_doesNotAskAgain() = runBlocking {
        container().places.refresh()
        val before = requests.size
        now += 1.minutes
        val places = restarted().places
        places.refresh()
        assertEquals(before, requests.size)
        assertEquals(now - 1.minutes, places.data.value.confirmedAt)
    }

    @Test
    fun refresh_uselessList_isLoadedOnlyOnce() = runBlocking {
        version = "new"
        val places = container().places
        assertEquals(RefreshResult.Failed, places.refresh())
        now += 16.minutes
        assertEquals(RefreshResult.Failed, places.refresh())
        assertEquals(2, asked("map/locations/"))
    }

    @Test
    fun check_slowAnswer_isKeptForLater() = runBlocking {
        val container = container()
        container.places.load()
        route = MockResponse.Builder().body("""{"error":"Unreachable location."}""").headersDelay(2500, TimeUnit.MILLISECONDS).build()
        assertEquals(Reachability.Unknown, container.reachability.check(1720, stepFree = false))
        withTimeout(5.seconds) { container.reachability.closed.first { 1720 in it } }
        assertEquals(Reachability.Closed, container.reachability.check(1720, stepFree = false))
        assertEquals(1, asked("routing/route/"))
    }

    @Test
    fun closed_newVersion_staysLikelyUntilAsked() = runBlocking {
        version = "new"
        locations = manyPlaces()
        val container = container()
        container.places.refresh()
        assertFalse(133 in container.reachability.closed.first())
        assertTrue(133 in container.reachability.likelyClosed.first())
        assertEquals(Reachability.Open, container.reachability.check(133, stepFree = false))
        assertFalse(133 in container.reachability.likelyClosed.first())
    }

    private fun manyPlaces() =
        List(200) { """{"locationtype":"area","id":${it + 1},"slug":"p$it","title":"Place $it","point":[2,300,300]}""" }.toString()

    /** A second container on the same files, as after a restart. */
    private suspend fun restarted(): DataContainer {
        // The file may only be open once.
        scope.coroutineContext.job.cancelAndJoin()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return container()
    }

    @Test
    fun refresh_emptyAnswer_keepsOldPlaces() = runBlocking {
        version = "new"
        val places = container().places
        assertEquals(RefreshResult.Failed, places.refresh())
        assertTrue(places.data.value.places.size > 950)
    }

    @Test
    fun check_answers_areRemembered() = runBlocking {
        val container = container()
        container.places.load()
        assertEquals(Reachability.Open, container.reachability.check(1720, stepFree = false))
        assertEquals(Reachability.Open, container.reachability.check(1720, stepFree = false))
        assertEquals(1, asked("routing/route/"))
        route = MockResponse(body = """{"error":"Unreachable location."}""")
        assertEquals(Reachability.Closed, container.reachability.check(1721, stepFree = false))
        assertTrue(1721 in container.reachability.closed.first())
    }

    @Test
    fun check_serverError_isUnknown() = runBlocking {
        val container = container()
        container.places.load()
        for (broken in listOf(MockResponse(code = 500), MockResponse(code = 429), MockResponse(body = "<html>"), MockResponse(body = "{}"))) {
            route = broken
            assertEquals(Reachability.Unknown, container.reachability.check(1720, stepFree = false))
        }
        assertFalse(1720 in container.reachability.closed.first())
    }

    @Test
    fun check_closedInPack_needsNoNetwork() = runBlocking {
        val container = container()
        container.places.load()
        assertEquals(Reachability.Closed, container.reachability.check(133, stepFree = false))
        assertEquals(emptyList(), requests)
    }

    @Test
    fun check_request_containsNoPosition() = runBlocking {
        val container = container()
        container.places.load()
        container.reachability.check(1720, stepFree = true)
        val body = requests.last().second
        assertTrue(body.startsWith("""{"origin":1674,"destination":1720,"""), body)
        assertTrue(""""1":"avoid","2":"avoid","3":"allow"""" in body, body)
    }

    @Test
    fun client_expiredKey_renewsOnce() = runBlocking {
        val places = container().places
        places.refresh()
        validKey = "session:b"
        now += 2.minutes
        assertEquals(RefreshResult.Unchanged, places.refresh(force = true))
        assertEquals(2, asked("auth/session/"))
    }

    @Test
    fun settings_changes_surviveRestart() = runBlocking {
        val settings = container().settings
        assertEquals(Settings(), settings.settings.first())
        settings.update { it.copy(quickCategories = listOf(PlaceCategory.Shop) + it.quickCategories.take(3), stepFree = true, allNames = true, walkingSpeed = 1.3) }
        settings.toggleFavorite(5)
        repeat(10) { settings.addRecent(it) }
        settings.addRecent(4)
        val stored = restarted().settings.settings.first()
        assertEquals(PlaceCategory.Shop, stored.quickCategories.first())
        assertEquals(listOf(5), stored.favorites)
        assertEquals(listOf(4, 9, 8, 7, 6, 5, 3, 2), stored.recent)
        assertEquals(1.3, stored.walkingSpeed)
    }
}
