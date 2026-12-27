package app.congressnavi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapLinkTest {
    private fun slug(value: String) = LinkTarget.Slug(value)

    @Test
    fun parse_placeLink_returnsSlug() {
        for (link in listOf("/l/uptime-bar/", "/l/uptime-bar", "/o/uptime-bar/", "/l/uptime-bar/details/@0,120.5,300,4", "/embed/l/uptime-bar/?x=1#y")) {
            assertEquals(MapLink(slug("uptime-bar")), parseMapLink("https://40c3.c3nav.de$link"), link)
        }
    }

    @Test
    fun parse_routeLink_returnsBothEnds() =
        assertEquals(MapLink(slug("access"), from = slug("1674")), parseMapLink("https://40C3.c3nav.de/r/1674/access/options/"))

    @Test
    fun parse_ownScheme_readsOptions() = assertEquals(
        MapLink(slug("access"), from = slug("ha1"), stepFree = true, startsAt = 1_798_365_600),
        parseMapLink("congressnavi://to/access?from=ha1&free=1&start=1798365600"),
    )

    @Test
    fun parse_coordinate_isClampedToPlan() = assertEquals(
        MapLink(LinkTarget.Spot(MapPoint(765.0, 300.5, Level.Mezzanine))),
        parseMapLink("https://40c3.c3nav.de/l/c:z:99999:300.5/"),
    )

    @Test
    fun parse_foreignOrBrokenLinks_returnsNull() {
        val broken = listOf(
            "", "hello", "https://evil.example/l/access/", "https://40c3.c3nav.de.evil.example/l/access/",
            "https://evil.example@40c3.c3nav.de/l/access/", "https://40c3.c3nav.de/editor/", "https://40c3.c3nav.de/access/token",
            "https://40c3.c3nav.de/l/", "https://40c3.c3nav.de/l/a%20b/", "https://40c3.c3nav.de/l/${"a".repeat(101)}/",
            "https://40c3.c3nav.de/l/c:0:NaN:1/", "https://40c3.c3nav.de/l/c:9:1:1/", "congressnavi://to/", "congressnavi://edit/access",
            "congressnavi://to/a/b", "javascript://to/access", "congressnavi://to/access?" + "x".repeat(600),
        )
        for (link in broken) assertNull(parseMapLink(link), link)
    }

    @Test
    fun parse_brokenStartTime_isIgnored() {
        for (start in listOf("-5", "0", "soon", "99999999999999999999", "9999999999999")) {
            assertEquals(MapLink(slug("access")), parseMapLink("congressnavi://to/access?start=$start"), start)
        }
    }

    @Test
    fun ownLink_isReadAgain() {
        val place = Place(1, "ddos-bar", LocalizedText("DDoS Bar", "DDoS Bar"), LocalizedText("", ""), PlaceKind.Bar, MapPoint(1.0, 2.0, Level.Ground))
        assertEquals(MapLink(LinkTarget.Slug("ddos-bar"), stepFree = true, startsAt = 1_798_800_000), parseMapLink(place.ownLink(stepFree = true, startsAt = 1_798_800_000)))
        assertEquals(MapLink(LinkTarget.Slug("ddos-bar")), parseMapLink(place.ownLink(stepFree = false, startsAt = null)))
    }

    @Test
    fun webLink_ofSpot_isReadAgain() {
        val link = MapPoint(251.234567, 300.0, Level.Mezzanine).webLink()
        assertEquals("https://40c3.c3nav.de/l/c:z:251.23:300.0/", link)
        assertEquals(MapLink(LinkTarget.Spot(MapPoint(251.23, 300.0, Level.Mezzanine))), parseMapLink(link))
    }

    @Test
    fun find_textWithLink_returnsFirst() {
        val text = "Treffen hier: https://example.org/l/x/ oder https://40c3.c3nav.de/l/uptime-bar/. Bis gleich!"
        assertEquals(MapLink(slug("uptime-bar")), findMapLink(text))
        assertNull(findMapLink("Kein Link"))
    }
}
