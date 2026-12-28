package app.congressnavi.core.positioning

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.VAGUE_METRES
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.model.planBearingOf
import app.congressnavi.core.model.turnDegrees
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class SensorPositioningTest {
    private class FakeSensors : MotionSensors {
        var time = 0L
        var report: ((Measurement) -> Unit)? = null
        var countsSteps = true

        override fun start(onMeasurement: (Measurement) -> Unit): Boolean {
            report = onMeasurement
            return countsSteps
        }

        override fun stop() {
            report = null
        }

        override fun now() = time
    }

    private val sensors = FakeSensors()
    private val positioning = SensorPositioning(sensors)
    private val grid = WalkGrid(200, 200, 0.0, 100.0, 0.5, Level.entries.associateWith { BooleanArray(200 * 200) { true } })

    /** An escalator next to the start and one from there to the next floors. */
    private val links = listOf(
        FloorLink(LinkKind.Escalator, MapPoint(22.0, 50.0, Level.Ground), MapPoint(40.0, 50.0, Level.First), 20.0),
        FloorLink(LinkKind.Stairs, MapPoint(45.0, 50.0, Level.First), MapPoint(45.0, 60.0, Level.Third), 20.0),
    )
    private val start = Position(MapPoint(20.0, 50.0, Level.Ground), 3.0)

    private fun report(measurement: Measurement) = checkNotNull(sensors.report)(measurement)

    private fun compass(degrees: Double, field: Double = 49.0) = Measurement.Compass(sensors.time, degrees, field, 49.0)

    private fun turn(degrees: Double, tilt: Double = 30.0) = Measurement.Turn(sensors.time, Attitude(matrix(degrees, tilt), 0))

    @Test
    fun lastKnown_whileStepsCount_isNew() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        sensors.time = 20 * 60_000L
        assertEquals(KnownPosition(start, Duration.ZERO, bySteps = false), positioning.lastKnown(followsSteps = true))
    }

    @Test
    fun lastKnown_afterStop_growsOldAndIsForgotten() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        sensors.time = 60_000
        positioning.stop()
        sensors.time += 15 * 60_000
        assertEquals(15.minutes, positioning.lastKnown(followsSteps = true)?.age)
        sensors.time++
        assertNull(positioning.lastKnown(followsSteps = true))
    }

    /** Nobody counts the steps of somebody who rolls, so the position may be wrong although the app is open. */
    @Test
    fun lastKnown_withoutSteps_countsFromTheLastTap() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        sensors.time = 5 * 60_000L
        assertEquals(5.minutes, positioning.lastKnown(followsSteps = false)?.age)
        sensors.countsSteps = false
        positioning.start(grid, links)
        assertEquals(5.minutes, positioning.lastKnown(followsSteps = true)?.age)
    }

    @Test
    fun forget_whileWalking_knowsNothingUntilTheNextPosition() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        positioning.forget()
        assertNull(positioning.position.value)
        report(Measurement.Step(sensors.time))
        assertNull(positioning.position.value)
        positioning.setPosition(start)
        assertEquals(start, positioning.position.value)
    }

    private fun walk(steps: Int) = repeat(steps) {
        sensors.time += 500
        report(Measurement.Step(sensors.time))
    }

    /** Steel in the halls often fools the compass for minutes. */
    @Test
    fun step_withoutCompassOnTheWay_followsTheWay() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        positioning.expect(90.0)
        walk(30)
        val position = checkNotNull(positioning.position.value)
        assertTrue(position.point.x - start.point.x in 12.0..22.0, "$position")
        assertTrue(abs(position.point.y - start.point.y) < 4, "$position")
    }

    @Test
    fun step_withoutCompassAndWay_staysAndGetsVague() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        positioning.expect(90.0)
        positioning.expect(null)
        walk(30)
        val position = checkNotNull(positioning.position.value)
        assertTrue(position.point.planDistanceTo(start.point) < 3, "$position")
        assertTrue(position.accuracy > 15, "$position")
    }

    private val byWifi = Position(MapPoint(28.0, 50.0, Level.Ground), 15.0)

    @Test
    fun correct_unknownPosition_takesTheFix() {
        positioning.start(grid, links)
        positioning.correct(byWifi, isAsked = false)
        assertEquals(byWifi, positioning.position.value)
        assertEquals(true, positioning.lastKnown(followsSteps = true)?.byWifi)
    }

    @Test
    fun correct_afterTheVisitorSaidWhereTheyAre_hardlyMoves() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        positioning.correct(byWifi, isAsked = false)
        assertTrue(checkNotNull(positioning.position.value).point.planDistanceTo(start.point) < 1.5)
    }

    /** One wrong answer should not throw anybody across the hall, but two in a row are right. */
    @Test
    fun correct_farAway_countsTheSecondTime() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        val far = Position(MapPoint(80.0, 50.0, Level.Ground), 15.0)
        positioning.correct(far, isAsked = false)
        assertEquals(start.point, positioning.position.value?.point)
        positioning.correct(far, isAsked = false)
        assertEquals(far, positioning.position.value)
    }

    /** On a real walk the steps seemed to lead south while Wi-Fi heard it go north. */
    @Test
    fun correct_farAwayWhileStepsLeadTheWrongWay_countsTheSecondTime() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        assertFalse(positioning.correct(Position(MapPoint(60.0, 20.0, Level.Ground), 5.0), isAsked = false))
        repeat(20) {
            sensors.time += 500
            report(turn(0.0))
            report(compass(0.0))
            report(Measurement.Step(sensors.time))
        }
        val behind = assertNotNull(positioning.heading.value) + 180
        val next = MapPoint(60.0, 20.0, Level.Ground).let { it.copy(x = it.x + 12 * sin(behind * PI / 180), y = it.y + 12 * cos(behind * PI / 180)) }
        assertTrue(positioning.correct(Position(next, 5.0), isAsked = false))
        assertEquals(next, positioning.position.value?.point)
    }

    /** In front of an escalator two wrong answers 60 metres apart threw a visitor into the next room. */
    @Test
    fun correct_twoThatContradictEachOther_countsNeither() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        assertFalse(positioning.correct(Position(MapPoint(80.0, 20.0, Level.Ground), 15.0), isAsked = false))
        assertFalse(positioning.correct(Position(MapPoint(80.0, 80.0, Level.Ground), 15.0), isAsked = false))
        assertTrue(positioning.correct(Position(MapPoint(85.0, 78.0, Level.Ground), 15.0), isAsked = false))
    }

    @Test
    fun correct_floorBelowDuringTheRide_isIgnored() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(6) { it * 0.35 }
        assertFalse(positioning.correct(byWifi, isAsked = false))
        height(6) { 2.1 + it * 0.35 }
        assertEquals(Level.First, positioning.position.value?.point?.level)
        assertFalse(positioning.correct(byWifi, isAsked = true))
        height(20) { (4.2 + it * 0.35).coerceAtMost(7.0) }
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    /** Wi-Fi told three times on a real ride that the escalator was somewhere else, but the app did not listen. */
    @Test
    fun correct_floorAheadElsewhereDuringTheRide_movesToTheStairsThere() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(6) { it * 0.35 }
        val elsewhere = Position(MapPoint(start.point.x + 60, start.point.y, Level.First), 10.0)
        val answers = List(3) { positioning.correct(elsewhere, isAsked = false) }
        assertEquals(listOf(false, false, true), answers)
        val here = checkNotNull(positioning.position.value).point
        assertEquals(Level.Ground, here.level)
        assertTrue(here.planDistanceTo(elsewhere.point) < 10, "$here")
    }

    /** Somebody tried out another floor long ago, and that made the app deaf on the next escalator. */
    @Test
    fun correct_floorChosenLongAgo_stillMovesToOtherStairs() {
        positioning.start(grid, links)
        positioning.setPosition(start.copy(point = start.point.copy(level = Level.First)))
        positioning.setPosition(start)
        height(120) { 0.0 }
        height(6) { it * 0.35 }
        val elsewhere = Position(MapPoint(start.point.x + 60, start.point.y, Level.First), 10.0)
        assertEquals(listOf(false, false, true), List(3) { positioning.correct(elsewhere, isAsked = false) })
    }

    @Test
    fun restore_oldPosition_keepsAgeAndSource() {
        sensors.time = 3_600_000
        positioning.restore(KnownPosition(start, 10.minutes, bySteps = false, byWifi = true))
        assertEquals(KnownPosition(start, 10.minutes, bySteps = false, byWifi = true), positioning.lastKnown(followsSteps = false))
        sensors.time += 6 * 60_000
        assertNull(positioning.lastKnown(followsSteps = false))
    }

    /** Taktfahrplan took it for a new position as soon as the app counted steps again. */
    @Test
    fun restore_oldPositionWhileStepsCount_staysOld() {
        sensors.time = 3_600_000
        positioning.restore(KnownPosition(start, 10.minutes, bySteps = true))
        positioning.start(grid, links)
        assertEquals(10.minutes, positioning.lastKnown(followsSteps = true)?.age)
        sensors.time += 6 * 60_000
        assertNull(positioning.lastKnown(followsSteps = true))
    }

    @Test
    fun lastKnown_afterAPause_isOldUntilSomebodyKnowsBetter() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        fun pause(millis: Long) {
            positioning.stop()
            sensors.time += millis
            positioning.start(grid, links)
        }
        fun age() = positioning.lastKnown(followsSteps = true)?.age
        pause(10 * 60_000)
        assertEquals(10.minutes, age())
        sensors.time += 60_000
        pause(60_000)
        assertEquals(12.minutes, age())
        positioning.correct(start, isAsked = false)
        assertEquals(Duration.ZERO, age())
        pause(60_000)
        positioning.setPosition(start)
        assertEquals(Duration.ZERO, age())
    }

    /** A look at another app does not matter. */
    @Test
    fun lastKnown_afterAShortPause_isStillNew() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        positioning.stop()
        sensors.time += 30_000
        positioning.start(grid, links)
        sensors.time += 20 * 60_000
        assertEquals(Duration.ZERO, positioning.lastKnown(followsSteps = true)?.age)
    }

    /** Somebody asked for the first position on the escalator, and then the rest of the ride led them to the second floor. */
    @Test
    fun correct_firstPositionDuringTheRide_staysOnThatFloor() {
        positioning.start(grid, links)
        height(15) { 0.0 }
        height(16) { it * 0.35 }
        positioning.correct(start.copy(point = start.point.copy(level = Level.First)), isAsked = true)
        height(20) { (5.6 + it * 0.35).coerceAtMost(7.0) }
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    @Test
    fun correct_firstPositionStillBelowDuringTheRide_arrivesUpstairs() {
        positioning.start(grid, links)
        height(15) { 0.0 }
        height(8) { it * 0.35 }
        positioning.correct(start, isAsked = true)
        height(30) { (2.8 + it * 0.35).coerceAtMost(7.0) }
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    @Test
    fun correct_otherFloor_countsTheThirdTime() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        val above = Position(start.point.copy(level = Level.First), 15.0)
        repeat(2) { positioning.correct(above, isAsked = false) }
        assertEquals(Level.Ground, positioning.position.value?.point?.level)
        positioning.correct(above, isAsked = false)
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    /** Somebody who had the app closed for ten minutes may be anywhere, so the old position is no argument. */
    private val upstairs = Position(MapPoint(60.0, 20.0, Level.First), 15.0)

    private fun assertNear(point: MapPoint) {
        val here = assertNotNull(positioning.position.value).point
        assertEquals(point.level, here.level)
        assertTrue(here.planDistanceTo(point) < 3, "$here")
    }

    /** Wi-Fi agrees several times that the visitor is on the ground floor. */
    private fun confirmTheFloor() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        repeat(3) {
            height(seconds = 10) { 0.0 }
            positioning.correct(start, isAsked = false)
        }
    }

    /** On a real walk Wi-Fi heard the floor above three times. The app went there, and then refused the right floor for a minute. */
    @Test
    fun correct_otherFloorWithoutAClimb_movesButStaysOnTheFloor() {
        confirmTheFloor()
        repeat(3) {
            height(seconds = 10) { 0.0 }
            positioning.correct(upstairs, isAsked = false)
        }
        assertNear(upstairs.point.copy(level = Level.Ground))
    }

    @Test
    fun correct_otherFloorAgainAndAgain_countsAfterAll() {
        confirmTheFloor()
        repeat(7) {
            height(seconds = 10) { 0.0 }
            positioning.correct(upstairs, isAsked = false)
        }
        assertNear(upstairs.point)
    }

    /** Nobody knows what happened in the meantime. */
    @Test
    fun correct_otherFloorAfterAMinuteWithoutPressure_countsTheThirdTime() {
        confirmTheFloor()
        sensors.time += 61_000
        repeat(3) { positioning.correct(upstairs, isAsked = false) }
        assertEquals(upstairs.point, positioning.position.value?.point)
    }

    @Test
    fun correct_farAwayAfterALongPause_countsAtOnce() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        positioning.stop()
        sensors.time += 10 * 60_000
        positioning.start(grid, links)
        val far = Position(MapPoint(80.0, 50.0, Level.First), 15.0)
        assertTrue(positioning.correct(far, isAsked = false))
        assertEquals(far, positioning.position.value)
    }

    @Test
    fun correct_farAwayButAsked_countsAtOnce() {
        positioning.setPosition(start)
        positioning.start(grid, links)
        val far = Position(MapPoint(80.0, 50.0, Level.First), 15.0)
        positioning.correct(far, isAsked = true)
        assertEquals(far, positioning.position.value)
    }

    @Test
    fun setPosition_afterWifi_isFromTheVisitorAgain() {
        positioning.start(grid, links)
        positioning.correct(byWifi, isAsked = false)
        positioning.setPosition(start)
        assertEquals(false, positioning.lastKnown(followsSteps = true)?.byWifi)
    }

    @Test
    fun lastKnown_unknownPosition_isNull() = assertNull(positioning.lastKnown(followsSteps = true))

    @Test
    fun heading_trueNorth_isTurnedToThePlan() {
        positioning.start(grid, links)
        report(turn(70.0))
        report(compass(0.0))
        report(turn(72.0))
        assertEquals(planBearingOf(2.0), assertNotNull(positioning.heading.value), 0.01)
    }

    @Test
    fun heading_disturbedField_isIgnored() {
        positioning.start(grid, links)
        report(turn(0.0))
        report(compass(10.0))
        repeat(50) { report(compass(200.0, field = 90.0)) }
        report(turn(5.0))
        assertEquals(planBearingOf(15.0), assertNotNull(positioning.heading.value), 0.01)
    }

    @Test
    fun heading_disturbedForMinutes_becomesUnknown() {
        positioning.start(grid, links)
        report(turn(0.0))
        report(compass(10.0))
        sensors.time = 181_000
        report(compass(10.0, field = 90.0))
        report(turn(1.5))
        assertNull(positioning.heading.value)
    }

    @Test
    fun heading_noisyCompass_staysSteady() {
        positioning.start(grid, links)
        report(turn(0.0))
        repeat(60) { report(compass(if (it % 2 == 0) 10.0 else -10.0)) }
        report(turn(3.0))
        assertTrue(kotlin.math.abs(turnDegrees(planBearingOf(3.0), assertNotNull(positioning.heading.value))) < 5)
    }

    @Test
    fun steps_withHeading_moveThePosition() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        report(turn(0.0))
        // The top of the plan points to 36.92 degrees, so this looks to the right on the plan.
        report(compass(36.92 + 90))
        report(turn(1.5))
        repeat(10) { report(Measurement.Step(sensors.time)) }
        val position = assertNotNull(positioning.position.value)
        assertEquals(27.0, position.point.x, 1.5)
        assertEquals(50.0, position.point.y, 1.5)
    }

    @Test
    fun steps_withoutHeading_onlyGrowTheCircle() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        repeat(20) { report(Measurement.Step(sensors.time)) }
        val position = assertNotNull(positioning.position.value)
        assertTrue(position.accuracy > 12, "$position")
        assertTrue(position.point.planDistanceTo(start.point) < 5)
    }

    @Test
    fun position_afterLongPause_isVague() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        positioning.stop()
        sensors.time += 20_000
        positioning.start(grid, links)
        assertEquals(3.0, assertNotNull(positioning.position.value).accuracy, 0.8)
        positioning.stop()
        sensors.time += 300_000
        positioning.start(grid, links)
        assertEquals(60.0, assertNotNull(positioning.position.value).accuracy)
    }

    @Test
    fun pressure_escalatorUp_changesTheFloor() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        for (second in 0..60) {
            sensors.time = second * 1000L
            val metres = ((second - 15) * 0.35).coerceIn(0.0, 7.0)
            report(Measurement.Pressure(sensors.time, 1013.25 * (1 - metres / 44330).pow(5.255)))
        }
        assertEquals(Level.First, assertNotNull(positioning.position.value).point.level)
    }

    /** Feels [metres] of height for [seconds], a bit at a time. */
    private fun height(seconds: Int, metres: (Double) -> Double) = repeat(seconds * 5) {
        sensors.time += 200
        report(Measurement.Pressure(sensors.time, 1013.25 * (1 - metres((it + 1) / 5.0) / 44330).pow(5.255)))
    }

    @Test
    fun pressure_escalatorUp_endsAtItsUpperEnd() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(40) { (it * 0.35).coerceAtMost(7.0) }
        val position = assertNotNull(positioning.position.value)
        assertEquals(0.0, position.point.planDistanceTo(MapPoint(40.0, 50.0, Level.First)), 2.0)
        assertTrue(position.accuracy < 10, "$position")
    }

    /** At the end of the escalator it is too late to see where to go. */
    @Test
    fun pressure_halfwayUp_alreadyShowsTheNextFloor() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(16) { it * 0.35 }
        assertEquals(MapPoint(40.0, 50.0, Level.First).level, positioning.position.value?.point?.level)
        height(30) { (5.6 + it * 0.35).coerceAtMost(7.0) }
        assertEquals(0.0, assertNotNull(positioning.position.value).point.planDistanceTo(MapPoint(40.0, 50.0, Level.First)), 2.0)
    }

    /** Hardly any stairs have a door to the mezzanine, but the app showed it on the second half of the way up. */
    @Test
    fun pressure_halfwayUpStairs_showsTheFloorAtTheirEnd() {
        val stairs = listOf(FloorLink(LinkKind.Stairs, MapPoint(22.0, 50.0, Level.Ground), MapPoint(40.0, 50.0, Level.First), 20.0))
        positioning.start(grid, stairs)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(12) { it * 0.35 }
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    /** The air pressure needs some seconds to be steady. Only the steps from then on lead away from the stairs. */
    @Test
    fun steps_whileTheHeightSettles_leadAwayFromTheStairs() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(15) { 0.0 }
        fun walk(seconds: Int, metres: (Double) -> Double) = repeat(seconds) { second ->
            height(1) { metres(second + it) }
            report(turn(36.92 + 90))
            report(compass(36.92 + 90))
            repeat(2) { report(Measurement.Step(sensors.time)) }
        }
        walk(20) { it * 0.35 }
        val end = assertNotNull(positioning.position.value).point
        assertEquals(0.0, end.planDistanceTo(links.first().to), 2.0)
        walk(8) { 7.0 }
        assertEquals(40 + 16 * 0.7, assertNotNull(positioning.position.value).point.x, 3.0)
    }

    /** A real escalator got slow at half its height, and the app took that for the floor in between. */
    @Test
    fun pressure_escalatorPausesInBetween_isNoFloor() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(9) { it * 0.35 }
        height(8) { 3.15 }
        assertEquals(Level.First, positioning.position.value?.point?.level)
        height(30) { (3.15 + it * 0.35).coerceAtMost(7.0) }
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    /** Next to a real escalator there is an elevator to all floors. The app took its top floor when the escalator got slow. */
    @Test
    fun pressure_escalatorPausesNextToAnElevator_isNotOnTheTopFloor() {
        rideNextToTheElevator(pauseAt = 3.15, end = 7.0)
        assertEquals(Level.First, positioning.position.value?.point?.level)
    }

    @Test
    fun pressure_elevatorToTheTop_endsThere() {
        rideNextToTheElevator(pauseAt = 3.15, end = 13.0)
        assertEquals(Level.Third, positioning.position.value?.point?.level)
    }

    private fun rideNextToTheElevator(pauseAt: Double, end: Double) {
        val below = MapPoint(21.0, 50.0, Level.Ground)
        val elevator = listOf(Level.First, Level.Second, Level.Third).map { FloorLink(LinkKind.Elevator, below, below.copy(level = it), 3.0) }
        positioning.start(grid, links + elevator)
        positioning.setPosition(start)
        height(15) { 0.0 }
        height(9) { it * 0.35 }
        height(8) { pauseAt }
        assertEquals(Level.First, positioning.position.value?.point?.level)
        height(40) { (pauseAt + it * 0.35).coerceAtMost(end) }
    }

    /** The only stairs around tell better where the visitor is than the steps before. */
    @Test
    fun pressure_onlyStairsAround_makeThePositionPrecise() {
        positioning.start(grid, links)
        positioning.setPosition(start.copy(accuracy = 20.0))
        height(15) { 0.0 }
        height(40) { (it * 0.35).coerceAtMost(7.0) }
        assertTrue(assertNotNull(positioning.position.value).accuracy < 10)
    }

    /** Then the plan lacks the right ones, as it did for a staircase that somebody took at the congress. */
    @Test
    fun pressure_onlyStairsFarAway_staysInDoubt() {
        positioning.start(grid, links)
        positioning.setPosition(Position(MapPoint(22.0, 80.0, Level.Ground), 15.0))
        height(15) { 0.0 }
        height(40) { (it * 0.35).coerceAtMost(7.0) }
        assertTrue(assertNotNull(positioning.position.value).accuracy > 18)
    }

    @Test
    fun pressure_severalStairsAround_staysInDoubt() {
        val other = FloorLink(LinkKind.Stairs, MapPoint(20.0, 60.0, Level.Ground), MapPoint(20.0, 78.0, Level.First), 20.0)
        positioning.start(grid, links + other)
        positioning.setPosition(start.copy(accuracy = 20.0))
        height(15) { 0.0 }
        height(40) { (it * 0.35).coerceAtMost(7.0) }
        assertTrue(assertNotNull(positioning.position.value).accuracy > 24)
    }

    @Test
    fun pressure_changeFarFromAnyStairs_makesTheAppAsk() {
        positioning.start(grid, links)
        positioning.setPosition(Position(MapPoint(90.0, 90.0, Level.Ground), 3.0))
        height(15) { 0.0 }
        height(20) { 3.0 }
        assertTrue(assertNotNull(positioning.position.value).accuracy > VAGUE_METRES)
    }

    /** Behind the doors of hall A4 the air felt like three metres higher up, but there is no other floor. */
    @Test
    fun pressure_changeWhereNoOtherFloorIs_staysOnTheFloor() {
        val onlyGround = WalkGrid(200, 200, 0.0, 100.0, 0.5, mapOf(Level.Ground to BooleanArray(200 * 200) { true }))
        val far = Position(MapPoint(90.0, 10.0, Level.Ground), 3.0)
        positioning.setPosition(far)
        positioning.start(onlyGround, links)
        height(5) { 0.0 }
        height(16) { it / 16 * 3.5 }
        height(20) { 3.5 }
        assertEquals(far, positioning.position.value)
    }

    @Test
    fun climbs_twoFloorsInARow_followsBoth() {
        assertEquals(MapPoint(45.0, 60.0, Level.Third), links.climbs(start.point, Level.Third, 20.0).single().end)
        assertEquals(emptyList(), links.climbs(start.point.copy(level = Level.First), Level.Ground, 20.0))
        assertEquals(emptyList(), links.climbs(MapPoint(90.0, 90.0, Level.Ground), Level.First, 20.0))
    }

    /** The gyroscope is 70 degrees off, as after every start. Two positions from Wi-Fi tell where north is. */
    @Test
    fun heading_withoutCompass_comesFromStepsAndWifi() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        val east = 90.0
        fun walk(steps: Int) = repeat(steps) {
            sensors.time += 550
            report(turn(east - 70))
            report(Measurement.Step(sensors.time))
        }
        walk(60)
        assertNull(positioning.heading.value)
        positioning.correct(Position(MapPoint(62.0, 50.0, Level.Ground), 15.0), isAsked = false)
        walk(5)
        val heading = assertNotNull(positioning.heading.value)
        assertTrue(abs(turnDegrees(east, heading)) < 20, "$heading")
        assertTrue(assertNotNull(positioning.position.value).point.x in 55.0..75.0)
        // A new start turns the gyroscope again.
        positioning.stop()
        positioning.start(grid, links)
        walk(1)
        assertNull(positioning.heading.value)
    }

    /** Somebody who takes a rest on a landing is still in the same staircase. */
    @Test
    fun pressure_staircaseOverAllFloors_endsAtItsLowerEnd() {
        val staircase = FloorLink(LinkKind.Stairs, MapPoint(60.0, 50.0, Level.Third), MapPoint(62.0, 45.0, Level.Ground), 36.0, isOneWay = true)
        positioning.start(grid, links + staircase)
        positioning.setPosition(Position(MapPoint(58.0, 52.0, Level.Third), 5.0))
        height(15) { 15.0 }
        for (floor in 6 downTo 1) height(9) { (floor * 2.5 - it * 0.5).coerceAtLeast((floor - 1) * 2.5) }
        height(10) { 0.0 }
        val position = assertNotNull(positioning.position.value)
        assertEquals(Level.Ground, position.point.level)
        assertEquals(0.0, position.point.planDistanceTo(staircase.to), 2.0)
        assertTrue(position.accuracy < 15, "$position")
    }

    @Test
    fun climbs_staircase_canBeLeftInBetweenButNotAgainstItsDirection() {
        val top = MapPoint(60.0, 50.0, Level.Third)
        val staircase = listOf(FloorLink(LinkKind.Stairs, top, MapPoint(62.0, 45.0, Level.Ground), 36.0, isOneWay = true))
        assertEquals(MapPoint(62.0, 45.0, Level.First), staircase.climbs(top, Level.First, 5.0).single().end)
        assertEquals(emptyList(), staircase.climbs(top.copy(level = Level.Ground), Level.Third, 20.0))
    }

    /** The steps on a ramp are held back until it is clear that it leads to no other floor. */
    @Test
    fun steps_onARamp_countAfterAll() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        height(5) { 0.0 }
        fun walk(metres: (Int) -> Double) = repeat(20) { step ->
            height(1) { metres(step) }
            report(turn(36.92 + 90))
            report(compass(36.92 + 90))
            repeat(2) { report(Measurement.Step(sensors.time)) }
        }
        walk { (it * 0.35).coerceAtMost(1.6) }
        val position = assertNotNull(positioning.position.value)
        assertEquals(Level.Ground, position.point.level)
        assertEquals(20 + 40 * 0.7, position.point.x, 3.5)
    }

    @Test
    fun position_awayWhileWalking_growsAtOnce() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        report(Measurement.Step(sensors.time))
        positioning.stop()
        sensors.time += 20_000
        positioning.start(grid, links)
        assertTrue(assertNotNull(positioning.position.value).accuracy > 25)
    }

    /** Lets time pass with a phone that points to [degrees] while the compass is [wrongBy] degrees off. */
    private fun hold(seconds: Double, degrees: Double, wrongBy: Double = 0.0, tilt: Double = 30.0) = repeat((seconds * 16).toInt()) {
        sensors.time += 60
        report(turn(degrees, tilt))
        report(compass(degrees + wrongBy))
    }

    private fun headingError(degrees: Double) = kotlin.math.abs(turnDegrees(planBearingOf(degrees), assertNotNull(positioning.heading.value)))

    /** A field of 15 microtesla from some steel turns the compass by 40 degrees and hardly shows in the strength. */
    @Test
    fun heading_steelNextToTheWay_hardlyMatters() {
        positioning.start(grid, links)
        hold(30.0, 0.0)
        hold(5.0, 0.0, wrongBy = 40.0)
        assertTrue(headingError(0.0) < 15, "${headingError(0.0)}")
        hold(40.0, 0.0)
        assertTrue(headingError(0.0) < 5, "${headingError(0.0)}")
    }

    /** The gyroscope of a real phone lost its direction like this in seven minutes. */
    @Test
    fun heading_driftingGyroscope_followsTheCompass() {
        positioning.start(grid, links)
        repeat(7 * 60 * 16) {
            sensors.time += 60
            report(turn(it * 130.0 / (7 * 60 * 16)))
            report(compass(0.0))
        }
        assertTrue(headingError(0.0) < 8, "${headingError(0.0)}")
    }

    @Test
    fun heading_compassLagsBehindATurn_staysRight() {
        positioning.start(grid, links)
        hold(2.0, 0.0)
        for (i in 1..16) {
            sensors.time += 60
            report(turn(i * 11.25))
            report(compass(maxOf(0.0, (i - 8) * 11.25)))
        }
        assertTrue(headingError(180.0) < 5, "${headingError(180.0)}")
    }

    @Test
    fun heading_withoutGyroscope_followsTheCompass() {
        positioning.start(grid, links)
        repeat(60) {
            sensors.time += 60
            report(compass(90.0 + if (it % 2 == 0) 10 else -10))
        }
        assertTrue(headingError(90.0) < 5, "${headingError(90.0)}")
    }

    /** The hand goes down with the phone, and it then points backwards. The visitor walks on and turns right later. */
    @Test
    fun heading_phoneTakenDown_keepsTheWay() {
        positioning.start(grid, links)
        hold(10.0, 0.0)
        for (tilt in 30 downTo -80 step 10) hold(0.13, 0.0, tilt = tilt.toDouble())
        hold(3.0, 0.0, tilt = -80.0)
        assertTrue(headingError(0.0) < 10, "${headingError(0.0)}")
        for (degrees in 0..90 step 5) hold(0.13, degrees.toDouble(), tilt = -80.0)
        assertTrue(headingError(90.0) < 15, "${headingError(90.0)}")
        hold(2.0, 90.0)
        assertTrue(headingError(90.0) < 5, "${headingError(90.0)}")
    }

    /** The step sensor often reports late. At a corner the steps before it still belong to the old direction. */
    @Test
    fun steps_reportedLate_goWhereTheyWent() {
        positioning.start(grid, links)
        positioning.setPosition(start)
        hold(5.0, 36.92 + 90)
        val before = sensors.time
        hold(2.0, 36.92 + 180)
        repeat(4) { report(Measurement.Step(before - 1_500 + it * 500)) }
        val point = assertNotNull(positioning.position.value).point
        assertEquals(20 + 4 * 0.7, point.x, 1.0)
        assertEquals(50.0, point.y, 1.0)
    }

    @Test
    fun countsSteps_withoutPermission_isFalse() {
        sensors.countsSteps = false
        positioning.start(grid, links)
        assertFalse(positioning.countsSteps.value)
        sensors.countsSteps = true
        positioning.start(grid, links)
        assertTrue(positioning.countsSteps.value)
    }

    /** The matrix of a phone whose screen looks up, turned clockwise by [heading] and then tilted up by [tilt]. */
    private fun matrix(heading: Double, tilt: Double): FloatArray {
        val h = heading * PI / 180
        val t = tilt * PI / 180
        val right = doubleArrayOf(cos(h), -sin(h), 0.0)
        val up = doubleArrayOf(sin(h) * cos(t), cos(h) * cos(t), sin(t))
        val out = doubleArrayOf(-sin(h) * sin(t), -cos(h) * sin(t), cos(t))
        return FloatArray(9) { i -> listOf(right, up, out)[i % 3][i / 3].toFloat() }
    }

    @Test
    fun pointingDirection_anyTilt_isTheSame() {
        for (tilt in listOf(0.0, 30.0, 60.0, 90.0)) {
            for (heading in listOf(0.0, 77.0, 180.0, 300.0)) {
                assertEquals(0.0, turnDegrees(heading, Attitude(matrix(heading, tilt), 0).pointing), 0.01, "$heading, tilt $tilt")
            }
        }
    }

    @Test
    fun pointingDirection_landscape_usesTheUpperEdgeOfTheScreen() {
        // The phone lies flat with its natural top to the west, so the right edge is up on the screen and points north.
        assertEquals(0.0, turnDegrees(0.0, Attitude(matrix(270.0, 0.0), 1).pointing), 0.01)
        assertEquals(0.0, turnDegrees(0.0, Attitude(matrix(90.0, 0.0), 3).pointing), 0.01)
    }

    /** Rides up from second 15 on, and says at [tapAt] to be on [tapped]. */
    private fun rideWithTap(tapAt: Int, metres: Double = 7.0, tapped: Level = Level.First): Level {
        sensors.time = 0
        positioning.start(grid, links)
        positioning.setPosition(start)
        for (second in 0..90) {
            sensors.time = second * 1000L
            val height = ((second - 15) * 0.35).coerceIn(0.0, metres)
            report(Measurement.Pressure(sensors.time, 1013.25 * (1 - height / 44330).pow(5.255)))
            if (second == tapAt) positioning.setPosition(Position(MapPoint(20.0, 60.0, tapped), 5.0))
        }
        return assertNotNull(positioning.position.value).point.level
    }

    @Test
    fun pressure_floorConfirmedByHand_countsTheClimbOnce() {
        // From the first metres on the escalator until long after its end.
        for (tapAt in 16..60) assertEquals(Level.First, SensorPositioningTest().rideWithTap(tapAt), "tapped after $tapAt s")
    }

    @Test
    fun pressure_climbsOnAfterTheTap_countsTheWholeWay() =
        assertEquals(Level.Third, rideWithTap(tapAt = 30, metres = 13.0))

    @Test
    fun pressure_wrongFloorCorrected_countsFromTheRightOne() {
        // The app thought of the first floor, but the visitor is still on the ground floor and starts to go up.
        positioning.start(grid, links)
        positioning.setPosition(start.copy(point = start.point.copy(level = Level.First)))
        for (second in 0..60) {
            sensors.time = second * 1000L
            if (second == 10) positioning.setPosition(start)
            val height = ((second - 15) * 0.35).coerceIn(0.0, 7.0)
            report(Measurement.Pressure(sensors.time, 1013.25 * (1 - height / 44330).pow(5.255)))
        }
        assertEquals(Level.First, assertNotNull(positioning.position.value).point.level)
    }
}
