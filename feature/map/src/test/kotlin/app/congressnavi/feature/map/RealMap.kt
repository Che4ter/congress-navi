package app.congressnavi.feature.map

import app.congressnavi.core.data.createDataContainer
import app.congressnavi.core.model.MapPack
import app.congressnavi.core.model.Place
import app.congressnavi.core.testing.FakeDataContainer
import app.congressnavi.core.testing.FakePlaceRepository
import app.congressnavi.core.testing.FakeReachabilityRepository
import app.congressnavi.core.testing.FakeSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okio.FileSystem

/** The map of the 40C3 as the app contains it, without a network. */
internal object RealMap {
    private val data = createDataContainer(
        files = FileSystem.SYSTEM,
        directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "congress-navi-test-${System.nanoTime()}",
        scope = CoroutineScope(Dispatchers.Default),
        appVersion = "test",
    )
    val pack: MapPack = runBlocking { data.map() }
    val places: List<Place> = runBlocking {
        data.places.load()
        data.places.data.value.places
    }

    fun place(name: String): Place = places.first { it.name.de == name }

    fun container(settings: FakeSettingsRepository = FakeSettingsRepository(), newer: Set<Int> = emptySet()) = FakeDataContainer(
        places = FakePlaceRepository(places, pack.version, newer),
        settings = settings,
        reachability = FakeReachabilityRepository(pack.closedPlaces),
        pack = pack,
    )
}
