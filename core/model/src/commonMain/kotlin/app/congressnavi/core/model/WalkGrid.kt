package app.congressnavi.core.model

import kotlin.math.ceil
import kotlin.math.floor

/** Which half metre squares of each floor one can walk on. Cells count row by row from the top left. */
public class WalkGrid(
    public val width: Int,
    public val height: Int,
    /** The [MapPoint.x] of the left edge. */
    public val left: Double,
    /** The [MapPoint.y] of the upper edge. */
    public val top: Double,
    /** The side of a cell in metres. */
    public val cellSize: Double,
    walkable: Map<Level, BooleanArray>,
    /** The drawn steps of each floor, also of stairs that never leave it. */
    steps: Map<Level, Rings> = emptyMap(),
    /** Areas full of tables and people. The way leads around them if it does not end there. */
    crowded: Map<Level, Rings> = emptyMap(),
) {
    internal val floorCells: Int = width * height

    /** What to add to a cell for the ones around it, first the straight ones. */
    internal val neighbours: IntArray = intArrayOf(1, -1, width, -width, width + 1, width - 1, 1 - width, -1 - width)

    /** Cost factor per cell of all floors in tenths. 0 is blocked, cells next to a wall, [CROWDED] ones and [STEPS] cost more than free ones. */
    internal val cost: ByteArray = ByteArray(floorCells * Level.entries.size)

    init {
        for ((level, cells) in walkable) {
            require(cells.size == floorCells) { "$level has ${cells.size} cells instead of $floorCells" }
            val offset = level.ordinal * floorCells
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val i = y * width + x
                    if (!cells[i]) continue
                    val free = cells[i - 1] && cells[i + 1] && cells[i - width] && cells[i + width]
                    cost[offset + i] = if (free) FREE else NEAR_WALL
                }
            }
        }
        for ((level, areas) in crowded) for (area in areas) forCellsIn(area, level) { cell ->
            if (cost[cell] > 0) cost[cell] = CROWDED
        }
        for ((level, lines) in steps) for (line in lines) for (i in 0 until line.size - 3 step 2) {
            val from = cellOf(MapPoint(line[i].toDouble(), line[i + 1].toDouble(), level))
            val to = cellOf(MapPoint(line[i + 2].toDouble(), line[i + 3].toDouble(), level))
            line(from, to) { cell ->
                if (cost[cell] > 0) cost[cell] = STEPS
                true
            }
        }
    }

    /** Every cell whose middle is inside of [ring]. */
    private inline fun forCellsIn(ring: FloatArray, level: Level, action: (Int) -> Unit) {
        val corners = ring.size / 2
        if (corners < 3) return
        val rows = (0 until corners).map { ((top - ring[it * 2 + 1]) / cellSize - 0.5) }
        val crossings = DoubleArray(corners)
        for (row in maxOf(0, ceil(rows.min()).toInt())..minOf(height - 1, floor(rows.max()).toInt())) {
            var count = 0
            for (i in 0 until corners) {
                val j = (i + 1) % corners
                if (rows[i] <= row == rows[j] <= row) continue
                val x = ring[i * 2] + (ring[j * 2] - ring[i * 2]) * (row - rows[i]) / (rows[j] - rows[i])
                crossings[count++] = (x - left) / cellSize - 0.5
            }
            crossings.sort(0, count)
            for (i in 0 until count - 1 step 2) {
                for (column in maxOf(0, ceil(crossings[i]).toInt())..minOf(width - 1, floor(crossings[i + 1]).toInt())) {
                    action(level.ordinal * floorCells + row * width + column)
                }
            }
        }
    }

    /** True if the straight line between two points of one floor crosses nothing. */
    public fun isClear(from: MapPoint, to: MapPoint): Boolean =
        from.level == to.level && line(cellOf(from), cellOf(to)) { cost[it] > 0 }

    /** True if somebody can stand on the floor of [point] at most about [metres] away from it. */
    public fun hasFloorNear(point: MapPoint, metres: Double): Boolean = nearestCell(cellOf(point), (metres / cellSize).toInt()) { cost[it] > 0 } >= 0

    /**
     * The same floors, but with room to walk along [stairs]. On a floor they are walls or holes, although people count
     * steps there. For following steps, not for finding ways.
     */
    public fun withStairs(stairs: List<FloorLink>): WalkGrid {
        val floors = Level.entries.associateWith { level ->
            BooleanArray(floorCells) { cost[level.ordinal * floorCells + it] > 0 }
        }
        val reach = (STAIRS_METRES / 2 / cellSize).toInt()
        for (link in stairs) for (level in listOf(link.from.level, link.to.level)) {
            val cells = floors.getValue(level)
            line(cellOf(link.from.copy(level = level)), cellOf(link.to.copy(level = level))) { cell ->
                val inFloor = cell % floorCells
                for (y in maxOf(0, inFloor / width - reach)..minOf(height - 1, inFloor / width + reach)) {
                    cells.fill(true, y * width + maxOf(0, inFloor % width - reach), y * width + minOf(width - 1, inFloor % width + reach) + 1)
                }
                true
            }
        }
        return WalkGrid(width, height, left, top, cellSize, floors)
    }

    internal fun cellOf(point: MapPoint): Int {
        val column = floor((point.x - left) / cellSize).toInt().coerceIn(0, width - 1)
        val row = floor((top - point.y) / cellSize).toInt().coerceIn(0, height - 1)
        return point.level.ordinal * floorCells + row * width + column
    }

    internal fun pointOf(cell: Int): MapPoint {
        val inFloor = cell % floorCells
        return MapPoint(
            x = left + (inFloor % width + 0.5) * cellSize,
            y = top - (inFloor / width + 0.5) * cellSize,
            level = Level.entries[cell / floorCells],
        )
    }

    /** True if two walls touch between these diagonal neighbours. A thin wall across the grid looks like this. */
    internal fun isGap(from: Int, to: Int): Boolean {
        val column = to % floorCells % width - from % floorCells % width
        return cost[from + column] <= 0 && cost[to - column] <= 0
    }

    /** The closest cell on the same floor that [accepts], at most [radius] cells away, or -1. */
    internal inline fun nearestCell(cell: Int, radius: Int, accepts: (Int) -> Boolean): Int {
        val offset = cell / floorCells * floorCells
        val column = (cell - offset) % width
        val row = (cell - offset) / width
        var best = -1
        var bestDistance = Int.MAX_VALUE
        for (y in maxOf(0, row - radius)..minOf(height - 1, row + radius)) {
            for (x in maxOf(0, column - radius)..minOf(width - 1, column + radius)) {
                val distance = (x - column) * (x - column) + (y - row) * (y - row)
                val candidate = offset + y * width + x
                if (distance < bestDistance && accepts(candidate)) {
                    bestDistance = distance
                    best = candidate
                }
            }
        }
        return best
    }

    /** True if every cell on the straight line [accepts] and no gap is squeezed through. Both cells must be on the same floor. */
    internal inline fun line(from: Int, to: Int, accepts: (Int) -> Boolean): Boolean {
        val offset = from / floorCells * floorCells
        val x0 = (from - offset) % width
        val y0 = (from - offset) / width
        val x1 = (to - offset) % width
        val y1 = (to - offset) / width
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0))
        var beforeX = x0
        var beforeY = y0
        for (i in 0..steps) {
            val x = x0 + ((x1 - x0) * i + steps / 2).floorDiv(maxOf(steps, 1))
            val y = y0 + ((y1 - y0) * i + steps / 2).floorDiv(maxOf(steps, 1))
            if (!accepts(offset + y * width + x)) return false
            if (x != beforeX && y != beforeY && !accepts(offset + beforeY * width + x) && !accepts(offset + y * width + beforeX)) return false
            beforeX = x
            beforeY = y
        }
        return true
    }

    internal companion object {
        const val FREE: Byte = 10
        const val NEAR_WALL: Byte = 17

        /** A detour of up to two and a half times the way is better than squeezing between tables. */
        const val CROWDED: Byte = 25

        /** Nobody walks across a flight of stairs without a reason. */
        const val STEPS: Byte = 40
        const val STAIRS_METRES = 5.0
    }
}
