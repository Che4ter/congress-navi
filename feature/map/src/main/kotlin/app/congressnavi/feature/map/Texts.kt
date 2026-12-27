package app.congressnavi.feature.map

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.congressnavi.core.designsystem.CongressIcons
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.Route
import app.congressnavi.core.model.RouteStep
import java.util.Date
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.Instant

/** The language of the app, for the names that c3nav has in two. */
@Composable
@ReadOnlyComposable
internal fun appLanguage(): String = LocalConfiguration.current.locales[0].language

@Composable
@ReadOnlyComposable
internal fun LocalizedText.text(): String = of(appLanguage())

@Composable
@ReadOnlyComposable
internal fun Place.title(): String = when {
    !isUnnamed -> name.text()
    name.de.isEmpty() -> stringResource(R.string.spot)
    else -> stringResource(R.string.spot_near, name.text())
}

@get:StringRes
private val Level.nameRes: Int
    get() = when (this) {
        Level.Ground -> R.string.level_ground
        Level.Mezzanine -> R.string.level_mezzanine
        Level.First -> R.string.level_first
        Level.Second -> R.string.level_second
        Level.Third -> R.string.level_third
    }

@Composable
@ReadOnlyComposable
internal fun Level.label(): String = stringResource(nameRes)

/** One or two letters for the button that shows the current floor. */
@Composable
@ReadOnlyComposable
internal fun Level.shortLabel(): String = when (this) {
    Level.Ground -> stringResource(R.string.level_ground_short)
    Level.Mezzanine -> stringResource(R.string.level_mezzanine_short)
    else -> shortName
}

/** Where a place is, such as «Halle A1, EG, 17M». */
@Composable
@ReadOnlyComposable
internal fun Place.where(): String =
    listOfNotNull(hall?.text(), point.level.label(), gridSquare).joinToString(", ")

/** What a place is and where. */
@Composable
@ReadOnlyComposable
internal fun Place.details(): String = if (isSpot) where() else listOfNotNull(area.text().ifBlank { null }, point.level.label(), gridSquare).joinToString(", ")

/** Whole minutes, always rounded up. */
internal fun minutes(seconds: Double): Int = maxOf(1, ceil(seconds / 60).toInt())

@Composable
@ReadOnlyComposable
internal fun minutesText(seconds: Double): String = stringResource(R.string.minutes, minutes(seconds))

/** A time of day as the phone writes it. */
@Composable
@ReadOnlyComposable
internal fun Instant.clockText(): String =
    DateFormat.getTimeFormat(LocalContext.current).format(Date(toEpochMilliseconds()))

/** Whether the visitor arrives before something starts. */
@Composable
@ReadOnlyComposable
internal fun startText(arrival: Instant, startsAt: Instant): String {
    val early = floor((startsAt - arrival).inWholeSeconds / 60.0).toInt()
    return if (early >= 0) {
        stringResource(R.string.minutes_early, early)
    } else {
        stringResource(R.string.minutes_late, -early)
    }
}

/** Distances on the way, precise only when it matters. */
internal fun metres(distance: Double): Int = when {
    distance >= 100 -> (distance / 10).roundToInt() * 10
    distance >= 20 -> (distance / 5).roundToInt() * 5
    else -> maxOf(1, distance.roundToInt())
}

@get:DrawableRes
internal val LinkKind.icon: Int
    get() = when (this) {
        LinkKind.Stairs -> CongressIcons.Stairs
        LinkKind.Escalator -> CongressIcons.Escalator
        LinkKind.Elevator -> CongressIcons.Elevator
    }

@get:DrawableRes
internal val RouteStep.icon: Int
    get() = if (this is RouteStep.Change) kind.icon else CongressIcons.Walk

/** For example «Rolltreppe hoch ins 1. OG». */
@Composable
@ReadOnlyComposable
internal fun RouteStep.Change.text(): String {
    val goesUp = to > from
    val pattern = when (kind) {
        LinkKind.Stairs -> if (to == from) R.string.step_stairs else if (goesUp) R.string.step_stairs_up else R.string.step_stairs_down
        LinkKind.Escalator -> if (to == from) R.string.step_escalator else if (goesUp) R.string.step_escalator_up else R.string.step_escalator_down
        LinkKind.Elevator -> R.string.step_elevator
    }
    return stringResource(pattern, stringResource(to.intoRes))
}

/** Said when the next thing to look for is this change. */
@Composable
@ReadOnlyComposable
internal fun RouteStep.Change.towards(): String = stringResource(
    when (kind) {
        LinkKind.Stairs -> R.string.towards_stairs
        LinkKind.Escalator -> R.string.towards_escalator
        LinkKind.Elevator -> R.string.towards_elevator
    },
)

/** The button that confirms the arrival on the other floor. */
@Composable
@ReadOnlyComposable
internal fun RouteStep.Change.confirmText(): String =
    if (to == from) stringResource(R.string.navigation_done) else stringResource(R.string.navigation_on_level, stringResource(to.onRes))

@get:StringRes
private val Level.intoRes: Int
    get() = when (this) {
        Level.Ground -> R.string.into_ground
        Level.Mezzanine -> R.string.into_mezzanine
        Level.First -> R.string.into_first
        Level.Second -> R.string.into_second
        Level.Third -> R.string.into_third
    }

@get:StringRes
private val Level.onRes: Int
    get() = when (this) {
        Level.Ground -> R.string.on_ground
        Level.Mezzanine -> R.string.on_mezzanine
        Level.First -> R.string.on_first
        Level.Second -> R.string.on_second
        Level.Third -> R.string.on_third
    }

/** For example «Durch Halle A1, Halle B» or «Geradeaus». */
@Composable
@ReadOnlyComposable
internal fun RouteSummary.stepText(index: Int): String {
    val step = route.steps[index]
    if (step is RouteStep.Change) return step.text()
    val halls = halls[index]
    val language = appLanguage()
    val text = if (halls.isEmpty()) stringResource(R.string.step_walk) else stringResource(R.string.step_through, halls.joinToString(", ") { it.of(language) })
    return if (step is RouteStep.Walk && step.hasSteps) "$text, ${stringResource(R.string.step_with_stairs)}" else text
}

/** The next stairs, escalator or elevator from step [index] on. */
internal fun Route.nextChange(index: Int): RouteStep.Change? = steps.drop(index).firstNotNullOfOrNull { it as? RouteStep.Change }
