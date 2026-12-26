package app.congressnavi.core.model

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
) {
    internal val floorCells: Int = width * height

    /** Cost factor per cell of all floors in tenths. 0 is blocked, cells next to a wall cost more than free ones. */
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
    }

    /** True if one can stand at [point]. */
    public fun isWalkable(point: MapPoint): Boolean = cost[cellOf(point)] > 0

    /** True if the straight line between two points of one floor crosses nothing. */
    public fun isClear(from: MapPoint, to: MapPoint): Boolean =
        from.level == to.level && line(cellOf(from), cellOf(to)) { cost[it] > 0 }

    /** The closest walkable point within [radius] metres, or null. */
    public fun nearestWalkable(point: MapPoint, radius: Double = 12.0): MapPoint? =
        nearestCell(cellOf(point), (radius / cellSize).toInt()) { cost[it] > 0 }.takeIf { it >= 0 }?.let(::pointOf)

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

    /** True if every cell on the straight line [accepts]. Both cells must be on the same floor. */
    internal inline fun line(from: Int, to: Int, accepts: (Int) -> Boolean): Boolean {
        val offset = from / floorCells * floorCells
        val x0 = (from - offset) % width
        val y0 = (from - offset) / width
        val x1 = (to - offset) % width
        val y1 = (to - offset) / width
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0))
        for (i in 0..steps) {
            val x = x0 + ((x1 - x0) * i + steps / 2).floorDiv(maxOf(steps, 1))
            val y = y0 + ((y1 - y0) * i + steps / 2).floorDiv(maxOf(steps, 1))
            if (!accepts(offset + y * width + x)) return false
        }
        return true
    }

    internal companion object {
        const val FREE: Byte = 10
        const val NEAR_WALL: Byte = 17
    }
}
