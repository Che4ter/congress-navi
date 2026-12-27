package app.congressnavi.feature.map

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FrameWidth
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.TouchSize
import app.congressnavi.core.designsystem.framed
import app.congressnavi.core.model.RouteStep
import app.congressnavi.core.model.TurnHint
import app.congressnavi.core.model.turnDegrees
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The yellow box that says what to do now. A tap shows all steps. */
@Composable
internal fun NavigationBox(
    navigation: Sheet.Navigation,
    /** Without a compass the arrow fits the map instead of the phone. */
    hasCompass: Boolean,
    /** The phone has a compass, but it says nothing. */
    isCompassSilent: Boolean,
    /** Direction of the arrow on the screen in degrees, read while drawing. */
    arrow: () -> Float,
    onConfirmStep: () -> Unit,
    onConfirmPosition: () -> Unit,
    onWrongPosition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CongressTheme.colors
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val on = navigation.on
    val route = navigation.route.route
    val step = route.steps[on.step]
    // A plain step on does not need a row of its own, unlike a question about where the visitor is.
    val asksForNext = on.byHand && !on.isLost && step is RouteStep.Walk && !(on.isClose && on.step == route.steps.lastIndex)
    Column(modifier.border(FrameWidth, colors.me).padding(FrameWidth).framed(colors.me, colors.onMe).padding(FrameWidth)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(if (isOpen) R.string.navigation_hide_steps else R.string.navigation_show_steps),
                ) { isOpen = !isOpen }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step is RouteStep.Change) {
                Icon(painterResource(step.kind.icon), null, Modifier.size(44.dp), tint = colors.onMe)
            } else {
                Icon(
                    painter = painterResource(CongressIcons.Navigation),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp).graphicsLayer { rotationZ = arrow() },
                    tint = colors.onMe,
                )
            }
            Column(Modifier.weight(1f)) {
                Instruction(navigation, step, if (hasCompass) rememberDirection(arrow) else null)
                if (!hasCompass && step is RouteStep.Walk) {
                    val text = if (isCompassSilent) R.string.navigation_silent_compass else R.string.navigation_no_compass
                    Text(stringResource(text), color = colors.onMe, style = MaterialTheme.typography.bodySmall)
                }
            }
            Icon(painterResource(if (isOpen) CongressIcons.ExpandLess else CongressIcons.ExpandMore), null, tint = colors.onMe)
        }
        when {
            on.isLost -> BoxButton(stringResource(R.string.navigation_still_here), onConfirmPosition)
            step is RouteStep.Change -> BoxButton(step.confirmText(), onConfirmStep)
            on.isClose && on.step == route.steps.lastIndex -> BoxButton(stringResource(R.string.navigation_arrived), onConfirmStep)
            on.isClose && !on.byHand -> route.nextChange(on.step)?.let { BoxButton(it.confirmText(), onConfirmStep) }
        }
        if (isOpen) {
            if (asksForNext) BoxButton(stringResource(DesignR.string.common_next), onConfirmStep)
            Steps(navigation, onWrongPosition)
        } else if (on.isLost) {
            BlackButton(CongressIcons.WrongLocation, stringResource(R.string.navigation_elsewhere), onWrongPosition)
        } else {
            NextStep(navigation, onConfirmStep.takeIf { asksForNext })
        }
    }
}

@Composable
private fun Instruction(navigation: Sheet.Navigation, step: RouteStep, direction: Direction?) {
    val ink = CongressTheme.colors.onMe
    val on = navigation.on
    val title = MaterialTheme.typography.titleMedium
    // A screen reader hears each new instruction once, but not every metre.
    val spoken = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    val next = navigation.route.route.nextChange(on.step)
    val goal = when {
        on.landmark != null -> stringResource(R.string.towards_place, on.landmark.name.text())
        next != null -> next.towards()
        else -> stringResource(R.string.towards_target, navigation.destination.place.title())
    }
    when {
        on.isLost -> Text(stringResource(R.string.navigation_lost), spoken, ink, style = title)
        step is RouteStep.Change -> Text(step.text(), spoken, ink, style = title)
        on.turn != null -> {
            val turn = when (on.turn) {
                TurnHint.Left -> R.string.turn_left
                TurnHint.Right -> R.string.turn_right
                TurnHint.Around -> R.string.turn_around
            }
            Text(stringResource(turn), spoken, ink, style = MaterialTheme.typography.headlineSmall)
            Text(goal, color = ink, style = MaterialTheme.typography.labelLarge)
        }
        else -> {
            Text(stringResource(R.string.metres, metres(on.metresToChange)), color = ink, style = MaterialTheme.typography.headlineLarge)
            // Whoever does not see the arrow hears where it points.
            val sentence = listOfNotNull(direction?.let { stringResource(it.text) }, goal).joinToString(", ")
            Text(goal, spoken.semantics { contentDescription = sentence }, ink, style = title)
            if (step is RouteStep.Walk && step.hasSteps) Text(stringResource(R.string.step_with_stairs), color = ink, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The arrow in words. */
private enum class Direction(@StringRes val text: Int) {
    Ahead(R.string.step_walk),
    Left(R.string.direction_left),
    Right(R.string.direction_right),
    Behind(R.string.direction_behind),
}

/** Changes only if the arrow points somewhere else for a moment, because a hand is never quiet. */
@Composable
private fun rememberDirection(arrow: () -> Float): Direction {
    var direction by remember { mutableStateOf(directionOf(arrow(), null)) }
    val current by rememberUpdatedState(arrow)
    LaunchedEffect(Unit) {
        snapshotFlow { directionOf(current(), direction) }.collectLatest {
            delay(QUIET_MILLIS)
            direction = it
        }
    }
    return direction
}

private fun directionOf(degrees: Float, before: Direction?): Direction {
    val turn = turnDegrees(0.0, degrees.toDouble())
    val margin = { side: Direction -> if (side == before) 10 else 0 }
    return when {
        abs(turn) < 35 + margin(Direction.Ahead) -> Direction.Ahead
        abs(turn) > 135 - margin(Direction.Behind) -> Direction.Behind
        turn < 0 -> Direction.Left
        else -> Direction.Right
    }
}

private const val QUIET_MILLIS = 700L

/** What comes after the current instruction. */
@Composable
private fun NextStep(navigation: Sheet.Navigation, onNext: (() -> Unit)?) {
    val colors = CongressTheme.colors
    val steps = navigation.route.route.steps
    val now = navigation.on.step
    val nextIndex = if (steps[now] is RouteStep.Change) now + 1 else (now..steps.lastIndex).firstOrNull { steps[it] is RouteStep.Change }
    val next = nextIndex?.let(steps::getOrNull)
    Row(
        modifier = Modifier.fillMaxWidth().background(colors.onMe).padding(start = 12.dp, end = if (onNext == null) 12.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(next?.icon ?: CongressIcons.Flag), null, Modifier.size(20.dp), tint = colors.me)
        Text(stringResource(R.string.navigation_then), color = colors.me, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = if (nextIndex == null || next == null) stringResource(R.string.navigation_then_there) else navigation.route.stepText(nextIndex),
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            color = colors.onBlack,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (onNext != null) {
            Box(
                modifier = Modifier
                    .padding(FrameWidth)
                    .background(colors.me)
                    .clickable(role = Role.Button, onClick = onNext)
                    .defaultMinSize(TouchSize, TouchSize)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(DesignR.string.common_next), color = colors.onMe, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** All steps that are left, and the way out if the position is wrong. */
@Composable
private fun Steps(navigation: Sheet.Navigation, onWrongPosition: () -> Unit) {
    val colors = CongressTheme.colors
    val steps = navigation.route.route.steps
    Column(Modifier.fillMaxWidth().background(colors.onMe).heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
        for (i in navigation.on.step + 1..steps.lastIndex) {
            val step = steps[i]
            val metres = if (step is RouteStep.Walk) stringResource(R.string.metres, metres(step.metres)) else null
            StepRow(step.icon, listOfNotNull(navigation.route.stepText(i), metres).joinToString(", "))
        }
        StepRow(CongressIcons.Flag, navigation.destination.place.title())
        BlackButton(CongressIcons.WrongLocation, stringResource(R.string.navigation_elsewhere), onWrongPosition)
    }
}

@Composable
private fun StepRow(icon: Int, text: String, modifier: Modifier = Modifier) {
    val colors = CongressTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = colors.me)
        Text(text, color = colors.onBlack, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BlackButton(icon: Int, text: String, onClick: () -> Unit) {
    StepRow(
        icon,
        text,
        Modifier.background(CongressTheme.colors.onMe).clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = TouchSize),
    )
}

@Composable
private fun BoxButton(text: String, onClick: () -> Unit) {
    val colors = CongressTheme.colors
    Row(
        modifier = Modifier
            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            .fillMaxWidth()
            .background(colors.onMe)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = TouchSize)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = colors.me, style = MaterialTheme.typography.titleMedium)
    }
}
