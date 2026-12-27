package app.congressnavi.feature.map

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import app.congressnavi.core.data.Settings
import app.congressnavi.core.data.saveFavorite
import app.congressnavi.core.designsystem.CongressTheme
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.Position
import app.congressnavi.core.testing.FakePositioning
import app.congressnavi.core.testing.FakeSettingsRepository
import app.congressnavi.core.testing.FakeVenue
import app.congressnavi.core.testing.FakeWifi
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import java.util.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Every state of the screen with the real map. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w411dp-h891dp-420dpi")
class MapScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val positioning = FakePositioning()
    private val settings = FakeSettingsRepository(Settings(favorites = listOf(HACKERSPACE)))
    private val clock = object : Clock {
        override fun now() = Instant.parse("2026-12-27T13:37:00Z")
    }

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.ACTIVITY_RECOGNITION)
    }

    @Test
    fun home_firstStart() = capture {}

    @Test
    fun home_withPosition() = capture { it.standAt(hackerspace) }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun home_withPosition_dark() = capture { it.standAt(hackerspace) }

    /** Only the press rooms are up there. The rest of the building is closed and not one big wall. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun home_mezzanine_dark() = capture {
        it.standAt(RealMap.place("Presseraum"))
    }

    @Test
    fun home_allNames() = capture {
        it.standAt(hackerspace)
        it.toggleNames()
    }

    @Test
    fun destination_category() = capture {
        standAt(HACKERSPACE)
        it.openCategory(PlaceCategory.Wc)
    }

    @Test
    fun destination_otherFloor() = capture {
        standAt(HACKERSPACE)
        it.choose(hall)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun destination_otherFloor_dark() = capture {
        standAt(HACKERSPACE)
        it.choose(hall)
    }

    @Test
    @Config(fontScale = 2f)
    fun destination_fontScale200() = capture {
        standAt(HACKERSPACE)
        it.choose(hall)
    }

    @Test
    fun home_simpleFont() = capture(simpleFont = true) { viewModel ->
        runBlocking { settings.update { it.copy(simpleFont = true, zoomButtons = true) } }
        viewModel.standAt(hackerspace)
    }

    @Test
    @Config(qualifiers = "es-w360dp-h640dp-420dpi")
    fun home_spanish_smallPhone() = capture { it.standAt(hackerspace) }

    @Test
    @Config(qualifiers = "ru-w360dp-h740dp-420dpi")
    fun home_russian() = capture { it.standAt(hackerspace) }

    @Test
    @Config(qualifiers = "uk-w360dp-h740dp-420dpi")
    fun destination_ukrainian() = capture {
        it.standAt(hackerspace)
        it.choose(hall)
    }

    @Test
    @Config(qualifiers = "pl-w360dp-h740dp-420dpi")
    fun navigation_polish() = capture { walkTo(it) }

    @Test
    @Config(qualifiers = "ro-w360dp-h740dp-420dpi")
    fun search_romanian() = capture { it.openSearch() }

    @Test
    fun navigation_withoutCompass() = capture {
        standAt(HACKERSPACE)
        it.choose(hall)
        composeRule.waitForIdle()
        it.start()
    }

    @Test
    fun destination_withoutPosition() = capture { it.choose(hall) }

    @Test
    fun destination_withoutPositionNoWifi() = capture {
        it.useWifi(false)
        it.choose(hall)
    }

    @Test
    @Config(qualifiers = "de-w891dp-h411dp-420dpi")
    fun destination_withoutPosition_landscape() = capture { it.choose(hall) }

    /** Slanted walls on an upper floor, which only the sharpest pictures of c3nav show straight. */
    @Test
    @Config(qualifiers = "de-w411dp-h891dp-night-420dpi")
    fun destination_upperFloor_dark() = capture { it.choose(RealMap.place("modify")) }

    @Test
    fun category_withoutPosition() = capture { it.openCategory(PlaceCategory.Wc) }

    @Test
    fun navigation_facingAway() = capture {
        positioning.heading.value = 200.0
        standAt(HACKERSPACE)
        it.choose(hall)
        composeRule.waitForIdle()
        it.start()
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun navigation_silentCompass() = capture {
        positioning.isCompassSilent.value = true
        standAt(HACKERSPACE)
        it.choose(hall)
        composeRule.waitForIdle()
        it.start()
    }

    /** The rooms that opened above Hall B3 on the first day. */
    @Test
    fun destination_quietRoom() = capture {
        it.standAt(RealMap.places.first { place -> place.slug == "hb3-0" })
        it.choose(RealMap.places.first { place -> place.slug == "quietcube" })
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-420dpi")
    fun destination_newerThanTheMap() = capture(newer = setOf(hall.id)) {
        standAt(HACKERSPACE)
        it.choose(hall)
    }

    @Test
    fun navigation_aligned() = capture { walkTo(it) }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun navigation_aligned_dark() = capture { walkTo(it) }

    @Test
    @Config(fontScale = 2f)
    fun navigation_fontScale200() = capture { walkTo(it) }

    @Test
    @Config(qualifiers = "de-w891dp-h411dp-420dpi")
    fun navigation_landscape() = capture { walkTo(it) }

    @Test
    @Config(qualifiers = "de-w891dp-h411dp-420dpi")
    fun home_landscape() = capture { it.standAt(hackerspace) }

    @Test
    @Config(qualifiers = "de-w891dp-h411dp-420dpi")
    fun destination_landscape() = capture {
        it.standAt(hackerspace)
        it.choose(hall)
    }

    @Test
    @Config(qualifiers = "de-w891dp-h411dp-420dpi")
    fun search_landscape() = capture {
        standAt(HACKERSPACE)
        it.openSearch()
    }

    /** The smallest phone that still gets two columns, with a large font. */
    @Test
    @Config(qualifiers = "de-w640dp-h360dp-320dpi", fontScale = 1.5f)
    fun navigation_landscapeSmallPhone() = capture { walkTo(it) }

    /** A tablet in portrait or an open foldable. */
    @Test
    @Config(qualifiers = "de-w700dp-h840dp-320dpi")
    fun destination_foldable() = capture {
        it.standAt(hackerspace)
        it.choose(hall)
    }

    @Test
    fun navigation_steps() = capture {
        walkTo(it)
        composeRule.waitForIdle()
        composeRule.onNode(hasClickAction() and hasText("Richtung", substring = true))
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun pickPosition() = capture {
        standAt(HACKERSPACE)
        it.correctPosition()
    }

    @Test
    fun arrived() = capture {
        standAt(HACKERSPACE)
        it.choose(hall)
        composeRule.waitForIdle()
        it.start()
        composeRule.waitForIdle()
        while ((it.uiState.value as MapUiState.Content).sheet is Sheet.Navigation) {
            it.confirmStep()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun search_empty() = capture {
        standAt(HACKERSPACE)
        it.openSearch()
    }

    @Test
    fun destination_namedSpot() = capture {
        standAt(HACKERSPACE)
        val at = hackerspace.point.let { point -> point.copy(x = point.x + 30) }
        runBlocking { settings.saveFavorite(at, "Unser Zelt") }
        it.chooseSpot(at)
    }

    @Test
    fun search_withoutFavorites() = capture {
        runBlocking { settings.update { Settings() } }
        it.openSearch()
    }

    @Test
    fun search_favoriteSpots() = capture {
        standAt(HACKERSPACE)
        val at = hackerspace.point
        runBlocking { for ((metres, name) in listOf(8.0 to "", 30.0 to "Unser Zelt")) settings.saveFavorite(at.copy(x = at.x + metres), name) }
        it.openSearch()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun search_results() = capture {
        standAt(HACKERSPACE)
        it.openSearch()
        composeRule.waitForIdle()
        it.search("bar")
    }

    @Test
    fun search_nothing() = capture {
        it.openSearch()
        it.search("xyzzy")
    }

    @Test
    fun search_unknownLink() = capture { it.openLink("https://40c3.c3nav.de/l/no-such-place/") }

    @Test
    @Config(fontScale = 2f)
    fun home_fontScale200() = capture { it.standAt(hackerspace) }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp-420dpi")
    fun levels_smallPhone() = capture {
        standAt(HACKERSPACE)
        it.correctPosition()
        composeRule.waitForIdle()
        composeRule.onNode(hasContentDescription("Etage", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    /** The name of the hall stays readable next to the visitor. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun home_insideStage_dark() = capture { it.standAt(RealMap.place("distribute")) }

    @Test
    fun home_locating() = captureLocating()

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-420dpi")
    fun home_locating_dark() = captureLocating()

    /** The search never ends here. */
    private fun captureLocating() = capture(wifi = FakeWifi().apply { delayMillis = 600_000 }) {
        standAt(HACKERSPACE)
        it.useWifi(true)
    }

    private val hackerspace = RealMap.places.first { it.id == HACKERSPACE }
    private val hall = RealMap.place("inspect")

    private fun walkTo(viewModel: MapViewModel) {
        standAt(HACKERSPACE)
        viewModel.choose(hall)
        composeRule.waitForIdle()
        viewModel.start()
        composeRule.waitForIdle()
        val route = ((viewModel.uiState.value as MapUiState.Content).sheet as Sheet.Navigation)
        positioning.heading.value = route.on.bearing
    }

    private fun standAt(id: Int) {
        positioning.position.value = Position(RealMap.places.first { it.id == id }.point, 4.0)
        composeRule.waitForIdle()
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(simpleFont: Boolean = false, wifi: FakeWifi = FakeWifi(), newer: Set<Int> = emptySet(), before: (MapViewModel) -> Unit) {
        val viewModel = MapViewModel(RealMap.container(settings, newer), positioning, FakeVenue(), wifi, clock, SavedStateHandle(), compute = Dispatchers.Unconfined)
        composeRule.setContent {
            CongressTheme(simpleFont) { MapScreen(viewModel, onSettings = {}, drawing = Dispatchers.Unconfined) }
        }
        composeRule.waitForIdle()
        before(viewModel)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(
                checker = RoborazziATFAccessibilityChecker(preset = AccessibilityCheckPreset.LATEST),
                failureLevel = CheckLevel.Warning,
            ),
        )
    }

    private companion object {
        const val HACKERSPACE = 1674
    }
}
