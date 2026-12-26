package app.congressnavi.core.model

/** Two floors of 40 by 20 metres. The ground floor has a wall at x = 20 with a gap at the top, and a closed box. */
internal object House {
    val grid = WalkGrid(80, 40, left = 0.0, top = 20.0, cellSize = 0.5, walkable = mapOf(
        Level.Ground to cells { x, y -> (x !in 19.5..20.5 || y > 16) && !(x in 30.0..36.0 && y in 4.0..10.0 && !(x in 31.0..35.0 && y in 5.0..9.0)) },
        Level.First to cells { _, _ -> true },
    ))
    val links = listOf(
        FloorLink(LinkKind.Escalator, point(5.0, 5.0), point(5.0, 15.0, Level.First), 10.0),
        FloorLink(LinkKind.Stairs, point(35.0, 15.0), point(35.0, 5.0, Level.First), 10.0),
        FloorLink(LinkKind.Elevator, point(38.0, 18.0), point(38.0, 18.0, Level.First), 4.0),
    )
    val router = Router(grid, links)

    fun point(x: Double, y: Double, level: Level = Level.Ground) = MapPoint(x, y, level)

    fun route(from: MapPoint, to: MapPoint, stepFree: Boolean = false): Route? = router.reach(from, stepFree)?.routeTo(to)

    private fun cells(open: (Double, Double) -> Boolean) =
        BooleanArray(80 * 40) { open((it % 80 + 0.5) * 0.5, 20 - (it / 80 + 0.5) * 0.5) }
}

internal fun place(name: String, kind: PlaceKind, x: Double = 1.0, y: Double = 1.0, id: Int = name.hashCode(), grid: String? = null, area: String = "") =
    Place(id, name.lowercase().replace(' ', '-'), LocalizedText(name, name), LocalizedText(area, area), kind, MapPoint(x, y, Level.Ground), grid)
