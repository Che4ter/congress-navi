package app.congressnavi.feature.map.plan

import android.graphics.Path
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.Rings
import app.congressnavi.core.model.Zone
import kotlin.math.floor

/** Some rings that are drawn together, with their outline on the plan. The y axis points down, as on a screen. */
internal class ShapeGroup(val rings: List<FloatArray>, closed: Boolean) {
    val left: Float = rings.minOf { ring -> ring.minAt(0) }
    val right: Float = rings.maxOf { ring -> ring.maxAt(0) }
    val top: Float = -rings.maxOf { ring -> ring.maxAt(1) }
    val bottom: Float = -rings.minOf { ring -> ring.minAt(1) }

    val path: Path = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        for (ring in rings) {
            moveTo(ring[0], -ring[1])
            for (i in 2 until ring.size step 2) lineTo(ring[i], -ring[i + 1])
            if (closed) close()
        }
    }
}

/** All shapes of a floor, cut into groups, so that the parts outside the screen cost nothing. */
internal class FloorShapes(floor: FloorMap) {
    val zones: Map<Zone, List<ShapeGroup>> = floor.zones.mapValues { (zone, rings) -> group(rings, closed = zone != Zone.Stairs) }

    /** Height in metres and shapes, from low to high. */
    val obstacles: List<Pair<Float, List<ShapeGroup>>> = floor.obstacles.map { it.height to group(it.rings, closed = true) }
}

private const val CHUNK_METRES = 32f

/** Keeps holes together with the ring around them, else they would be filled. Small shapes are grouped by area. */
internal fun group(rings: Rings, closed: Boolean): List<ShapeGroup> {
    val boxes = rings.map { ring -> floatArrayOf(ring.minAt(0), ring.minAt(1), ring.maxAt(0), ring.maxAt(1)) }
    val byArea = rings.indices.sortedByDescending { (boxes[it][2] - boxes[it][0]) * (boxes[it][3] - boxes[it][1]) }
    val outer = mutableListOf<Int>()
    val members = HashMap<Int, MutableList<FloatArray>>()
    for (i in byArea) {
        val around = outer.firstOrNull { boxes[it].contains(boxes[i]) && rings[it].surrounds(rings[i][0], rings[i][1]) }
        if (around == null) outer += i
        members.getOrPut(around ?: i) { mutableListOf() } += rings[i]
    }
    return outer
        .groupBy { i ->
            val box = boxes[i]
            if (box[2] - box[0] > CHUNK_METRES || box[3] - box[1] > CHUNK_METRES) {
                -1 to i
            } else {
                floor(box[0] / CHUNK_METRES).toInt() to floor(box[1] / CHUNK_METRES).toInt()
            }
        }
        .values
        .map { chunk -> ShapeGroup(chunk.flatMap(members::getValue), closed) }
}

private fun FloatArray.minAt(axis: Int): Float = (axis until size step 2).minOf { this[it] }

private fun FloatArray.maxAt(axis: Int): Float = (axis until size step 2).maxOf { this[it] }

private fun FloatArray.contains(box: FloatArray) = box[0] >= this[0] && box[1] >= this[1] && box[2] <= this[2] && box[3] <= this[3]

/** Counts how often a line to the right crosses this ring. */
private fun FloatArray.surrounds(x: Float, y: Float): Boolean {
    var inside = false
    var j = size - 2
    for (i in indices step 2) {
        val crosses = (this[i + 1] > y) != (this[j + 1] > y)
        if (crosses && x < (this[j] - this[i]) * (y - this[i + 1]) / (this[j + 1] - this[i + 1]) + this[i]) inside = !inside
        j = i
    }
    return inside
}
