package app.congressnavi.feature.map

import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep

/** The hall of this place, as c3nav names it. */
internal val Place.hall: LocalizedText?
    get() {
        val de = area.de.substringAfterLast(", ", "")
        val en = area.en.substringAfterLast(", ", "")
        return if (de.isEmpty() || en.isEmpty()) null else LocalizedText(de, en)
    }

/** Adds the halls that every step passes. The plan does not know halls, but the places next to the way do. */
internal fun Route.summary(places: List<Place>): RouteSummary {
    val withHall = places.mapNotNull { place -> place.hall?.let { place.point to it } }.groupBy { it.first.level }
    fun hallAt(point: MapPoint) = withHall[point.level].orEmpty()
        .minByOrNull { it.first.planDistanceTo(point) }
        ?.takeIf { it.first.planDistanceTo(point) < HALL_REACH }
        ?.second
    return RouteSummary(
        route = this,
        halls = steps.map { step ->
            if (step !is RouteStep.Walk) return@map emptyList()
            val passed = samples(step).map(::hallAt)
            val long = passed.groupingBy { it }.eachCount().filter { it.value >= MIN_SAMPLES || passed.size < MIN_SAMPLES * 2 }.keys
            passed.filterNotNull().filter { it in long }.distinct()
        },
    )
}

/** Points every few metres along a walk. */
private fun Route.samples(walk: RouteStep.Walk): List<MapPoint> = (walk.first until walk.last).flatMap { i ->
    val a = points[i]
    val b = points[i + 1]
    val count = maxOf(1, (a.planDistanceTo(b) / SAMPLE_METRES).toInt())
    List(count) { k -> MapPoint(a.x + (b.x - a.x) * k / count, a.y + (b.y - a.y) * k / count, a.level) }
} + points[walk.last]

/** How many points of the route are done after [metres]. */
internal fun Route.pointsWithin(metres: Double): Int {
    var done = 0.0
    for (step in steps) {
        if (step is RouteStep.Change) {
            done += step.metres
            if (done > metres) return step.last
            continue
        }
        for (i in step.first + 1..step.last) {
            done += points[i - 1].planDistanceTo(points[i])
            if (done > metres) return i
        }
    }
    return points.lastIndex
}

private const val HALL_REACH = 25.0
private const val SAMPLE_METRES = 6.0
private const val MIN_SAMPLES = 3
