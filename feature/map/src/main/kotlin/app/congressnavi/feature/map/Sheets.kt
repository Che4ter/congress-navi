package app.congressnavi.feature.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.Barbara
import app.congressnavi.core.designsystem.CategoryTile
import app.congressnavi.core.designsystem.CheckRow
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FrameWidth
import app.congressnavi.core.designsystem.FramedButton
import app.congressnavi.core.designsystem.MainButton
import app.congressnavi.core.designsystem.PlainIconButton
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.TitleBar
import app.congressnavi.core.designsystem.TouchSize
import app.congressnavi.core.designsystem.framed
import app.congressnavi.core.designsystem.label
import app.congressnavi.core.designsystem.style
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.RouteStep

private val SheetPadding = 14.dp

/** «Wohin?» and the four buttons. */
@Composable
internal fun HomeSheet(quick: List<PlaceCategory>, onSearch: () -> Unit, onCategory: (PlaceCategory) -> Unit, onSettings: () -> Unit) {
    Column(Modifier.padding(SheetPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .framed(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(role = Role.Button, onClick = onSearch)
                    .defaultMinSize(minHeight = 58.dp)
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(CongressIcons.Search), null, Modifier.size(26.dp))
                Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.headlineSmall)
            }
            // Nobody finds the long press on the buttons below.
            PlainIconButton(CongressIcons.Settings, stringResource(DesignR.string.common_settings), onSettings)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (category in quick) CategoryButton(category, { onCategory(category) }, onSettings, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CategoryButton(category: PlaceCategory, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = CongressTheme.colors
    CategoryTile(
        category,
        modifier.framed(category.style.color, colors.onMe).combinedClickable(
            role = Role.Button,
            onLongClickLabel = stringResource(R.string.home_edit_buttons),
            onLongClick = onLongClick,
            onClick = onClick,
        ),
    )
}

/** A place, how long it takes and the one button to go there. */
@Composable
internal fun DestinationSheet(
    destination: Sheet.Destination,
    isFavorite: Boolean,
    onStart: () -> Unit,
    /** Null if the app may not look for the visitor. */
    onLocate: (() -> Unit)?,
    isLocating: Boolean,
    onSetPosition: () -> Unit,
    onFavorite: () -> Unit,
    /** Null if the name is not for the visitor to change. */
    onRename: (() -> Unit)?,
    onShare: () -> Unit,
    /** Null if nothing from the schedule takes place there. */
    onProgram: (() -> Unit)?,
    onC3nav: () -> Unit,
    onStepFree: () -> Unit,
    onOthers: () -> Unit,
    onClose: () -> Unit,
) {
    val place = destination.place
    val category = destination.category
    val style = category?.style ?: place.kind.style
    val way = destination.way
    Column {
        TitleBar(
            title = category?.label() ?: place.title(),
            color = style.color,
            onColor = CongressTheme.colors.onMe,
        ) {
            PlainIconButton(
                icon = if (isFavorite) CongressIcons.StarFilled else CongressIcons.Star,
                description = stringResource(if (isFavorite) R.string.place_unstar else R.string.place_star),
                onClick = onFavorite,
            )
            if (onRename != null) PlainIconButton(CongressIcons.Edit, stringResource(R.string.place_rename), onRename)
            PlainIconButton(CongressIcons.Share, stringResource(R.string.place_share), onShare)
            PlainIconButton(CongressIcons.Close, stringResource(R.string.close), onClose)
        }
        Column(Modifier.padding(SheetPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (way is Way.Found) Text(minutesText(way.seconds), style = MaterialTheme.typography.displayMedium)
                Column {
                    if (way is Way.Found) {
                        val metres = stringResource(R.string.metres, metres(way.summary.route.metres))
                        Text("$metres, ${stringResource(R.string.place_arrival, way.arrival.clockText())}", style = MaterialTheme.typography.labelLarge)
                        destination.startsAt?.let { Text(startText(way.arrival, it), style = MaterialTheme.typography.labelLarge) }
                    }
                    if (category != null) Text(place.title(), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (category == null) place.details() else place.where(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            destination.from?.let {
                Text(stringResource(R.string.place_from, it.title()), style = MaterialTheme.typography.labelLarge)
            }
            when (way) {
                Way.Searching -> Spacer(Modifier.height(TouchSize * 2))
                Way.NeedsStart -> AskPosition(onLocate, isLocating, onSetPosition)
                is Way.None -> {
                    val text = when {
                        way.isOutdated -> R.string.place_too_new
                        way.withoutStairs -> R.string.place_no_way_without_stairs
                        else -> R.string.place_no_way
                    }
                    Notice(stringResource(text))
                    if (way.isOutdated) FramedButton(stringResource(R.string.place_open_c3nav), onC3nav)
                }
                is Way.Found -> {
                    WayLine(way.summary)
                    MainButton(
                        text = stringResource(if (way.isChecking) R.string.place_checking else DesignR.string.common_go),
                        onClick = onStart,
                        icon = CongressIcons.Navigation,
                        enabled = !way.isChecking,
                    )
                    if (way.isOutdated) {
                        Text(
                            stringResource(R.string.place_outdated),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FramedButton(stringResource(R.string.place_open_c3nav), onC3nav)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                CheckRow(stringResource(R.string.place_step_free), destination.stepFree, { onStepFree() })
                if (category != null) FramedButton(stringResource(R.string.place_show_others), onOthers)
                if (onProgram != null) FramedButton(stringResource(R.string.place_program), onProgram, icon = CongressIcons.Event)
            }
            if (destination.stepFree) {
                Text(
                    stringResource(R.string.place_step_free_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Without a start there is no way, so the app looks for the visitor, or they say where they are. */
@Composable
private fun AskPosition(onLocate: (() -> Unit)?, isLocating: Boolean, onSetPosition: () -> Unit) {
    val question = stringResource(R.string.position_ask)
    val byHand = stringResource(R.string.position_ask_hint)
    Text(question, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    if (onLocate == null) {
        MainButton(byHand, onSetPosition, icon = CongressIcons.Search)
    } else {
        val text = stringResource(if (isLocating) R.string.map_locating else R.string.map_locate)
        MainButton(
            text = text,
            onClick = onLocate,
            // The button on the map has the same name, so a screen reader needs more to tell them apart.
            modifier = Modifier.semantics { contentDescription = "$question $text" },
            icon = CongressIcons.MyLocation,
            enabled = !isLocating,
        )
        FramedButton(byHand, onSetPosition, Modifier.fillMaxWidth(), CongressIcons.Search)
    }
}

@Composable
private fun Notice(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(FrameWidth, CongressTheme.colors.line)
            .padding(14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(CongressIcons.Block), null)
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** The whole way as a line, with every change of floor on it. */
@Composable
private fun WayLine(summary: RouteSummary) {
    val changes = summary.route.steps.filterIsInstance<RouteStep.Change>()
    val steps = stringResource(R.string.step_with_stairs)
    val hasSteps = summary.route.steps.any { it is RouteStep.Walk && it.hasSteps }
    val texts = changes.map { it.text() } + listOfNotNull(steps.takeIf { hasSteps })
    val description = if (texts.isEmpty()) stringResource(R.string.place_same_floor) else texts.joinToString(", ")
    val color = CongressTheme.colors.line
    Row(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        val isCrowded = changes.size > 3 || LocalDensity.current.fontScale > 1.3f
        Box(Modifier.height(NodeSize), Alignment.Center) { Barbara(Modifier.size(24.dp)) }
        for ((i, step) in summary.route.steps.withIndex()) {
            when (step) {
                is RouteStep.Walk -> Box(
                    Modifier.weight(maxOf(step.metres, 12.0).toFloat()).height(NodeSize),
                    Alignment.Center,
                ) { Box(Modifier.fillMaxWidth().height(5.dp).background(color)) }
                is RouteStep.Change -> {
                    // Two changes in a row still need a line between them.
                    if (i > 0 && summary.route.steps[i - 1] is RouteStep.Change) {
                        Box(Modifier.weight(8f).height(NodeSize), Alignment.Center) { Box(Modifier.fillMaxWidth().height(5.dp).background(color)) }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(NodeSize).border(FrameWidth, color), Alignment.Center) {
                            Icon(painterResource(step.kind.icon), null, Modifier.size(22.dp))
                        }
                        if (step.to != step.from) {
                            Text(if (isCrowded || step.to == Level.Mezzanine) step.to.shortLabel() else step.to.label(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                }
            }
        }
        Box(Modifier.height(NodeSize), Alignment.Center) { Icon(painterResource(CongressIcons.Flag), null, Modifier.size(26.dp)) }
    }
}

private val NodeSize = 34.dp

/** Asks what is next to the visitor. */
@Composable
internal fun PickPositionSheet(
    nearby: List<Place>,
    onPick: (Place) -> Unit,
    onSearch: () -> Unit,
    onForget: () -> Unit,
    onClose: () -> Unit,
) {
    Column {
        TitleBar(stringResource(R.string.position_title)) {
            PlainIconButton(CongressIcons.Close, stringResource(R.string.close), onClose)
        }
        Column(Modifier.padding(SheetPadding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (place in nearby) FramedButton(place.title(), { onPick(place) }, icon = place.kind.style.icon)
                FramedButton(stringResource(R.string.position_other), onSearch, icon = CongressIcons.Search)
            }
            FramedButton(stringResource(R.string.position_forget), onForget, Modifier.fillMaxWidth(), CongressIcons.Close)
        }
    }
}

/** The time left while walking. */
@Composable
internal fun NavigationSheet(on: OnTheWay, target: Place, onEnd: () -> Unit) {
    // On a small phone in landscape a large font leaves only space for the time and the distance.
    val hasRoom = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() / fontScale } > 280.dp
    Row(
        modifier = Modifier.padding(SheetPadding),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(minutesText(on.secondsLeft), style = MaterialTheme.typography.displaySmall)
        Column(Modifier.weight(1f)) {
            if (hasRoom) Text(target.title(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.navigation_arrival, on.arrival.clockText()), style = MaterialTheme.typography.labelLarge)
            Text(
                stringResource(R.string.metres, metres(on.metresLeft)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        FramedButton(stringResource(R.string.navigation_end), onEnd)
    }
}

@Composable
internal fun ArrivedSheet(place: Place, onDone: () -> Unit) {
    Column(Modifier.padding(SheetPadding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Barbara(Modifier.size(88.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.arrived_title),
                    Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(place.title())
            }
        }
        MainButton(stringResource(R.string.arrived_done), onDone)
    }
}
