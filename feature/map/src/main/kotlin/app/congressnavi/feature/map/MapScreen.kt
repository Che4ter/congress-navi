package app.congressnavi.feature.map

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.congressnavi.core.designsystem.Barbara
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FramedIconButton
import app.congressnavi.core.designsystem.TouchSize
import app.congressnavi.core.designsystem.framed
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.turnDegrees
import app.congressnavi.core.model.webLink
import app.congressnavi.feature.map.plan.FloorPlan
import app.congressnavi.feature.map.plan.LabelRules
import app.congressnavi.feature.map.plan.MapCameraState
import app.congressnavi.feature.map.plan.Me
import app.congressnavi.feature.map.plan.Overlay
import app.congressnavi.feature.map.plan.PlanOverlay
import app.congressnavi.feature.map.plan.ShownLabels
import app.congressnavi.feature.map.plan.asMe
import app.congressnavi.feature.map.plan.placeAt
import app.congressnavi.feature.map.plan.planGestures
import app.congressnavi.feature.map.plan.planWheel
import app.congressnavi.feature.map.plan.rememberLabelPainter
import app.congressnavi.feature.map.plan.rememberMapCameraState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** The map with everything on it. [onSettings] and [onEditQuick] lead to the settings. */
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    onSettings: () -> Unit,
    onEditQuick: () -> Unit,
    modifier: Modifier = Modifier,
    drawing: CoroutineDispatcher = rememberDrawingDispatcher(),
) {
    LifecycleStartEffect(viewModel) {
        viewModel.onVisible()
        onStopOrDispose { viewModel.onHidden() }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val heading = viewModel.heading.collectAsStateWithLifecycle()
    when (val content = state) {
        MapUiState.Loading -> Box(modifier.fillMaxSize().background(CongressTheme.colors.map.outside), Alignment.Center) {
            Barbara(Modifier.size(96.dp))
        }
        is MapUiState.Content -> Content(content, heading, viewModel, onSettings, onEditQuick, drawing, modifier)
    }
}

/** One thread is enough for the floor, and a painter works on one picture at a time. */
@Composable
private fun rememberDrawingDispatcher(): CoroutineDispatcher = remember { Dispatchers.Default.limitedParallelism(1) }

/** Whether the visitor turned off animations in the system. */
private fun Context.isMotionReduced() = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** Parts of the screen that cover the map. */
private enum class Part { Top, Side, Sheet }

@Composable
private fun Content(
    content: MapUiState.Content,
    heading: State<Double?>,
    viewModel: MapViewModel,
    onSettings: () -> Unit,
    onEditQuick: () -> Unit,
    drawing: CoroutineDispatcher,
    modifier: Modifier = Modifier,
) {
    val camera = rememberMapCameraState()
    val navigation = content.sheet as? Sheet.Navigation
    val parts = remember { mutableStateMapOf<Part, Rect>() }
    var map by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var isMoved by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var turnsAlong by rememberSaveable { mutableStateOf(!context.isMotionReduced()) }
    // Without a compass nobody knows how to turn the map.
    // Derived, because the heading changes many times per second and nothing else here depends on it.
    val hasCompass by remember { derivedStateOf { heading.value != null } }
    val turns = turnsAlong && hasCompass
    val shown = remember { ShownLabels() }
    var picksLevel by rememberSaveable { mutableStateOf(false) }

    // Whatever the visitor looked at before, the way begins with them in the middle.
    LaunchedEffect(navigation != null) { if (navigation != null) isMoved = false }
    val hasCard = content.sheet is Sheet.Destination
    LaunchedEffect(hasCard) {
        while (hasCard) {
            delay(ARRIVAL_MILLIS)
            viewModel.refreshArrival()
        }
    }
    val message = rememberMessage(content.event)
    // The search covers everything, also for a screen reader.
    val below = if (content.search != null) Modifier.clearAndSetSemantics {} else Modifier

    CameraMoves(content, camera, heading, isFollowing = navigation != null && !isMoved, turns = turns, onFocus = { isMoved = false })
    var touches by remember { mutableIntStateOf(0) }
    ScreenEvents(content.event, isNavigating = navigation != null, signOfLife = content.position to touches)
    // On the way the back button leaves the app, so that nobody ends the navigation by accident.
    BackHandler(content.sheet != Sheet.Home && navigation == null) { viewModel.close() }
    BackHandler(picksLevel) { picksLevel = false }

    val countTouches = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touches++
        }
    }
    val onZoom = { factor: Double ->
        isMoved = true
        camera.zoomBy(factor)
    }
    BoxWithConstraints(modifier.fillMaxSize().then(countTouches).onKeyEvent { event -> event.zoomFactor()?.let(onZoom) != null }) {
        val isWide = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxHeight < 520.dp)
        val density = LocalDensity.current
        val sizePx = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        fun Modifier.covers(part: Part) = onGloballyPositioned { at -> map?.takeIf { it.isAttached }?.let { parts[part] = it.localBoundingBoxOf(at) } }

        LaunchedEffect(isWide, sizePx, content.sheet::class) { if (content.sheet == Sheet.Home) parts.remove(Part.Sheet) }
        val top = parts[Part.Top]?.bottom ?: 0f
        val sheet = parts[Part.Sheet]
        LaunchedEffect(top, sheet, sizePx, isWide, turns, navigation != null) {
            camera.size = sizePx
            val free = if (isWide) Rect(sheet?.right ?: 0f, top, sizePx.width, sizePx.height) else Rect(0f, top, sizePx.width, sheet?.top ?: sizePx.height)
            camera.layOut(free, looksAhead = navigation != null && turns)
        }

        PlanLayers(
            content = content,
            camera = camera,
            heading = heading,
            covered = { parts.values.toList() },
            shown = shown,
            drawing = drawing,
            onZoom = onZoom,
            modifier = Modifier
                .fillMaxSize()
                .then(below)
                .onGloballyPositioned { map = it }
                .pointerInput(camera) { planWheel(camera, onMove = { isMoved = true }) }
                .pointerInput(camera) {
                    planGestures(camera, onMove = { isMoved = true }) { tap ->
                        if (picksLevel) {
                            picksLevel = false
                            return@planGestures
                        }
                        val now = viewModel.uiState.value as? MapUiState.Content ?: return@planGestures
                        val place = placeAt(tap, shown.labels, now.places, now.level, 24.dp.toPx()) { camera.project(it.point) }
                        when (now.sheet) {
                            is Sheet.Navigation, is Sheet.Arrived -> Unit
                            is Sheet.PickPosition -> place?.let(viewModel::standAt)
                            Sheet.Home -> place?.let(viewModel::choose)
                            is Sheet.Destination -> if (place != null) viewModel.choose(place) else viewModel.close()
                        }
                    }
                },
        )

        val sheetWidth = 380.dp
        // Without the keyboard, so that the map does not jump when the search closes.
        val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val sides = bars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        TopBoxes(
            content = content,
            camera = camera,
            heading = heading,
            viewModel = viewModel,
            message = message.takeIf { content.search == null },
            modifier = below
                .align(Alignment.TopEnd)
                .then(if (isWide) Modifier.width(maxWidth - sheetWidth) else Modifier.fillMaxWidth())
                .windowInsetsPadding(sides)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .covers(Part.Top),
        )
        val isTurned by remember { derivedStateOf { abs(turnDegrees(camera.camera.up, 0.0)) > 2 } }
        SideButtons(
            content = content,
            isMoved = isMoved,
            isTurned = isTurned,
            turnsAlong = turns,
            camera = camera,
            picksLevel = picksLevel,
            onPickLevel = { picksLevel = it },
            spaceAbove = with(density) { ((if (isWide) sizePx.height else sheet?.top ?: sizePx.height) - top).toDp() } - 24.dp,
            maxHeight = (if (isWide || sheet == null) maxHeight else with(density) { sheet.top.toDp() }) - bars.asPaddingValues().calculateTopPadding() - 24.dp,
            onLevel = {
                viewModel.showLevel(it)
                isMoved = true
            },
            onNames = viewModel::toggleNames,
            onZoom = onZoom,
            onTurn = { if (navigation != null) turnsAlong = !turnsAlong else camera.animateTo(camera.camera.copy(up = 0.0)) },
            onCenter = {
                isMoved = false
                content.position?.let { position ->
                    viewModel.showLevel(position.point.level)
                    if (navigation == null) camera.animateTo(camera.at(position.point, maxOf(camera.zoom, 6.0)))
                }
            },
            modifier = below
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(bars.only(WindowInsetsSides.Horizontal + if (isWide) WindowInsetsSides.Bottom else WindowInsetsSides.End))
                .offset { IntOffset(0, if (isWide || sheet == null) 0 else (sheet.top - sizePx.height).roundToInt()) }
                .padding(12.dp)
                .covers(Part.Side),
        )
        SheetArea(
            content = content,
            viewModel = viewModel,
            onEditQuick = onEditQuick,
            modifier = if (isWide) {
                below.align(Alignment.TopStart).width(sheetWidth).fillMaxHeight().covers(Part.Sheet)
            } else {
                below.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * 0.66f).covers(Part.Sheet)
            },
            insets = if (isWide) {
                bars.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            } else {
                bars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            },
        )
        content.search?.let { search ->
            SearchScreen(
                content = content,
                search = search,
                message = message,
                onQuery = viewModel::search,
                onChoose = viewModel::choose,
                onCategory = viewModel::openCategory,
                onSettings = onSettings,
                onClose = viewModel::closeSearch,
            )
        }
    }
    content.otherTarget?.let { target ->
        QuestionDialog(
            title = stringResource(R.string.other_target_title),
            text = stringResource(R.string.other_target_text, target.place.name.text()),
            yes = stringResource(R.string.other_target_yes),
            no = stringResource(R.string.other_target_no),
            onAnswer = viewModel::changeTarget,
        )
    }
}

@Composable
private fun PlanLayers(
    content: MapUiState.Content,
    camera: MapCameraState,
    heading: State<Double?>,
    covered: () -> List<Rect>,
    shown: ShownLabels,
    drawing: CoroutineDispatcher,
    onZoom: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheet = content.sheet
    val navigation = sheet as? Sheet.Navigation
    val destination = navigation?.destination ?: sheet as? Sheet.Destination
    val description = stringResource(R.string.map_description, content.level.label())
    val zoomIn = stringResource(R.string.map_zoom_in)
    val zoomOut = stringResource(R.string.map_zoom_out)
    Box(
        modifier.semantics {
            contentDescription = description
            customActions = listOf(ZOOM_STEP to zoomIn, 1 / ZOOM_STEP to zoomOut).map { (factor, label) ->
                CustomAccessibilityAction(label) {
                    onZoom(factor)
                    true
                }
            }
        },
    ) {
        FloorPlan(camera, content.floors[content.level], drawing, Modifier.fillMaxSize())
        PlanOverlay(
            state = camera,
            overlay = Overlay(
                level = content.level,
                places = content.places,
                rules = LabelRules(
                    level = content.level,
                    selected = destination?.place ?: (sheet as? Sheet.Arrived)?.place,
                    landmark = navigation?.on?.landmark,
                    kinds = destination?.category?.kinds?.takeIf { navigation == null },
                    navigating = navigation != null,
                    allNames = content.settings.allNames,
                ),
                route = navigation?.route?.route ?: (destination?.way as? Way.Found)?.summary?.route,
                walkedTo = navigation?.on?.walkedTo ?: 0,
                me = navigation?.on?.let { Me(it.shown, it.accuracy, it.bearing) } ?: content.position?.asMe(),
            ),
            heading = { heading.value },
            covered = covered,
            labels = rememberLabelPainter(appLanguage()),
            shown = shown,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private const val ZOOM_STEP = 1.6

/** Plus and minus on a keyboard. */
private fun KeyEvent.zoomFactor(): Double? = if (type != KeyEventType.KeyDown) {
    null
} else {
    when (key) {
        Key.Plus, Key.Equals, Key.NumPadAdd, Key.ZoomIn -> ZOOM_STEP
        Key.Minus, Key.NumPadSubtract, Key.ZoomOut -> 1 / ZOOM_STEP
        else -> null
    }
}

/** Moves the camera to what is new, or along with the visitor. */
@Composable
private fun CameraMoves(
    content: MapUiState.Content,
    camera: MapCameraState,
    heading: State<Double?>,
    isFollowing: Boolean,
    turns: Boolean,
    onFocus: () -> Unit,
) {
    var lastFocus by rememberSaveable { mutableIntStateOf(0) }
    val focus = content.focus
    LaunchedEffect(focus?.id) {
        if (focus == null || focus.points.isEmpty() || focus.id <= lastFocus) return@LaunchedEffect
        // The sheet has to get its new size first, because the map uses the rest.
        repeat(2) { withFrameNanos {} }
        lastFocus = focus.id
        onFocus()
        camera.animateTo(if (focus.points.size == 1) camera.at(focus.points.first(), PLACE_ZOOM) else camera.fitting(focus.points))
    }
    val current by rememberUpdatedState(content)
    LaunchedEffect(isFollowing, turns) {
        if (!isFollowing) return@LaunchedEffect
        camera.stop()
        var up = camera.camera.up
        snapshotFlow {
            val shown = (current.sheet as? Sheet.Navigation)?.on?.shown
            val wanted = if (turns) heading.value ?: up else 0.0
            if (abs(turnDegrees(up, wanted)) > QUIET_DEGREES || !turns) up = wanted
            shown?.let { camera.at(it, NAVIGATION_ZOOM).copy(up = up) }
        }.collectLatest { target ->
            if (target == null) return@collectLatest
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val part = 1 - exp((last - now) / 1e9 * FOLLOW_SPEED)
                last = now
                val next = camera.camera.towards(target, part)
                val isThere = abs(turnDegrees(next.up, target.up)) < 0.1 && maxOf(abs(next.x - target.x), abs(next.y - target.y)) * target.scale < 0.5 &&
                    abs(next.scale / target.scale - 1) < 0.002
                camera.jumpTo(if (isThere) target else next)
                if (isThere) break
            }
        }
    }
}

private const val PLACE_ZOOM = 6.0
private const val NAVIGATION_ZOOM = 8.0
private const val FOLLOW_SPEED = 5.0
private const val QUIET_DEGREES = 3.0

/** Vibrations, and a screen that stays on during the navigation. */
@Composable
private fun ScreenEvents(event: Event?, isNavigating: Boolean, signOfLife: Any?) {
    val view = LocalView.current
    // A phone that lies forgotten on a table would be empty soon.
    LaunchedEffect(view, isNavigating, signOfLife) {
        view.keepScreenOn = isNavigating
        delay(FORGOTTEN_MILLIS)
        view.keepScreenOn = false
    }
    DisposableEffect(view) { onDispose { view.keepScreenOn = false } }
    var felt by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(event?.id) {
        if (event == null || event.id <= felt) return@LaunchedEffect
        felt = event.id
        when (event.kind) {
            Event.Kind.Aligned -> view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            Event.Kind.Rerouted -> view.performHapticFeedback(HapticFeedbackConstants.REJECT)
            Event.Kind.Arrived -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            else -> Unit
        }
    }
}

/** The position or the instruction, and below it short messages. */
@Composable
private fun TopBoxes(
    content: MapUiState.Content,
    camera: MapCameraState,
    heading: State<Double?>,
    viewModel: MapViewModel,
    message: Int?,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val sheet = content.sheet) {
            Sheet.Home -> PositionBox(content, viewModel::correctPosition)
            is Sheet.Navigation -> NavigationBox(
                navigation = sheet,
                arrow = {
                    val bearing = sheet.on.bearing
                    // Without a compass the arrow fits the map on the screen, else the phone in the hand.
                    if (bearing == null) 0f else turnDegrees(heading.value ?: camera.camera.up, bearing).toFloat()
                },
                onConfirmStep = viewModel::confirmStep,
                onConfirmPosition = viewModel::confirmPosition,
                onWrongPosition = viewModel::correctPosition,
            )
            else -> Unit
        }
        if (message != null) Message(message)
    }
}

@Composable
private fun PositionBox(content: MapUiState.Content, onClick: () -> Unit) {
    val position = content.position
    val isLarge = LocalDensity.current.fontScale > 1.3f
    val wrong = @Composable {
        Text(
            text = stringResource(R.string.position_wrong),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            textDecoration = TextDecoration.Underline,
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .framed()
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 54.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Barbara(Modifier.size(36.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (position == null) stringResource(R.string.position_ask) else content.nearby?.name?.text() ?: stringResource(R.string.position_known),
                style = MaterialTheme.typography.titleMedium,
                maxLines = if (isLarge) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (position == null) {
                    stringResource(R.string.position_ask_hint)
                } else {
                    listOfNotNull(
                        content.nearby?.hall?.text(),
                        position.point.level.label(),
                        stringResource(R.string.position_accuracy, position.accuracy.roundToInt()),
                    ).joinToString(", ")
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (isLarge) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (position != null && isLarge) wrong()
        }
        if (position != null && !isLarge) wrong()
    }
}

/** The text of the last [event] as long as it is new. */
@Composable
private fun rememberMessage(event: Event?): Int? {
    var seen by rememberSaveable { mutableIntStateOf(0) }
    // An event without a text leaves the current message alone.
    var shown by remember { mutableStateOf<Event?>(null) }
    LaunchedEffect(event?.id) {
        if (event == null || event.id <= seen) return@LaunchedEffect
        seen = event.id
        if (event.kind.message != null) shown = event
    }
    LaunchedEffect(shown) {
        delay(MESSAGE_MILLIS)
        shown = null
    }
    return shown?.kind?.message
}

@Composable
internal fun Message(text: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(text),
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.inverseSurface)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.inverseOnSurface,
        style = MaterialTheme.typography.labelLarge,
    )
}

private val Event.Kind.message: Int?
    get() = when (this) {
        Event.Kind.PositionSet -> R.string.message_position_set
        Event.Kind.Rerouted -> R.string.message_rerouted
        Event.Kind.ClosedNextOne -> R.string.message_closed_next
        Event.Kind.ClosedAfterAll -> R.string.message_closed_after_all
        Event.Kind.NotChecked -> R.string.message_not_checked
        Event.Kind.UnknownPlace -> R.string.message_unknown_place
        Event.Kind.StepsDenied -> R.string.message_steps_denied
        Event.Kind.Aligned, Event.Kind.Arrived -> null
    }

private const val MESSAGE_MILLIS = 4_000L
private const val FORGOTTEN_MILLIS = 300_000L
private const val ARRIVAL_MILLIS = 20_000L

/** Names, floors, direction and the way back to the visitor. */
@Composable
private fun SideButtons(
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
    onCenter: () -> Unit,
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
            description = stringResource(if (content.settings.allNames) R.string.map_hide_names else R.string.map_show_names),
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
        if (isMoved && content.position != null) {
            FramedIconButton(CongressIcons.MyLocation, stringResource(R.string.map_center), onCenter)
        }
    }
}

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
    val route = (content.sheet as? Sheet.Destination)?.way.let { it as? Way.Found }?.summary?.route
        ?: (content.sheet as? Sheet.Navigation)?.route?.route
    val onRoute = route?.points?.mapTo(HashSet()) { it.level }.orEmpty()
    val here = content.position?.point?.level
    // The list may be too tall for a small phone. Then it begins at the end where the current floor is.
    val scroll = rememberScrollState(if (content.level < Level.Second) Int.MAX_VALUE else 0)
    Column(modifier.width(190.dp).framed().verticalScroll(scroll)) {
        for (level in Level.entries.reversed()) {
            val isShown = level == content.level
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background.copy(alpha = 0f))
                    .clickable(role = Role.Button) { onLevel(level) }
                    .semantics { selected = isShown }
                    .defaultMinSize(minHeight = TouchSize)
                    .padding(end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(7.dp).height(TouchSize).background(if (level in onRoute) colors.me else colors.me.copy(alpha = 0f)))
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

@Composable
private fun SheetArea(
    content: MapUiState.Content,
    viewModel: MapViewModel,
    onEditQuick: () -> Unit,
    insets: WindowInsets,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val askSteps = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        viewModel.start()
        viewModel.onPermissionChanged(isGranted)
    }
    var explainsSteps by rememberSaveable { mutableStateOf(false) }
    if (explainsSteps) {
        QuestionDialog(
            title = stringResource(R.string.steps_title),
            text = stringResource(R.string.steps_text),
            yes = stringResource(R.string.steps_yes),
            no = stringResource(R.string.steps_no),
        ) { isAllowed ->
            explainsSteps = false
            if (isAllowed) askSteps.launch(STEP_PERMISSION) else viewModel.start()
        }
    }
    Column(
        modifier
            .background(MaterialTheme.colorScheme.background)
            // Taps between the buttons must not reach the map below.
            .pointerInput(Unit) {}
            .semantics { isTraversalGroup = true },
    ) {
        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)
        Column(Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(insets)) {
            when (val sheet = content.sheet) {
                Sheet.Home -> HomeSheet(content.settings.quickCategories, viewModel::openSearch, viewModel::openCategory, onEditQuick)
                is Sheet.Destination -> DestinationSheet(
                    destination = sheet,
                    isFavorite = sheet.place.id in content.settings.favorites,
                    onStart = {
                        when {
                            context.checkSelfPermission(STEP_PERMISSION) == PackageManager.PERMISSION_GRANTED -> viewModel.start()
                            // Somebody who said no once should know what it is for.
                            activity?.shouldShowRequestPermissionRationale(STEP_PERMISSION) == true -> explainsSteps = true
                            else -> askSteps.launch(STEP_PERMISSION)
                        }
                    },
                    onSetPosition = viewModel::correctPosition,
                    onFavorite = { viewModel.toggleFavorite(sheet.place) },
                    onShare = { context.share(sheet.place.webLink()) },
                    onStepFree = viewModel::toggleStepFree,
                    onOthers = { sheet.category?.let(viewModel::listCategory) },
                    onClose = viewModel::close,
                )
                is Sheet.PickPosition -> PickPositionSheet(
                    nearby = sheet.nearby,
                    onPick = viewModel::standAt,
                    onSearch = viewModel::searchPosition,
                    onShare = { content.position?.let { context.share(it.point.webLink()) } },
                    onClose = viewModel::close,
                )
                is Sheet.Navigation -> NavigationSheet(sheet.on, viewModel::close)
                is Sheet.Arrived -> ArrivedSheet(sheet.place, viewModel::close)
            }
        }
    }
}

private const val STEP_PERMISSION = Manifest.permission.ACTIVITY_RECOGNITION

/** A link to c3nav, because everybody can open it. */
private fun Context.share(link: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
    startActivity(Intent.createChooser(send, null))
}

@Composable
private fun QuestionDialog(title: String, text: String, yes: String, no: String, onAnswer: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton({ onAnswer(true) }) { Text(yes) } },
        dismissButton = { TextButton({ onAnswer(false) }) { Text(no) } },
    )
}
