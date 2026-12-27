package app.congressnavi.feature.map.plan

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import app.congressnavi.core.designsystem.MapColors
import app.congressnavi.core.designsystem.ZoneColors
import app.congressnavi.core.model.Zone
import kotlin.math.hypot
import kotlin.math.min

/**
 * Draws a floor into a bitmap, on any thread but one call at a time. Walls and tables are low bodies, whose sides always
 * show to the bottom of the screen, whatever the direction of the plan.
 */
internal class FloorPainter(private val shapes: FloorShapes, private val colors: MapColors) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val pattern = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dots = tile { canvas, paint ->
        paint.color = colors.outsideDot.toArgb()
        canvas.drawRect(12f, 12f, 18f, 18f, paint)
    }
    private val hatch = tile { canvas, paint ->
        paint.color = colors.closedHatch.toArgb()
        paint.strokeWidth = 7f
        for (start in listOf(-32f, 0f, 32f)) canvas.drawLine(start - 4, 36f, start + 36, -4f, paint)
    }
    private val toScreen = Matrix()
    private val sides = Path()

    /** Draws what [camera] shows, with its anchor in the middle of [bitmap]. [density] is pixels of the bitmap per dp. */
    fun paint(bitmap: Bitmap, camera: MapCamera, density: Float) {
        val canvas = Canvas(bitmap)
        val zoom = (camera.scale / density).toFloat()
        val onePixel = 1f / zoom
        val radius = hypot(bitmap.width.toFloat(), bitmap.height.toFloat()) / 2 / camera.scale.toFloat() + 2
        val view = View(camera.x.toFloat(), -camera.y.toFloat(), radius)
        toScreen.setTranslate(-camera.x.toFloat(), camera.y.toFloat())
        toScreen.postRotate(-camera.up.toFloat())
        toScreen.postScale(camera.scale.toFloat(), camera.scale.toFloat())
        toScreen.postTranslate(bitmap.width / 2f, bitmap.height / 2f)

        canvas.drawColor(colors.outside.toArgb())
        val coarse = if (zoom < 2) 4f else if (zoom < 5) 2f else 1f
        canvas.setMatrix(toScreen)
        canvas.drawPattern(dots, 2.4f * coarse) { drawCircle(view.x, view.y, view.radius, it) }

        fun solid(groups: List<ShapeGroup>, height: Float, side: Color, top: Color, line: Color? = null, alpha: Float = 1f) {
            val visible = groups.filter(view::sees)
            if (visible.isEmpty()) return
            canvas.setMatrix(null)
            fill.set(side, alpha)
            collectSides(visible, camera, bitmap, min(height * zoom * 0.5f, height * 5) * density)
            canvas.drawPath(sides, fill)
            canvas.setMatrix(toScreen)
            fill.set(top, alpha)
            for (group in visible) canvas.drawPath(group.path, fill)
            if (line != null) {
                stroke.set(line, alpha)
                stroke.strokeWidth = 1.1f * onePixel
                for (group in visible) canvas.drawPath(group.path, stroke)
            }
        }

        fun flat(zone: Zone, area: ZoneColors, width: Float) {
            for (group in shapes.zones[zone].orEmpty().filter(view::sees)) {
                // The line runs along the inside, so that neighbours do not cover each other.
                canvas.withClip(group.path) {
                    fill.set(area.fill)
                    drawPath(group.path, fill)
                    stroke.set(area.line)
                    stroke.strokeWidth = width * onePixel
                    drawPath(group.path, stroke)
                }
            }
        }

        solid(shapes.zones[Zone.Inside].orEmpty(), FLOOR_HEIGHT, colors.floorSide, colors.floor)
        flat(Zone.Assemblies, ZoneColors(colors.assembly, colors.assemblyLine), 2.4f)
        for ((zone, area) in areas) flat(zone, area, min(5f, 1 + zoom * 0.5f))
        for (group in shapes.zones[Zone.Closed].orEmpty().filter(view::sees)) {
            fill.set(colors.closed)
            canvas.drawPath(group.path, fill)
            canvas.drawPattern(hatch, 1.4f * coarse) { drawPath(group.path, it) }
        }
        if (zoom > STAIRS_ZOOM) {
            stroke.set(colors.stairs, min(1f, (zoom - STAIRS_ZOOM) / 2))
            stroke.strokeWidth = maxOf(1f, zoom * 0.12f) * onePixel
            for (group in shapes.zones[Zone.Stairs].orEmpty().filter(view::sees)) canvas.drawPath(group.path, stroke)
        }
        if (zoom > OBSTACLES_ZOOM) {
            val alpha = min(1f, (zoom - OBSTACLES_ZOOM) / 1.6f)
            for ((height, groups) in shapes.obstacles) {
                solid(groups, height, colors.obstacleSide, colors.obstacle, colors.obstacleSide.takeIf { zoom > 6 }, alpha)
            }
        }
        solid(shapes.zones[Zone.Wall].orEmpty(), WALL_HEIGHT, colors.wallSide, colors.wall, colors.wall.takeIf { zoom < 2.5 })
    }

    private val areas = listOf(
        Zone.Help to colors.help,
        Zone.Hall to colors.hall,
        Zone.Bar to colors.bar,
        Zone.Sessions to colors.sessions,
        Zone.Project to colors.project,
        Zone.Shop to colors.service,
        Zone.Food to colors.food,
        Zone.FirstAid to colors.firstAid,
        Zone.Angel to colors.project,
        Zone.Elevator to colors.service,
        Zone.Wc to colors.service,
    )

    /**
     * The area that the outlines cover on their way [depth] pixels down. Every edge leaves a parallelogram behind, and
     * all of them turn the same way round, so that they add up instead of cutting holes into each other.
     */
    private fun collectSides(groups: List<ShapeGroup>, camera: MapCamera, bitmap: Bitmap, depth: Float) {
        sides.rewind()
        val middleX = bitmap.width / 2f
        val middleY = bitmap.height / 2f
        for (group in groups) {
            for (ring in group.rings) {
                var before = camera.project(ring[ring.size - 2].toDouble(), ring[ring.size - 1].toDouble())
                for (i in ring.indices step 2) {
                    val point = camera.project(ring[i].toDouble(), ring[i + 1].toDouble())
                    val (from, to) = if (point.x >= before.x) before to point else point to before
                    sides.moveTo(middleX + from.x, middleY + from.y)
                    sides.lineTo(middleX + to.x, middleY + to.y)
                    sides.lineTo(middleX + to.x, middleY + to.y + depth)
                    sides.lineTo(middleX + from.x, middleY + from.y + depth)
                    sides.close()
                    before = point
                }
            }
        }
    }

    /** The visible part of the plan, as a circle that fits every direction. */
    private class View(val x: Float, val y: Float, val radius: Float) {
        fun sees(group: ShapeGroup) =
            group.right > x - radius && group.left < x + radius && group.bottom > y - radius && group.top < y + radius
    }

    private inline fun Canvas.drawPattern(tile: Bitmap, metres: Float, draw: Canvas.(Paint) -> Unit) {
        pattern.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply { setScale(metres / TILE_SIZE, metres / TILE_SIZE) })
        }
        draw(pattern)
    }

    private fun Paint.set(color: Color, alpha: Float = 1f) {
        this.color = color.copy(alpha = color.alpha * alpha).toArgb()
    }

    private fun tile(draw: (Canvas, Paint) -> Unit): Bitmap =
        createBitmap(TILE_SIZE, TILE_SIZE).also { draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG)) }

    private companion object {
        const val TILE_SIZE = 32
        const val FLOOR_HEIGHT = 3f
        const val WALL_HEIGHT = 2.6f
        const val STAIRS_ZOOM = 3f
        const val OBSTACLES_ZOOM = 3.2f
    }
}
