package app.congressnavi.core.data

import app.congressnavi.core.model.Decision
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.NorthFinder
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.PositionFilter
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.RouteTracker
import app.congressnavi.core.model.Router
import app.congressnavi.core.model.turnDegrees
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.random.asJavaRandom
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Sends people through the real map whose compass and steps are wrong, and compares the filter with where they are.
 * Tune the numbers of [PositionFilter] with it.
 */
class SimulatedWalksTest {
    private class Sample(val error: Double, val accuracy: Double, val lag: Double)

    /** The same error of the compass on the whole way. */
    @Test
    fun filter_steadyCompassError_isCloseAndHonest() = check("steady", median = 5.0, most = 16.0) { walk(Random(it)) }

    /** Steel and cables turn the compass by some ten degrees here and there, so the error changes along the way. */
    @Test
    fun filter_changingCompassError_isCloseAndHonest() = check("changing", median = 8.0, most = 30.0) { walk(Random(it), fieldError = 10.0) }

    /**
     * Only a gyroscope with an unknown north, and Wi-Fi every 50 steps. The phone misses some steps, as real ones do. A
     * wrong direction is worse than none.
     */
    @Test
    fun north_withoutCompass_isHardlyEverWrong() {
        val errors = List(WALKS * 3) { northOf(Random(it)) }.flatten()
        val shown = errors.filterNotNull()
        val summary = "north: shown ${shown.size * 100 / errors.size}%, wrong ${shown.count { it > 35 } * 1000 / shown.size} of 1000, error ${shown.average()}"
        println(summary)
        assertTrue(shown.size > errors.size / 5, summary)
        assertTrue(shown.count { it > 35 } < shown.size / 100, summary)
        assertTrue(shown.average() < 12, summary)
    }

    /** The error of the direction at each step, or null as long as nobody knows it. */
    private fun northOf(random: Random): List<Double?> {
        val gauss = random.asJavaRandom()
        val route = router.reach(places.random(random).point)?.routeTo(places.random(random).point) ?: return emptyList()
        val walk = route.steps.filterIsInstance<RouteStep.Walk>().maxBy { it.metres }
        val north = random.nextDouble(-180.0, 180.0)
        val finder = NorthFinder()
        fun arrive(at: MapPoint) = finder.arrive(Position(MapPoint(at.x + gauss.nextGaussian() * 7, at.y + gauss.nextGaussian() * 7, at.level), 15.0))
        arrive(route.points[walk.first])
        var count = 0
        return (walk.first + 1..walk.last).flatMap { i ->
            val a = route.points[i - 1]
            val b = route.points[i]
            val steps = maxOf(1, (a.planDistanceTo(b) / 0.7).roundToInt())
            List(steps) { k ->
                if (random.nextDouble() > MISSED_STEPS) finder.step(a.bearingTo(b) - north + gauss.nextGaussian() * 15, 0.7)
                val part = (k + 1.0) / steps
                if (++count % 50 == 0) arrive(MapPoint(a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part, a.level))
                finder.north?.let { abs(turnDegrees(north, it)) }
            }
        }
    }

    private fun check(name: String, median: Double, most: Double, walk: (Int) -> List<Sample>) {
        val samples = List(WALKS, walk).flatten()
        val summary = "$name: error ${samples.quantile(0.5) { it.error }} / ${samples.quantile(0.9) { it.error }} m, " +
            "outside the circle ${samples.count { it.error > it.accuracy } * 100 / samples.size}%, lag ${samples.map { it.lag }.average()} m"
        println(summary)
        assertTrue(samples.quantile(0.5) { it.error } < median, summary)
        assertTrue(samples.quantile(0.9) { it.error } < most, summary)
        // The circle on the map has to be true, because the app asks for help if it gets too large.
        assertTrue(samples.count { it.error > it.accuracy } < samples.size / 5, summary)
        assertTrue(samples.map { it.lag }.average() in -2.5..2.5, summary)
    }

    /** Whoever walks exactly along the way never hears about a new one, whatever stairs are on it. */
    @Test
    fun tracker_perfectWalks_neverRerouteNorAsk() {
        val random = Random(3)
        var walks = 0
        repeat(150) {
            val route = router.reach(places.random(random).point)?.routeTo(places.random(random).point) ?: return@repeat
            val tracker = RouteTracker(route, 0)
            var now = 0L
            walks++
            for (step in route.steps) {
                if (step is RouteStep.Change) now += (step.metres * 1_000).toLong()
                for (i in step.first + 1..step.last) {
                    val a = route.points[i - 1]
                    val b = route.points[i]
                    val parts = if (step is RouteStep.Change) 1 else maxOf(1, (a.planDistanceTo(b) / 0.7).toInt())
                    for (k in 1..parts) {
                        now += 600
                        val part = k.toDouble() / parts
                        val progress = tracker.update(MapPoint(a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part, b.level), 4.0, now)
                        assertTrue(progress.decision == Decision.Keep, "$progress on ${route.steps}")
                    }
                }
            }
        }
        assertTrue(walks > 130)
    }

    private fun List<Sample>.quantile(part: Double, value: (Sample) -> Double) = map(value).sorted().let { it[(it.lastIndex * part).toInt()] }

    /** The longest stretch on one floor between two random places. */
    private fun walk(random: Random, fieldError: Double = 0.0): List<Sample> {
        val gauss = random.asJavaRandom()
        val route = router.reach(places.random(random).point)?.routeTo(places.random(random).point) ?: return emptyList()
        val walk = route.steps.filterIsInstance<RouteStep.Walk>().maxBy { it.metres }
        var wrongBy = gauss.nextGaussian() * maxOf(6.0, fieldError)
        val keeps = exp(-0.7 / FIELD_METRES)
        val stride = 0.7 * (1 + gauss.nextGaussian() * 0.12)
        val filter = PositionFilter(pack.grid, Position(route.points[walk.first], 4.0), random)
        return (walk.first + 1..walk.last).flatMap { i ->
            val a = route.points[i - 1]
            val b = route.points[i]
            val bearing = a.bearingTo(b)
            val steps = maxOf(1, (a.planDistanceTo(b) / stride).roundToInt())
            List(steps) { k ->
                if (fieldError > 0) wrongBy = wrongBy * keeps + gauss.nextGaussian() * fieldError * sqrt(1 - keeps * keeps)
                filter.step(bearing + wrongBy + gauss.nextGaussian() * 4, 0.7)
                val part = (k + 1.0) / steps
                val real = MapPoint(a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part, a.level)
                val (point, accuracy) = filter.estimate
                val angle = bearing * PI / 180
                Sample(point.planDistanceTo(real), accuracy, (real.x - point.x) * sin(angle) + (real.y - point.y) * cos(angle))
            }
        }
    }

    private companion object {
        const val WALKS = 80
        const val MISSED_STEPS = 0.2

        /** How far apart two places are whose compass errors have little in common. */
        const val FIELD_METRES = 25.0
        val loader = MapPackLoader()
        val pack = loader.pack
        val places = parsePlaces(readResource("$RESOURCES/locations-de.json"), readResource("$RESOURCES/locations-en.json"), loader.levels)
        val router = Router(pack.grid, pack.links)
    }
}
