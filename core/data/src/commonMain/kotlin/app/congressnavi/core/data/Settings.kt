package app.congressnavi.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.slug
import app.congressnavi.core.model.spotOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import okio.IOException

/** What the visitor chose or did, kept on the device only. */
public data class Settings(
    /** The four buttons of the start screen. */
    val quickCategories: List<PlaceCategory> = PlaceCategory.defaultQuick,
    val stepFree: Boolean = false,
    /** Show the names of all assemblies and projects on the map. */
    val allNames: Boolean = false,
    /** Buttons for people who cannot zoom with two fingers. */
    val zoomButtons: Boolean = false,
    /** Whether the map turns with the visitor on the way. Null until they choose, then the system decides. */
    val turnsAlong: Boolean? = null,
    /** The visitor rolls or shuffles, so nobody can count steps. */
    val onWheels: Boolean = false,
    /** Let c3nav find the visitor by the access points around. Null until they choose. */
    val wifiPositioning: Boolean? = null,
    /** An experiment, see [FingerprintRepository]. Only counts together with [wifiPositioning]. */
    val learnsPlaces: Boolean = false,
    /** The font of the system instead of the pixel font. */
    val simpleFont: Boolean = false,
    /** Metres per second. Starts with a leisurely pace and learns on the way. */
    val walkingSpeed: Double = 1.0,
    /** Ids of places, the newest first. */
    val favorites: List<Int> = emptyList(),
    /** Starred spots of the plan without a place, the newest first. */
    val favoriteSpots: List<MapPoint> = emptyList(),
    val recent: List<Int> = emptyList(),
)

/** Keeps the [Settings]. */
public interface SettingsRepository {
    public val settings: Flow<Settings>

    /** Changes the settings, one change after the other. On a full disk they stay as they are. */
    public suspend fun update(change: (Settings) -> Settings)
}

/** Adds a place to the front of [Settings.recent]. */
public suspend fun SettingsRepository.addRecent(id: Int): Unit = update { it.copy(recent = (listOf(id) + (it.recent - id)).take(MAX_RECENT)) }

/** Stars a place or takes the star away. */
public suspend fun SettingsRepository.toggleFavorite(id: Int): Unit =
    update { it.copy(favorites = if (id in it.favorites) it.favorites - id else listOf(id) + it.favorites) }

/** Stars a spot of the plan or takes the star away. */
public suspend fun SettingsRepository.toggleFavorite(spot: MapPoint): Unit = update { settings ->
    val others = settings.favoriteSpots.filter { it.slug != spot.slug }
    settings.copy(favoriteSpots = if (others.size < settings.favoriteSpots.size) others else listOf(spot) + others)
}

private const val MAX_RECENT = 8

internal class DataStoreSettingsRepository(private val store: DataStore<Preferences>) : SettingsRepository {
    override val settings: Flow<Settings> =
        store.data.catch { emit(emptyPreferences()) }.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (Settings) -> Settings) {
        try {
            store.edit { preferences ->
                val settings = change(preferences.toSettings())
                preferences[QUICK] = settings.quickCategories.joinToString(",") { it.key }
                preferences[STEP_FREE] = settings.stepFree
                preferences[ALL_NAMES] = settings.allNames
                preferences[ZOOM_BUTTONS] = settings.zoomButtons
                settings.turnsAlong?.let { preferences[TURNS_ALONG] = it }
                preferences[ON_WHEELS] = settings.onWheels
                settings.wifiPositioning?.let { preferences[WIFI_POSITIONING] = it }
                preferences[LEARNS_PLACES] = settings.learnsPlaces
                preferences[SIMPLE_FONT] = settings.simpleFont
                preferences[SPEED] = settings.walkingSpeed
                preferences[FAVORITES] = settings.favorites.joinToString(",")
                preferences[FAVORITE_SPOTS] = settings.favoriteSpots.joinToString(",") { it.slug }
                preferences[RECENT] = settings.recent.joinToString(",")
            }
        } catch (_: IOException) {
            // Nobody should lose the way because of a star.
        }
    }

    private fun Preferences.toSettings() = Settings(
        quickCategories = PlaceCategory.quickFrom(this[QUICK].orEmpty().split(',')),
        stepFree = this[STEP_FREE] ?: false,
        allNames = this[ALL_NAMES] ?: false,
        zoomButtons = this[ZOOM_BUTTONS] ?: false,
        turnsAlong = this[TURNS_ALONG],
        onWheels = this[ON_WHEELS] ?: false,
        wifiPositioning = this[WIFI_POSITIONING],
        learnsPlaces = this[LEARNS_PLACES] ?: false,
        simpleFont = this[SIMPLE_FONT] ?: false,
        walkingSpeed = this[SPEED] ?: Settings().walkingSpeed,
        favorites = this[FAVORITES].ids(),
        favoriteSpots = this[FAVORITE_SPOTS].orEmpty().split(',').mapNotNull(::spotOf),
        recent = this[RECENT].ids(),
    )

    private fun String?.ids() = orEmpty().split(',').mapNotNull(String::toIntOrNull)

    private companion object {
        val QUICK = stringPreferencesKey("quick_categories")
        val STEP_FREE = booleanPreferencesKey("step_free")
        val ALL_NAMES = booleanPreferencesKey("all_names")
        val ZOOM_BUTTONS = booleanPreferencesKey("zoom_buttons")
        val TURNS_ALONG = booleanPreferencesKey("turns_along")
        val ON_WHEELS = booleanPreferencesKey("on_wheels")
        val WIFI_POSITIONING = booleanPreferencesKey("wifi_positioning")
        val LEARNS_PLACES = booleanPreferencesKey("learns_places")
        val SIMPLE_FONT = booleanPreferencesKey("simple_font")
        val SPEED = doublePreferencesKey("walking_speed")
        val FAVORITES = stringPreferencesKey("favorites")
        val FAVORITE_SPOTS = stringPreferencesKey("favorite_spots")
        val RECENT = stringPreferencesKey("recent")
    }
}
