package app.congressnavi.core.model

/** Finds ways on the [grid] and over the [links] between floors, all on the device. Never against [oneWays]. */
public class Router(private val grid: WalkGrid, links: List<FloorLink>, private val oneWays: List<OneWay> = emptyList()) {
    private val linksByCell: Map<Int, List<Edge>> = buildMap<Int, MutableList<Edge>> {
        for (link in links) {
            val from = grid.nearestCell(grid.cellOf(link.from), LINK_SNAP_CELLS) { grid.cost[it] > 0 }
            val to = grid.nearestCell(grid.cellOf(link.to), LINK_SNAP_CELLS) { grid.cost[it] > 0 }
            if (from < 0 || to < 0 || from == to) continue
            getOrPut(from) { mutableListOf() } += Edge(from, to, link.kind, link.metres)
            if (!link.isOneWay) getOrPut(to) { mutableListOf() } += Edge(to, from, link.kind, link.metres)
        }
    }

    /** The directions into which a cell next to a [OneWay] does not lead, as bits. */
    private val blocked: Map<Int, Int> = buildMap {
        for (oneWay in oneWays) grid.line(grid.cellOf(oneWay.from), grid.cellOf(oneWay.to)) { middle ->
            for (cell in listOf(middle) + grid.neighbours.map { middle + it }) {
                val bits = grid.neighbours.indices.filter { oneWay.blocks(grid.pointOf(cell), grid.pointOf(cell + grid.neighbours[it])) }
                if (bits.isNotEmpty()) put(cell, bits.fold(this[cell] ?: 0) { all, bit -> all or (1 shl bit) })
            }
            true
        }
    }

    /** Cells that lead somewhere. The plan also has pockets behind walls, from where there is no way out. */
    private val connected: BooleanArray = findConnected()

    /** The closest point within 12 metres from where there are ways to other places, or null. */
    public fun nearestStart(point: MapPoint): MapPoint? = startCell(point).takeIf { it >= 0 }?.let(grid::pointOf)

    private fun startCell(point: MapPoint): Int {
        val cell = grid.cellOf(point)
        val good = grid.nearestCell(cell, SNAP_CELLS) { connected[it] }
        return if (good >= 0) good else grid.nearestCell(cell, SNAP_CELLS) { grid.cost[it] > 0 }
    }

    /** Marks every area that has a link to another floor or is large. */
    private fun findConnected(): BooleanArray {
        val result = BooleanArray(grid.cost.size)
        val seen = BooleanArray(grid.cost.size)
        val neighbours = intArrayOf(1, -1, grid.width, -grid.width)
        var cells = IntArray(1 shl 12)

        fun mark(first: Int, isLinked: Boolean) {
            if (seen[first] || grid.cost[first] <= 0) return
            var count = 1
            cells[0] = first
            seen[first] = true
            var next = 0
            while (next < count) {
                val cell = cells[next++]
                if (count + neighbours.size > cells.size) cells = cells.copyOf(cells.size * 2)
                for (offset in neighbours) {
                    val neighbour = cell + offset
                    if (seen[neighbour] || grid.cost[neighbour] <= 0) continue
                    seen[neighbour] = true
                    cells[count++] = neighbour
                }
            }
            if (isLinked || count >= LARGE_CELLS) for (i in 0 until count) result[cells[i]] = true
        }

        for (edge in linksByCell.values.flatten()) {
            mark(edge.from, isLinked = true)
            mark(edge.to, isLinked = true)
        }
        for (cell in grid.cost.indices) mark(cell, isLinked = false)
        return result
    }

    /**
     * Measures the way from [start] to every other spot at once. Takes some ten milliseconds, so call it off the
     * main thread. Returns null if there is nothing walkable around [start].
     */
    public fun reach(start: MapPoint, stepFree: Boolean = false): Reach? {
        val origin = startCell(start)
        if (origin < 0) return null
        val distance = IntArray(grid.cost.size) { UNREACHED }
        val cameFrom = ByteArray(grid.cost.size)
        val linkInto = HashMap<Int, Edge>()
        val offsets = grid.neighbours
        val queue = BucketQueue()
        distance[origin] = 0
        cameFrom[origin] = START
        queue.add(origin, 0)
        while (true) {
            val cell = queue.next()
            if (cell < 0) break
            val here = queue.priority
            if (distance[cell] != here) continue
            val closed = blocked[cell] ?: 0
            for (direction in offsets.indices) {
                if (closed and (1 shl direction) != 0) continue
                val next = cell + offsets[direction]
                val cost = grid.cost[next].toInt()
                if (cost == 0 || stepFree && cost == WalkGrid.STEPS.toInt() || direction >= 4 && grid.isGap(cell, next)) continue
                val total = here + (if (direction < 4) STRAIGHT else DIAGONAL) * cost / 10
                if (total < distance[next]) {
                    distance[next] = total
                    cameFrom[next] = direction.toByte()
                    queue.add(next, total)
                }
            }
            for (edge in linksByCell[cell].orEmpty()) {
                if (stepFree && edge.kind != LinkKind.Elevator) continue
                val penalty = if (edge.kind == LinkKind.Elevator) ELEVATOR_PENALTY else LINK_PENALTY
                val total = here + (edge.metres * UNITS_PER_METRE).toInt() + penalty
                if (total < distance[edge.to]) {
                    distance[edge.to] = total
                    cameFrom[edge.to] = LINK
                    linkInto[edge.to] = edge
                    queue.add(edge.to, total)
                }
            }
        }
        return Reach(grid, distance, cameFrom, linkInto, offsets, oneWays)
    }

    internal class Edge(val from: Int, val to: Int, val kind: LinkKind, val metres: Double)

    internal companion object {
        const val UNREACHED = Int.MAX_VALUE
        const val UNITS_PER_METRE = 20
        const val STRAIGHT = 10
        const val DIAGONAL = 14
        const val ELEVATOR_PENALTY = 900
        const val LINK_PENALTY = 60
        const val SNAP_CELLS = 24
        const val LINK_SNAP_CELLS = 8

        /** 200 square metres, more than any room without a way out. */
        const val LARGE_CELLS = 800
        const val START: Byte = 9
        const val LINK: Byte = 8
    }
}

/** The ways from one spot to everywhere, see [Router.reach]. */
public class Reach internal constructor(
    private val grid: WalkGrid,
    private val distance: IntArray,
    private val cameFrom: ByteArray,
    private val linkInto: Map<Int, Router.Edge>,
    private val offsets: IntArray,
    private val oneWays: List<OneWay>,
) {
    /** The length of the way to [target] in metres, or null if there is none. Good for sorting and rough times. */
    public fun metresTo(target: MapPoint): Double? {
        val cell = cellAt(target)
        return if (cell < 0) null else distance[cell].toDouble() / Router.UNITS_PER_METRE
    }

    /** The way to [target], or null if there is none. */
    public fun routeTo(target: MapPoint): Route? {
        val goal = cellAt(target)
        if (goal < 0) return null
        val points = mutableListOf<MapPoint>()
        val steps = mutableListOf<RouteStep>()
        val parts = partsTo(goal)
        for ((i, part) in parts.withIndex()) {
            // A few stairs inside a floor are no step of their own. Nobody could tell when they are done.
            val arrival = part.arrival?.takeIf { grid.pointOf(it.from).level != grid.pointOf(it.to).level }
            arrival?.let { edge ->
                val from = points.last()
                val to = grid.pointOf(edge.to)
                steps += RouteStep.Change(points.lastIndex, points.size, edge.metres, edge.kind, from.level, to.level)
            }
            val walked = (steps.lastOrNull() as? RouteStep.Walk)?.takeIf { arrival == null }
            if (walked != null) steps.removeAt(steps.lastIndex)
            val first = walked?.first ?: if (arrival == null && points.isNotEmpty()) points.lastIndex else points.size
            straighten(part.cells).mapTo(points, grid::pointOf)
            val metres = (first + 1..points.lastIndex).sumOf { points[it - 1].planDistanceTo(points[it]) }
            val hasSteps = walked?.hasSteps == true || part.hasSteps(parts.getOrNull(i + 1)) ||
                arrival == null && part.arrival.let { it != null && it.kind != LinkKind.Elevator }
            if (points.lastIndex > first) steps += RouteStep.Walk(first, points.lastIndex, metres, hasSteps)
        }
        if (steps.isEmpty()) steps += RouteStep.Walk(0, points.lastIndex, 0.0)
        return Route(points, steps)
    }

    private fun cellAt(target: MapPoint): Int =
        grid.nearestCell(grid.cellOf(target), Router.SNAP_CELLS) { distance[it] != Router.UNREACHED }

    private class Part(val arrival: Router.Edge?, val cells: IntArray)

    /** Steps next to stairs that lead to another floor belong to those. */
    private fun Part.hasSteps(next: Part?): Boolean {
        val from = if (arrival == null) 0 else STAIRS_CELLS
        val to = if (next == null) cells.size else cells.size - STAIRS_CELLS
        return (from until to).count { grid.cost[cells[it]] == WalkGrid.STEPS } >= FEWEST_STEPS
    }

    /** Splits the cells from the start to [goal] at every change of floor. */
    private fun partsTo(goal: Int): List<Part> {
        val parts = ArrayDeque<Part>()
        val cells = ArrayDeque<Int>()
        var cell = goal
        while (true) {
            cells.addFirst(cell)
            when (val origin = cameFrom[cell]) {
                Router.START -> {
                    parts.addFirst(Part(null, cells.toIntArray()))
                    return parts
                }
                Router.LINK -> {
                    val edge = linkInto.getValue(cell)
                    parts.addFirst(Part(edge, cells.toIntArray()))
                    cells.clear()
                    cell = edge.from
                }
                else -> cell -= offsets[origin.toInt()]
            }
        }
    }

    /** Keeps only the corners. A stretch gets straight if it stays away from walls and does not cut through more tables. */
    private fun straighten(cells: IntArray): List<Int> {
        val corners = mutableListOf(cells.first())
        var from = 0
        while (from < cells.lastIndex) {
            var to = minOf(cells.lastIndex, from + LOOKAHEAD_CELLS)
            while (to > from + 1 && !isStraight(cells[from], cells[to], isCrowded = (from..to).any { grid.cost[cells[it]] == WalkGrid.CROWDED })) to--
            corners += cells[to]
            from = to
        }
        return corners
    }

    private fun isStraight(from: Int, to: Int, isCrowded: Boolean) =
        grid.line(from, to) { grid.cost[it] == WalkGrid.FREE || isCrowded && grid.cost[it] == WalkGrid.CROWDED } &&
        oneWays.none { it.blocks(grid.pointOf(from), grid.pointOf(to)) }

    private companion object {
        const val LOOKAHEAD_CELLS = 160
        const val STAIRS_CELLS = 16

        /** Fewer than that only touch the edge of a flight. */
        const val FEWEST_STEPS = 2
    }
}

/** A priority queue for small whole numbers. Priorities may only grow by less than [BUCKETS] at a time. */
private class BucketQueue {
    private val heads = IntArray(BUCKETS) { -1 }
    private var cells = IntArray(1 shl 16)
    private var links = IntArray(1 shl 16)
    private var used = 0
    private var freeList = -1
    private var size = 0

    var priority = 0
        private set

    fun add(cell: Int, at: Int) {
        val slot = if (freeList >= 0) {
            freeList.also { freeList = links[it] }
        } else {
            if (used == cells.size) {
                cells = cells.copyOf(used * 2)
                links = links.copyOf(used * 2)
            }
            used++
        }
        val bucket = at % BUCKETS
        cells[slot] = cell
        links[slot] = heads[bucket]
        heads[bucket] = slot
        size++
    }

    /** The next cell with the lowest priority, or -1. */
    fun next(): Int {
        if (size == 0) return -1
        while (heads[priority % BUCKETS] < 0) priority++
        val bucket = priority % BUCKETS
        val slot = heads[bucket]
        heads[bucket] = links[slot]
        links[slot] = freeList
        freeList = slot
        size--
        return cells[slot]
    }

    private companion object {
        const val BUCKETS = 1 shl 14
    }
}
