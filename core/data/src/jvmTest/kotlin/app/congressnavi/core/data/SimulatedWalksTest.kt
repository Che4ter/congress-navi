package app.congressnavi.core.data

import app.congressnavi.core.model.Decision
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.PositionFilter
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.RouteTracker
import app.congressnavi.core.model.Router
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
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

    @Test
    fun filter_eightyWalks_isCloseAndHonest() {
        val samples = List(WALKS) { walk(Random(it)) }.flatten()
        val summary = "error ${samples.quantile(0.5) { it.error }} / ${samples.quantile(0.9) { it.error }} m, " +
            "error per accuracy ${samples.quantile(0.9) { it.error / it.accuracy }}, lag ${samples.map { it.lag }.average()} m"
        println(summary)
        assertTrue(samples.quantile(0.5) { it.error } < 5, summary)
        assertTrue(samples.quantile(0.9) { it.error } < 16, summary)
        // The circle on the map has to be true, because the app asks for help if it gets too large.
        assertTrue(samples.quantile(0.9) { it.error / it.accuracy } < 1, summary)
        assertTrue(samples.map { it.lag }.average() in -2.0..2.0, summary)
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
    private fun walk(random: Random): List<Sample> {
        val gauss = random.asJavaRandom()
        val route = router.reach(places.random(random).point)?.routeTo(places.random(random).point) ?: return emptyList()
        val walk = route.steps.filterIsInstance<RouteStep.Walk>().maxBy { it.metres }
        val wrongBy = gauss.nextGaussian() * 6
        val stride = 0.7 * (1 + gauss.nextGaussian() * 0.12)
        val filter = PositionFilter(pack.grid, Position(route.points[walk.first], 4.0), random)
        return (walk.first + 1..walk.last).flatMap { i ->
            val a = route.points[i - 1]
            val b = route.points[i]
            val bearing = a.bearingTo(b)
            val steps = maxOf(1, (a.planDistanceTo(b) / stride).roundToInt())
            List(steps) { k ->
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
        val loader = MapPackLoader()
        val pack = loader.pack
        val places = parsePlaces(readResource("$RESOURCES/locations-de.json"), readResource("$RESOURCES/locations-en.json"), loader.levels)
        val router = Router(pack.grid, pack.links)
    }
}
