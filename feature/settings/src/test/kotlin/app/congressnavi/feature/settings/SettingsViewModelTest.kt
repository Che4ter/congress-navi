package app.congressnavi.feature.settings

import app.congressnavi.core.data.RefreshResult
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.Position
import app.congressnavi.core.testing.FakeDataContainer
import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val main = StandardTestDispatcher()
    private val data = FakeDataContainer()

    @Before
    fun setUp() = Dispatchers.setMain(main)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun setQuickCategory_newOne_replacesTheButton() = runTest(main) {
        SettingsViewModel(data).setQuickCategory(1, PlaceCategory.FirstAid)
        runCurrent()
        assertEquals(
            listOf(PlaceCategory.Wc, PlaceCategory.FirstAid, PlaceCategory.Bar, PlaceCategory.Halls),
            data.settings.current.quickCategories,
        )
    }

    @Test
    fun setQuickCategory_alreadyThere_swaps() = runTest(main) {
        SettingsViewModel(data).setQuickCategory(0, PlaceCategory.Halls)
        runCurrent()
        assertEquals(
            listOf(PlaceCategory.Halls, PlaceCategory.Food, PlaceCategory.Bar, PlaceCategory.Wc),
            data.settings.current.quickCategories,
        )
    }

    @Test
    fun setWifiPositioning_on_isKept() = runTest(main) {
        SettingsViewModel(data).setWifiPositioning(true)
        runCurrent()
        assertEquals(true, data.settings.current.wifiPositioning)
    }

    @Test
    fun forgetLearnedPlaces_some_leavesNone() = runTest(main) {
        data.fingerprints.learn(Position(MapPoint(1.0, 1.0, Level.Ground), 4.0), emptyList())
        SettingsViewModel(data).forgetLearnedPlaces()
        runCurrent()
        assertEquals(0, data.fingerprints.count.value)
    }

    @Test
    fun refresh_offline_saysSo() = runTest(main) {
        data.places.refreshResult = RefreshResult.Failed
        val viewModel = SettingsViewModel(data)
        viewModel.uiState.test {
            assertEquals(null, awaitItem())
            assertEquals(Refresh.Idle, awaitItem()?.refresh)
            viewModel.refresh()
            assertEquals(Refresh.Running, awaitItem()?.refresh)
            assertEquals(Refresh.Failed, expectMostRecentAfter { runCurrent() }?.refresh)
        }
    }

    private fun <T> app.cash.turbine.TurbineTestContext<T>.expectMostRecentAfter(block: () -> Unit): T {
        block()
        return expectMostRecentItem()
    }
}
