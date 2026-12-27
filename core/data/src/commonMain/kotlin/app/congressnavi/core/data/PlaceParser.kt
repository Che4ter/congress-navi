package app.congressnavi.core.data

import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LocalizedText
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

internal val c3navJson = Json { ignoreUnknownKeys = true }

/** Turns the location lists of c3nav, one per language, into places. [levels] maps every c3nav floor to a real one. */
internal fun parsePlaces(german: String, english: String, levels: Map<Int, Level>): List<Place> {
    val de = parseLocations(german)
    val en = parseLocations(english).associateBy { it.id }
    val groups = de.filter { it.locations.isNotEmpty() }
    val kinds = buildMap<Int, PlaceKind> {
        // From rare to common, the first kind wins.
        for ((group, kind) in kindByGroup) {
            groups.firstOrNull { it.id?.intOrNull == group }?.locations.orEmpty().forEach { if (it !in this) put(it, kind) }
        }
    }
    val terms = buildMap<Int, String> {
        for (group in groups) for (id in group.locations) put(id, get(id).orEmpty() + ' ' + group.title + ' ' + group.searchTerms.orEmpty())
    }
    return de.mapNotNull { location ->
        val id = location.id?.intOrNull ?: return@mapNotNull null
        val point = location.point?.toPoint(levels) ?: return@mapNotNull null
        val other = en[location.id] ?: location
        Place(
            id = id,
            slug = location.slug ?: id.toString(),
            name = LocalizedText(location.title, other.title),
            area = LocalizedText(location.area(), other.area()),
            kind = kinds[id] ?: location.fallbackKind(),
            point = point,
            gridSquare = location.gridSquare?.ifBlank { null },
            searchTerms = (location.searchTerms.orEmpty() + ' ' + terms[id].orEmpty()).trim(),
            fillsHall = location.type == "area" && location.label.let { it != null && it.maxZoom < HALL_ZOOM },
        )
    }
}

/** Skips entries that look different than expected, so that one odd place does not hide a thousand others. */
private fun parseLocations(json: String): List<LocationDto> = c3navJson.decodeFromString<JsonArray>(json).mapNotNull {
    try {
        c3navJson.decodeFromJsonElement<LocationDto>(it)
    } catch (_: SerializationException) {
        null
    }
}

private val kindByGroup = listOf(
    297 to PlaceKind.AccessibleWc,
    293 to PlaceKind.Wc,
    829 to PlaceKind.Stage,
    937 to PlaceKind.Bar,
    882 to PlaceKind.Bar,
    1087 to PlaceKind.Food,
    806 to PlaceKind.FirstAid,
    828 to PlaceKind.Sessions,
    784 to PlaceKind.Help,
    794 to PlaceKind.Help,
    310 to PlaceKind.Elevator,
    2340 to PlaceKind.Smoking,
    803 to PlaceKind.Shop,
    2499 to PlaceKind.Gate,
    1141 to PlaceKind.Habitat,
    1140 to PlaceKind.Assembly,
    1027 to PlaceKind.Project,
)

/** c3nav hides names that fill a hall once somebody looks at what is in it. It does the same for the halls themselves. */
private const val HALL_ZOOM = 2.0

@Serializable
internal class LabelDto(@SerialName("max_zoom") val maxZoom: Double = 10.0)

@Serializable
internal class LocationDto(
    @SerialName("locationtype") val type: String = "",
    /** A number for everything on the map, a text for some dynamic locations. */
    val id: JsonPrimitive? = null,
    val slug: String? = null,
    val title: String = "",
    val subtitle: String = "",
    @SerialName("add_search") val searchTerms: String? = null,
    @SerialName("grid_square") val gridSquare: String? = null,
    val point: List<JsonElement>? = null,
    val locations: List<Int> = emptyList(),
    @SerialName("effective_label_settings") val label: LabelDto? = null,
) {
    /** The subtitle is «what, grid square, hall, floor». The app shows the last three on its own terms. */
    fun area(): String {
        val parts = subtitle.split(", ")
        return (listOf(parts.first()) + parts.drop(1).dropLast(1).filter { it != gridSquare && it.isNotBlank() }).joinToString(", ")
    }

    fun fallbackKind(): PlaceKind = when {
        type == "space" && title.startsWith("Hall") -> PlaceKind.Building
        type == "space" -> PlaceKind.Room
        else -> PlaceKind.Other
    }
}

private fun List<JsonElement>.toPoint(levels: Map<Int, Level>): MapPoint? {
    if (size < 3) return null
    val level = this[0].jsonPrimitive.intOrNull?.let(levels::get) ?: return null
    val x = this[1].jsonPrimitive.doubleOrNull ?: return null
    val y = this[2].jsonPrimitive.doubleOrNull ?: return null
    return MapPoint(x, y, level)
}
