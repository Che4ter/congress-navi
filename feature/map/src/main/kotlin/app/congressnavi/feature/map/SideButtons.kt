package app.congressnavi.feature.map

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.Barbara
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FramedIconButton
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.TouchSize
import app.congressnavi.core.designsystem.framed
import app.congressnavi.core.designsystem.isMotionReduced
import app.congressnavi.core.model.Level
import app.congressnavi.feature.map.plan.MapCameraState

/** Names, floors, direction and the way back to the visitor. */
@Composable
internal fun SideButtons(
    content: MapUiState.Content,
    isMoved: Boolean,
    isTurned: Boolean,
    turnsAlong: Boolean,
    camera: MapCameraState,
    picksLevel: Boolean,
    onPickLevel: (Boolean) -> Unit,
    /** The height that no box covers. */
    spaceAbove: Dp,
    maxHeight: Dp,
    onLevel: (Level) -> Unit,
    onNames: () -> Unit,
    onZoom: (Double) -> Unit,
    onTurn: () -> Unit,
    /** Shows the visitor, or asks where they are. */
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isNavigating = content.sheet is Sheet.Navigation
    if (picksLevel) {
        // All floors need the whole height of a small phone.
        LevelPicker(
            content = content,
            onLevel = {
                onPickLevel(false)
                onLevel(it)
            },
            modifier = modifier.heightIn(max = maxHeight),
        )
        return
    }
    // In a short window the buttons stand in several columns, so that they never cover the instruction.
    FlowColumn(
        modifier = modifier.heightIn(max = maxOf(spaceAbove, TouchSize)),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FramedIconButton(
            icon = if (content.settings.allNames) CongressIcons.LabelFilled else CongressIcons.Label,
            description = stringResource(if (content.settings.allNames) R.string.map_hide_names else DesignR.string.common_show_names),
            onClick = onNames,
        )
        LevelButton(content.level) { onPickLevel(true) }
        if (content.settings.zoomButtons) {
            FramedIconButton(CongressIcons.Add, stringResource(R.string.map_zoom_in), { onZoom(ZOOM_STEP) })
            FramedIconButton(CongressIcons.Remove, stringResource(R.string.map_zoom_out), { onZoom(1 / ZOOM_STEP) })
        }
        if (isNavigating || isTurned) {
            FramedIconButton(
                icon = CongressIcons.Navigation,
                description = stringResource(if (!isNavigating) R.string.map_straighten else if (turnsAlong) R.string.map_fix else R.string.map_turn_along),
                onClick = onTurn,
                active = isNavigating && turnsAlong,
                iconModifier = Modifier.graphicsLayer { rotationZ = -camera.camera.up.toFloat() },
            )
        }
        // Always there, because nobody finds a button that only shows up at times. On the way the map follows by itself.
        if (!isNavigating || isMoved) {
            FramedIconButton(
                icon = CongressIcons.MyLocation,
                description = stringResource(
                    when {
                        content.isLocating -> R.string.map_locating
                        content.position != null -> R.string.map_center
                        content.settings.wifiPositioning == false -> R.string.map_set_position
                        else -> R.string.map_locate
                    },
                ),
                onClick = onLocate,
                active = content.isLocating,
                iconModifier = if (content.isLocating) Modifier.searching() else Modifier,
            )
        }
    }
}

/** An arc that circles around the icon, or stands still if the visitor wants no motion. */
@Composable
private fun Modifier.searching(): Modifier {
    val color = CongressTheme.colors.onMe
    val turn = if (LocalContext.current.isMotionReduced) {
        null
    } else {
        rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(SEARCH_MILLIS, easing = LinearEasing)))
    }
    // Reads the angle only while drawing, so that nothing else has to be built again.
    return drawBehind {
        val diameter = 36.dp.toPx()
        drawArc(
            color = color,
            startAngle = (turn?.value ?: 0f) - 90,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(center.x - diameter / 2, center.y - diameter / 2),
            size = Size(diameter, diameter),
            style = Stroke(3.dp.toPx()),
        )
    }
}

private const val SEARCH_MILLIS = 1_000

@Composable
private fun LevelButton(level: Level, onClick: () -> Unit) {
    val pickLabel = stringResource(R.string.map_pick_level, level.label())
    Box(
        modifier = Modifier
            .size(TouchSize)
            .framed()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = pickLabel },
        contentAlignment = Alignment.Center,
    ) {
        Text(level.shortLabel(), style = MaterialTheme.typography.headlineSmall)
    }
}

/** All floors, with marks for the way and the visitor. */
@Composable
private fun LevelPicker(content: MapUiState.Content, onLevel: (Level) -> Unit, modifier: Modifier = Modifier) {
    val colors = CongressTheme.colors
    val onRoute = content.route?.points?.mapTo(HashSet()) { it.level }.orEmpty()
    val here = content.position?.point?.level
    // The list may be too tall for a small phone. Then it begins at the end where the current floor is.
    val scroll = rememberScrollState(if (content.level < Level.Second) Int.MAX_VALUE else 0)
    val title = stringResource(R.string.map_pick_level, content.level.label())
    Column(modifier.width(190.dp).framed().verticalScroll(scroll).selectableGroup().semantics { paneTitle = title }) {
        for (level in Level.entries.reversed()) {
            val isShown = level == content.level
            val marks = listOfNotNull(
                stringResource(R.string.level_on_way).takeIf { level in onRoute },
                stringResource(R.string.level_you).takeIf { level == here },
            ).joinToString(", ")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background.copy(alpha = 0f))
                    .selectable(isShown, role = Role.RadioButton) { onLevel(level) }
                    .semantics { stateDescription = marks }
                    .defaultMinSize(minHeight = TouchSize)
                    .padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Yellow alone is too weak on both backgrounds.
                val mark = if (level in onRoute) Modifier.background(colors.onMe).padding(2.dp).background(colors.me) else Modifier
                Box(Modifier.width(12.dp).height(TouchSize).then(mark))
                Text(
                    text = level.label(),
                    modifier = Modifier.weight(1f),
                    color = if (isShown) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (level == here) Barbara(Modifier.size(24.dp))
            }
        }
    }
}
