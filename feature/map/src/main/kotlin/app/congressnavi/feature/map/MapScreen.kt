package app.congressnavi.feature.map

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.congressnavi.core.designsystem.Barbara
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.designsystem.FrameDivider
import app.congressnavi.core.designsystem.FrameWidth
import app.congressnavi.core.designsystem.isMotionReduced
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay

/** The map with everything on it. [homeNotice] comes first on the start sheet, and never while the visitor is on the way. */
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    drawing: CoroutineDispatcher = rememberDrawingDispatcher(),
    homeNotice: @Composable () -> Unit = {},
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
        is MapUiState.Content -> Content(content, heading, viewModel, onSettings, drawing, homeNotice, modifier)
    }
}

/** One thread is enough for the floor, and a painter works on one picture at a time. */
@Composable
private fun rememberDrawingDispatcher(): CoroutineDispatcher = remember { Dispatchers.Default.limitedParallelism(1) }

private const val ARRIVAL_MILLIS = 20_000L

/** Parts of the screen that cover the map. */
private enum class Part { Top, Side, Sheet }

@Composable
private fun Content(
    content: MapUiState.Content,
    heading: State<Double?>,
    viewModel: MapViewModel,
    onSettings: () -> Unit,
    drawing: CoroutineDispatcher,
    homeNotice: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val camera = rememberMapCameraState()
    val navigation = content.sheet as? Sheet.Navigation
    val parts = remember { mutableStateMapOf<Part, Rect>() }
    var map by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var isMoved by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val turnsAlong = content.settings.turnsAlong ?: !context.isMotionReduced
    // Without a compass nobody knows how to turn the map.
    // Derived, because the heading changes many times per second and nothing else here depends on it.
    val hasCompass by remember { derivedStateOf { heading.value != null } }
    val turns = turnsAlong && hasCompass
    val shown = remember { ShownLabels() }
    var picksLevel by rememberSaveable { mutableStateOf(false) }
    val onLocate = {
        content.position?.let { position ->
            isMoved = false
            viewModel.showLevel(position.point.level)
            if (navigation == null) camera.animateTo(camera.at(position.point, maxOf(camera.zoom, 6.0)))
        }
        viewModel.locate()
    }
    val activity = LocalActivity.current
    // The answer does not matter here, without the permission the app just asks the visitor.
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onLocate() }
    var offersWifi by rememberSaveable { mutableStateOf(false) }
    var explainsPause by rememberSaveable { mutableStateOf(false) }
    val askAndLocate = {
        // Whoever said no once is not asked again here, but may allow it in the settings.
        val needed = context.locationPermissions(byWifi = content.settings.wifiPositioning == true)
        val asks = navigation == null && context.checkSelfPermission(needed.first()) != PackageManager.PERMISSION_GRANTED &&
            activity?.shouldShowRequestPermissionRationale(needed.first()) != true
        when {
            navigation == null && content.settings.wifiPositioning == null -> offersWifi = true
            asks -> askLocation.launch(needed)
            else -> onLocate()
        }
    }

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
    // The search covers everything, also for a screen reader and a keyboard.
    val below = if (content.search == null) Modifier else {
        Modifier.clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()
    }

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
    val haptics = LocalHapticFeedback.current
    val onZoom = { factor: Double ->
        isMoved = true
        camera.zoomBy(factor)
    }
    val onPan = { x: Int, y: Int ->
        isMoved = true
        camera.panBy(x, y)
    }
    BoxWithConstraints(modifier.fillMaxSize().then(countTouches).onKeyEvent { event -> event.zoomFactor()?.let(onZoom) != null }) {
        val isWide = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxHeight < 520.dp)
        val density = LocalDensity.current
        val sizePx = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        fun Modifier.covers(part: Part) = onGloballyPositioned { at -> map?.takeIf { it.isAttached }?.let { parts[part] = it.localBoundingBoxOf(at) } }

        LaunchedEffect(isWide, sizePx, content.sheet::class) {
            if (isWide) parts.remove(Part.Top) else if (content.sheet == Sheet.Home) parts.remove(Part.Sheet)
        }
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
            onPan = onPan,
            onPickMiddle = { viewModel.chooseSpot(camera.unproject(camera.anchor, content.level)) },
            modifier = Modifier
                .fillMaxSize()
                .then(below)
                .onGloballyPositioned { map = it }
                .pointerInput(camera) { planWheel(camera, onMove = { isMoved = true }) }
                .pointerInput(camera) {
                    val onLongPress = { at: Offset ->
                        val now = viewModel.uiState.value as? MapUiState.Content
                        val isFree = !picksLevel && now?.sheet?.takesPlaces == true
                        if (now != null && isFree) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            // Only a visible name counts here, because next to a place somebody means the spot itself.
                            val place = placeAt(at, shown.labels, emptyList(), now.level, 0f) { camera.project(it.point) }
                            if (place != null) viewModel.choose(place) else viewModel.chooseSpot(camera.unproject(at, now.level))
                        }
                        isFree
                    }
                    planGestures(camera, onMove = { isMoved = true }, onLongPress) { tap ->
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

        // The map gets most of the space, but the instruction needs some too.
        val sheetWidth = (maxWidth * 0.4f).coerceIn(320.dp, 380.dp)
        // Without the keyboard, so that the map does not jump when the search closes.
        val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        val sides = bars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
        val height = maxHeight
        val topBoxes = @Composable { boxes: Modifier, most: Dp ->
            TopBoxes(
                content = content,
                camera = camera,
                heading = heading,
                hasCompass = hasCompass,
                viewModel = viewModel,
                message = message,
                onExplainPause = { explainsPause = true },
                maxHeight = most,
                modifier = boxes,
            )
        }
        if (!isWide) {
            topBoxes(
                below
                    .align(Alignment.TopEnd)
                    .fillMaxWidth()
                    .windowInsetsPadding(sides)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .covers(Part.Top),
                maxHeight * 0.62f,
            )
        }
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
            onTurn = { if (navigation != null) viewModel.setTurnsAlong(!turnsAlong) else camera.animateTo(camera.camera.copy(up = 0.0)) },
            onLocate = askAndLocate,
            modifier = below
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(bars.only(WindowInsetsSides.Horizontal + if (isWide) WindowInsetsSides.Bottom else WindowInsetsSides.End))
                .offset { IntOffset(0, if (isWide || sheet == null) 0 else (sheet.top - sizePx.height).roundToInt()) }
                .padding(12.dp)
                .covers(Part.Side),
        )
        if (isWide) {
            // The instruction stands above the sheet, so that the map has the whole height of the screen.
            val hasBoxes = content.sheet == Sheet.Home || navigation != null || message.value != null
            // The other sheets begin with their own space, only a title bar reaches to the edge.
            val gap = if (content.sheet == Sheet.Home || navigation != null) 0.dp else 10.dp
            Row(below.align(Alignment.TopStart).width(sheetWidth).fillMaxHeight().covers(Part.Sheet)) {
                // Taps between the boxes must not reach the map below.
                Column(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.background).pointerInput(Unit) {}) {
                    topBoxes(
                        Modifier
                            .windowInsetsPadding(bars.only(WindowInsetsSides.Start + WindowInsetsSides.Top))
                            .then(if (hasBoxes) Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = gap) else Modifier),
                        height * 0.7f,
                    )
                    SheetArea(
                        content = content,
                        viewModel = viewModel,
                        onSettings = onSettings,
                        onLocate = askAndLocate,
                        homeNotice = homeNotice,
                        insets = bars.only(WindowInsetsSides.Start + WindowInsetsSides.Bottom),
                        modifier = Modifier.weight(1f),
                    )
                }
                VerticalDivider(Modifier.fillMaxHeight(), FrameWidth, MaterialTheme.colorScheme.outline)
            }
        } else {
            SheetArea(
                content = content,
                viewModel = viewModel,
                onSettings = onSettings,
                onLocate = askAndLocate,
                homeNotice = homeNotice,
                insets = bars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                modifier = below.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxHeight * 0.66f).covers(Part.Sheet),
                divider = { FrameDivider() },
            )
        }
        content.search?.let { search ->
            SearchScreen(
                content = content,
                search = search,
                message = message,
                onExplainPause = { explainsPause = true },
                onQuery = viewModel::search,
                onChoose = viewModel::choose,
                onCategory = viewModel::openCategory,
                onSettings = onSettings,
                onClose = viewModel::closeSearch,
            )
        }
    }
    if (offersWifi) {
        QuestionDialog(
            title = stringResource(R.string.wifi_ask_title),
            text = stringResource(R.string.wifi_ask_text),
            yes = stringResource(R.string.wifi_ask_yes),
            no = stringResource(R.string.wifi_ask_no),
            onAnswer = { isWanted ->
                offersWifi = false
                viewModel.useWifi(isWanted)
                if (isWanted) askLocation.launch(context.locationPermissions(byWifi = true)) else onLocate()
            },
            // A tap next to it is no answer.
            onDismiss = { offersWifi = false },
        )
    }
    if (explainsPause) ThrottleDialog(isThrottled = { viewModel.isWifiThrottled }, onClose = { explainsPause = false })
    content.otherTarget?.let { target ->
        QuestionDialog(
            title = stringResource(R.string.other_target_title),
            text = stringResource(R.string.other_target_text, target.place.title()),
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
    onPan: (x: Int, y: Int) -> Unit,
    onPickMiddle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheet = content.sheet
    val navigation = sheet as? Sheet.Navigation
    val destination = navigation?.destination ?: sheet as? Sheet.Destination
    val selected = destination?.place ?: (sheet as? Sheet.Arrived)?.place
    // A spot is none of the places, but it needs its mark too.
    val places = remember(content.places, selected) { if (selected?.isSpot == true) content.places + selected else content.places }
    val description = stringResource(R.string.map_description, content.level.label())
    // What the gestures do, for people who use a screen reader, a switch or a keyboard.
    val actions = listOf(
        stringResource(R.string.map_zoom_in) to { onZoom(ZOOM_STEP) },
        stringResource(R.string.map_zoom_out) to { onZoom(1 / ZOOM_STEP) },
        stringResource(R.string.map_left) to { onPan(-1, 0) },
        stringResource(R.string.map_right) to { onPan(1, 0) },
        stringResource(R.string.map_up) to { onPan(0, -1) },
        stringResource(R.string.map_down) to { onPan(0, 1) },
    ) + if (sheet.takesPlaces) listOf(stringResource(R.string.map_pick_middle) to onPickMiddle) else emptyList()
    Box(
        modifier
            .onKeyEvent { event -> event.panDirection()?.let { (x, y) -> onPan(x, y) } != null }
            .focusable()
            .semantics {
                contentDescription = description
                customActions = actions.map { (label, action) ->
                    CustomAccessibilityAction(label) {
                        action()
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
                places = places,
                rules = LabelRules(
                    level = content.level,
                    selected = selected,
                    landmark = navigation?.on?.landmark,
                    kinds = destination?.category?.kinds?.takeIf { navigation == null },
                    navigating = navigation != null,
                    allNames = content.settings.allNames,
                ),
                route = content.route,
                walkedTo = navigation?.on?.walkedTo ?: 0,
                me = navigation?.on?.let { Me(it.shown, it.accuracy, it.bearing) } ?: content.position?.asMe(),
            ),
            heading = { heading.value },
            covered = covered,
            labels = rememberLabelPainter(appLanguage(), content.settings.simpleFont),
            shown = shown,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal const val ZOOM_STEP = 1.6

/** Whether any spot of the map can be opened now, which would only be in the way during the navigation. */
private val Sheet.takesPlaces: Boolean get() = this == Sheet.Home || this is Sheet.Destination

/** The arrow keys while the map has the focus. */
private fun KeyEvent.panDirection(): Pair<Int, Int>? = if (type != KeyEventType.KeyDown) {
    null
} else {
    when (key) {
        Key.DirectionLeft -> -1 to 0
        Key.DirectionRight -> 1 to 0
        Key.DirectionUp -> 0 to -1
        Key.DirectionDown -> 0 to 1
        else -> null
    }
}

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

/** The position or the instruction, and below it short messages. */
@Composable
private fun TopBoxes(
    content: MapUiState.Content,
    camera: MapCameraState,
    heading: State<Double?>,
    hasCompass: Boolean,
    viewModel: MapViewModel,
    message: MutableState<Event?>,
    onExplainPause: () -> Unit,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // With a large font the instruction and a message may need more than there is.
    Column(modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val sheet = content.sheet) {
            Sheet.Home -> PositionBox(
                content = content,
                onClick = viewModel::correctPosition,
                onShare = { content.position?.let { context.share(it.point.webLink()) } },
            )
            is Sheet.Navigation -> NavigationBox(
                navigation = sheet,
                hasCompass = hasCompass,
                isCompassSilent = viewModel.isCompassSilent.collectAsStateWithLifecycle().value,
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
        if (content.search == null) Message(message, onExplainPause)
    }
}

@Composable
private fun SheetArea(
    content: MapUiState.Content,
    viewModel: MapViewModel,
    onSettings: () -> Unit,
    onLocate: () -> Unit,
    homeNotice: @Composable () -> Unit,
    insets: WindowInsets,
    modifier: Modifier = Modifier,
    /** What separates the sheet from the map above it. */
    divider: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val askSteps = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        viewModel.start()
        viewModel.onPermissionChanged(isGranted)
    }
    val title = when (val sheet = content.sheet) {
        Sheet.Home -> stringResource(R.string.search_hint)
        is Sheet.Destination -> sheet.place.title()
        is Sheet.PickPosition -> stringResource(R.string.position_title)
        is Sheet.Navigation -> stringResource(R.string.towards_target, sheet.destination.place.title())
        is Sheet.Arrived -> stringResource(R.string.arrived_title)
    }
    val destination = (content.sheet as? Sheet.Destination)?.place
    val isFavorite = destination != null && content.isFavorite(destination)
    var isNaming by rememberSaveable(destination?.id) { mutableStateOf(false) }
    if (isNaming && destination != null) {
        SpotNameDialog(destination, isNew = !isFavorite, onSave = { viewModel.saveSpot(destination, it) }, onClose = { isNaming = false })
    }
    var missesProgram by rememberSaveable { mutableStateOf(false) }
    if (missesProgram) ProgramDialog { missesProgram = false }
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
            .semantics {
                isTraversalGroup = true
                paneTitle = title
            },
    ) {
        divider()
        Column(Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(insets)) {
            when (val sheet = content.sheet) {
                Sheet.Home -> {
                    homeNotice()
                    HomeSheet(content.settings.quickCategories, viewModel::openSearch, viewModel::openCategory, onSettings)
                }
                is Sheet.Destination -> DestinationSheet(
                    destination = sheet,
                    isFavorite = isFavorite,
                    onStart = {
                        when {
                            context.checkSelfPermission(STEP_PERMISSION) == PackageManager.PERMISSION_GRANTED -> viewModel.start()
                            // Somebody who said no once should know what it is for.
                            activity?.shouldShowRequestPermissionRationale(STEP_PERMISSION) == true -> explainsSteps = true
                            else -> askSteps.launch(STEP_PERMISSION)
                        }
                    },
                    // Whoever turned Wi-Fi off can only say it themselves.
                    onLocate = onLocate.takeIf { content.settings.wifiPositioning != false },
                    isLocating = content.isLocating,
                    onSetPosition = viewModel::correctPosition,
                    onFavorite = { if (sheet.place.isSpot && !isFavorite) isNaming = true else viewModel.toggleFavorite(sheet.place) },
                    onRename = if (sheet.place.isSpot && isFavorite) ({ isNaming = true }) else null,
                    onShare = { context.share(sheet.place.webLink()) },
                    onProgram = if (sheet.place.hasProgram) ({ missesProgram = !context.openProgram(sheet.place) }) else null,
                    onC3nav = { context.openInBrowser(sheet.place.webLink()) },
                    onStepFree = viewModel::toggleStepFree,
                    onOthers = { sheet.category?.let(viewModel::listCategory) },
                    onClose = viewModel::close,
                )
                is Sheet.PickPosition -> PickPositionSheet(
                    nearby = sheet.nearby,
                    onPick = viewModel::standAt,
                    onSearch = viewModel::searchPosition,
                    onForget = viewModel::forgetPosition,
                    onClose = viewModel::close,
                )
                is Sheet.Navigation -> NavigationSheet(sheet.on, sheet.destination.place, viewModel::close)
                is Sheet.Arrived -> ArrivedSheet(sheet.place, viewModel::close)
            }
        }
    }
}

/** Only says whether the visitor is at the congress at all. */
/** What the location button needs, the most important one first. The approximate location only tells who is not at the congress. */
private fun Context.locationPermissions(byWifi: Boolean): Array<String> = when {
    !byWifi -> arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
    // Only these phones can measure the distance to an access point.
    packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT) ->
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.NEARBY_WIFI_DEVICES)
    else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
}
private const val STEP_PERMISSION = Manifest.permission.ACTIVITY_RECOGNITION

/** A link to c3nav, because everybody can open it. */
private fun Context.share(link: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
    startActivity(Intent.createChooser(send, null))
}

@Composable
internal fun QuestionDialog(
    title: String,
    text: String,
    yes: String,
    no: String,
    /** A tap next to the question. Without this it means no. */
    onDismiss: (() -> Unit)? = null,
    onAnswer: (Boolean) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss ?: { onAnswer(false) },
        title = { Text(title) },
        // With a large font a long text needs more than there is.
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton({ onAnswer(true) }) { Text(yes) } },
        dismissButton = { TextButton({ onAnswer(false) }) { Text(no) } },
    )
}
