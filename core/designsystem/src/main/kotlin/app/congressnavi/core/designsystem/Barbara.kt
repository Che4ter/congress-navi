package app.congressnavi.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Barbara, the dot with eyes from the style guide (CC0), stands for the visitor. */
@Composable
public fun Barbara(modifier: Modifier = Modifier, ring: Color = CongressTheme.colors.me) {
    Canvas(modifier) { drawBarbara(center, size.minDimension / 2, ring) }
}

/**
 * Draws Barbara. The beak outside the ring points where the phone points ([facing]), and the eyes look where to go
 * ([looking]). Both are degrees clockwise from the top of the screen, or null if unknown.
 */
public fun DrawScope.drawBarbara(
    center: Offset,
    radius: Float,
    ring: Color,
    facing: Float? = null,
    looking: Float? = null,
) {
    // The drawing of the style guide is 91.5 units wide.
    val unit = radius / 48f
    if (facing != null) {
        val beak = Path().apply {
            moveTo(center.x, center.y - 72 * unit)
            lineTo(center.x + 17 * unit, center.y - 49 * unit)
            lineTo(center.x - 17 * unit, center.y - 49 * unit)
            close()
        }
        rotate(facing, center) {
            drawPath(beak, Palette.Yellow)
            drawPath(beak, Palette.Black, style = Stroke(3 * unit))
        }
    }
    drawCircle(Palette.Black, 48 * unit, center)
    drawCircle(ring, 43 * unit, center, style = Stroke(7 * unit))
    val angle = (looking ?: 0f) * PI.toFloat() / 180
    val shift = if (looking == null) Offset.Zero else Offset(sin(angle), -cos(angle)) * (4.5f * unit)
    for (eye in listOf(Offset(15.9f, 8.6f), Offset(-16f, -8.7f))) {
        drawCircle(Palette.White, 14.3f * unit, center + eye * unit)
        drawCircle(Palette.Black, 9.6f * unit, center + eye * unit + shift)
    }
}
