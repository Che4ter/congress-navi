package app.congressnavi.feature.map

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.congressnavi.core.designsystem.Barbara
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.designsystem.FrameDivider
import app.congressnavi.core.designsystem.FramedButton
import app.congressnavi.core.designsystem.PlaceIcon
import app.congressnavi.core.designsystem.PlainIconButton
import app.congressnavi.core.designsystem.R as DesignR
import app.congressnavi.core.designsystem.label
import app.congressnavi.core.designsystem.style
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceCategory

/** Search over the whole screen, with favourites and categories as long as nothing is typed. */
@Composable
internal fun SearchScreen(
    content: MapUiState.Content,
    search: Search,
    /** A short text that belongs to what just happened, for example an unknown place in a link. */
    message: MutableState<Event?>,
    onExplainPause: () -> Unit,
    onQuery: (String) -> Unit,
    onChoose: (Place) -> Unit,
    onCategory: (PlaceCategory) -> Unit,
    onSettings: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val title = stringResource(if (search.forPosition) R.string.position_title else R.string.search_hint)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(search.category) { if (search.category == null) focus.requestFocus() }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Taps between the rows must not reach the map below.
            .pointerInput(Unit) {}
            .semantics {
                isTraversalGroup = true
                paneTitle = title
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
    ) {
        // A wrong first result would lead somebody astray, so only a single one counts as chosen.
        SearchField(
            search = search,
            onQuery = onQuery,
            onClose = onClose,
            onSettings = onSettings,
            onDone = { search.results.singleOrNull()?.let(onChoose) ?: keyboard?.hide() },
            modifier = Modifier.focusRequester(focus),
        )
        val count = stringResource(R.string.search_count, search.results.size)
        val isList = search.results.isNotEmpty()
        FrameDivider(if (isList) Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = count } else Modifier)
        Message(message, onExplainPause)
        if (search.query.isNotBlank() && search.results.isEmpty()) {
            NothingFound()
            return@Column
        }
        // Every new question starts at the top. Otherwise the list stays at the row that was first before.
        val list = rememberSaveable(search.query, search.category, saver = LazyListState.Saver) { LazyListState() }
        val bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp + bottom)) {
            if (search.query.isNotBlank() || search.category != null) {
                items(search.results, key = Place::id) { PlaceRow(it, content.seconds[it.id], onChoose) }
                return@LazyColumn
            }
            if (search.forPosition) {
                item { Text(stringResource(R.string.position_explain), Modifier.padding(vertical = 10.dp)) }
                val known = content.favorites + content.recent
                placeSection(R.string.search_known, known, content.seconds, onChoose)
                placeSection(R.string.search_landmarks, content.landmarks - known.toSet(), content.seconds, onChoose)
                return@LazyColumn
            }
            placeSection(R.string.search_favorites, content.favorites, content.seconds, onChoose)
            if (content.favorites.isEmpty()) {
                item {
                    SectionTitle(stringResource(R.string.search_favorites))
                    Text(
                        stringResource(R.string.search_favorites_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            placeSection(R.string.search_recent, content.recent, content.seconds, onChoose)
            item { SectionTitle(stringResource(R.string.search_more)) }
            item {
                FlowRow(
                    modifier = Modifier.padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (category in PlaceCategory.entries - content.settings.quickCategories.toSet()) {
                        FramedButton(category.label(), { onCategory(category) }, icon = category.style.icon)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    search: Search,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    onSettings: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categoryLabel = search.category?.label()
    val hint = stringResource(if (search.forPosition) R.string.position_title else R.string.search_hint)
    val style = MaterialTheme.typography.headlineSmall
    val field = rememberTextFieldState(search.query)
    // The field leads while somebody types. Only a text from outside, such as a word of a link, replaces it.
    var sent by remember { mutableStateOf(search.query) }
    val currentOnQuery by rememberUpdatedState(onQuery)
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { text ->
            if (text != sent) {
                sent = text
                currentOnQuery(text)
            }
        }
    }
    LaunchedEffect(search.query) {
        if (search.query != sent) {
            sent = search.query
            field.setTextAndPlaceCursorAtEnd(search.query)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlainIconButton(CongressIcons.ArrowBack, stringResource(DesignR.string.common_back), onClose)
        BasicTextField(
            state = field,
            modifier = modifier.weight(1f),
            textStyle = style.copy(color = MaterialTheme.colorScheme.onBackground),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { onDone() },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
            decorator = { inner ->
                Box(Modifier.defaultMinSize(minHeight = 62.dp), Alignment.CenterStart) {
                    if (field.text.isEmpty()) Text(categoryLabel ?: hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = style)
                    inner()
                }
            },
        )
        if (field.text.isNotEmpty() || search.category != null) {
            PlainIconButton(
                icon = CongressIcons.Close,
                description = stringResource(R.string.search_clear),
                onClick = {
                    field.clearText()
                    sent = ""
                    onQuery("")
                },
            )
        } else if (!search.forPosition) {
            PlainIconButton(CongressIcons.Settings, stringResource(DesignR.string.common_settings), onSettings)
        }
    }
}

private fun LazyListScope.placeSection(
    title: Int,
    places: List<Place>,
    seconds: Map<Int, Double>,
    onChoose: (Place) -> Unit,
) {
    if (places.isEmpty()) return
    item { SectionTitle(stringResource(title)) }
    items(places, key = Place::id) { PlaceRow(it, seconds[it.id], onChoose) }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        textDecoration = TextDecoration.Underline,
    )
}

@Composable
private fun PlaceRow(place: Place, seconds: Double?, onChoose: (Place) -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onChoose(place) }
                .defaultMinSize(minHeight = 60.dp)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaceIcon(place.kind.style)
            Column(Modifier.weight(1f)) {
                Text(place.title(), style = MaterialTheme.typography.labelLarge)
                Text(place.details(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (seconds != null) {
                Text(minutesText(seconds), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun NothingFound() {
    Row(
        modifier = Modifier
            .padding(horizontal = 14.dp, vertical = 28.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Barbara(Modifier.size(80.dp), ring = MaterialTheme.colorScheme.outline)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.search_nothing), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.search_nothing_hint), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
