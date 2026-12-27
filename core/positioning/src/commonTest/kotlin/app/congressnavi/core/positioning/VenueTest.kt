package app.congressnavi.core.positioning

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VenueTest {
    @Test
    fun isAway_inTheHalls_isFalse() = assertFalse(isAway(53.5630, 9.9740, 20.0))

    @Test
    fun isAway_otherCity_isTrue() {
        assertTrue(isAway(52.5200, 13.4050, 2_000.0))
        assertTrue(isAway(47.3769, 8.5417, 2_000.0))
    }

    /** The main station is 2.1 kilometres away. An approximate location cannot tell it from the venue. */
    @Test
    fun isAway_mainStation_dependsOnTheAccuracy() {
        assertTrue(isAway(53.5527, 10.0066, 100.0))
        assertFalse(isAway(53.5527, 10.0066, 2_000.0))
    }
}
