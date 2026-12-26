package app.congressnavi.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class MapPointTest {
    @Test
    fun planBearingOf_trueNorth_pointsUpLeft() = assertEquals(323.08, planBearingOf(0.0), 0.01)

    @Test
    fun turnDegrees_acrossTop_takesShortWay() {
        assertEquals(20.0, turnDegrees(350.0, 10.0), 1e-9)
        assertEquals(-20.0, turnDegrees(10.0, 350.0), 1e-9)
    }

    @Test
    fun bearingTo_rightNeighbour_isNinety() =
        assertEquals(90.0, MapPoint(0.0, 0.0, Level.Ground).bearingTo(MapPoint(5.0, 0.0, Level.Ground)), 1e-9)
}
