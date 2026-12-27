package app.congressnavi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FingerprintsTest {
    private val names = listOf("a", "b", "c", "d", "e", "f")

    private fun heard(vararg rssi: Int, distance: Double? = null) =
        rssi.withIndex().associate { (i, value) -> names[i] to Signal(value, distance.takeIf { i == 0 }) }

    private fun at(x: Double, signals: Map<String, Signal>, level: Level = Level.Ground) = Fingerprint(Position(MapPoint(x, 100.0, level), 4.0), signals)

    private val bar = at(100.0, heard(-55, -60, -65, -70, -75, -80))
    private val upstairs = at(101.0, heard(-75, -80, -60, -55, -62, -85), Level.First)

    @Test
    fun signals_severalNetworks_countOncePerBand() {
        fun point(bssid: String, rssi: Int, mhz: Int, distance: Double? = null) = AccessPoint(bssid, "40C3", rssi, mhz, name = "AP1", distance = distance)
        val signals = listOf(point("1", -60, 2432), point("2", -58, 2432), point("3", -70, 5805, 16.0), point("4", -69, 5805)).signals()
        assertEquals(mapOf("AP1 2" to Signal(-58), "AP1 5" to Signal(-69, 16.0)), signals)
    }

    @Test
    fun recognise_samePlace_findsItWithItsFloor() {
        val prints = listOf(bar, upstairs)
        assertEquals(bar.position.point, prints.recognise(heard(-57, -58, -68, -70, -78, -82))?.point)
        assertEquals(upstairs.position.point, prints.recognise(heard(-73, -82, -61, -58, -60, -84))?.point)
    }

    @Test
    fun recognise_missesAQuietOne_findsThePlace() {
        val some = bar.signals - "f"
        assertEquals(bar.position.point, listOf(bar).recognise(some)?.point)
    }

    @Test
    fun recognise_somewhereElse_saysNothing() {
        assertNull(listOf(bar).recognise(upstairs.signals))
        assertNull(emptyList<Fingerprint>().recognise(bar.signals))
    }

    @Test
    fun recognise_fewSignals_saysNothing() {
        assertNull(listOf(bar).recognise(heard(-55, -60, -65)))
    }

    @Test
    fun recognise_betweenTwoPlaces_isInTheMiddle() {
        val found = assertNotNull(listOf(bar, at(110.0, bar.signals)).recognise(bar.signals))
        assertEquals(105.0, found.point.x, 0.01)
        assertTrue(found.accuracy >= 5.0)
    }

    @Test
    fun recognise_twoFloorsSoundTheSame_saysNothing() {
        assertNull(listOf(bar, at(100.0, bar.signals, Level.First)).recognise(bar.signals))
    }

    @Test
    fun recognise_measuredDistanceChanged_isLessSureOrSaysNothing() {
        val print = at(100.0, heard(-55, -60, -65, -70, distance = 10.0))
        assertEquals(12.0, listOf(print).recognise(heard(-55, -60, -65, -70, distance = 22.0))?.accuracy)
        assertNull(listOf(print).recognise(heard(-55, -60, -65, -70, distance = 40.0)))
    }

    @Test
    fun learn_contradiction_replacesTheOldOne() {
        val right = at(100.0, bar.signals, Level.First)
        assertEquals(listOf(upstairs, right), listOf(bar, upstairs).learn(right))
    }

    @Test
    fun learn_sameSpotAgain_keepsBoth() {
        assertEquals(2, listOf(bar).learn(at(101.0, bar.signals)).size)
    }

    @Test
    fun learn_fewSignals_ignoresThem() {
        assertEquals(listOf(bar), listOf(bar).learn(at(200.0, heard(-55, -60, -65))))
    }

    @Test
    fun agree_closeAndPrecise_only() {
        val steps = Position(MapPoint(100.0, 100.0, Level.Ground), 6.0)
        fun wifi(x: Double, accuracy: Double = 8.0, level: Level = Level.Ground) = Position(MapPoint(x, 100.0, level), accuracy)
        assertTrue(agree(steps, wifi(107.0)))
        assertFalse(agree(steps, wifi(109.0)))
        assertFalse(agree(steps, wifi(101.0, accuracy = 15.0)))
        assertFalse(agree(steps.copy(accuracy = 12.0), wifi(101.0)))
        assertFalse(agree(steps, wifi(101.0, level = Level.First)))
    }
}
