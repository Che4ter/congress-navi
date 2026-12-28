package app.congressnavi.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.Position
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath

class RepositoriesTest {
    private val server = MockWebServer()
    private val requests = mutableListOf<Pair<String, String>>()
    private var version = "bcg_tqoa5u"
    private var locations = "[]"
    private var route = MockResponse(body = """{"result":{}}""")
    private var unchanged = 0
    private var isBlocked = false
    private var located = MockResponse(body = """{"location":null,"precision":null,"suggested_peers":[]}""")
    private var sessions = 0

    /** The next question finds its session gone. */
    private var isExpired = false

    /** A Wi-Fi that shows its own page first. */
    private var isPortal = false

    /** c3nav gives the lists the version of the whole map, which is often ahead of the one in «updates». */
    private var listVersion = "l1"
    private var english: MockResponse? = null
    private var control = MockResponse(body = """{"result":{}}""")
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
                if (isPortal) return MockResponse(body = "<html>")
                if (path == "auth/session/") return MockResponse(body = """{"key":"session:${++sessions}"}""")
                if (path == "positioning/locate/" && request.headers["X-API-Key"] == "session:$sessions" && !isBlocked && !isExpired) return located
                isExpired = false
                if (isBlocked || request.headers["X-API-Key"] != "anonymous") return MockResponse(code = 403)
                return when (path) {
                    "updates/fetch/" -> MockResponse(body = """{"last_map_update":"$version","user_data":{}}""")
                    "map/locations/" -> {
                        val tag = "\"json:${request.headers["Accept-Language"]}:$listVersion\""
                        val special = english.takeIf { request.headers["Accept-Language"] == "en" }
                        if (special != null) {
                            special
                        } else if (request.headers["If-None-Match"] == tag) {
                            unchanged++
                            MockResponse(code = 304)
                        } else {
                            MockResponse.Builder().body(locations).setHeader("ETag", tag).build()
                        }
                    }
                    "routing/route/" -> if ("\"destination\":867," in requests.last().second) control else route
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

    private val accessPoint = AccessPoint("aa:bb:cc:00:00:01", "40C3", -61, 5500, name = "ap-7", distance = 8.5, distanceSpread = 0.4)

    private fun answerAt(level: Int, precision: String) = MockResponse(
        body = """{"location":{"id":"c:0:120.5:300.25","level":$level,"geometry":{"type":"Point","coordinates":[120.5,300.25]}},""" +
            """"precision":$precision,"suggested_peers":[{"bssid":"AA:BB:CC:00:00:02","frequencies":[5500]}]}""",
    )

    @Test
    fun locate_knownAccessPoints_givesThePosition() = runBlocking {
        val location = container().location
        located = answerAt(level = 2, precision = "6.5")
        assertEquals(Located.Here(Position(MapPoint(120.5, 300.25, Level.Ground), 6.5)), location.locate(listOf(accessPoint)))
        assertEquals(setOf("aa:bb:cc:00:00:02"), location.suggested)
    }

    /** Nothing about time, phone or visitor. */
    @Test
    fun locate_sendsOnlyTheAccessPoints() = runBlocking {
        container().location.locate(listOf(accessPoint, AccessPoint("aa:bb:cc:00:00:03", "40C3-open", -70, 2412)))
        val expected = """{"wifi_peers":[{"bssid":"aa:bb:cc:00:00:01","ssid":"40C3","rssi":-61,"frequency":5500,"supports80211mc":false,""" +
            """"ap_name":"ap-7","distance":8.5,"distance_sd":0.4},""" +
            """{"bssid":"aa:bb:cc:00:00:03","ssid":"40C3-open","rssi":-70,"frequency":2412,"supports80211mc":false}],"ibeacon_peers":[]}"""
        assertEquals(expected, requests.last { it.first == "positioning/locate/" }.second)
    }

    /** c3nav gives no precision if it only knows how loud the access points are. */
    @Test
    fun locate_unknownPrecision_isVague() = runBlocking {
        located = answerAt(level = 214, precision = "null")
        assertEquals(Located.Here(Position(MapPoint(120.5, 300.25, Level.First), 15.0)), container().location.locate(listOf(accessPoint)))
    }

    @Test
    fun locate_unknownAccessPoints_isUnknown() = runBlocking {
        assertEquals(Located.Unknown, container().location.locate(listOf(accessPoint)))
    }

    @Test
    fun locate_twice_usesOneSession() = runBlocking {
        val location = container().location
        repeat(2) { location.locate(listOf(accessPoint)) }
        assertEquals(1, asked("auth/session/"))
    }

    @Test
    fun locate_sessionEnded_asksForANewOne() = runBlocking {
        val location = container().location
        location.locate(listOf(accessPoint))
        isExpired = true
        assertEquals(Located.Unknown, location.locate(listOf(accessPoint)))
        assertEquals(2, asked("auth/session/"))
    }

    @Test
    fun locate_refused_leavesTheServerAlone() = runBlocking {
        isBlocked = true
        val location = container().location
        assertEquals(Located.Failed("http 403"), location.locate(listOf(accessPoint)))
        assertEquals(Located.Failed("pause"), location.locate(listOf(accessPoint)))
        assertEquals(1, asked("positioning/locate/"))
    }

    /** On the way half a minute without Wi-Fi is long, and a single error says little. */
    @Test
    fun locate_oneError_asksAgainAfterAShortPause() = runBlocking {
        val location = container().location
        located = MockResponse(code = 500)
        assertEquals(Located.Failed("http 500"), location.locate(listOf(accessPoint)))
        now += 9.seconds
        assertEquals(Located.Failed("pause"), location.locate(listOf(accessPoint)))
        now += 7.seconds
        assertEquals(Located.Failed("http 500"), location.locate(listOf(accessPoint)))
        now += 16.seconds
        assertEquals(Located.Failed("pause"), location.locate(listOf(accessPoint)))
    }

    @Test
    fun locate_overloaded_keepsTheLongPause() = runBlocking {
        val location = container().location
        for (code in listOf(429, 502, 503, 504)) {
            located = MockResponse(code = code)
            assertEquals(Located.Failed("http $code"), location.locate(listOf(accessPoint)))
            now += 29.seconds
            assertEquals(Located.Failed("pause"), location.locate(listOf(accessPoint)))
            now += 1.hours
            located = MockResponse(body = """{"location":null,"precision":null,"suggested_peers":[]}""")
            assertEquals(Located.Unknown, location.locate(listOf(accessPoint)))
        }
    }

    @Test
    fun locate_withoutNetwork_saysSoAndNeedsNoPause() = runBlocking {
        server.close()
        val location = container().location
        repeat(2) { assertEquals(Located.Failed("network"), location.locate(listOf(accessPoint))) }
    }

    @Test
    fun wifiPositioning_isKept() = runBlocking {
        val settings = container().settings
        assertEquals(null, settings.settings.first().wifiPositioning)
        settings.update { it.copy(wifiPositioning = false) }
        assertEquals(false, settings.settings.first().wifiPositioning)
    }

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
    fun refresh_everyQuarterOfAnHour_onlyAsksForTheVersion() = runBlocking {
        locations = manyPlaces()
        val places = container().places
        assertEquals(RefreshResult.Updated, places.refresh())
        assertEquals(now, places.data.value.confirmedAt)
        val confirmedAt = now
        now += 14.minutes
        places.refresh()
        assertEquals(1, asked("updates/fetch/"))
        now += 2.minutes
        version = "new"
        assertEquals(RefreshResult.Unchanged, places.refresh())
        assertEquals(2, asked("updates/fetch/"))
        // Too soon for the lists, although the map is new.
        assertEquals(2, asked("map/locations/"))
        assertEquals("new" to confirmedAt, places.data.value.let { it.version to it.confirmedAt })
    }

    @Test
    fun refresh_newVersion_loadsThePlacesAfterHalfAnHour() = runBlocking {
        locations = manyPlaces()
        val places = container().places
        places.refresh()
        now += 31.minutes
        assertEquals(RefreshResult.Unchanged, places.refresh())
        assertEquals(2, asked("map/locations/"))
        version = "new"
        listVersion = "l2"
        locations = manyPlaces(x = 310)
        now += 16.minutes
        assertEquals(RefreshResult.Updated, places.refresh())
        assertEquals(4, asked("map/locations/"))
        assertEquals(310.0, places.data.value.places.first().point.x)
    }

    /** Only for them the way may be wrong, whatever else changed in c3nav. */
    @Test
    fun newerThanMap_placesOfThePack_areNot() = runBlocking {
        val places = container().places
        places.load()
        assertEquals(emptySet(), places.data.value.newerThanMap)
        locations = manyPlaces()
        places.refresh()
        assertEquals(places.data.value.places.map { it.id }.toSet(), places.data.value.newerThanMap)
    }

    @Test
    fun refresh_placesChangedWithoutNewVersion_areLoadedAfterSixHours() = runBlocking {
        locations = manyPlaces()
        val places = container().places
        places.refresh()
        locations = manyPlaces(x = 310)
        listVersion = "l2"
        now += 7.hours
        assertEquals(RefreshResult.Updated, places.refresh())
        assertEquals(310.0, places.data.value.places.first().point.x)
    }

    /** On the second day c3nav gave 49 assemblies new numbers, and their stars were gone. */
    @Test
    fun refresh_placeWithANewNumber_keepsItsStar() = runBlocking {
        val container = container()
        for (id in listOf(5, 1166, 1164)) container.settings.toggleFavorite(id)
        container.settings.addRecent(1164)
        locations = manyPlaces(renumbered = 2908 to AKTIVISMUS)
        container.places.refresh()
        val settings = container.settings.settings.first()
        assertEquals(listOf(2908, 1166, 5) to listOf(2908), settings.favorites to settings.recent)
    }

    /** The number was new before, but not in the app. */
    @Test
    fun refresh_newNumberChangesAgain_keepsItsStar() = runBlocking {
        locations = manyPlaces(renumbered = 5000 to "00000000-1111-2222-3333-444444444444")
        val container = container()
        container.places.refresh()
        container.settings.toggleFavorite(5000)
        locations = manyPlaces(renumbered = 6000 to "00000000-1111-2222-3333-444444444444")
        listVersion = "l2"
        now += 7.hours
        container.places.refresh()
        assertEquals(listOf(6000), container.settings.settings.first().favorites)
    }

    /** Up to 0.13.6 the app took the new list and forgot the star. */
    @Test
    fun load_starWithAnOldNumber_isFoundAgain() = runBlocking {
        locations = manyPlaces(renumbered = 2908 to AKTIVISMUS)
        val before = container()
        before.places.refresh()
        before.settings.update { it.copy(favorites = listOf(1164)) }
        val container = restarted()
        container.places.load()
        assertEquals(listOf(2908), container.settings.settings.first().favorites)
    }

    @Test
    fun refresh_sameList_isNotLoadedAgain() = runBlocking {
        locations = manyPlaces()
        container().places.refresh()
        now += 7.hours
        val places = restarted().places
        assertEquals(RefreshResult.Unchanged, places.refresh())
        assertEquals(2, unchanged)
        assertEquals(now, places.data.value.confirmedAt)
    }

    @Test
    fun refresh_byHandRightAfterTheStart_loadsTheLists() = runBlocking {
        locations = manyPlaces()
        val places = container().places
        places.refresh()
        now += 2.minutes
        listVersion = "l2"
        locations = manyPlaces(x = 310)
        assertEquals(RefreshResult.Updated, places.refresh(force = true))
        assertEquals(310.0, places.data.value.places.first().point.x)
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
    fun refresh_secondListFails_firstOneIsKept() = runBlocking {
        locations = manyPlaces()
        english = MockResponse(body = "<html>")
        container().places.refresh()
        assertEquals(2, asked("map/locations/"))
        // The next start must not ask again at once.
        val before = requests.size
        restarted().places.refresh()
        assertEquals(before, requests.size)
        english = null
        now += 7.hours
        assertEquals(RefreshResult.Updated, restarted().places.refresh())
        assertEquals(1, unchanged)
    }

    @Test
    fun refresh_screenLeftInTheMiddle_goesOn() = runBlocking {
        locations = manyPlaces()
        english = MockResponse.Builder().body(manyPlaces()).headersDelay(500, TimeUnit.MILLISECONDS).build()
        val places = container().places
        val visit = launch(Dispatchers.IO) { places.refresh(force = true) }
        withTimeout(5.seconds) { while (asked("map/locations/") < 2) delay(5) }
        visit.cancelAndJoin()
        withTimeout(5.seconds) { places.data.first { it.places.size == 200 } }
        assertEquals(RefreshResult.Unchanged, places.refresh(force = true))
    }

    @Test
    fun load_whileServerHangs_doesNotWait() = runBlocking {
        english = MockResponse.Builder().headersDelay(3, TimeUnit.SECONDS).build()
        locations = manyPlaces()
        val places = container().places
        val visit = launch(Dispatchers.IO) { places.refresh() }
        withTimeout(5.seconds) { while (asked("map/locations/") < 2) delay(5) }
        withTimeout(200) { places.load() }
        assertTrue(places.data.value.places.size > 950)
        visit.cancel()
    }

    @Test
    fun refresh_blockedApp_leavesTheServerAlone() = runBlocking {
        isBlocked = true
        val places = container().places
        repeat(20) {
            assertEquals(RefreshResult.Failed, places.refresh(force = true))
            now += 11.seconds
        }
        assertTrue(requests.size <= 4, "${requests.size}")
    }

    /** If the reference place is cut off, c3nav says no to everything. */
    @Test
    fun check_controlPlaceRefusedToo_isNoAnswer() = runBlocking {
        val container = container()
        container.places.load()
        route = MockResponse(body = """{"error":"Unreachable location."}""")
        control = route
        assertEquals(Reachability.Unknown, container.reachability.check(1720, stepFree = false))
        assertFalse(1720 in container.reachability.closed.first().always)
        control = MockResponse(body = """{"result":{}}""")
        assertEquals(Reachability.Closed, container.reachability.check(1720, stepFree = false))
        val before = asked("routing/route/")
        assertEquals(Reachability.Closed, container.reachability.check(1721, stepFree = false))
        assertEquals(before + 1, asked("routing/route/"))
    }

    @Test
    fun load_afterAppUpdate_ignoresOldDownload() = runBlocking {
        version = "new"
        locations = manyPlaces()
        container().places.refresh()
        val file = directory / "places.json"
        val text = FileSystem.SYSTEM.read(file) { readUtf8() }
        FileSystem.SYSTEM.write(file) { writeUtf8(text.replace(Regex(""""pack":"[^"]+""""), """"pack":"older"""")) }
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
        isPortal = true
        val places = container().places
        assertEquals(RefreshResult.Failed, places.refresh())
        val before = requests.size
        assertEquals(RefreshResult.Failed, places.refresh(force = true))
        assertEquals(before, requests.size)
        isPortal = false
        locations = manyPlaces()
        now += 11.seconds
        assertEquals(RefreshResult.Updated, places.refresh(force = true))
    }

    @Test
    fun refresh_restartedAfterAMinute_doesNotAskAgain() = runBlocking {
        locations = manyPlaces()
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
        assertTrue(places.data.value.places.size > 950)
        now += 16.minutes
        assertEquals(RefreshResult.Failed, places.refresh())
        assertEquals(2, asked("updates/fetch/"))
        assertEquals(1, asked("map/locations/"))
    }

    @Test
    fun check_slowAnswer_isKeptForLater() = runBlocking {
        val container = container()
        container.places.load()
        route = MockResponse.Builder().body("""{"error":"Unreachable location."}""").headersDelay(2500, TimeUnit.MILLISECONDS).build()
        assertEquals(Reachability.Unknown, container.reachability.check(1720, stepFree = false))
        withTimeout(5.seconds) { container.reachability.closed.first { 1720 in it.always } }
        assertEquals(Reachability.Closed, container.reachability.check(1720, stepFree = false))
        assertEquals(1, requests.count { "\"destination\":1720," in it.second })
    }

    @Test
    fun closed_newVersion_staysLikelyUntilAsked() = runBlocking {
        version = "new"
        locations = manyPlaces()
        val container = container()
        container.places.refresh()
        assertFalse(133 in container.reachability.closed.first().always)
        assertTrue(133 in container.reachability.closed.first().likely)
        assertEquals(Reachability.Open, container.reachability.check(133, stepFree = false))
        assertFalse(133 in container.reachability.closed.first().likely)
    }

    /** With [renumbered] there is one more place, with a number and what the hub calls it. */
    private fun manyPlaces(x: Int = 300, renumbered: Pair<Int, String>? = null): String {
        val places = List(200) { """{"locationtype":"area","id":${it + 1},"slug":"p$it","title":"Place $it","point":[2,$x,300]}""" }
        return (places + listOfNotNull(renumbered?.let { (id, key) -> """{"locationtype":"poi","id":$id,"title":"Star","add_search":"$key","point":[2,$x,300]}""" })).toString()
    }

    private companion object {
        /** The place 1164 in the app has this name in the hub. */
        const val AKTIVISMUS = "7f0974a4-ee38-42bb-9750-ad5f2664f4b9"
    }

    /** A second container on the same files, as after a restart. */
    private suspend fun restarted(): DataContainer {
        // The file may only be open once.
        scope.coroutineContext.job.cancelAndJoin()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return container()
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
        assertTrue(1721 in container.reachability.closed.first().always)
    }

    @Test
    fun check_noWayWithoutStairs_closesOnlyThat() = runBlocking {
        val container = container()
        container.places.load()
        route = MockResponse(body = """{"error":"Unreachable location."}""")
        assertEquals(Reachability.Closed, container.reachability.check(1721, stepFree = true))
        val closed = container.reachability.closed.first()
        assertTrue(closed.isClosed(1721, stepFree = true))
        assertFalse(closed.isClosed(1721, stepFree = false))
        assertTrue(1721 in closed.refused(stepFree = true))
        assertFalse(1721 in closed.refused(stepFree = false))
    }

    @Test
    fun check_serverError_isUnknown() = runBlocking {
        val container = container()
        container.places.load()
        for (broken in listOf(MockResponse(code = 500), MockResponse(code = 429), MockResponse(body = "<html>"), MockResponse(body = "{}"))) {
            route = broken
            assertEquals(Reachability.Unknown, container.reachability.check(1720, stepFree = false))
            // Past the pause that follows each failure.
            now += 1.hours
        }
        assertEquals(4, asked("routing/route/"))
        assertFalse(1720 in container.reachability.closed.first().always)
    }

    @Test
    fun check_closedInPack_needsNoNetwork() = runBlocking {
        val container = container()
        container.places.load()
        assertEquals(Reachability.Closed, container.reachability.check(133, stepFree = false))
        assertEquals(emptyList(), requests)
    }

    /** Somebody added the stairs there by hand, so the no of c3nav does not count. */
    @Test
    fun check_openInPack_asksNobody() = runBlocking {
        val container = container()
        container.places.load()
        assertEquals(Reachability.Open, container.reachability.check(2897, stepFree = false))
        assertEquals(emptyList(), requests)
    }

    /** Version 0.13.2 still asked c3nav and kept the no. */
    @Test
    fun closed_oldNoForAPlaceOpenInPack_doesNotCount() = runBlocking {
        val before = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        PreferenceDataStoreFactory.createWithPath(scope = before) { directory / "settings.preferences_pb" }.edit {
            it[stringPreferencesKey("reachability")] = "$version 2897:false:false 1720:false:false"
        }
        before.coroutineContext.job.cancelAndJoin()
        val container = container()
        container.places.load()
        container.places.refresh()
        val closed = container.reachability.closed.first { 1720 in it.always }
        assertFalse(2897 in closed.always)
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

    /** Up to 0.13.2 the app could learn places. What it wrote down then says where the visitor was. */
    @Test
    fun map_placesLearnedByAnOldVersion_areDeleted() = runBlocking {
        val old = listOf("learned-places.json", "learned-places.json.part").map { directory / it }
        for (file in old) FileSystem.SYSTEM.write(file) { writeUtf8("[]") }
        container().map()
        assertEquals(emptyList(), old.filter(FileSystem.SYSTEM::exists))
    }

    @Test
    fun settings_changes_surviveRestart() = runBlocking {
        val settings = container().settings
        assertEquals(Settings(), settings.settings.first())
        settings.update { it.copy(quickCategories = listOf(PlaceCategory.Shop) + it.quickCategories.take(3), stepFree = true, allNames = true, zoomButtons = true, turnsAlong = false, onWheels = true, simpleFont = true, walkingSpeed = 1.3) }
        settings.toggleFavorite(5)
        val spots = listOf(MapPoint(147.25, 430.0, Level.Mezzanine), MapPoint(300.0, 250.5, Level.Ground))
        settings.saveFavorite(spots[0], "Zelt, 100%2C = hier\n ")
        settings.saveFavorite(spots[1], "")
        repeat(10) { settings.addRecent(it) }
        settings.addRecent(4)
        val restarted = restarted().settings
        val stored = restarted.settings.first()
        assertEquals(PlaceCategory.Shop, stored.quickCategories.first())
        assertEquals(listOf(5), stored.favorites)
        assertEquals(listOf(FavoriteSpot(spots[1]), FavoriteSpot(spots[0], "Zelt, 100%2C = hier")), stored.favoriteSpots)
        restarted.saveFavorite(spots[0], "Bett")
        assertEquals(listOf("", "Bett"), restarted.settings.first().favoriteSpots.map { it.name })
        restarted.removeFavorite(spots[0])
        assertEquals(listOf(FavoriteSpot(spots[1])), restarted.settings.first().favoriteSpots)
        assertEquals(listOf(4, 9, 8, 7, 6, 5, 3, 2), stored.recent)
        assertEquals(1.3, stored.walkingSpeed)
    }
}
