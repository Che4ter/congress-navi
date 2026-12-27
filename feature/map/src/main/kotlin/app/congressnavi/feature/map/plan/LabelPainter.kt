package app.congressnavi.feature.map.plan

import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import app.congressnavi.core.designsystem.CongressColors
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.style
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind

/** Measures and draws the names on the map. Every text is measured only once. */
internal class LabelPainter(
    typeface: Typeface,
    private val density: Float,
    fontScale: Float,
    /** Bold texts are a setting of the system. */
    isBold: Boolean,
    private val colors: CongressColors,
    private val icons: Map<PlaceKind, Painter>,
    /** Painters of their own, because one keeps only a single size and draws it late. */
    private val selectedIcons: Map<PlaceKind, Painter>,
    private val language: String,
) : LabelSizes {
    private class TextBlock(val lines: List<String>, val size: Size)

    private val textScale = density * fontScale.coerceAtMost(LARGEST_FONT_SCALE)
    private val iconScale = density * fontScale.coerceIn(1f, LARGEST_ICON_SCALE)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.02f
        isFakeBoldText = isBold
    }
    private val halo = Paint(fill).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val blocks = HashMap<Pair<Int, LabelStyle>, TextBlock>()

    private fun textSize(place: Place, style: LabelStyle) =
        (if (place.kind == PlaceKind.Building) 23 else if (style == LabelStyle.Text) 15 else 18) * textScale

    private val LabelStyle.iconSide: Float
        get() = when (this) {
            LabelStyle.Text -> 0f
            LabelStyle.Selected -> SELECTED_ICON * density
            LabelStyle.Icon, LabelStyle.IconAndText -> ICON * iconScale
        }

    private val LabelStyle.hasText get() = this == LabelStyle.Text || this == LabelStyle.IconAndText

    private fun block(place: Place, style: LabelStyle): TextBlock = blocks.getOrPut(place.id to style) {
        fill.textSize = textSize(place, style)
        val lines = wrap(place.name.of(language), LINE_WIDTH * textScale, fill::measureText)
        TextBlock(lines, Size(lines.maxOf(fill::measureText), lines.size * fill.textSize * LINE_HEIGHT))
    }

    override fun of(place: Place, style: LabelStyle): Size {
        val icon = style.iconSide
        if (!style.hasText) return Size(icon, icon) + PADDING * density
        val text = block(place, style).size
        return Size(maxOf(icon, text.width), icon + text.height + (if (icon > 0) GAP * density else 0f)) + PADDING * density
    }

    private operator fun Size.plus(padding: Float) = Size(width + padding, height + padding)

    fun DrawScope.draw(label: PlacedLabel) {
        var top = label.box.top + PADDING * density / 2
        val middle = label.box.center.x
        val side = label.style.iconSide
        if (side > 0) {
            drawIcon(label.place.kind, Offset(middle - side / 2, top), side, label.style == LabelStyle.Selected)
            top += side + GAP * density
        }
        if (!label.style.hasText) return
        val block = block(label.place, label.style)
        val size = textSize(label.place, label.style)
        fill.textSize = size
        // Faint names have another colour instead of being transparent, so that everybody can still read them.
        fill.color = (if (label.isFaint || label.place.kind == PlaceKind.Building) colors.map.labelMuted else colors.map.label).toArgb()
        halo.textSize = size
        halo.strokeWidth = HALO * density
        halo.color = colors.map.halo.copy(alpha = 0.9f).toArgb()
        val canvas = drawContext.canvas.nativeCanvas
        for (paint in listOf(halo, fill)) {
            block.lines.forEachIndexed { i, line -> canvas.drawText(line, middle, top + size * (i * LINE_HEIGHT + BASELINE), paint) }
        }
    }

    private fun DrawScope.drawIcon(kind: PlaceKind, at: Offset, side: Float, isSelected: Boolean) {
        if (isSelected) {
            val ring = 3 * density
            drawRect(colors.me, at - Offset(ring, ring), Size(side + 2 * ring, side + 2 * ring))
        }
        drawIconBox((if (isSelected) selectedIcons else icons).getValue(kind), at, side, kind.style.color, colors.onMe)
    }

    companion object {
        const val ICON = 28f
        private const val SELECTED_ICON = 46f
        private const val PADDING = 6f
        private const val GAP = 2f
        private const val HALO = 3.5f
        private const val LINE_WIDTH = 112f
        private const val LINE_HEIGHT = 0.95f
        private const val BASELINE = 0.74f
        private const val LARGEST_FONT_SCALE = 2f
        private const val LARGEST_ICON_SCALE = 1.5f
    }
}

/** A filled square with a dark frame and an icon in it. */
internal fun DrawScope.drawIconBox(icon: Painter, at: Offset, side: Float, color: Color, ink: Color) {
    val frame = side / 14
    drawRect(color, at, Size(side, side))
    drawRect(ink, at + Offset(frame / 2, frame / 2), Size(side - frame, side - frame), style = Stroke(frame))
    val inner = side * 0.64f
    translate(at.x + (side - inner) / 2, at.y + (side - inner) / 2) {
        with(icon) { draw(Size(inner, inner), colorFilter = ColorFilter.tint(ink)) }
    }
}

/** Breaks a name into at most three lines. The last one ends with dots if something is missing. */
internal fun wrap(text: String, width: Float, measure: (String) -> Float): List<String> {
    val lines = mutableListOf("")
    for (word in text.trim().split(Regex("\\s+"))) {
        val longer = if (lines.last().isEmpty()) word else lines.last() + " " + word
        if (lines.last().isEmpty() || measure(longer) <= width) lines[lines.lastIndex] = longer else lines += word
    }
    val shown = lines.take(MOST_LINES).toMutableList()
    if (lines.size > MOST_LINES) shown[shown.lastIndex] += "…"
    return shown.map { line ->
        var end = line.length
        while (end > 3 && measure(line.take(end)) > width * 1.3f) end--
        if (end < line.length) line.take(end - 1) + "…" else line
    }
}

private const val MOST_LINES = 3

@Composable
internal fun rememberLabelPainter(language: String, simpleFont: Boolean): LabelPainter {
    val resources = LocalResources.current
    val density = LocalDensity.current
    val colors = CongressTheme.colors
    val typeface = remember(resources, simpleFont) { if (simpleFont) Typeface.DEFAULT else resources.getFont(DesignR.font.jersey_10) }
    val isBold = LocalConfiguration.current.fontWeightAdjustment.let { it > 0 && it != Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED }
    val icons = PlaceKind.entries.associateWith { painterResource(it.style.icon) }
    val selectedIcons = PlaceKind.entries.associateWith { painterResource(it.style.icon) }
    return remember(density, colors, language, typeface, isBold) {
        LabelPainter(typeface, density.density, density.fontScale, isBold, colors, icons, selectedIcons, language)
    }
}
