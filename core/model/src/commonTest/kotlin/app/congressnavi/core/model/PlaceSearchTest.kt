package app.congressnavi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceSearchTest {
    private val places = listOf(
        place("Barebox", PlaceKind.Project),
        place("A1 barrierefreies WC", PlaceKind.AccessibleWc, x = 2.0, area = "barrierefreies WC"),
        place("Hack-Bar e.V.", PlaceKind.Assembly, x = 1.0, area = "Assembly"),
        place("uptime Bar", PlaceKind.Bar, x = 9.0, area = "Bar"),
        place("DDoS Bar", PlaceKind.Bar, x = 3.0, area = "Bar"),
        place("Küche für alle", PlaceKind.Food, grid = "12K"),
    )

    private fun search(query: String) = PlaceIndex(places).search(query) { it.point.x }.map { it.name.de }

    @Test
    fun search_bar_listsBarsFirst() =
        assertEquals(listOf("DDoS Bar", "uptime Bar", "Hack-Bar e.V.", "Barebox", "A1 barrierefreies WC"), search("bar"))

    @Test
    fun search_gridSquare_findsPlace() = assertEquals(listOf("Küche für alle"), search("12k"))

    @Test
    fun search_withoutUmlaut_findsPlace() = assertEquals(listOf("Küche für alle"), search("kuche"))

    @Test
    fun search_accentsOfOtherLanguages_areIgnored() = assertEquals(listOf("Küche für alle"), search("kùčhe"))

    @Test
    fun search_twoWords_needsBoth() = assertEquals(listOf("uptime Bar"), search("bar upt"))

    @Test
    fun search_onlyPunctuation_isEmpty() = assertEquals(emptyList(), search(" - "))
}
